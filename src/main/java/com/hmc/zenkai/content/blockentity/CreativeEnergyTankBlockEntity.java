package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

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

    /** Ranuras para cargar ítems, las seis iguales: aquí no hay nada que descargar. */
    private final ItemStackHandler items = new ItemStackHandler(EnergyTransportBlockEntity.SLOTS) {
        @Override protected void onContentsChanged(int slot) { setChanged(); }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return EnergyGeneratorBlockEntity.acceptsEnergy(stack); }
        @Override public int getSlotLimit(int slot) { return 1; }
    };

    public ItemStackHandler items() { return items; }

    /** ¿Es el tanque infinito como ítem? */
    public static boolean isInfinite(ItemStack stack) { return stack.is(ModBlocks.CREATIVE_ENERGY_TANK.get().asItem()); }

    public CreativeEnergyTankBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CREATIVE_ENERGY_TANK.get(), pos, state);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, CreativeEnergyTankBlockEntity be) {
        for (int i = 0; i < be.items.getSlots(); i++) {
            ItemStack stack = be.items.getStackInSlot(i);
            if (stack.isEmpty()) continue;
            IEnergyStorage cell = stack.getCapability(Capabilities.EnergyStorage.ITEM);
            if (cell != null && cell.canReceive() && cell.receiveEnergy(Integer.MAX_VALUE, false) > 0) be.setChanged();
        }
        for (Direction dir : Direction.values()) {
            BlockPos at = pos.relative(dir);
            if (!level.isLoaded(at)) continue;
            IEnergyStorage target = level.getCapability(Capabilities.EnergyStorage.BLOCK, at, dir.getOpposite());
            // El caudal lo pone el vecino: cada búfer del mod recorta a su propio máximo por tick.
            if (target != null && target.canReceive()) target.receiveEnergy(Integer.MAX_VALUE, false);
        }
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider reg) {
        super.saveAdditional(tag, reg);
        tag.put("Items", items.serializeNBT(reg));
    }

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, @NotNull HolderLookup.Provider reg) {
        super.loadAdditional(tag, reg);
        if (tag.contains("Items")) com.hmc.zenkai.util.ItemHandlers.loadKeepingSize(items, reg, tag.getCompound("Items"));
    }
}
