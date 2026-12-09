package com.hmc.zenkai.feature.machinestate;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.TwoTallMachineBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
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
        BlockPos pos = state.getBlock() instanceof TwoTallMachineBlock
                ? TwoTallMachineBlock.lowerPos(state, e.getPos()) : e.getPos();
        BlockEntity be = level.getBlockEntity(pos);
        if (!MachineState.isMachine(be) || !level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS)) return;
        if (e.getPlayer().isCreative()) {   // la misma pregunta que TwoTallMachineBlock: si no, salían dos máquinas
            // Como una caja de shulker: en creativo no hay drop, así que el ítem con estado se suelta a mano.
            ItemStack stack = MachineState.itemWithState(be.getBlockState().getBlock(), be);
            if (stack.isEmpty()) return;
            Block.popResource(level, pos, stack);
            MachineState.keep(be);
        } else if (state.canHarvestBlock(level, e.getPos(), e.getPlayer()) && MachineState.stateOf(be) != null) {
            MachineState.keep(be);
        }
    }
}
