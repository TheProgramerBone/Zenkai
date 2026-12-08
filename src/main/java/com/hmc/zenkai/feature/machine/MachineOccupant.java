package com.hmc.zenkai.feature.machine;

import com.hmc.zenkai.content.block.TwoTallMachineBlock;
import com.hmc.zenkai.feature.combat.StunState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Sujeción del ocupante de una máquina de dos alturas ({@link TwoTallMachineBlock}): lo sienta en el centro de la mitad de
 * abajo mirando al frente, lo deja sin andar, saltar ni técnicas, lo devuelve al centro si se mueve y lo suelta. Sacado de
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
    public static void sit(LivingEntity e, ServerLevel level, BlockPos lower, Direction facing) {
        e.stopRiding();
        Vec3 seat = seat(lower);
        if (e instanceof ServerPlayer sp) sp.teleportTo(level, seat.x, seat.y, seat.z, facing.toYRot(), 0f);
        else e.moveTo(seat.x, seat.y, seat.z, facing.toYRot(), 0f);
        e.setDeltaMovement(Vec3.ZERO);
        StunState.hold(e, HOLD_TICKS, false);
    }

    /** Cada tick: si se movió, de vuelta al centro (solo entonces: teletransportar siempre haría temblar la cámara). */
    public static void keepSeated(LivingEntity e, BlockPos lower) {
        Vec3 seat = seat(lower);
        if (e instanceof ServerPlayer sp) {
            if (sp.distanceToSqr(seat) > 0.01) sp.teleportTo(seat.x, seat.y, seat.z);
        } else {
            e.setPos(seat.x, seat.y, seat.z);
            e.setDeltaMovement(Vec3.ZERO);
        }
    }

    /** Quita la sujeción. Se puede llamar aunque ya esté suelto. */
    public static void free(LivingEntity e) {
        StunState.release(e, false);
    }
}
