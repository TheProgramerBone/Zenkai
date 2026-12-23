package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModStructures;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.Optional;

/**
 * Plantilla que se asienta en mar abierto como isla ({@code "type": "zenkai:ocean_island"}), p. ej. la Kame House.
 * La capa 1 de la plantilla (arena) queda en el último bloque de agua y lo de arriba, en seco; bajo la capa 0 una
 * {@link IslandBasePiece} rellena hasta el fondo para que no flote. {@link SingleTemplateStructure} no sirve: rechaza
 * cualquier columna con agua encima.
 */
public class OceanIslandStructure extends Structure {

    public static final MapCodec<OceanIslandStructure> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            settingsCodec(inst),
            ResourceLocation.CODEC.fieldOf("template").forGetter(s -> s.template)
    ).apply(inst, OceanIslandStructure::new));

    /** Profundidad admitida del fondo bajo el nivel del mar: ni orilla (se vería pegada) ni fosa (columna enorme). */
    private static final int MIN_DEPTH = 4, MAX_DEPTH = 30;
    /** Columnas muestreadas por lado de la huella. */
    private static final int SAMPLES = 4;

    private final ResourceLocation template;

    public OceanIslandStructure(StructureSettings settings, ResourceLocation template) {
        super(settings);
        this.template = template;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        StructureTemplateManager mgr = ctx.structureTemplateManager();
        TemplateTiles.Tiles tiles = TemplateTiles.get(mgr, template).orElse(null);
        if (tiles == null || tiles.isEmpty()) return Optional.empty();
        Vec3i size = tiles.size();
        int sea = ctx.chunkGenerator().getSeaLevel();   // primer bloque SIN agua
        BlockPos corner = new BlockPos(ctx.chunkPos().getMiddleBlockX() - size.getX() / 2, sea - 2,
                ctx.chunkPos().getMiddleBlockZ() - size.getZ() / 2);
        for (int i = 0; i < SAMPLES; i++) {
            for (int k = 0; k < SAMPLES; k++) {
                int floor = ctx.chunkGenerator().getBaseHeight(corner.getX() + i * (size.getX() - 1) / (SAMPLES - 1),
                        corner.getZ() + k * (size.getZ() - 1) / (SAMPLES - 1),
                        Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
                if (floor > sea - MIN_DEPTH || floor < sea - MAX_DEPTH) return Optional.empty();
            }
        }
        BlockPos center = new BlockPos(ctx.chunkPos().getMiddleBlockX(), sea, ctx.chunkPos().getMiddleBlockZ());
        return Optional.of(new GenerationStub(center, builder -> {
            builder.addPiece(IslandBasePiece.of(tiles, corner));
            for (TemplateTiles.Tile tile : tiles.tiles()) {
                builder.addPiece(new TemplateTilePiece(mgr, template, tile, corner).keepWaterBelow(sea));
            }
        }));
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.OCEAN_ISLAND.get();
    }
}
