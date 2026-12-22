package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModStructureSegments;
import com.hmc.zenkai.worldgen.StaticStructurePlacer.Segment;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Colocación de estructuras únicas (no aleatorias), las TRES que se pegan a mano desde plantillas NBT:
 *  - Palacio de Yemma con la serpentina, y planeta de Kaiosama (Otherworld): al arrancar el servidor, o justo antes de
 *    mandar al primer jugador allí (ensureOtherworldPalace, llamado desde OtherworldManager).
 *  - Habitación del Tiempo: al viajar a ella por primera vez (ensureHtcStructure).
 * (Kami NO se coloca aquí: es una estructura de worldgen normal, structure_set kami_palace.)
 * El flag de "ya colocada" vive en {@link DimensionStructureData}, en los datos de la PROPIA dimensión: si se borra la
 * dimensión, se borra el flag y las estructuras vuelven a colocarse. Los mundos antiguos lo tenían en
 * {@link ZenkaiWorldData} (Overworld) y se migra la primera vez (ver {@link #isPlaced}).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class ZenkaiStructurePlacement {
    private ZenkaiStructurePlacement() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-Structures");

    public static final String KEY_KAMI       = "kami_palace";
    public static final String KEY_OTHERWORLD = "otherworld_palace";
    public static final String KEY_KAIOSAMA   = "kaiosama_planet";
    public static final String KEY_HTC        = "htc_structure";

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        NoHostileSpawnZones.clear();
        ServerLevel ow = event.getServer().getLevel(ModDimensions.OTHERWORLD_LEVEL);
        if (ow != null) {
            // ORDEN IMPORTA: ensureKaiosama() detecta "mundo de antes del split" mirando si
            // KEY_OTHERWORLD YA estaba marcado — eso solo distingue un mundo viejo de uno
            // recién creado si se comprueba ANTES de que ensureOtherworldPalace() lo marque
            // en ESTA misma llamada. Invertir el orden haría que cada mundo NUEVO se
            // confundiera con uno migrado y Kaiosama nunca se colocara de verdad.
            ensureKaiosama(ow);
            ensureOtherworldPalace(ow);
        }
        NoHostileSpawnZones.addFromBase(ModDimensions.OTHERWORLD_LEVEL,
                ModStructureSegments.OTHERWORLD_NO_SPAWN_MIN,
                ModStructureSegments.OTHERWORLD_NO_SPAWN_SX,
                ModStructureSegments.OTHERWORLD_NO_SPAWN_SY,
                ModStructureSegments.OTHERWORLD_NO_SPAWN_SZ,
                "protector.zenkai.yemma");
        // Zona propia para el planeta de Kaiosama, al final de la serpentina: antes quedaba
        // dentro de la caja de arriba y ese tramo se anunciaba protegido por Yemma.
        NoHostileSpawnZones.addFromBase(ModDimensions.OTHERWORLD_LEVEL,
                ModStructureSegments.KAIO_NO_SPAWN_MIN,
                ModStructureSegments.KAIO_NO_SPAWN_SX,
                ModStructureSegments.KAIO_NO_SPAWN_SY,
                ModStructureSegments.KAIO_NO_SPAWN_SZ,
                "protector.zenkai.kaiosama");
        NoHostileSpawnZones.addFromBase(ModDimensions.HTC_LEVEL,
                ModStructureSegments.HTC_NO_SPAWN_MIN,
                ModStructureSegments.HTC_NO_SPAWN_SX,
                ModStructureSegments.HTC_NO_SPAWN_SY,
                ModStructureSegments.HTC_NO_SPAWN_SZ,
                "protector.zenkai.htc");

    }


    /** Garantiza que el palacio del otro mundo exista antes de teletransportar. */
    public static void ensureOtherworldPalace(ServerLevel otherworld) {
        placeOnce(otherworld.getServer(), otherworld, KEY_OTHERWORLD,
                ModStructureSegments.OTHERWORLD_BASE, ModStructureSegments.OTHERWORLD_PALACE);
    }

    /**
     * Garantiza que el planeta de Kaiosama exista. Separado de `ensureOtherworldPalace` en la
     * Fase 2 de Instant Transmission (el sistema de "estructura descubierta" necesita una clave
     * propia por estructura) — antes las dos compartían el mismo `placeOnce` bajo
     * {@code KEY_OTHERWORLD}. MIGRACIÓN: un mundo generado ANTES de este split ya tiene a
     * Kaiosama físicamente puesto (compartía la colocación del palacio), así que si
     * {@code KEY_OTHERWORLD} ya estaba marcado y {@code KEY_KAIOSAMA} todavía no, se marca
     * directamente como colocado sin volver a escribir bloques encima — de lo contrario
     * `StaticStructurePlacer` repetiría el snapshot NBT sobre cualquier cambio que el jugador
     * ya hubiera hecho ahí.
     * ORDEN: debe llamarse ANTES que `ensureOtherworldPalace` en el mismo arranque (ver
     * onServerStarted) — la comprobación de arriba solo distingue "mundo viejo" de "mundo
     * nuevo" si `KEY_OTHERWORLD` todavía refleja el estado guardado en disco, no uno que esta
     * misma llamada acabe de marcar.
     */
    public static void ensureKaiosama(ServerLevel otherworld) {
        MinecraftServer server = otherworld.getServer();
        if (!isPlaced(server, otherworld, KEY_KAIOSAMA) && isPlaced(server, otherworld, KEY_OTHERWORLD)) {
            DimensionStructureData.get(otherworld).markPlaced(KEY_KAIOSAMA);
        }
        placeOnce(otherworld.getServer(), otherworld, KEY_KAIOSAMA,
                ModStructureSegments.OTHERWORLD_BASE, ModStructureSegments.KAIOSAMA);
    }

    /** Garantiza que la estructura de la Habitación del Tiempo exista antes de teletransportar allí. */
    public static void ensureHtcStructure(ServerLevel htc) {
        placeOnce(htc.getServer(), htc, KEY_HTC,
                ModStructureSegments.HTC_BASE, ModStructureSegments.HTC);
    }

    private static void placeOnce(MinecraftServer server, ServerLevel level,
                                  String key, BlockPos base, List<Segment> segments) {
        if (isPlaced(server, level, key)) return;
        boolean ok = FixedStructureRepair.whilePlacing(() -> StaticStructurePlacer.place(level, base, segments, true));
        if (ok) {
            DimensionStructureData.get(level).markPlaced(key);
        } else {
            // Sin esto, un fallo se reintenta en CADA muerte para siempre y en silencio.
            LOGGER.error("[Zenkai] No se pudo colocar '{}' en {}. Se reintentará.", key, base);
        }
    }

    /**
     * ¿Está esta estructura marcada como colocada en {@code level}? Mira primero la marca de la dimensión. MIGRACIÓN: si no
     * está pero el mundo conserva la marca antigua (en los datos del Overworld, de antes de este cambio), se copia a la
     * dimensión y se QUITA la antigua, de modo que solo se migra una vez: si luego se borra la dimensión, la marca antigua
     * ya no existe y la estructura se recoloca. Se asume que una marca antigua significa «colocada» para no pisar nunca
     * lo que ya haya; un mundo que perdió la dimensión ANTES de este arreglo se repara con {@code /zenkai struct restore}.
     */
    public static boolean isPlaced(MinecraftServer server, ServerLevel level, String key) {
        DimensionStructureData here = DimensionStructureData.get(level);
        if (here.isPlaced(key)) return true;
        ZenkaiWorldData legacy = ZenkaiWorldData.get(server);
        if (legacy.isPlaced(key)) {
            here.markPlaced(key);
            legacy.unmarkPlaced(key);
            return true;
        }
        return false;
    }

    /** Una estructura colocada a mano: clave de la marca, nombre corto (comando), dimensión, base y segmentos. */
    record StaticSpec(String key, String name, ResourceKey<Level> dim, BlockPos base, List<Segment> segments) {}

    static List<StaticSpec> specs() {
        return List.of(
                new StaticSpec(KEY_OTHERWORLD, "otherworld", ModDimensions.OTHERWORLD_LEVEL,
                        ModStructureSegments.OTHERWORLD_BASE, ModStructureSegments.OTHERWORLD_PALACE),
                new StaticSpec(KEY_KAIOSAMA, "kaiosama", ModDimensions.OTHERWORLD_LEVEL,
                        ModStructureSegments.OTHERWORLD_BASE, ModStructureSegments.KAIOSAMA),
                new StaticSpec(KEY_HTC, "htc", ModDimensions.HTC_LEVEL,
                        ModStructureSegments.HTC_BASE, ModStructureSegments.HTC));
    }

    /** Líneas de /zenkai struct status: por estructura, si su dimensión está disponible y si está marcada como colocada. */
    public static List<Component> status(MinecraftServer server) {
        List<Component> out = new ArrayList<>();
        for (StaticSpec s : specs()) {
            ServerLevel level = server.getLevel(s.dim());
            out.add(Component.translatable(level == null ? "command.zenkai.struct.status.no_dim"
                    : isPlaced(server, level, s.key()) ? "command.zenkai.struct.status.placed" : "command.zenkai.struct.status.missing",
                    s.name()));
        }
        return out;
    }

    /**
     * /zenkai struct restore &lt;otherworld|kaiosama|htc|all&gt; [force]. Sin {@code force} solo coloca una estructura que NO
     * esté marcada (nunca pisa nada). Con {@code force} la recoloca ENTERA aunque esté marcada, pisando lo que hubiera
     * encima, y descarta antes los NPC de estructura vivos de la zona (los marcadores crean otros nuevos: sin esto
     * saldrían duplicados). Solo alcanza a los NPC en chunks cargados: ponte en la zona al usarlo.
     */
    public static List<Component> restore(MinecraftServer server, String which, boolean force) {
        List<Component> out = new ArrayList<>();
        boolean any = false;
        for (StaticSpec s : specs()) {
            if (!which.equals("all") && !which.equals(s.name())) continue;
            any = true;
            ServerLevel level = server.getLevel(s.dim());
            if (level == null) { out.add(Component.translatable("command.zenkai.struct.status.no_dim", s.name())); continue; }
            if (!force && isPlaced(server, level, s.key())) {
                out.add(Component.translatable("command.zenkai.struct.restore.already", s.name()));
                continue;
            }
            int npcs = force ? discardStructureNpcs(level, s) : 0;
            boolean ok = FixedStructureRepair.whilePlacing(() -> StaticStructurePlacer.place(level, s.base(), s.segments(), true));
            if (ok) {
                DimensionStructureData.get(level).markPlaced(s.key());
                ProtectedZones.invalidateAll();
            }
            out.add(!ok ? Component.translatable("command.zenkai.struct.restore.fail", s.name())
                    : force ? Component.translatable("command.zenkai.struct.restore.forced", s.name(), npcs)
                    : Component.translatable("command.zenkai.struct.restore.ok", s.name()));
        }
        if (!any) out.add(Component.translatable("command.zenkai.struct.unknown"));
        return out;
    }

    /** Descarta los NPC de estructura (ZenkaiDefaultNPC) cargados dentro de la caja de la estructura. */
    private static int discardStructureNpcs(ServerLevel level, StaticSpec s) {
        BoundingBox box = structureBox(level, s);
        if (box == null) return 0;
        var npcs = level.getEntitiesOfClass(com.hmc.zenkai.content.entity.ZenkaiDefaultNPC.class, AABB.of(box));
        npcs.forEach(net.minecraft.world.entity.Entity::discard);
        return npcs.size();
    }

    /**
     * Caja que ocupa la estructura entera (unión de las plantillas de sus segmentos en base + offset), o null si no se
     * encontró ninguna plantilla. La comparten el descarte de NPC de {@code restore force} y la reposición automática de
     * chunks regenerados ({@link FixedStructureRepair}, P8.5).
     */
    static @org.jetbrains.annotations.Nullable BoundingBox structureBox(ServerLevel level, StaticSpec s) {
        var mgr = level.getStructureManager();
        BoundingBox box = null;
        for (Segment seg : s.segments()) {
            // El tamaño se pide a TemplateTiles, no al gestor (volvería a cargar la plantilla entera), y solo la cabecera:
            // trocear aquí el palacio en cada arranque agotaba el heap.
            var sizeOpt = com.hmc.zenkai.worldgen.structure.TemplateTiles.size(level.getServer(), mgr, seg.nbt());
            if (sizeOpt.isEmpty()) continue;
            BlockPos p = s.base().offset(seg.offset());
            var size = sizeOpt.get();
            BoundingBox b = BoundingBox.fromCorners(p, p.offset(Math.max(0, size.getX() - 1),
                    Math.max(0, size.getY() - 1), Math.max(0, size.getZ() - 1)));
            box = box == null ? b : BoundingBox.encapsulatingBoxes(List.of(box, b)).orElse(box);
        }
        return box;
    }

    /**
     * La plantilla que pega {@code /zenkai struct place <which>} y la caja que ocupa con su esquina de referencia en
     * {@code base}, o null si {@code which} no es una plantilla única (piecegraph) o no existe. Con ella el comando
     * ofrece el {@code /zenkai struct save} exacto para volver a guardarla tras editarla en el mundo.
     */
    public static @org.jetbrains.annotations.Nullable Map.Entry<net.minecraft.resources.ResourceLocation, BoundingBox> placedBox(
            ServerLevel level, String which, BlockPos base) {
        Segment seg = switch (which) {
            case "kami"       -> ModStructureSegments.KAMI.get(0);
            case "otherworld" -> ModStructureSegments.OTHERWORLD_PALACE.get(0);
            case "kaiosama"   -> ModStructureSegments.KAIOSAMA.get(0);
            case "htc"        -> ModStructureSegments.HTC.get(0);
            case "piecegraph" -> null;
            default -> net.minecraft.resources.ResourceLocation.tryBuild(com.hmc.zenkai.Zenkai.MOD_ID, which) != null
                    ? Segment.of(which, 0, 0, 0) : null;
        };
        if (seg == null) return null;
        BoundingBox box = structureBox(level, new StaticSpec("", which, level.dimension(), base, List.of(seg)));
        return box == null ? null : Map.entry(seg.nbt(), box);
    }

    /**
     * {@code /zenkai struct resave <otherworld|kaiosama|htc>}: vuelve a guardar una estructura fija desde el mundo, con
     * la caja exacta que ocupa en su dimensión (base + offset + tamaño de su plantilla). Para editarla en su sitio sin
     * buscar coordenadas. Solo con plantilla única (una entrada en su lista de segmentos).
     */
    public static int resave(net.minecraft.commands.CommandSourceStack src, String which) {
        for (StaticSpec s : specs()) {
            if (!s.name().equals(which)) continue;
            ServerLevel level = src.getServer().getLevel(s.dim());
            if (level == null || s.segments().size() != 1) break;
            BoundingBox box = structureBox(level, s);
            if (box == null) break;
            return com.hmc.zenkai.registry.commands.StructureSaveCommands.saveBox(src, level, s.segments().get(0).nbt(), box, false);
        }
        src.sendFailure(Component.translatable("command.zenkai.struct.resave.unknown"));
        return 0;
    }

    /**
     * {@code /zenkai struct pieces <pos>}: taller de edición de las piezas de la aldea namek. Pega cada plantilla
     * {@code zenkai:namek_village_*} en una fila hacia el este (4 bloques de separación), con la esquina mínima de cada
     * una a la altura de {@code base}, y escribe por chat el {@code /zenkai struct save} clicable de cada pieza. El suelo
     * de la plantilla es su fila y=0: {@code base} debe ser el bloque de suelo, no el aire de encima.
     */
    public static int placeShowroom(net.minecraft.commands.CommandSourceStack src, BlockPos base) {
        ServerLevel level = src.getLevel();
        java.util.TreeSet<String> names = new java.util.TreeSet<>();
        src.getServer().getResourceManager().listResources("structure", id -> id.getNamespace().equals(com.hmc.zenkai.Zenkai.MOD_ID)
                && id.getPath().startsWith("structure/namek_village_") && id.getPath().endsWith(".nbt"))
                .keySet().forEach(id -> names.add(id.getPath().substring("structure/".length(), id.getPath().length() - ".nbt".length())));
        int x = base.getX();
        int placed = 0;
        for (String name : names) {
            BlockPos at = new BlockPos(x, base.getY(), base.getZ());
            if (!forcePlace(level, name, at)) continue;
            placed++;
            var box = placedBox(level, name, at);
            if (box == null) continue;
            String cmd = com.hmc.zenkai.registry.commands.StructureSaveCommands.saveCommandFor(box.getKey(), box.getValue());
            src.sendSuccess(() -> Component.translatable("command.zenkai.struct.pieces.line", name,
                    Component.literal(cmd).withStyle(s -> s.withColor(net.minecraft.ChatFormatting.AQUA).withUnderlined(true)
                            .withClickEvent(new net.minecraft.network.chat.ClickEvent(net.minecraft.network.chat.ClickEvent.Action.SUGGEST_COMMAND, cmd))
                            .withHoverEvent(new net.minecraft.network.chat.HoverEvent(net.minecraft.network.chat.HoverEvent.Action.SHOW_TEXT,
                                    Component.translatable("command.zenkai.struct.place.resave_hover"))))), false);
            x = box.getValue().maxX() + 4;
        }
        int total = placed;
        src.sendSuccess(() -> Component.translatable("command.zenkai.struct.pieces.ok", total), true);
        return placed;
    }

    /** Colocación forzada (para pruebas de offsets): ignora el flag de "ya colocada" e ilumina el aire. */
    public static boolean forcePlace(ServerLevel level, String which, BlockPos base) {
        return switch (which) {
            case "kami"       -> StaticStructurePlacer.place(level, base, ModStructureSegments.KAMI, true);
            case "otherworld" -> StaticStructurePlacer.place(level, base, ModStructureSegments.OTHERWORLD_PALACE, true);
            case "kaiosama"   -> StaticStructurePlacer.place(level, base, ModStructureSegments.KAIOSAMA, true);
            case "htc"        -> StaticStructurePlacer.place(level, base, ModStructureSegments.HTC, true);
            // Arnés de prueba del motor propio de piezas modulares (ver worldgen.piecegraph) —
            // NO es namek real, son 3 piezas de relleno generadas por
            // tools/gen_piecegraph_test_pieces.py, solo para confirmar en juego que
            // enganchar/rotar/colocar funciona antes de construir el contenido de verdad.
            case "piecegraph" -> com.hmc.zenkai.worldgen.piecegraph.PieceGraphDemo.place(level, base);
            // Cualquier otro nombre: la plantilla zenkai:<nombre> tal cual, con su esquina mínima en base. Sirve para
            // probar al momento lo guardado con /zenkai struct save (queda en la caché sin reiniciar).
            default -> net.minecraft.resources.ResourceLocation.tryBuild(com.hmc.zenkai.Zenkai.MOD_ID, which) != null
                    && StaticStructurePlacer.place(level, base, List.of(Segment.of(which, 0, 0, 0)), false);
        };
    }
}