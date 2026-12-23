package com.hmc.zenkai.feature.master;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Lo que contesta un maestro al usar un servicio. Con su pantalla abierta el chat queda detrás y no se ve, así que
 * MasterServicePacket recoge la frase y la manda a la propia pantalla; por el atajo de agacharse va al chat.
 * Solo se usa en el hilo del servidor.
 */
public final class MasterReply {
    private MasterReply() {}

    private static boolean capturing;
    private static @Nullable Component captured;

    public static void say(ServerPlayer sp, Component text) {
        if (capturing) captured = text;
        else sp.sendSystemMessage(text);
    }

    /** Ejecuta {@code action} recogiendo lo que diga el maestro; vacío si no dijo nada. */
    public static Component capture(Runnable action) {
        capturing = true;
        captured = null;
        try {
            action.run();
            return captured == null ? Component.empty() : captured;
        } finally {
            capturing = false;
            captured = null;
        }
    }
}
