package com.hmc.zenkai.feature.machinestate;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Un {@code BreakEvent} que solo PREGUNTA si el bloque se puede quitar (la cápsula Hoi-Poi lo lanza por cada bloque de su
 * zona). Los candados y las protecciones lo reciben como una rotura cualquiera; {@link MachineStateEvents} no, porque
 * nadie va a romper nada: en creativo soltaba la máquina con su estado además de llevársela la cápsula (dos máquinas).
 */
public class ProtectionProbe extends BlockEvent.BreakEvent {
    public ProtectionProbe(Level level, BlockPos pos, BlockState state, Player player) {
        super(level, pos, state, player);
    }
}
