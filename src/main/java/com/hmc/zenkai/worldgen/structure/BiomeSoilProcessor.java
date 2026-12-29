package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModStructureProcessors;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * El cráter de una esfera adopta el suelo de donde cae: la hierba de la plantilla pasa a ser el bloque de superficie de su
 * columna y la tierra solo se escribe donde el terreno no llega (laderas). Con la plantilla tal cual, en la orilla o el
 * pantano salía un cuenco de hierba ajeno al bioma. Bajo el agua el hueco se inunda en vez de dejar una burbuja de aire.
 */
public final class BiomeSoilProcessor extends StructureProcessor {

    public static final BiomeSoilProcessor INSTANCE = new BiomeSoilProcessor();
    public static final MapCodec<BiomeSoilProcessor> CODEC = MapCodec.unit(INSTANCE);

    private BiomeSoilProcessor() {}

    @Override
    public @Nullable StructureBlockInfo processBlock(@NotNull LevelReader level, @NotNull BlockPos offset, @NotNull BlockPos pos,
                                                     @NotNull StructureBlockInfo original, @NotNull StructureBlockInfo current,
                                                     @NotNull StructurePlaceSettings settings) {
        BlockState state = current.state();
        BlockPos at = current.pos();
        // Los mapas _WG solo existen mientras se genera el chunk (igual que en GravityProcessor de vainilla).
        var type = level instanceof ServerLevel ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.OCEAN_FLOOR_WG;
        BlockPos top = new BlockPos(at.getX(), level.getHeight(type, at.getX(), at.getZ()) - 1, at.getZ());

        if (state.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get())) return with(current, soil(level, top, state));
        if (state.is(ModBlocks.NAMEKIAN_DIRT.get()) || state.is(Blocks.DIRT)) {
            if (level.getBlockState(at).isSolidRender(level, at)) return null;
            return with(current, soil(level, top.below(), ModBlocks.NAMEKIAN_DIRT.get().defaultBlockState()));
        }
        var water = level.getFluidState(top.above());
        if (water.isEmpty() || at.getY() > top.getY()) {
            return state.isAir() && !level.getFluidState(at).isEmpty() ? null : current;
        }
        if (state.isAir()) return with(current, water.createLegacyBlock());
        return state.hasProperty(BlockStateProperties.WATERLOGGED)
                ? with(current, state.setValue(BlockStateProperties.WATERLOGGED, true)) : current;
    }

    /** El bloque del terreno en {@code pos}, o {@code fallback} si ahí hay algo que no es suelo (un árbol vecino, un hueco). */
    private static BlockState soil(LevelReader level, BlockPos pos, BlockState fallback) {
        BlockState found = level.getBlockState(pos);
        return found.isSolidRender(level, pos) && !found.is(BlockTags.LOGS) && !found.is(BlockTags.LEAVES) ? found : fallback;
    }

    private static StructureBlockInfo with(StructureBlockInfo info, BlockState state) {
        return new StructureBlockInfo(info.pos(), state, info.nbt());
    }

    @Override
    protected @NotNull StructureProcessorType<?> getType() {
        return ModStructureProcessors.BIOME_SOIL.get();
    }
}
