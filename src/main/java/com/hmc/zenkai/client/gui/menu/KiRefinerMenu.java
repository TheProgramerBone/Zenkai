package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Menú del Refinador de Ki. Ranuras en this.slots: velocidad, almacenamiento (tira) y batería · lente · catalizador ·
 * inventario · contenedor de la entrada y contenedor de la siembra. LAS COORDENADAS SON PARTE DEL ASSET
 * (tools/gen_ki_refiner_screen.py).
 */
public class KiRefinerMenu extends KiMachineMenu {

    public static final int D_SEED = KiMachineBlockEntity.SHARED_DATA, D_SEED_TYPE = D_SEED + 1, D_OUT_LO = D_SEED + 2,
            D_OUT_HI = D_SEED + 3, D_OUT_CAP_LO = D_SEED + 4, D_OUT_CAP_HI = D_SEED + 5, D_OUT_TYPE = D_SEED + 6,
            D_PROGRESS = D_SEED + 7, D_MAX_PROGRESS = D_SEED + 8, D_WORKING = D_SEED + 9, D_ON = D_SEED + 10,
            D_UP = D_SEED + 11, D_CATALYST_LEFT = D_SEED + 12;
    public static final int DATA_SLOTS = D_CATALYST_LEFT + 1;

    public static final int MACHINE_SLOTS = KiRefinerBlockEntity.UPGRADES.length + 2;
    public static final int BUTTON_TOGGLE = 0, BUTTON_MODE = 1;

    // ── Layout (== tools/gen_ki_refiner_screen.py) ───────────────────────────
    public static final int LENS_X = 85, LENS_Y = 34, CATALYST_X = 105, SEED_SLOT_X = 62;

    private static final int AT_LENS = KiRefinerBlockEntity.UPGRADES.length, AT_CATALYST = AT_LENS + 1;

    public KiRefinerMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(KiRefinerBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    public KiRefinerMenu(int id, Inventory inv, KiRefinerBlockEntity be) {
        this(id, inv, be.items(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos());
    }

    private KiRefinerMenu(int id, Inventory inv, IItemHandler machine, ContainerData data, ContainerLevelAccess access,
                          BlockPos pos) {
        super(ModMenuTypes.KI_REFINER.get(), id, data, access, pos, MACHINE_SLOTS,
                KiRefinerBlockEntity::validFor, KiRefinerBlockEntity::slotLimit);
        addUpgradeSlots(machine, KiRefinerBlockEntity.UPGRADES);
        addMachineSlot(machine, KiRefinerBlockEntity.SLOT_LENS, LENS_X, LENS_Y, -1);
        addMachineSlot(machine, KiRefinerBlockEntity.SLOT_CATALYST, CATALYST_X, LENS_Y, -1);
        addPlayerInventory(inv);
        addFluidSlots(FLUID_X, SEED_SLOT_X);
        addDataSlots(data);
        trackHistory(inv.player);
    }

    @Override
    protected boolean containerFits(boolean second, ItemStack stack) {
        if (!second) return KiMachineBlockEntity.isKiContainer(stack);
        if (!KiMachineBlockEntity.isKiOrEmptyContainer(stack)) return false;
        IFluidHandlerItem cap = stack.copyWithCount(1).getCapability(Capabilities.FluidHandler.ITEM);
        for (int i = 0; cap != null && i < cap.getTanks(); i++) {
            FluidStack in = cap.getFluidInTank(i);
            if (!in.isEmpty() && !KiRefinerBlockEntity.isSeedType(KiEnergyType.ofFluid(in.getFluid()))) return false;
        }
        return true;
    }

    /** No usa mejora de tolerancia: sus tanques nunca avisan de ella. */
    @Override
    public boolean tolerates(KiEnergyType type) { return true; }

    // ── Lectura ──────────────────────────────────────────────────────────────
    public int seedAmount() { return data.get(D_SEED); }
    @Nullable public KiEnergyType seedType() { return KiEnergyType.byOrdinal(data.get(D_SEED_TYPE)); }
    public int outputAmount() { return wide(D_OUT_LO, D_OUT_HI); }
    public int outputCapacity() { return Math.max(1, wide(D_OUT_CAP_LO, D_OUT_CAP_HI)); }
    @Nullable public KiEnergyType outputType() { return KiEnergyType.byOrdinal(data.get(D_OUT_TYPE)); }
    public int progress() { return data.get(D_PROGRESS) & 0xFFFF; }
    public float progressFraction() {
        int max = data.get(D_MAX_PROGRESS) & 0xFFFF;
        return max <= 0 ? 0f : Math.min(1f, progress() / (float) max);
    }
    public boolean isWorking() { return data.get(D_WORKING) != 0; }
    public boolean isOn() { return data.get(D_ON) != 0; }
    public boolean upMode() { return data.get(D_UP) != 0; }
    public int catalystLeft() { return data.get(D_CATALYST_LEFT); }
    @Nullable public KiEnergyType lens() { return NamekLensItem.tierOf(machineStack(AT_LENS)); }

    /** Cuántos ticks de receta avanza cada tick (misma regla que la máquina). */
    public int speedStep() {
        return 1 + (int) Math.round(machineStack(0).getCount() * KiMachineBlockEntity.SPEED_PER_UPGRADE);
    }

    /** Lo que hay en la máquina tal como lo ve el cliente, para las mismas reglas que el servidor. */
    public KiRefinerBlockEntity.Contents contents() {
        return new KiRefinerBlockEntity.Contents(isOn(), lens(), tankType(), tankAmount(), seedType(), seedAmount(),
                outputType(), outputCapacity() - outputAmount(), machineStack(AT_CATALYST), catalystLeft(), energy());
    }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id != BUTTON_TOGGLE && id != BUTTON_MODE) return false;
        access.execute((l, p) -> {
            if (l.getBlockEntity(p) instanceof KiRefinerBlockEntity be) {
                if (id == BUTTON_TOGGLE) be.toggle();
                else be.toggleMode();
            }
        });
        return true;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.KI_REFINER.get());
    }

    /** Shift-clic: la lente a su ranura y lo demás a la del catalizador. */
    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        int at = stack.getItem() instanceof NamekLensItem ? AT_LENS : AT_CATALYST;
        return moveItemStackTo(stack, at, at + 1, false);
    }
}
