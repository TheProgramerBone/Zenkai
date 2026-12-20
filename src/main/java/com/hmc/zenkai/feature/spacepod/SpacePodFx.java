package com.hmc.zenkai.feature.spacepod;

import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import com.hmc.zenkai.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Partículas del viaje de la nave. Las pinta cada cliente que la ve, a partir de la fase sincronizada de la entidad;
 * solo usa métodos de {@link Level} (en el servidor no hacen nada). Ninguna rompe ni cambia bloques.
 */
public final class SpacePodFx {
    private SpacePodFx() {}

    private static final int FIRE = 0xFF7A1E;
    private static final int FIRE_CORE = 0xFFD45A;
    /** Hasta dónde se busca suelo bajo la nave para levantarle polvo. */
    private static final int GROUND_SEARCH = 6;

    /** Cuenta atrás: humo y anillo de polvo en la base, cada vez más fuertes. {@code k} va de 0 a 1. */
    public static void ignition(SpacePodEntity pod, float k) {
        Level level = pod.level();
        RandomSource r = level.random;
        double x = pod.getX(), y = pod.getY(), z = pod.getZ();

        int smoke = 1 + (int) (k * 6);
        for (int i = 0; i < smoke; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double d = 0.4 + r.nextDouble() * 0.9;
            add(level, r.nextInt(3) == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE,
                    x + Math.cos(a) * d, y + 0.15, z + Math.sin(a) * d,
                    Math.cos(a) * 0.05 * (1 + k), 0.02, Math.sin(a) * 0.05 * (1 + k));
        }
        for (int i = 0; i < (int) (k * 4); i++) {
            add(level, ParticleTypes.FLAME, x + (r.nextDouble() - 0.5), y + 0.05, z + (r.nextDouble() - 0.5),
                    (r.nextDouble() - 0.5) * 0.12, -0.02, (r.nextDouble() - 0.5) * 0.12);
        }
        dustRing(level, x, y, z, 1.3 + k * 1.2, 4 + (int) (k * 20), 0.12 + k * 0.3);
    }

    /** Ascenso: estela de fuego bajo la nave, repartida por el tramo recorrido en este tick para que no salga a saltos. */
    public static void ascentTrail(SpacePodEntity pod) {
        Level level = pod.level();
        RandomSource r = level.random;
        double moved = pod.getY() - pod.yo;
        for (int i = 0; i < 6; i++) {
            double y = pod.getY() - moved * (i / 6.0) - 0.1;
            fire(level, r, pod.getX(), y, pod.getZ(), 0.6, -0.25);
            if (i % 2 == 0) {
                add(level, ParticleTypes.LARGE_SMOKE, pod.getX() + (r.nextDouble() - 0.5), y - 0.6,
                        pod.getZ() + (r.nextDouble() - 0.5), 0, -0.05, 0);
            }
        }
        add(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, pod.getX(), pod.getY() - 0.8, pod.getZ(), 0, 0.01, 0);
        if (r.nextInt(2) == 0) {
            add(level, ParticleTypes.LAVA, pod.getX(), pod.getY(), pod.getZ(), 0, 0, 0);
        }
        // Mientras sigue cerca del suelo, el empuje aún levanta polvo.
        dustRing(level, pod.getX(), pod.getY(), pod.getZ(), 2.4, 14, 0.35);
    }

    /** Llegada: la nave envuelta en fuego por debajo y una cola de meteorito hacia arriba. */
    public static void meteor(SpacePodEntity pod) {
        Level level = pod.level();
        RandomSource r = level.random;
        double fallen = Math.max(0, pod.yo - pod.getY());
        double mid = pod.getY() + pod.getBbHeight() * 0.5;
        // Frente de fuego: casco inferior.
        for (int i = 0; i < 14; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double d = 0.6 + r.nextDouble() * 0.7;
            add(level, ModParticles.energyMote(i % 3 == 0 ? FIRE_CORE : FIRE, 1.6f),
                    pod.getX() + Math.cos(a) * d, pod.getY() + r.nextDouble() * 0.6 - 0.2, pod.getZ() + Math.sin(a) * d,
                    Math.cos(a) * 0.04, 0.2, Math.sin(a) * 0.04);
        }
        for (int i = 0; i < 6; i++) {
            double y = mid + fallen * (i / 6.0) + 0.6;
            fire(level, r, pod.getX(), y, pod.getZ(), 0.8, 0.15);
            add(level, ParticleTypes.LARGE_SMOKE, pod.getX() + (r.nextDouble() - 0.5) * 1.2, y + 1.2,
                    pod.getZ() + (r.nextDouble() - 0.5) * 1.2, 0, 0.06, 0);
        }
    }

    /** Toma de tierra: dos anillos de polvo que se abren y humo que queda un momento. */
    public static void landing(SpacePodEntity pod) {
        Level level = pod.level();
        RandomSource r = level.random;
        double x = pod.getX(), y = pod.getY(), z = pod.getZ();
        dustRing(level, x, y, z, 1.2, 90, 0.75);
        dustRing(level, x, y, z, 2.2, 60, 0.45);
        for (int i = 0; i < 48; i++) {
            double a = i * Math.PI * 2 / 48;
            add(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, x + Math.cos(a) * 1.6, y + 0.1, z + Math.sin(a) * 1.6,
                    Math.cos(a) * 0.09, 0.005 + r.nextDouble() * 0.02, Math.sin(a) * 0.09);
            add(level, ParticleTypes.CLOUD, x + Math.cos(a), y + 0.2, z + Math.sin(a),
                    Math.cos(a) * 0.45, 0.03, Math.sin(a) * 0.45);
        }
    }

    private static void fire(Level level, RandomSource r, double x, double y, double z, double spread, double vy) {
        add(level, ParticleTypes.FLAME, x + (r.nextDouble() - 0.5) * spread, y, z + (r.nextDouble() - 0.5) * spread,
                (r.nextDouble() - 0.5) * 0.06, vy, (r.nextDouble() - 0.5) * 0.06);
        add(level, ModParticles.energyMote(r.nextBoolean() ? FIRE : FIRE_CORE, 1.3f),
                x + (r.nextDouble() - 0.5) * spread, y, z + (r.nextDouble() - 0.5) * spread, 0, vy * 0.5, 0);
    }

    /** Trozos del bloque de debajo saliendo en anillo. Sin suelo cerca, nada. */
    private static void dustRing(Level level, double x, double y, double z, double radius, int count, double speed) {
        BlockPos ground = BlockPos.containing(x, y - 0.1, z);
        BlockState state = level.getBlockState(ground);
        for (int i = 0; i < GROUND_SEARCH && state.isAir(); i++) {
            ground = ground.below();
            state = level.getBlockState(ground);
        }
        if (state.isAir()) return;
        RandomSource r = level.random;
        BlockParticleOption debris = new BlockParticleOption(ParticleTypes.BLOCK, state);
        double top = ground.getY() + 1.05;
        for (int i = 0; i < count; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double dx = Math.cos(a), dz = Math.sin(a);
            add(level, debris, x + dx * radius, top, z + dz * radius, dx * speed, 0.1 + r.nextDouble() * 0.15, dz * speed);
            if (i % 3 == 0) {
                add(level, ParticleTypes.POOF, x + dx * radius, top, z + dz * radius, dx * speed * 0.6, 0.02, dz * speed * 0.6);
            }
        }
    }

    /** Visible desde lejos: el despegue y la caída se ven a distancia. */
    private static void add(Level level, ParticleOptions p, double x, double y, double z,
                            double vx, double vy, double vz) {
        level.addAlwaysVisibleParticle(p, true, x, y, z, vx, vy, vz);
    }
}
