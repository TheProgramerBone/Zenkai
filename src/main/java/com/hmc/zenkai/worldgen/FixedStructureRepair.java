package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Reposición automática de las estructuras fijas en chunks REGENERADOS (P8.5, versión mínima del
 * {@code StructureRepairManager} de DragonMineZ).
 *
 * <p>La regla de siempre sigue en pie: una estructura marcada como colocada no se vuelve a pegar encima de nada, porque el
 * jugador pudo reemplazarla a propósito (worldgen.md, «no forzar»). Lo único que se repara es un chunk que se acaba de
 * GENERAR de cero ({@code ChunkEvent.Load#isNewChunk}) dentro de la caja de una estructura ya marcada: pasa cuando se
 * borra {@code region/} (entera o en parte) dejando {@code data/}, el hueco que antes solo arreglaba
 * {@code /zenkai struct restore}. Un chunk recién generado no puede tener construcciones del jugador, y la pegada va
 * RECORTADA a ese chunk ({@link StaticStructurePlacer#place} con caja), así que los chunks vecinos no se tocan.
 *
 * <p>Por qué no hace falta «reubicar» como DMZ: aquí las bases son constantes, la estructura siempre cabe donde estaba.
 * Lo no marcado (dimensión nueva o generada antes de la actualización) ya lo coloca {@code placeOnce} al arrancar o al viajar.
 *
 * <p>El evento solo encola (puede llegar en mitad de la generación, donde escribir bloques es peligroso); la pegada se
 * hace en el tick del nivel, con tope por tick y una sola vez por chunk y sesión.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class FixedStructureRepair {
    private FixedStructureRepair() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-Structures");
    /** Chunks reparados como mucho por tick y nivel: una región entera regenerada no debe dar un tirón. */
    private static final int MAX_PER_TICK = 2;

    /** Caja de cada estructura fija, por dimensión; se calcula al arrancar (las plantillas ya están cargadas). */
    private static final Map<ResourceKey<Level>, List<Boxed>> BOXES = new ConcurrentHashMap<>();
    private static final Map<ResourceKey<Level>, ConcurrentLinkedQueue<Long>> PENDING = new ConcurrentHashMap<>();
    private static final Set<String> HANDLED = ConcurrentHashMap.newKeySet();

    /**
     * Mientras una colocación COMPLETA está en marcha ({@code placeOnce}, {@code restore}): sus chunks se generan dentro
     * de la propia pegada y dispararían la reposición nada más marcarla (pegada doble y NPC de marcador duplicados).
     * La pegada corre entera en el hilo del servidor y el evento de carga llega dentro de ella, así que basta un indicador.
     */
    private static volatile int placing = 0;

    /** Envuelve una colocación completa (ver {@link #placing}). */
    static boolean whilePlacing(java.util.function.BooleanSupplier place) {
        placing++;
        try {
            return place.getAsBoolean();
        } finally {
            placing--;
        }
    }

    private record Boxed(ZenkaiStructurePlacement.StaticSpec spec, BoundingBox box) {}

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        BOXES.clear();
        PENDING.clear();
        HANDLED.clear();
        for (ZenkaiStructurePlacement.StaticSpec s : ZenkaiStructurePlacement.specs()) {
            ServerLevel level = event.getServer().getLevel(s.dim());
            if (level == null) continue;
            BoundingBox box = ZenkaiStructurePlacement.structureBox(level, s);
            if (box != null) BOXES.computeIfAbsent(s.dim(), k -> new ArrayList<>()).add(new Boxed(s, box));
        }
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        BOXES.clear();
        PENDING.clear();
        HANDLED.clear();
    }

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load event) {
        if (placing > 0 || !event.isNewChunk() || !(event.getLevel() instanceof ServerLevel level)) return;
        List<Boxed> boxes = BOXES.get(level.dimension());
        if (boxes == null) return;
        ChunkPos cp = event.getChunk().getPos();
        for (Boxed b : boxes) {
            if (intersects(b.box(), cp)) {
                PENDING.computeIfAbsent(level.dimension(), k -> new ConcurrentLinkedQueue<>()).add(cp.toLong());
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        ConcurrentLinkedQueue<Long> queue = PENDING.get(level.dimension());
        if (queue == null || queue.isEmpty()) return;
        for (int i = 0; i < MAX_PER_TICK; i++) {
            Long packed = queue.poll();
            if (packed == null) return;
            repairChunk(level, new ChunkPos(packed));
        }
    }

    /**
     * Pega en {@code cp} la parte de cada estructura MARCADA cuya caja lo cruce. Devuelve cuántas estructuras se
     * repusieron (pública para los gametests). Una estructura sin marcar no se toca: esa la coloca {@code placeOnce}.
     */
    public static int repairChunk(ServerLevel level, ChunkPos cp) {
        List<Boxed> boxes = BOXES.get(level.dimension());
        if (boxes == null) return 0;
        int repaired = 0;
        BoundingBox clip = chunkBox(level, cp);
        for (Boxed b : boxes) {
            if (!intersects(b.box(), cp)) continue;
            String once = level.dimension().location() + "|" + b.spec().key() + "|" + cp.toLong();
            if (!HANDLED.add(once)) continue;
            if (!ZenkaiStructurePlacement.isPlaced(level.getServer(), level, b.spec().key())) continue;
            boolean ok = StaticStructurePlacer.place(level, b.spec().base(), b.spec().segments(), true, clip);
            if (ok) {
                repaired++;
                ProtectedZones.invalidateAll();
                LOGGER.info("[Zenkai] Chunk {} de {} regenerado: repuesta la parte de '{}' que le toca.",
                        cp, level.dimension().location(), b.spec().key());
            }
        }
        return repaired;
    }

    /** Solo para gametests: registra una caja como si fuera una estructura fija de esa dimensión. */
    public static void registerForTests(ServerLevel level, String key, net.minecraft.core.BlockPos base,
                                        List<StaticStructurePlacer.Segment> segments) {
        var spec = new ZenkaiStructurePlacement.StaticSpec(key, key, level.dimension(), base, segments);
        BoundingBox box = ZenkaiStructurePlacement.structureBox(level, spec);
        if (box != null) BOXES.computeIfAbsent(level.dimension(), k -> new ArrayList<>()).add(new Boxed(spec, box));
    }

    /** Solo para gametests: olvida las cajas y los chunks tratados de esa dimensión. */
    public static void clearForTests(ServerLevel level) {
        BOXES.remove(level.dimension());
        PENDING.remove(level.dimension());
        Set<String> drop = new HashSet<>();
        String prefix = level.dimension().location() + "|";
        for (String s : HANDLED) if (s.startsWith(prefix)) drop.add(s);
        HANDLED.removeAll(drop);
    }

    static BoundingBox chunkBox(ServerLevel level, ChunkPos cp) {
        return new BoundingBox(cp.getMinBlockX(), level.getMinBuildHeight(), cp.getMinBlockZ(),
                cp.getMaxBlockX(), level.getMaxBuildHeight() - 1, cp.getMaxBlockZ());
    }

    private static boolean intersects(BoundingBox box, ChunkPos cp) {
        return box.maxX() >= cp.getMinBlockX() && box.minX() <= cp.getMaxBlockX()
                && box.maxZ() >= cp.getMinBlockZ() && box.minZ() <= cp.getMaxBlockZ();
    }
}
