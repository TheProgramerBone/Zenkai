package com.hmc.zenkai.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Viste las cuevas normales de su chunk. Sin placement: una llamada por chunk. Ver {@link NamekCaveLife}. */
public class NamekCaveLifeFeature extends Feature<NoneFeatureConfiguration> {
    public NamekCaveLifeFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        var level = ctx.level();
        int minX = ctx.origin().getX() & ~15, minZ = ctx.origin().getZ() & ~15;
        var nest = NamekNest.chamberAt(level.getLevel(), minX + 8, minZ + 8);
        NamekCaveLife.apply(level, level.getSeed(), minX, minZ,
                (x, z) -> level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z),
                pos -> nest != null && NamekNest.claims(nest, pos));
        return true;
    }
}
