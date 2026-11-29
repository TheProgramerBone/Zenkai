package com.hmc.zenkai.feature.machinelock;

import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.feature.notice.NoticePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Embudo único del candado al ABRIR una pantalla de máquina (P6.2). Cada bloque llama a {@link #tryOpen} justo antes de
 * su openMenu: si el jugador no puede, sale el aviso de ZenkaiNotice (no la action bar) y no se abre nada; si puede, se
 * le manda el estado del candado ANTES del menú (mismo canal, llega en orden) para que la pantalla pinte el botón.
 */
public final class MachineLocks {
    private MachineLocks() {}

    /** ¿Puede abrir? Servidor. Con false ya avisó al jugador. */
    public static boolean tryOpen(ServerPlayer sp, BlockEntity be) {
        if (!(be instanceof LockableMachine m)) return true;
        MachineLock lock = m.machineLock();
        if (!lock.canAccess(sp)) {
            NoticePacket.send(sp, lock.refusal());
            return false;
        }
        sendState(sp, be);
        return true;
    }

    /** Estado del candado para la pantalla de este jugador (al abrir y tras cambiarlo). */
    public static void sendState(ServerPlayer sp, BlockEntity be) {
        if (!(be instanceof LockableMachine m)) return;
        MachineLock lock = m.machineLock();
        PacketDistributor.sendToPlayer(sp, new MachineLockStatePacket(be.getBlockPos(), lock.hasOwner(),
                lock.isOwner(sp), lock.mode().ordinal(), lock.ownerName()));
    }
}
