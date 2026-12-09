package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import org.joml.Vector3f;
import org.jetbrains.annotations.Nullable;

/**
 * Cámara al hombro. Idea tomada del modo «solo con lock-on» de otros mods de Dragon Ball: en combate fijado el cuerpo del
 * jugador queda justo en el centro de la pantalla y tapa al rival, así que la cámara se descuelga hacia un lado y un poco
 * arriba. Solo actúa en 3.ª persona POR DETRÁS (la de delante y la 1.ª persona no se tocan). Es la capa BASE: un plano cinemático
 * se mezcla encima de la pose con hombro, no de la de vainilla.
 *
 * <p>Se aplica al final de {@code Camera.setup} (ver {@code CinematicCameraMixin}): rota igual que vainilla y solo recoloca
 * la posición desde los ojos con tres distancias (atrás, arriba, lado) que se acercan a su destino con un cierre exponencial
 * POR SEGUNDO (independiente de los FPS). Al desactivarse vuelven a la distancia de vainilla (4 bloques, sin lado) por el
 * mismo camino, así que ni entrar ni salir del lock-on da un salto. El recorte contra bloques es el de
 * {@link CinematicCamera#collide}: la cámara nunca atraviesa una pared ni ve el interior de un bloque.
 */
public final class OverShoulderCamera {
    private OverShoulderCamera() {}

    /** Distancia de la 3.ª persona de vainilla por detrás. */
    private static final double VANILLA_BACK = 4.0;
    /** Rapidez del cierre (1/s): ~0,25 s en asentarse. Constante a propósito: contra el mareo, no es opción. */
    private static final double RATE = 9.0;

    private static double back = VANILLA_BACK, up = 0.0, side = 0.0;
    private static double lastClock = Double.NaN;

    /**
     * Compat opcional: con Shoulder Surfing Reloaded cargado manda SU cámara (también toca el ratón y la mira) y la nuestra se
     * aparta, para no pelear por la posición en {@code Camera.setup}. Los planos cinemáticos de Zenkai no pasan por aquí.
     */
    private static final boolean SHOULDER_SURFING = ModList.get().isLoaded("shouldersurfing");

    /** ¿Debe estar activa con la configuración y el estado de fijado de ahora? */
    static boolean wanted(int mode, boolean locked) {
        return mode == 2 || (mode == 1 && locked);
    }

    /** Nueva posición de la cámara, o {@code null} si se queda la de vainilla. */
    public static @Nullable Vec3 apply(Camera cam, Entity entity, boolean thirdBack, float partialTick) {
        if (SHOULDER_SURFING) return null;
        Minecraft mc = Minecraft.getInstance();
        double now = PostFx.clock();
        double dt = Double.isNaN(lastClock) ? 0.0 : Mth.clamp(now - lastClock, 0.0, 0.1);
        lastClock = now;

        // Con plano cinemático NO se resetea: el hombro sigue siendo la base sobre la que se mezcla el plano (ver el mixin).
        if (!thirdBack || mc.player == null || entity != mc.player) {
            back = VANILLA_BACK; up = 0.0; side = 0.0;
            return null;
        }
        boolean want = wanted(ClientConfig.shoulderMode(), LockOnClientState.hasTarget());
        double tBack = want ? ClientConfig.shoulderBack() : VANILLA_BACK;
        double tUp = want ? ClientConfig.shoulderUp() : 0.0;
        double tSide = want ? ClientConfig.shoulderSide() : 0.0;
        double k = 1.0 - Math.exp(-dt * RATE);
        back += (tBack - back) * k;
        up += (tUp - up) * k;
        side += (tSide - side) * k;
        if (!want && Math.abs(back - VANILLA_BACK) < 0.02 && Math.abs(up) < 0.02 && Math.abs(side) < 0.02) {
            back = VANILLA_BACK; up = 0.0; side = 0.0;
            return null;
        }

        Vector3f look = cam.getLookVector();
        Vector3f upV = cam.getUpVector();
        Vector3f left = cam.getLeftVector();
        Vec3 eye = entity.getEyePosition(partialTick);
        // El lado es + = derecha, y el vector de vainilla apunta a la izquierda.
        Vec3 desired = eye.add(
                -look.x() * back + upV.x() * up - left.x() * side,
                -look.y() * back + upV.y() * up - left.y() * side,
                -look.z() * back + upV.z() * up - left.z() * side);
        return CinematicCamera.collide(mc, eye, desired);
    }
}
