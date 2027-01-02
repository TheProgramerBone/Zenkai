package com.hmc.zenkai.content.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;

/** Partículas de las plantas de Namek bajo tierra (sin luz del cielo): esporas y goteo. Solo corre en el cliente. */
final class CaveAmbience {
    private CaveAmbience() {}

    static void spores(Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(3) != 0 || level.getBrightness(LightLayer.SKY, pos) > 0) return;
        level.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, pos.getX() + random.nextDouble() * 5 - 2,
                pos.getY() + random.nextDouble() * 3, pos.getZ() + random.nextDouble() * 5 - 2, 0, 0, 0);
    }

    static void drip(Level level, BlockPos pos, RandomSource random) {
        if (random.nextInt(6) != 0 || level.getBrightness(LightLayer.SKY, pos) > 0) return;
        level.addParticle(ParticleTypes.DRIPPING_WATER, pos.getX() + random.nextDouble(), pos.getY() - 0.05,
                pos.getZ() + random.nextDouble(), 0, 0, 0);
    }
}
