package com.hmc.zenkai.client.machinelock;

import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.feature.machinelock.MachineLockStatePacket;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * Espejo de cliente del candado de la ÚLTIMA máquina abierta (P6.2). El servidor lo manda justo antes del menú y tras cada
 * cambio; la pantalla lo da por suyo solo si el jugador es el dueño. Guarda la posición porque el botón la devuelve en el
 * packet C2S (el servidor la valida igual). No se borra al cerrar: cada apertura de máquina pasa por MachineLocks.tryOpen,
 * que manda el estado nuevo antes del menú, y las pantallas sin candado (tanques) no lo leen.
 */
public final class ClientMachineLock {
    private ClientMachineLock() {}

    @Nullable private static MachineLockStatePacket last;

    public static void set(MachineLockStatePacket p) { last = p; }

    /** ¿Se enseña el botón? Solo al dueño de la máquina abierta. */
    public static boolean ownerView() { return last != null && last.hasOwner() && last.viewerIsOwner(); }

    @Nullable public static BlockPos pos() { return last == null ? null : last.pos(); }

    public static MachineLock.Mode mode() { return last == null ? MachineLock.Mode.EVERYONE : MachineLock.Mode.byId(last.mode()); }
}
