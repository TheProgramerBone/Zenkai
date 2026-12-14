package com.hmc.zenkai.feature.sideconfig;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Los tanques de una máquina vistos como uno de varios compartimentos (consultas sin cara: Jade, otros mods). Meter va al
 * primero que lo admita y sacar, del primero que tenga; por las CARAS nunca se usa esto, cada grupo da su tanque.
 */
public record TankView(List<FluidTank> tanks) implements IFluidHandler {

    public static TankView of(FluidTank... tanks) { return new TankView(List.of(tanks)); }

    @Override public int getTanks() { return tanks.size(); }
    @Override public @NotNull FluidStack getFluidInTank(int i) { return tanks.get(i).getFluid(); }
    @Override public int getTankCapacity(int i) { return tanks.get(i).getCapacity(); }
    @Override public boolean isFluidValid(int i, @NotNull FluidStack s) { return tanks.get(i).isFluidValid(s); }

    @Override
    public int fill(@NotNull FluidStack resource, @NotNull FluidAction action) {
        for (FluidTank t : tanks) {
            int n = t.fill(resource, action);
            if (n > 0) return n;
        }
        return 0;
    }

    @Override
    public @NotNull FluidStack drain(@NotNull FluidStack resource, @NotNull FluidAction action) {
        for (FluidTank t : tanks) {
            FluidStack out = t.drain(resource, action);
            if (!out.isEmpty()) return out;
        }
        return FluidStack.EMPTY;
    }

    @Override
    public @NotNull FluidStack drain(int max, @NotNull FluidAction action) {
        for (FluidTank t : tanks) {
            FluidStack out = t.drain(max, action);
            if (!out.isEmpty()) return out;
        }
        return FluidStack.EMPTY;
    }
}
