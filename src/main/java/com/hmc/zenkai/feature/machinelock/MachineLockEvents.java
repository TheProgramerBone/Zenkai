package com.hmc.zenkai.feature.machinelock;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.feature.notice.NoticePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Colocar y romper una máquina con candado (P6.2).
 *
 * - Colocar: quien la pone pasa a ser su dueño. Va aquí, en el evento de colocación, y no en un setPlacedBy por bloque:
 *   así son cinco bloques distintos con UNA sola regla, y el evento ya trae al jugador y llega con el block entity creado.
 *   Una máquina que llega con dueño (pegada por una cápsula con su NBT) lo conserva: claim no pisa.
 * - Romper: si el jugador no puede abrirla, tampoco la rompe (como la seguridad de Mekanism). Si no, el candado sería de
 *   adorno: un ajeno la rompe, se lleva el contenido y al recolocarla pasa a ser suya. Explosiones, pistones y otros mods
 *   NO se frenan aquí: proteger el terreno es cosa de los mods de claims, y una máquina indestructible rompe servidores.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MachineLockEvents {
    private MachineLockEvents() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (e.isCanceled() || !(e.getEntity() instanceof ServerPlayer sp)) return;
        if (machineAt(e.getLevel(), e.getPos()) instanceof LockableMachine m) m.machineLock().claim(sp);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getPlayer() instanceof ServerPlayer sp)) return;
        if (!(machineAt(e.getLevel(), e.getPos()) instanceof LockableMachine m)) return;
        MachineLock lock = m.machineLock();
        if (lock.canAccess(sp)) return;
        e.setCanceled(true);
        NoticePacket.send(sp, Component.translatable("messages.zenkai.machine_lock.denied_break",
                lock.ownerName().isEmpty() ? "?" : lock.ownerName()));
    }

    /**
     * El block entity de la máquina en esa posición; una pieza de cámara multibloque (cámara de contención, tanque de
     * recuperación: {@link com.hmc.zenkai.content.block.ChamberBlock}) responde con el candado de su bloque guía, que es
     * el que se ajusta en la pantalla. Una pieza recién colocada está suelta: es su propio guía y la reclama quien la pone.
     */
    @Nullable
    private static BlockEntity machineAt(LevelAccessor level, BlockPos pos) {
        net.minecraft.world.level.block.state.BlockState st = level.getBlockState(pos);
        BlockPos at = st.getBlock() instanceof com.hmc.zenkai.content.block.ChamberBlock
                ? com.hmc.zenkai.content.block.ChamberBlock.controllerPos(level, pos) : pos;
        BlockEntity be = level.getBlockEntity(at);
        return be instanceof LockableMachine ? be : null;
    }
}
