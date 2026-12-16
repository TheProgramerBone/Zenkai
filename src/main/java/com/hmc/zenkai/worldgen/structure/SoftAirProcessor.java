package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * «Aire blando»: una celda {@code minecraft:cave_air} de la plantilla solo se escribe si en el mundo hay árbol (troncos, hojas,
 * enredaderas). Sirve para abrir un claro entre los árboles ya generados: con aire normal, el claro recortaría en vertical
 * cualquier loma que caiga dentro de la caja. El {@code minecraft:air} de la plantilla sigue escribiéndose siempre.
 */
public final class SoftAirProcessor extends StructureProcessor {

    public static final SoftAirProcessor INSTANCE = new SoftAirProcessor();

    private SoftAirProcessor() {}

    @Override
    public StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureBlockInfo original,
                                           StructureBlockInfo current, StructurePlaceSettings settings) {
        if (!current.state().is(Blocks.CAVE_AIR)) return current;
        return isTree(level.getBlockState(current.pos())) ? current : null;
    }

    private static boolean isTree(BlockState state) {
        return state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.is(Blocks.VINE)
                || state.is(ModBlocks.NAMEK_MOSS_VINES.get()) || state.is(ModBlocks.NAMEK_MOSS_VINES_PLANT.get())
                || state.is(ModBlocks.MIRE_ROOTS.get());
    }

    /** Solo vive en los ajustes de colocación de {@link TemplateTilePiece}, que no se serializan: no necesita tipo propio. */
    @Override
    protected StructureProcessorType<?> getType() {
        return StructureProcessorType.NOP;
    }
}
