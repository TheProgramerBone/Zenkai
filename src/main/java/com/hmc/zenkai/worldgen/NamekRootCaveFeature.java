package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBiomes;
import com.mojang.serialization.Codec;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Viste su chunk de la cueva de raíces. Sin placement: una llamada por chunk. Ver {@link NamekRootCave}. */
public class NamekRootCaveFeature extends Feature<NoneFeatureConfiguration> {
    public NamekRootCaveFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        var level = ctx.level();
        int minX = ctx.origin().getX() & ~15, minZ = ctx.origin().getZ() & ~15;
        var halls = NamekRootHall.near(level.getLevel(), minX + 8, minZ + 8);
        NamekRootCave.apply(level, level.getSeed(), minX, minZ,
                (x, z) -> level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z),
                pos -> level.getBiome(pos).is(ModBiomes.NAMEK_ROOT_CAVE),
                pos -> !level.getBiome(pos).is(ModBiomes.NAMEK_NEST_CAVE) && !level.getBiome(pos).is(ModBiomes.NAMEK_FLOODED_CAVE),
                pos -> NamekRootHall.covers(halls, pos), pos -> NamekRootHall.opens(halls, pos));
        return true;
    }
}
