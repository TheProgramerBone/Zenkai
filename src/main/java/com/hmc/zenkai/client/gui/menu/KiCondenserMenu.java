package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kicondenser.CondenserMath;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * Menú del Condensador de Ki. Ranuras en this.slots: velocidad, almacenamiento (tira) y batería · lente · inventario ·
 * contenedor del Ki Normal y contenedor de las trazas. LAS COORDENADAS SON PARTE DEL ASSET
 * (tools/gen_ki_condenser_screen.py).
 */
public class KiCondenserMenu extends KiMachineMenu {

    public static final int D_TRACE = KiMachineBlockEntity.SHARED_DATA, D_ENVIRONMENT = D_TRACE + 1, D_NIGHT = D_TRACE + 2,
            D_ON = D_TRACE + 3, D_WORKING = D_TRACE + 4, D_RATE_LO = D_TRACE + 5, D_RATE_HI = D_TRACE + 6;
    public static final int DATA_SLOTS = D_RATE_HI + 1;

    /** Ranuras de máquina en this.slots: las mejoras que admite y la lente. */
    public static final int MACHINE_SLOTS = KiCondenserBlockEntity.UPGRADES.length + 1;
    public static final int BUTTON_TOGGLE = 0;

    // ── Layout (== tools/gen_ki_condenser_screen.py) ─────────────────────────
    public static final int LENS_X = 87, LENS_Y = 34, TRACE_SLOT_X = 62;

    public KiCondenserMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(KiCondenserBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    public KiCondenserMenu(int id, Inventory inv, KiCondenserBlockEntity be) {
        this(id, inv, be.items(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos());
    }

    private KiCondenserMenu(int id, Inventory inv, IItemHandler machine, ContainerData data, ContainerLevelAccess access,
                            BlockPos pos) {
        super(ModMenuTypes.KI_CONDENSER.get(), id, data, access, pos, MACHINE_SLOTS,
                KiCondenserBlockEntity::validFor, KiCondenserBlockEntity::slotLimit);
        addUpgradeSlots(machine, KiCondenserBlockEntity.UPGRADES);
        addMachineSlot(machine, KiCondenserBlockEntity.SLOT_LENS, LENS_X, LENS_Y, -1);
        addPlayerInventory(inv);
        addFluidSlots(FLUID_X, TRACE_SLOT_X);
        addDataSlots(data);
        trackHistory(inv.player);
    }

    @Override
    protected boolean containerFits(boolean second, ItemStack stack) { return KiMachineBlockEntity.isKiOrEmptyContainer(stack); }

    /** No usa mejora de tolerancia: su tanque nunca avisa de ella. */
    @Override
    public boolean tolerates(KiEnergyType type) { return true; }

    // ── Lectura ──────────────────────────────────────────────────────────────
    public int traceAmount() { return data.get(D_TRACE); }
    public CondenserMath.Environment environment() { return CondenserMath.Environment.byOrdinal(data.get(D_ENVIRONMENT)); }
    public boolean night() { return data.get(D_NIGHT) != 0; }
    public boolean isOn() { return data.get(D_ON) != 0; }
    public boolean isWorking() { return data.get(D_WORKING) != 0; }
    @org.jetbrains.annotations.Nullable
    public KiEnergyType lens() { return NamekLensItem.tierOf(machineStack(KiCondenserBlockEntity.UPGRADES.length)); }
    /** Cuántas veces multiplican las mejoras de velocidad puestas (misma regla que la máquina). */
    public int speedStep() {
        return 1 + (int) Math.round(machineStack(0).getCount() * KiMachineBlockEntity.SPEED_PER_UPGRADE);
    }
    /** Producción actual en centésimas de mB/s. */
    public int rateCenti() { return wide(D_RATE_LO, D_RATE_HI); }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id != BUTTON_TOGGLE) return false;
        access.execute((l, p) -> {
            if (l.getBlockEntity(p) instanceof KiCondenserBlockEntity be) be.toggle();
        });
        return true;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.KI_CONDENSER.get());
    }

    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        if (!(stack.getItem() instanceof NamekLensItem)) return false;
        int at = KiCondenserBlockEntity.UPGRADES.length;
        return moveItemStackTo(stack, at, at + 1, false);
    }
}
