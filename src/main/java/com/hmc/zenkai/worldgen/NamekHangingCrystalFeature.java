package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.content.block.NamekHangingCrystalBlock;
import com.hmc.zenkai.content.block.NamekHangingCrystalBlock.Part;
import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Columna de 1 a 3 cristales colgando del techo en cuya celda de aire cae el origen. */
public class NamekHangingCrystalFeature extends Feature<NoneFeatureConfiguration> {
    public NamekHangingCrystalFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        return hang(ctx.level(), ctx.origin(), ctx.random());
    }

    static boolean hang(WorldGenLevel level, BlockPos top, RandomSource random) {
        if (!level.isEmptyBlock(top)
                || !level.getBlockState(top.above()).isFaceSturdy(level, top.above(), Direction.DOWN)) return false;
        int wanted = 1 + random.nextInt(3);
        int length = 1;
        while (length < wanted && level.isEmptyBlock(top.below(length))) length++;
        BlockState base = ModBlocks.NAMEK_HANGING_CRYSTAL.get().defaultBlockState().setValue(NamekHangingCrystalBlock.NATURAL, true);
        for (int i = 0; i < length; i++) {
            Part part = i == length - 1 ? Part.TIP : i == 0 ? Part.BASE : Part.MIDDLE;
            level.setBlock(top.below(i), base.setValue(NamekHangingCrystalBlock.PART, part), Block.UPDATE_CLIENTS);
        }
        return true;
    }
}
