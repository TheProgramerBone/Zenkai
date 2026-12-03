package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Coloca una estructura ÚNICA y grande compuesta por varios segmentos NBT
 * (cada uno en data/zenkai/structure/&lt; nombre&gt; .nbt), recolocándolos en
 * base + offset. Para estructuras fijas (otherworld, Kami) que NO se generan
 * aleatoriamente — se colocan una sola vez por código.
 */
public final class StaticStructurePlacer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Zenkai-Structures");

    private StaticStructurePlacer() {}

    /** Un segmento: el NBT y su desplazamiento relativo a la esquina origen. */
    public record Segment(ResourceLocation nbt, BlockPos offset) {
        public static Segment of(String name, int x, int y, int z) {
            return new Segment(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name), new BlockPos(x, y, z));
        }
    }

    /** Coloca sin iluminar (comportamiento por defecto). */
    public static boolean place(ServerLevel level, BlockPos base, List<Segment> segments) {
        return place(level, base, segments, false);
    }

    /**
     * Coloca cada uno de los segmentos en base+offset. Si airToLight es true, convierte
     * las celdas de aire en bloques de luz (ilumina interiores que quedaron como aire).
     * flags = 2 (Block.UPDATE_CLIENTS) para no disparar updates costosos de vecinos.
     */
    public static boolean place(ServerLevel level, BlockPos base, List<Segment> segments, boolean airToLight) {
        return place(level, base, segments, airToLight, null);
    }

    /**
     * Como {@link #place(ServerLevel, BlockPos, List, boolean)} pero, con {@code clip}, cada segmento solo escribe DENTRO
     * de esa caja (bloques y entidades: vainilla filtra las dos por la caja de los ajustes) y los segmentos que no la
     * cruzan ni se intentan. Lo usa la reposición de un chunk regenerado (P8.5): pega la parte de la estructura que cae en
     * ese chunk y nunca toca los chunks vecinos, que pueden tener construcciones del jugador.
     */
    public static boolean place(ServerLevel level, BlockPos base, List<Segment> segments, boolean airToLight,
                                @org.jetbrains.annotations.Nullable net.minecraft.world.level.levelgen.structure.BoundingBox clip) {
        StructureTemplateManager mgr = level.getStructureManager();
        boolean placedAny = false;

        // Ignora bloques de edición capturados en el NBT y respeta el structure void.
        BlockIgnoreProcessor ignore = new BlockIgnoreProcessor(
                List.of(Blocks.STRUCTURE_VOID, Blocks.STRUCTURE_BLOCK, Blocks.JIGSAW));

        for (Segment seg : segments) {
            // Por trozos en memoria (TemplateTiles): con clip (reposición de UN chunk, P8.5) solo se procesan los trozos
            // que lo tocan, no la plantilla entera (el palacio de Yemma son 3,8 M de bloques).
            var opt = com.hmc.zenkai.worldgen.structure.TemplateTiles.get(mgr, seg.nbt());
            if (opt.isEmpty()) {
                LOGGER.error("[Zenkai] No se encontró el NBT de estructura: {}", seg.nbt());
                continue;
            }
            for (var tile : opt.get().tiles()) {
                StructureTemplate tpl = tile.template();
                BlockPos pos = base.offset(seg.offset()).offset(tile.offset());

                StructurePlaceSettings settings = new StructurePlaceSettings()
                        .addProcessor(ignore)
                        // Hojas persistentes: si no, decaen solas durante los minutos siguientes
                        // y llenan el sitio de palos y retoños.
                        .addProcessor(PersistentLeavesProcessor.INSTANCE)
                        // knownShape corta la pasada de shape-update de los bordes, que es
                        // exactamente lo que tira pétalos, flores y antorchas sin soporte. El flag
                        // de colocación NO la evita: es una pasada aparte al final de placeInWorld.
                        .setKnownShape(true);
                if (clip != null) {
                    if (!tpl.getBoundingBox(settings, pos).intersects(clip)) continue;
                    settings.setBoundingBox(clip);
                }

                // UPDATE_SUPPRESS_DROPS: red de seguridad. Si aun así algo se rompe, que
                // desaparezca en vez de convertirse en una entidad de ítem que nadie recogerá.
                tpl.placeInWorld(level, pos, pos, settings, level.getRandom(),
                        Block.UPDATE_CLIENTS | Block.UPDATE_SUPPRESS_DROPS);
                placedAny = true;
            }
        }
        return placedAny;
    }
}