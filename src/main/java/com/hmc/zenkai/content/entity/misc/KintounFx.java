package com.hmc.zenkai.content.entity.misc;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Estela de jirones de las nubes: cuanto más rápida va, más larga. Solo métodos de {@link Level}. */
final class KintounFx {
    private KintounFx() {}

    private static final DustParticleOptions GOLD = new DustParticleOptions(new Vector3f(1.0f, 0.82f, 0.32f), 2.2f);
    private static final DustParticleOptions CREAM = new DustParticleOptions(new Vector3f(1.0f, 0.95f, 0.72f), 1.6f);
    private static final DustParticleOptions SHADOW = new DustParticleOptions(new Vector3f(0.42f, 0.18f, 0.62f), 2.2f);
    private static final DustParticleOptions SHADOW_DARK = new DustParticleOptions(new Vector3f(0.16f, 0.08f, 0.24f), 1.8f);

    static void trail(AbstractKintounEntity cloud) {
        Vec3 delta = cloud.position().subtract(cloud.xo, cloud.yo, cloud.zo);
        double speed = delta.length();
        if (speed < 0.2 || speed > 8) return; // quieta, o un teletransporte
        Level level = cloud.level();
        RandomSource r = level.random;
        Vec3 back = delta.normalize().scale(-1.2);
        int count = 1 + (int) (speed * 4);
        for (int i = 0; i < count; i++) {
            // Repartidos por el tramo de este tick, para que no salga a rachas.
            Vec3 p = cloud.position().add(back).add(delta.scale(-(i / (double) count)))
                    .add((r.nextDouble() - 0.5) * 1.1, 0.15 + r.nextDouble() * 0.4, (r.nextDouble() - 0.5) * 1.1);
            boolean light = r.nextInt(3) == 0;
            DustParticleOptions dust = cloud.isShadow() ? (light ? SHADOW : SHADOW_DARK) : (light ? CREAM : GOLD);
            level.addParticle(dust, p.x, p.y, p.z, 0, 0, 0);
            if (cloud.isShadow() && r.nextInt(4) == 0) {
                level.addParticle(ParticleTypes.SMOKE, p.x, p.y, p.z, 0, 0.02, 0);
            }
        }
    }
}
