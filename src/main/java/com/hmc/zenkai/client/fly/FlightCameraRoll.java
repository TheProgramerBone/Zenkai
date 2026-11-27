package com.hmc.zenkai.client.fly;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.CombatModeClientState;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Roll de cámara al girar volando (P2.7 del plan de auditorías, 2026-11-26): la cámara se inclina hacia el giro en
 * proporción al giro por tick × acelerador, suavizada. Apagada en modo combate y con lock-on (ahí la cámara tiene que
 * leerse recta para apuntar) y desactivable en la config de cliente (puede marear). Al aterrizar o al cerrar el
 * acelerador vuelve sola a cero: nunca se queda torcida.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class FlightCameraRoll {
    private FlightCameraRoll() {}

    /** Grados de roll por grado de giro por tick, a acelerador 1. */
    private static final float ROLL_PER_DEG = 0.6f;
    /** Tope (grados). Era 12 y mareaba un poco (usuario, 2026-11-26). */
    private static final float MAX_ROLL = 7f;
    private static final float SMOOTH = 0.2f;

    private static float roll, rollO;
    private static float lastYaw = Float.NaN;

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        rollO = roll;
        float target = 0f;
        if (mc.player != null && !mc.isPaused()) {
            float yaw = mc.player.getYRot();
            float turn = Float.isNaN(lastYaw) ? 0f : Mth.wrapDegrees(yaw - lastYaw);
            lastYaw = yaw;
            boolean on = ClientConfig.flightFxCameraRoll() && mc.player.getAbilities().flying
                    && !CombatModeClientState.isActive() && !LockOnClientState.hasTarget();
            if (on) target = Mth.clamp(turn * ROLL_PER_DEG * (float) FlightMotor.throttle(), -MAX_ROLL, MAX_ROLL);
        } else if (mc.player == null) {
            lastYaw = Float.NaN;
        }
        roll += (target - roll) * SMOOTH;
        if (Math.abs(roll) < 0.01f && target == 0f) roll = 0f;
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles e) {
        if (roll == 0f && rollO == 0f) return;
        e.setRoll(e.getRoll() + Mth.lerp((float) e.getPartialTick(), rollO, roll));
    }
}
