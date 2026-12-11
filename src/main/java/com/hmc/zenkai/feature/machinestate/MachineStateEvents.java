package com.hmc.zenkai.feature.machinestate;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/** La rotura a mano de una máquina: ver {@link MachineState}. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MachineStateEvents {
    private MachineStateEvents() {}

    /** Después del candado: solo cuenta una rotura que nadie ha cancelado. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent e) {
        if (e.isCanceled() || e instanceof ProtectionProbe || !(e.getLevel() instanceof net.minecraft.server.level.ServerLevel level)) return;
        BlockState state = e.getState();
        // Cada pieza de una cámara multibloque (ChamberBlock) tiene su block entity y se lleva SU parte: la de esta posición.
        BlockPos pos = e.getPos();
        BlockEntity be = level.getBlockEntity(pos);
        if (!MachineState.isMachine(be) || !level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) return;
        // En creativo no se devuelve nada (pedido del usuario 2026-12-10): antes se soltaba el ítem con estado como una
        // caja de shulker y se veía como un fallo. Sin marca, onRemove suelta el contenido como un cofre: no se pierde.
        if (e.getPlayer().isCreative()) return;
        if (state.canHarvestBlock(level, e.getPos(), e.getPlayer()) && MachineState.stateOf(be) != null) {
            MachineState.keep(be);
        }
    }
}
