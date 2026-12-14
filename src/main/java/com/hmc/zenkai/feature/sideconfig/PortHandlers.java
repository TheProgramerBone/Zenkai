package com.hmc.zenkai.feature.sideconfig;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.NotNull;

/** Envoltorios de «solo meter» y «solo sacar» para las caras Entrada y Salida. Lo que filtre la máquina sigue debajo. */
public final class PortHandlers {
    private PortHandlers() {}

    public static IEnergyStorage insertOnly(IEnergyStorage in) { return new Energy(in, true); }

    public static IEnergyStorage extractOnly(IEnergyStorage in) { return new Energy(in, false); }

    public static IFluidHandler insertOnly(IFluidHandler in) { return new Fluid(in, true); }

    public static IFluidHandler extractOnly(IFluidHandler in) { return new Fluid(in, false); }

    public static IItemHandler insertOnly(IItemHandler in) { return new Items(in, true); }

    public static IItemHandler extractOnly(IItemHandler in) { return new Items(in, false); }

    private record Energy(IEnergyStorage in, boolean insert) implements IEnergyStorage {
        @Override public int receiveEnergy(int max, boolean sim) { return insert ? in.receiveEnergy(max, sim) : 0; }
        @Override public int extractEnergy(int max, boolean sim) { return insert ? 0 : in.extractEnergy(max, sim); }
        @Override public int getEnergyStored() { return in.getEnergyStored(); }
        @Override public int getMaxEnergyStored() { return in.getMaxEnergyStored(); }
        @Override public boolean canExtract() { return !insert && in.canExtract(); }
        @Override public boolean canReceive() { return insert && in.canReceive(); }
    }

    private record Fluid(IFluidHandler in, boolean insert) implements IFluidHandler {
        @Override public int getTanks() { return in.getTanks(); }
        @Override public @NotNull FluidStack getFluidInTank(int tank) { return in.getFluidInTank(tank); }
        @Override public int getTankCapacity(int tank) { return in.getTankCapacity(tank); }
        @Override public boolean isFluidValid(int tank, @NotNull FluidStack stack) { return insert && in.isFluidValid(tank, stack); }
        @Override public int fill(@NotNull FluidStack resource, @NotNull FluidAction action) {
            return insert ? in.fill(resource, action) : 0;
        }
        @Override public @NotNull FluidStack drain(@NotNull FluidStack resource, @NotNull FluidAction action) {
            return insert ? FluidStack.EMPTY : in.drain(resource, action);
        }
        @Override public @NotNull FluidStack drain(int max, @NotNull FluidAction action) {
            return insert ? FluidStack.EMPTY : in.drain(max, action);
        }
    }

    private record Items(IItemHandler in, boolean insert) implements IItemHandler {
        @Override public int getSlots() { return in.getSlots(); }
        @Override public @NotNull ItemStack getStackInSlot(int slot) { return in.getStackInSlot(slot); }
        @Override public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean sim) {
            return insert ? in.insertItem(slot, stack, sim) : stack;
        }
        @Override public @NotNull ItemStack extractItem(int slot, int amount, boolean sim) {
            return insert ? ItemStack.EMPTY : in.extractItem(slot, amount, sim);
        }
        @Override public int getSlotLimit(int slot) { return in.getSlotLimit(slot); }
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return insert && in.isItemValid(slot, stack); }
    }
}
