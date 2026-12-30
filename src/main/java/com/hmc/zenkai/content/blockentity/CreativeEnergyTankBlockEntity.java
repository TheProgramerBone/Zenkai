package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** Fuente de energía sin fondo: empuja a las seis caras lo que cada vecino admita y nunca se vacía. */
public class CreativeEnergyTankBlockEntity extends BlockEntity {

    /** Sin estado: vale la misma para cualquier tanque. No recibe, así que los cables no le devuelven nada. */
    public static final IEnergyStorage INFINITE = new IEnergyStorage() {
        @Override public int receiveEnergy(int max, boolean sim) { return 0; }
        @Override public int extractEnergy(int max, boolean sim) { return Math.max(0, max); }
        @Override public int getEnergyStored() { return Integer.MAX_VALUE; }
        @Override public int getMaxEnergyStored() { return Integer.MAX_VALUE; }
        @Override public boolean canExtract() { return true; }
        @Override public boolean canReceive() { return false; }
    };

    public CreativeEnergyTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_ENERGY_TANK.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CreativeEnergyTankBlockEntity be) {
        for (Direction dir : Direction.values()) {
            BlockPos at = pos.relative(dir);
            if (!level.isLoaded(at)) continue;
            IEnergyStorage target = level.getCapability(Capabilities.EnergyStorage.BLOCK, at, dir.getOpposite());
            // El caudal lo pone el vecino: cada búfer del mod recorta a su propio máximo por tick.
            if (target != null && target.canReceive()) target.receiveEnergy(Integer.MAX_VALUE, false);
        }
    }
}
