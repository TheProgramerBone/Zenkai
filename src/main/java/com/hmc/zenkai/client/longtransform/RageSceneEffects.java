package com.hmc.zenkai.client.longtransform;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3f;

/**
 * El entorno de cada escena de despertar: piedras que se levantan, lágrimas, columna de energía, onda de choque y suelo roto.
 * Solo partículas del cliente: nada toca el mundo. {@code age} va en ticks de la escena; el estallido es
 * {@link LongTransformScene#BURST_TICKS}. Guía: jugador/rage-forms.md.
 */
final class RageSceneEffects {
    private RageSceneEffects() {}

    private static final Vector3f GREEN = new Vector3f(0.45f, 1.0f, 0.35f), VIOLET = new Vector3f(0.65f, 0.35f, 1.0f),
            GOLD = new Vector3f(1.0f, 0.85f, 0.25f);

    static void tick(Minecraft mc, AbstractClientPlayer p, String scene, int age) {
        int burst = LongTransformScene.BURST_TICKS;
        switch (scene) {
            case "scene_ssj1" -> {
                if (age >= 34 && age < burst && age % 2 == 0) pebbles(mc, p, 2);
                if (age == burst) ring(mc, p, 24, 0.45);
            }
            case "scene_ssj2" -> {
                if (age >= 34 && age < 70 && age % 4 == 0) tears(mc, p);
                if (age >= burst && age < burst + 16 && age % 3 == 0) rubble(mc, p, 14, 2.5);   // el suelo se hunde
                if (age == burst) ring(mc, p, 32, 0.5);
                if (age >= 96 && age < 116) smoke(mc, p, 3);
            }
            case "scene_beast" -> {
                if (age >= burst && age < burst + 20) column(mc, p, VIOLET);
            }
            case "scene_blue_evolution", "scene_rose_evolution" -> {
                if (age == burst) ring(mc, p, 24, 0.45);
            }
            case "scene_ikari" -> {
                if (age >= 36 && age < burst && age % 3 == 0) pebbles(mc, p, 2);
                if (age == burst) ring(mc, p, 28, 0.5);
            }
            case "scene_legendary" -> {
                if (age >= burst - 6 && age < burst + 30) column(mc, p, GREEN);
                if (age == burst) ring(mc, p, 36, 0.6);
            }
            case "scene_legendary_full" -> {
                if (age >= 24 && age < burst && age % 2 == 0) pebbles(mc, p, 3);
                if (age == burst) { ring(mc, p, 48, 0.8); rubble(mc, p, 90, 4.0); }
                if (age > burst && age < burst + 14 && age % 2 == 0) rubble(mc, p, 16, 4.0);
            }
            default -> { return; }
        }
        // Chispas doradas del poder que se escapa antes del primer Súper Saiyajin.
        if ("scene_ssj1".equals(scene) && age >= 36 && age < burst) dust(mc, p, GOLD, 2);
    }

    private static BlockState ground(Minecraft mc, double x, double y, double z) {
        return mc.level.getBlockState(BlockPos.containing(x, y - 0.2, z));
    }

    /** Guijarros que se despegan del suelo alrededor. */
    private static void pebbles(Minecraft mc, AbstractClientPlayer p, int n) {
        RandomSource r = mc.level.random;
        for (int i = 0; i < n; i++) {
            double x = p.getX() + (r.nextDouble() - 0.5) * 4, z = p.getZ() + (r.nextDouble() - 0.5) * 4;
            BlockState st = ground(mc, x, p.getY(), z);
            if (!st.isAir()) mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, p.getY() + 0.1, z, 0, 4.0, 0);
        }
    }

    /** Suelo que salta en un radio. */
    private static void rubble(Minecraft mc, AbstractClientPlayer p, int n, double radius) {
        RandomSource r = mc.level.random;
        for (int i = 0; i < n; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 0.6 + r.nextDouble() * radius;
            double x = p.getX() + Math.cos(a) * d, z = p.getZ() + Math.sin(a) * d;
            BlockState st = ground(mc, x, p.getY(), z);
            if (!st.isAir()) mc.level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, st), x, p.getY() + 0.1, z, 0, 8.0, 0);
        }
    }

    /** Onda de choque a ras de suelo. */
    private static void ring(Minecraft mc, AbstractClientPlayer p, int n, double speed) {
        for (int i = 0; i < n; i++) {
            double a = Math.PI * 2 * i / n, cx = Math.cos(a), cz = Math.sin(a);
            mc.level.addParticle(ParticleTypes.CLOUD, p.getX() + cx, p.getY() + 0.15, p.getZ() + cz, cx * speed, 0.01, cz * speed);
        }
    }

    private static void column(Minecraft mc, AbstractClientPlayer p, Vector3f color) {
        RandomSource r = mc.level.random;
        for (int i = 0; i < 16; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 0.5 + r.nextDouble() * 0.6;
            mc.level.addParticle(new DustParticleOptions(color, 1.8f), p.getX() + Math.cos(a) * d, p.getY() + r.nextDouble() * 9.0,
                    p.getZ() + Math.sin(a) * d, 0, 0, 0);
        }
    }

    private static void dust(Minecraft mc, AbstractClientPlayer p, Vector3f color, int n) {
        RandomSource r = mc.level.random;
        for (int i = 0; i < n; i++) {
            mc.level.addParticle(new DustParticleOptions(color, 0.8f), p.getX() + (r.nextDouble() - 0.5) * 1.4,
                    p.getY() + r.nextDouble() * 2.0, p.getZ() + (r.nextDouble() - 0.5) * 1.4, 0, 0, 0);
        }
    }

    private static void tears(Minecraft mc, AbstractClientPlayer p) {
        double yaw = Math.toRadians(p.yBodyRot), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        for (double side : new double[]{-0.12, 0.12}) {
            mc.level.addParticle(ParticleTypes.FALLING_WATER, p.getX() + fx * 0.34 - fz * side, p.getY() + 1.52,
                    p.getZ() + fz * 0.34 + fx * side, 0, 0, 0);
        }
    }

    private static void smoke(Minecraft mc, AbstractClientPlayer p, int n) {
        RandomSource r = mc.level.random;
        for (int i = 0; i < n; i++) {
            mc.level.addParticle(ParticleTypes.POOF, p.getX() + (r.nextDouble() - 0.5) * 2, p.getY() + r.nextDouble() * 0.6,
                    p.getZ() + (r.nextDouble() - 0.5) * 2, 0, 0.02, 0);
        }
    }
}
