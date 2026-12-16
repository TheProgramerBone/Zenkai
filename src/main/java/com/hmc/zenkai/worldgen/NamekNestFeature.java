package com.hmc.zenkai.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Pinta en su chunk la parte que le toca del nido de cangrejos. Sin placement: una llamada por chunk. Ver {@link NamekNest}. */
public class NamekNestFeature extends Feature<NoneFeatureConfiguration> {
    public NamekNestFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        int minX = ctx.origin().getX() & ~15, minZ = ctx.origin().getZ() & ~15;
        var chamber = NamekNest.chamberAt(ctx.level().getLevel(), minX + 8, minZ + 8);
        if (chamber == null) return false;
        NamekNest.apply(ctx.level(), chamber, minX, minZ, minX + 15, minZ + 15, true);
        return true;
    }
}
