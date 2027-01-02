package com.hmc.zenkai.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Talla en su chunk las salas de la cueva de raíces. Sin placement: una llamada por chunk. Ver {@link NamekRootHall}. */
public class NamekRootHallFeature extends Feature<NoneFeatureConfiguration> {
    public NamekRootHallFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        int minX = ctx.origin().getX() & ~15, minZ = ctx.origin().getZ() & ~15;
        NamekRootHall.apply(ctx.level(), NamekRootHall.near(ctx.level().getLevel(), minX + 8, minZ + 8), minX, minZ);
        return true;
    }
}
