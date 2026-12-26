package com.hmc.zenkai.feature.master;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * Lo que contesta un maestro al usar un servicio. La frase va siempre al chat ({@link MasterChat}) y, con su pantalla
 * abierta, MasterServicePacket la recoge además para enseñarla dentro.
 * Solo se usa en el hilo del servidor.
 */
public final class MasterReply {
    private MasterReply() {}

    private static boolean capturing;
    private static @Nullable Component captured;

    public static void say(ServerPlayer sp, String masterId, Component text) {
        if (capturing) captured = text;
        MasterChat.send(sp, masterId, text);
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
