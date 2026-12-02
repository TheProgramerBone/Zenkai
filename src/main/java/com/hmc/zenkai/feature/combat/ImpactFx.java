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

    /** Radio de detonación de ki desde el que hay onda de choque. */
    public static final double SHOCK_MIN_RADIUS = 3.5;
    /** Radio mínimo para la onda de un ki que la gana POR PODER (ver {@code KiCombatServer.PL_SHOCK_KI_POWER}): sin él, un láser de tamaño 1 lanzaría
     *  una onda minúscula y ridícula. */
    public static final double SHOCK_MIN_RADIUS_BY_POWER = 1.5;

    /** ¿Lleva onda de choque un impacto de ki de radio de efectos {@code fxRadius} lanzado con la escala visual {@code visualScale}? Dos puertas:
     *  radio (técnica o tamaño grandes) O poder (tirador fuerte, con el radio mínimo). Función pura, con gametest. */
    public static boolean hasShock(double fxRadius, double visualScale) {
        if (fxRadius >= SHOCK_MIN_RADIUS) return true;
        return fxRadius >= SHOCK_MIN_RADIUS_BY_POWER
                && visualScale >= com.hmc.zenkai.feature.technique.KiCombatServer.powerVisualScale(
                        com.hmc.zenkai.feature.technique.KiCombatServer.PL_SHOCK_KI_POWER) - 0.005;
    }
    // El fotograma de impacto ya NO sale del ki (ni detonación enorme ni fin del choque de haces): solo del HEAVY_BLOW cargado
    // al máximo (decisión del usuario, 2026-11-27). La onda de choque del ki se queda.

    /**
     * @param shock    onda de choque para los de alrededor.
     * @param frame    fotograma para atacante y víctima.
     * @param dir      dirección atacante → víctima (para los rayos del Black Flash); puede ser cero.
     */
    public static void send(ServerLevel lvl, Vec3 pos, float radius, byte style, boolean shock, boolean frame,
                            @Nullable Entity attacker, @Nullable Entity victim, Vec3 dir) {
        boolean blackFlash = style == ImpactFxPacket.STYLE_BLACK_FLASH;
        if (!shock && !frame && !blackFlash) return;
        double range = Math.max(64.0, radius * 6.0);
        double r2 = range * range;
        for (ServerPlayer p : lvl.players()) {
            if (p.distanceToSqr(pos) > r2) continue;
            byte flags = flagsFor(p == attacker || p == victim, shock, frame);
            // Un tercero sin onda no necesita nada… salvo los rayos del Black Flash, que ve cualquiera cerca.
            if (flags == 0 && !blackFlash) continue;
            PacketDistributor.sendToPlayer(p, new ImpactFxPacket(pos.x, pos.y, pos.z, radius, flags, style,
                    (float) dir.x, (float) dir.y, (float) dir.z));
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
