package com.hmc.zenkai.feature.machine;

import com.hmc.zenkai.feature.combat.StunState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Sujeción del ocupante de una cámara ({@link com.hmc.zenkai.content.block.ChamberBlock}): lo sienta en el asiento que le
 * da la cámara mirando al frente, lo deja sin andar, saltar ni técnicas, lo devuelve al asiento si se mueve y lo suelta. Sacado de
 * la cámara de contención de ki en la 0.7.2 para compartirlo con el tanque de recuperación; la lógica propia de cada
 * máquina (carga de ki, curación, sesiones) sigue en su block entity.
 *
 * Sujeción = StunState sin estrellas ni icono (la misma de la escena de transformación). Con stun.affect_players apagado no
 * hace nada sobre jugadores: para eso está {@link #keepSeated}, que lo devuelve al centro cada tick.
 */
public final class MachineOccupant {
    private MachineOccupant() {}

    /** Ticks de la sujeción: de sobra (20 h); se suelta a mano en {@link #free}. */
    public static final int HOLD_TICKS = 1_440_000;

    /** Centro del suelo de la mitad de abajo. */
    public static Vec3 seat(BlockPos lower) {
        return new Vec3(lower.getX() + 0.5, lower.getY(), lower.getZ() + 0.5);
    }

    /** Lo lleva al asiento mirando a {@code facing} y lo sujeta. */
    public static void sit(LivingEntity e, ServerLevel level, Vec3 seat, Direction facing) {
        e.stopRiding();
        if (e instanceof ServerPlayer sp) sp.teleportTo(level, seat.x, seat.y, seat.z, facing.toYRot(), 0f);
        else {
            e.moveTo(seat.x, seat.y, seat.z, facing.toYRot(), 0f);
            face(e, facing.toYRot());
        }
        e.setDeltaMovement(Vec3.ZERO);
        StunState.hold(e, HOLD_TICKS, false);
    }

    /** Cada tick: si se movió, de vuelta al asiento (solo entonces: teletransportar siempre haría temblar la cámara). */
    public static void keepSeated(LivingEntity e, Vec3 seat, Direction facing) {
        if (e instanceof ServerPlayer sp) {
            if (sp.distanceToSqr(seat) > 0.01) sp.teleportTo(seat.x, seat.y, seat.z);
        } else {
            e.setPos(seat.x, seat.y, seat.z);
            e.setDeltaMovement(Vec3.ZERO);
            face(e, facing.toYRot());
        }
    }

    /**
     * Cuerpo y cabeza del mob mirando a {@code yaw} (la puerta). moveTo solo gira la yRot: lo que se dibuja es el giro del
     * cuerpo y de la cabeza, y un mob sin IA (o con la IA parada por la sujeción) se quedaba mirando a donde miraba al
     * entrar; un zombi de lado o de espaldas sacaba los brazos por el cristal o por la espalda de la cámara (captura del
     * 2026-12-09). Cada tick, porque la IA que mira alrededor vuelve a girar la cabeza.
     */
    private static void face(LivingEntity e, float yaw) {
        e.setYRot(yaw);
        e.yRotO = yaw;
        e.setYBodyRot(yaw);
        e.yBodyRotO = yaw;
        e.setYHeadRot(yaw);
        e.yHeadRotO = yaw;
    }

    /** Quita la sujeción. Se puede llamar aunque ya esté suelto. */
    public static void free(LivingEntity e) {
        StunState.release(e, false);
    }
}
