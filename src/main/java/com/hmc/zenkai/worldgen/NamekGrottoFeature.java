package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBiomes;
import com.mojang.serialization.Codec;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/** Talla en su chunk la parte que le toca de la cueva inundada. Una llamada por chunk. Ver {@link NamekGrotto}. */
public class NamekGrottoFeature extends Feature<NoneFeatureConfiguration> {
    public NamekGrottoFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        int minX = ctx.origin().getX() & ~15, minZ = ctx.origin().getZ() & ~15;
        var layout = NamekGrotto.layoutAt(ctx.level().getLevel(), minX + 8, minZ + 8);
        if (layout == null) return false;
        NamekGrotto.apply(ctx.level(), layout, minX, minZ, minX + 15, minZ + 15);
        claimBiome(ctx.level(), layout, minX, minZ);
        return true;
    }

    /**
     * El bioma de cueva se reparte por profundidad y la red no la respeta: la parte alta de una gruta salía como planicie,
     * sin sus peces, ajolotes ni ambiente. Aquí manda lo tallado: se reescribe el bioma de este chunk donde hay gruta.
     */
    private static void claimBiome(WorldGenLevel level, NamekGrotto.Layout layout, int minX, int minZ) {
        Holder<Biome> cave = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(ModBiomes.NAMEK_FLOODED_CAVE);
        ChunkAccess chunk = level.getChunk(minX >> 4, minZ >> 4);
        chunk.fillBiomesFromNoise((qx, qy, qz, sampler) -> {
            int x = (qx << 2) + 2, y = (qy << 2) + 2, z = (qz << 2) + 2;
            return NamekGrotto.inside(layout, x, y, z) ? cave : chunk.getNoiseBiome(qx, qy, qz);
        }, level.getLevel().getChunkSource().randomState().sampler());
        chunk.setUnsaved(true);
    }
}
