package com.hmc.zenkai.feature.capsuleship;

import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Partículas de la nave comunitaria, pintadas por cada cliente a partir de la fase. La nave mide unas diez veces lo que la
 * cápsula, así que todo va a su escala (tobera de 1,5 bloques de radio, patas a 5,5 del centro). No toca ningún bloque.
 */
public final class CapsuleShipFx {
    private CapsuleShipFx() {}

    private static final int FIRE = 0xFF7A1E, FIRE_CORE = 0xFFD45A;
    private static final double NOZZLE = 1.4;
    private static final int GROUND_SEARCH = 48;

    public static void tick(CapsuleShipEntity ship) {
        int t = ship.phaseTicks();
        switch (ship.phase()) {
            case COUNTDOWN -> countdown(ship, t);
            case ASCENT -> ascent(ship, t);
            case ARRIVING -> exhaust(ship, 4, 0.6);
            case DESCENT -> descent(ship);
            case IDLE -> {
                if (ship.landedTicks() >= 0) settling(ship, ship.landedTicks());
            }
        }
    }

    /** Cinco segundos que van a más: vapor de la puerta, chispas en la tobera y el polvo que empieza a correr. */
    private static void countdown(CapsuleShipEntity ship, int t) {
        Level level = ship.level();
        RandomSource r = level.random;
        float k = Mth.clamp(t / (float) CapsuleShipEntity.COUNTDOWN_TICKS, 0f, 1f);
        if (t > 36 && t < 52) steam(ship, 6);
        int smoke = (int) (k * k * 14);
        for (int i = 0; i < smoke; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = 0.5 + r.nextDouble() * 1.5;
            add(level, r.nextInt(3) == 0 ? ParticleTypes.CAMPFIRE_COSY_SMOKE : ParticleTypes.LARGE_SMOKE,
                    ship.getX() + Math.cos(a) * d, ship.getY() + 0.2, ship.getZ() + Math.sin(a) * d,
                    Math.cos(a) * 0.12 * k, 0.01, Math.sin(a) * 0.12 * k);
        }
        if (t > 60) {
            exhaust(ship, (int) (2 + (k - 0.6f) * 30), 0.35);
            dust(ship, 3.0 + k * 3.0, (int) (k * 30), 0.2 + k * 0.35);
        }
    }

    private static void ascent(CapsuleShipEntity ship, int t) {
        Level level = ship.level();
        RandomSource r = level.random;
        double moved = ship.getY() - ship.yo;
        exhaust(ship, 24, 1.0);
        // Columna de humo: repartida por lo recorrido en el tick para que no salga a saltos.
        for (int i = 0; i < 10; i++) {
            double y = ship.getY() - 1.5 - moved * (i / 10.0);
            add(level, i % 4 == 0 ? ParticleTypes.CAMPFIRE_SIGNAL_SMOKE : ParticleTypes.CAMPFIRE_COSY_SMOKE,
                    ship.getX() + (r.nextDouble() - 0.5) * 2.4, y, ship.getZ() + (r.nextDouble() - 0.5) * 2.4,
                    (r.nextDouble() - 0.5) * 0.04, -0.04, (r.nextDouble() - 0.5) * 0.04);
        }
        if (t % 2 == 0) add(level, ParticleTypes.LAVA, ship.getX(), ship.getY(), ship.getZ(), 0, 0, 0);
        dust(ship, 5.5 + t * 0.12, Math.max(0, 40 - t), 0.6);
    }

    /** El chorro que sale disparado al soltar los frenos: anillo de polvo, nube baja y fogonazo. */
    public static void liftoff(CapsuleShipEntity ship) {
        Level level = ship.level();
        add(level, ParticleTypes.EXPLOSION_EMITTER, ship.getX(), ship.getY() + 0.5, ship.getZ(), 0, 0, 0);
        add(level, ParticleTypes.FLASH, ship.getX(), ship.getY() + 1, ship.getZ(), 0, 0, 0);
        dust(ship, 3.0, 140, 1.1);
        dust(ship, 5.0, 100, 0.8);
        cloudRing(ship, 72, 2.0, 0.55);
    }

    /** Reentrada: cola de fuego arriba mientras cae, retrocohete abajo, y el suelo barrido al acercarse. */
    private static void descent(CapsuleShipEntity ship) {
        Level level = ship.level();
        RandomSource r = level.random;
        double ground = groundBelow(ship);
        double height = ship.getY() - ground;
        double fallen = Math.max(0, ship.yo - ship.getY());
        if (fallen > 0.7) {
            for (int i = 0; i < 24; i++) {
                double a = r.nextDouble() * Math.PI * 2, d = 3.6 + r.nextDouble();
                add(level, ModParticles.energyMote(i % 3 == 0 ? FIRE_CORE : FIRE, 2.4f),
                        ship.getX() + Math.cos(a) * d, ship.getY() + 1.5 + r.nextDouble() * 3, ship.getZ() + Math.sin(a) * d,
                        Math.cos(a) * 0.02, 0.45, Math.sin(a) * 0.02);
                if (i % 3 == 0) {
                    add(level, ParticleTypes.LARGE_SMOKE, ship.getX() + Math.cos(a) * d, ship.getY() + 6 + r.nextDouble() * 3,
                            ship.getZ() + Math.sin(a) * d, 0, 0.12, 0);
                }
            }
        }
        exhaust(ship, fallen > 0.7 ? 10 : 22, 0.9);
        if (height < 22) dust(ship, 3.0 + (22 - height) * 0.2, (int) (6 + (22 - height) * 2), 0.35 + (22 - height) * 0.025);
    }

    public static void touchdown(CapsuleShipEntity ship) {
        Level level = ship.level();
        RandomSource r = level.random;
        dust(ship, 3.0, 180, 1.0);
        dust(ship, 6.5, 140, 0.55);
        cloudRing(ship, 96, 1.5, 0.7);
        for (int k = 0; k < 4; k++) {
            double a = Math.toRadians(ship.getYRot() + 45 + 90 * k);
            for (int i = 0; i < 14; i++) {
                add(level, ParticleTypes.POOF, ship.getX() + Math.cos(a) * 5.6, ship.getY() + 0.2, ship.getZ() + Math.sin(a) * 5.6,
                        (r.nextDouble() - 0.5) * 0.3, r.nextDouble() * 0.12, (r.nextDouble() - 0.5) * 0.3);
            }
        }
    }

    /** El casco caliente humea y la puerta suelta vapor al abrirse. */
    private static void settling(CapsuleShipEntity ship, int t) {
        Level level = ship.level();
        RandomSource r = level.random;
        if (t >= 20 && t < 40) steam(ship, 8);
        for (int i = 0; i < Math.max(0, 6 - t / 10); i++) {
            add(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, ship.getX() + (r.nextDouble() - 0.5) * 3, ship.getY() + 0.6,
                    ship.getZ() + (r.nextDouble() - 0.5) * 3, 0, 0.01, 0);
        }
    }

    /** Vapor a los lados del marco de la puerta, hacia fuera. */
    private static void steam(CapsuleShipEntity ship, int count) {
        Level level = ship.level();
        RandomSource r = level.random;
        double yaw = Math.toRadians(ship.getYRot());
        double fx = -Math.sin(yaw), fz = Math.cos(yaw);
        for (int i = 0; i < count; i++) {
            double side = i % 2 == 0 ? 1.3 : -1.3;
            double x = ship.getX() + fx * 4.7 - fz * side, z = ship.getZ() + fz * 4.7 + fx * side;
            add(level, ParticleTypes.CLOUD, x, ship.getY() + 2.3 + r.nextDouble() * 4, z,
                    fx * 0.12 - fz * side * 0.04, -0.02, fz * 0.12 + fx * side * 0.04);
        }
    }

    private static void exhaust(CapsuleShipEntity ship, int count, double power) {
        Level level = ship.level();
        RandomSource r = level.random;
        for (int i = 0; i < count; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = Math.sqrt(r.nextDouble()) * NOZZLE;
            double x = ship.getX() + Math.cos(a) * d, z = ship.getZ() + Math.sin(a) * d;
            double y = ship.getY() + 0.3 - r.nextDouble() * 2.0 * power;
            add(level, i % 3 == 0 ? ModParticles.energyMote(r.nextBoolean() ? FIRE : FIRE_CORE, 2.0f) : ParticleTypes.FLAME,
                    x, y, z, Math.cos(a) * 0.05, -0.55 * power, Math.sin(a) * 0.05);
        }
    }

    private static void cloudRing(CapsuleShipEntity ship, int count, double radius, double speed) {
        Level level = ship.level();
        RandomSource r = level.random;
        for (int i = 0; i < count; i++) {
            double a = i * Math.PI * 2 / count;
            add(level, ParticleTypes.CLOUD, ship.getX() + Math.cos(a) * radius, ship.getY() + 0.3, ship.getZ() + Math.sin(a) * radius,
                    Math.cos(a) * speed, 0.02, Math.sin(a) * speed);
            add(level, ParticleTypes.CAMPFIRE_COSY_SMOKE, ship.getX() + Math.cos(a) * (radius + 2), ship.getY() + 0.1,
                    ship.getZ() + Math.sin(a) * (radius + 2), Math.cos(a) * speed * 0.2, 0.004 + r.nextDouble() * 0.02,
                    Math.sin(a) * speed * 0.2);
        }
    }

    private static double groundBelow(CapsuleShipEntity ship) {
        BlockPos.MutableBlockPos pos = BlockPos.containing(ship.getX(), ship.getY() - 0.1, ship.getZ()).mutable();
        for (int i = 0; i < GROUND_SEARCH && ship.level().getBlockState(pos).isAir(); i++) pos.move(0, -1, 0);
        return pos.getY() + 1;
    }

    /** Trozos del bloque del suelo saliendo en anillo. Sin suelo cerca, nada. */
    private static void dust(CapsuleShipEntity ship, double radius, int count, double speed) {
        if (count <= 0) return;
        Level level = ship.level();
        RandomSource r = level.random;
        double top = groundBelow(ship);
        BlockState state = level.getBlockState(BlockPos.containing(ship.getX(), top - 1, ship.getZ()));
        if (state.isAir()) return;
        BlockParticleOption debris = new BlockParticleOption(ParticleTypes.BLOCK, state);
        for (int i = 0; i < count; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double dx = Math.cos(a), dz = Math.sin(a), d = radius * (0.85 + r.nextDouble() * 0.3);
            add(level, debris, ship.getX() + dx * d, top + 0.05, ship.getZ() + dz * d,
                    dx * speed, 0.1 + r.nextDouble() * 0.25, dz * speed);
            if (i % 3 == 0) {
                add(level, ParticleTypes.POOF, ship.getX() + dx * d, top + 0.1, ship.getZ() + dz * d,
                        dx * speed * 0.5, 0.02, dz * speed * 0.5);
            }
        }
    }

    /** Visible desde lejos: el despegue y la llegada se ven a distancia. */
    private static void add(Level level, ParticleOptions p, double x, double y, double z, double vx, double vy, double vz) {
        level.addAlwaysVisibleParticle(p, true, x, y, z, vx, vy, vz);
    }
}
