package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBiomes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.carver.CanyonCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CanyonWorldCarver;
import net.minecraft.world.level.levelgen.carver.CarvingContext;
import net.minecraft.world.level.levelgen.carver.CaveCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CaveWorldCarver;
import org.jetbrains.annotations.NotNull;

import java.util.function.Function;

/**
 * Los carvers de Namek: los de vanilla, salvo que no arrancan bajo el océano. Vanilla elige los carvers de un chunk por su
 * bioma en Y 0, que puede ser uno de cueva (y esos los necesitan, o habría chunks de tierra sin barrancos); sin este corte,
 * una mancha de cueva bajo el mar abriría túneles en el fondo marino.
 */
public final class NamekCarvers {
    private NamekCarvers() {}

    static boolean underOcean(Function<BlockPos, Holder<Biome>> biomes, ChunkPos start) {
        return biomes.apply(new BlockPos(start.getMinBlockX(), 300, start.getMinBlockZ())).is(ModBiomes.NAMEK_OCEAN);
    }

    public static final class Cave extends CaveWorldCarver {
        public Cave() {
            super(CaveCarverConfiguration.CODEC);
        }

        @Override
        public boolean carve(@NotNull CarvingContext context, @NotNull CaveCarverConfiguration config, @NotNull ChunkAccess chunk,
                             @NotNull Function<BlockPos, Holder<Biome>> biomes, @NotNull RandomSource random,
                             @NotNull Aquifer aquifer, @NotNull ChunkPos start, @NotNull CarvingMask mask) {
            return !underOcean(biomes, start) && super.carve(context, config, chunk, biomes, random, aquifer, start, mask);
        }
    }

    public static final class Canyon extends CanyonWorldCarver {
        public Canyon() {
            super(CanyonCarverConfiguration.CODEC);
        }

        @Override
        public boolean carve(@NotNull CarvingContext context, @NotNull CanyonCarverConfiguration config, @NotNull ChunkAccess chunk,
                             @NotNull Function<BlockPos, Holder<Biome>> biomes, @NotNull RandomSource random,
                             @NotNull Aquifer aquifer, @NotNull ChunkPos start, @NotNull CarvingMask mask) {
            return !underOcean(biomes, start) && super.carve(context, config, chunk, biomes, random, aquifer, start, mask);
        }
    }
}
