package com.hmc.zenkai.client;

import com.hmc.zenkai.config.ServerConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/**
 * Cadena de golpes propia. Con un objetivo fijado la pinta {@code TargetReadingOverlay} bajo su panel (opción C de la maqueta,
 * elegida por el usuario el 2026-12-25); sin fijado sigue saliendo sobre la barra de acceso rápido.
 */
public final class ComboClientState {
    private ComboClientState() {}

    private static int hits;
    private static long lastHit;

    public static void accept(int count) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        hits = count;
        lastHit = mc.level.getGameTime();
        if (count > 0 && !LockOnClientState.hasTarget()) {
            mc.gui.setOverlayMessage(Component.translatable("hud.zenkai.combo", count), false);
        }
    }

    public static int hits() { return hits; }

    /** Tiempo que le queda a la cadena (1 recién golpeado, 0 caducada). */
    public static float left(float partial) {
        Minecraft mc = Minecraft.getInstance();
        int window = ServerConfig.comboWindowTicks();
        if (hits <= 0 || mc.level == null || window <= 0) return 0f;
        float age = mc.level.getGameTime() - lastHit + partial;
        // Edad negativa = otro mundo con el reloj más atrás: esa cadena no es de aquí.
        return age < 0f ? 0f : Math.max(0f, 1f - age / window);
    }
}
