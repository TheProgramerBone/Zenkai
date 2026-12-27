package com.hmc.zenkai.feature.combat;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Servidor: reparte un {@link ImpactFxPacket} (P4.6/P4.7 del plan de auditorías, 2026-11-27). ÚNICO sitio que decide quién ve
 * qué: la onda de choque, cualquiera cerca; el fotograma de impacto, solo atacante y víctima.
 *
 * <p>Lo llaman el HEAVY_BLOW al máximo ({@code PhysicalCombatServer.smash}), la
 * detonación de un ki grande ({@code KiProjectileEntity.detonate}) y el Black Flash ({@code BlackFlash}, sin onda ni fotograma: solo su impacto en el mundo). El fin de un choque
 * de haces se resuelve entero en el cliente (ya recibe {@code ClashResultPacket} y ve el orbe resolverse).
 */
public final class ImpactFx {
    private ImpactFx() {}

    /** PL mínimo del atacante para la onda de choque (heavy blow al máximo y ki). Decisión del usuario, 2026-12-07: onda y
     *  fotograma tienen cada uno su umbral, porque a poco poder no tiene sentido ninguno. */
    public static final long SHOCK_MIN_PL = 15_000L;
    /** PL mínimo del atacante para el fotograma de impacto (solo heavy blow al máximo). */
    public static final long FRAME_MIN_PL = 73_000L;
    /** Radio de efectos mínimo de un ki para llevar onda: por debajo sale ridícula por mucho poder que haya. */
    public static final double SHOCK_MIN_KI_RADIUS = 1.5;

    /** ¿Lleva onda de choque un impacto de ki de radio de efectos {@code fxRadius} de un tirador con ese PL? Función pura. */
    public static boolean hasShock(double fxRadius, long powerLevel) {
        return fxRadius >= SHOCK_MIN_KI_RADIUS && powerLevel >= SHOCK_MIN_PL;
    }

    /** Radio de efectos desde el que un impacto de ki echa humo. Va por el tamaño real (área × escala por PL), no por la
     *  onda (usuario, 2026-12-07). */
    public static final double SMOKE_MIN_RADIUS = 2.5;

    public static boolean hasSmoke(double fxRadius) {
        return fxRadius >= SMOKE_MIN_RADIUS;
    }

    /**
     * Cuánto de su tamaño echa en humo y marca de suelo un ataque de ki según lo que pega (0,2 con ~10 de daño, 1 con
     * 10 000; lineal en el logaritmo). Decisión del usuario, 2026-12-26: el área dice cómo de grande es la técnica; el daño,
     * cuánto levanta. Función pura.
     */
    public static double damageForce(double damage) {
        double t = (Math.log10(Math.max(1.0, damage)) - 1.0) / 3.0;
        return 0.2 + 0.8 * Math.max(0.0, Math.min(1.0, t));
    }

    /** PL real del atacante (no el aparente: suprimir el ki no apaga los efectos); 0 si no hay quien atacara. */
    public static long powerOf(@Nullable Entity attacker) {
        if (!(attacker instanceof net.minecraft.world.entity.LivingEntity le)) return 0;
        var stats = ZenkaiStats.of(le);
        return stats != null && stats.isCombatActive() ? stats.getPowerLevel() : ZenkaiStats.resolveDisplayPowerLevel(le);
    }

    /** Fuerza física de quien agarra, lanza o es lanzado ({@link PowerLevel#physical}). */
    public static long physicalOf(net.minecraft.world.entity.LivingEntity le) {
        var stats = ZenkaiStats.of(le);
        return stats != null && stats.isCombatActive() ? stats.getPhysicalPower() : ZenkaiStats.resolveDisplayPowerLevel(le);
    }
    // El fotograma de impacto ya NO sale del ki (ni detonación enorme ni fin del choque de haces): solo del HEAVY_BLOW cargado
    // al máximo (decisión del usuario, 2026-11-27). La onda de choque del ki se queda.

    /**
     * @param shock    onda de choque para los de alrededor.
     * @param frame    fotograma para atacante y víctima.
     * @param smoke    humo y polvo, para los de alrededor.
     * @param dir      dirección atacante → víctima (para los rayos del Black Flash); puede ser cero.
     */
    public static void send(ServerLevel lvl, Vec3 pos, float radius, byte style, boolean shock, boolean frame, boolean smoke,
                            @Nullable Entity attacker, @Nullable Entity victim, Vec3 dir) {
        send(lvl, pos, radius, radius, 1f, style, shock, frame, smoke, attacker, victim, dir);
    }

    /** Fracción del humo entero para una técnica con ese enfriamiento (0,2 a 1). Función pura. */
    public static double smokeDensity(int cooldownTicks) {
        return Math.max(0.2, Math.min(1.0, cooldownTicks / 100.0));
    }

    /** Como el anterior, con el tamaño y la cantidad del humo aparte de la onda. */
    public static void send(ServerLevel lvl, Vec3 pos, float radius, float smokeRadius, float density, byte style, boolean shock, boolean frame,
                            boolean smoke, @Nullable Entity attacker, @Nullable Entity victim, Vec3 dir) {
        boolean blackFlash = style == ImpactFxPacket.STYLE_BLACK_FLASH;
        if (!shock && !frame && !smoke && !blackFlash) return;
        double range = Math.max(64.0, radius * 6.0);
        double r2 = range * range;
        for (ServerPlayer p : lvl.players()) {
            if (p.distanceToSqr(pos) > r2) continue;
            byte flags = flagsFor(p == attacker || p == victim, shock, frame);
            if (smoke) flags |= ImpactFxPacket.SMOKE;
            // Un tercero sin onda no necesita nada… salvo los rayos del Black Flash, que ve cualquiera cerca.
            if (flags == 0 && !blackFlash) continue;
            PacketDistributor.sendToPlayer(p, new ImpactFxPacket(pos.x, pos.y, pos.z, radius, flags, style,
                    (float) dir.x, (float) dir.y, (float) dir.z, smokeRadius, density));
        }
    }

    /** Banderas que recibe un jugador: el fotograma, solo si es atacante o víctima. Pública para el gametest. */
    public static byte flagsFor(boolean participant, boolean shock, boolean frame) {
        byte f = 0;
        if (shock) f |= ImpactFxPacket.SHOCK;
        if (frame && participant) f |= ImpactFxPacket.FRAME;
        return f;
    }

    /** Dirección horizontal-ish normalizada de {@code from} a {@code to}; cero si coinciden. */
    public static Vec3 dir(Entity from, Entity to) {
        Vec3 d = to.position().subtract(from.position());
        return d.lengthSqr() < 1.0e-6 ? Vec3.ZERO : d.normalize();
    }
}
