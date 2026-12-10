package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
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
 * Menú de la torreta de ki (0.7.2). this.slots: 0..4 mejoras (tolerancia, velocidad, almacenamiento y eficiencia en la tira
 * lateral; batería bajo la barra de FE) · 5 lente · 6 módulo · mejoras del módulo · botín · inventario · contenedor de fluido.
 * LAS COORDENADAS SON PARTE DEL ASSET: tools/gen_lens_machine_screens.py.
 */
public class KiTurretMenu extends KiMachineMenu {

    public static final int D_FLAGS = KiMachineBlockEntity.SHARED_DATA, D_TIER = D_FLAGS + 1, D_TARGETS = D_FLAGS + 2,
            D_INTERVAL = D_FLAGS + 3, D_SHOTS = D_FLAGS + 4,
            D_DAMAGE_LO = D_FLAGS + 5, D_DAMAGE_HI = D_FLAGS + 6,
            D_RANGE = D_FLAGS + 7, D_SETTINGS = D_FLAGS + 8, D_XP_LO = D_FLAGS + 9, D_XP_HI = D_FLAGS + 10,
            D_POWER_LO = D_FLAGS + 11, D_POWER_HI = D_FLAGS + 12;
    public static final int DATA_SLOTS = D_FLAGS + 13;
    public static final int F_FIRING = 1, F_REDSTONE_OFF = 2;
    public static final int LENS_X = 71, LENS_Y = 52;
    // Coordenadas == gen_lens_machine_screens.py (MODULO, MEJORA_X/Y, LOOT_X/Y).
    public static final int MODULE_X = 71, MODULE_Y = 96, MOD_X = 66, MOD_Y = 51, LOOT_X = 47, LOOT_Y = 73;
    public static final int TAB_MAIN = 0, TAB_MODULE = 1;
    public static final int BTN_PAGE_MAIN = 0, BTN_PAGE_MODULE = 1, BTN_TARGET = 2, BTN_PRIORITY = 3, BTN_REDSTONE = 4, BTN_XP = 5;

    /** Solo en el servidor. */
    @org.jetbrains.annotations.Nullable private KiTurretBlockEntity be;

    public KiTurretMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(KiTurretBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    public KiTurretMenu(int id, Inventory inv, KiTurretBlockEntity be) {
        this(id, inv, be.items(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos());
        this.be = be;
    }

    private KiTurretMenu(int id, Inventory inv, IItemHandler machine, ContainerData data, ContainerLevelAccess access, BlockPos pos) {
        super(ModMenuTypes.KI_TURRET.get(), id, data, access, pos, KiTurretBlockEntity.SLOTS,
                KiTurretBlockEntity::validFor, KiTurretBlockEntity::slotLimit);
        // Tira lateral (2026-12-09): tolerancia, velocidad, almacenamiento y eficiencia a la tira; la batería bajo la barra
        // de FE, solo en la página principal. Mismo orden del handler (0..4): la posición en el menú sigue siendo el índice.
        addUpgradeSlotsBatteryOn(machine, TAB_MAIN, 0, 1, 2, 3, 4);
        addMachineSlot(machine, KiTurretBlockEntity.SLOT_LENS, LENS_X, LENS_Y, TAB_MAIN);
        addMachineSlot(machine, KiTurretBlockEntity.SLOT_MODULE, MODULE_X, MODULE_Y, TAB_MAIN);
        for (int i = KiTurretBlockEntity.SLOT_RANGE; i <= KiTurretBlockEntity.SLOT_MULTISHOT; i++) {
            addMachineSlot(machine, i, MOD_X + (i - KiTurretBlockEntity.SLOT_RANGE) * STEP, MOD_Y, TAB_MODULE);
        }
        for (int i = 0; i < KiTurretBlockEntity.LOOT_SLOTS; i++) {
            final int n = i;
            addSlot(new net.neoforged.neoforge.items.SlotItemHandler(machine, KiTurretBlockEntity.LOOT_FIRST + i,
                    LOOT_X + i % 9 * STEP, LOOT_Y + i / 9 * STEP) {
                @Override public boolean mayPlace(@NotNull ItemStack stack) { return false; }
                // Una fila cerrada con algo dentro (se quitó la mejora) sigue a la vista para poder sacarlo.
                @Override public boolean isActive() { return tab == TAB_MODULE && (n < lootCapacity() || hasItem()); }
            });
        }
        addPlayerInventory(inv);
        addFluidSlot(TAB_MAIN);   // bajo el tanque de Ki, como en las demás máquinas de Ki
        addDataSlots(data);
    }

    public boolean isFiring() { return (data.get(D_FLAGS) & F_FIRING) != 0; }
    public int tier() { return (short) data.get(D_TIER); }
    public int targets() { return data.get(D_TARGETS); }
    public int interval() { return Math.max(1, data.get(D_INTERVAL)); }
    /** Daño del disparo (viaja en décimas y partido en dos: la red manda shorts). */
    public double damage() { return ((data.get(D_DAMAGE_LO) & 0xFFFF) | ((data.get(D_DAMAGE_HI) & 0xFFFF) << 16)) / 10.0; }
    public int shots() { return data.get(D_SHOTS); }
    /** Poder de Ki del dueño que la torreta tiene leído (0 = ninguna lectura). */
    public int ownerPower() { return wide(D_POWER_LO, D_POWER_HI); }

    public int range() { return data.get(D_RANGE); }
    public int targetMode() { return data.get(D_SETTINGS) & 3; }
    public int priority() { return (data.get(D_SETTINGS) >> 2) & 3; }
    public int redstoneMode() { return (data.get(D_SETTINGS) >> 4) & 3; }
    public boolean offByRedstone() { return (data.get(D_FLAGS) & F_REDSTONE_OFF) != 0; }
    public int storedXp() { return wide(D_XP_LO, D_XP_HI); }
    public boolean hasModule() { return !machineStack(KiTurretBlockEntity.SLOT_MODULE).isEmpty(); }
    public int lootCapacity() {
        return KiTurretBlockEntity.LOOT_ROW * (1 + Math.min(2, machineStack(KiTurretBlockEntity.SLOT_LOOT_STORAGE).getCount()));
    }

    public void setTab(int page) { this.tab = page == TAB_MODULE && hasModule() ? TAB_MODULE : TAB_MAIN; }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id == BTN_PAGE_MAIN || id == BTN_PAGE_MODULE) {
            setTab(id == BTN_PAGE_MODULE ? TAB_MODULE : TAB_MAIN);
            return true;
        }
        // Los ajustes viven en la página del Módulo: sin él no hay nada que cambiar.
        if (be == null || !be.hasModule()) return false;
        switch (id) {
            case BTN_TARGET -> be.cycleTargetMode();
            case BTN_PRIORITY -> be.cyclePriority();
            case BTN_REDSTONE -> be.cycleRedstone();
            case BTN_XP -> be.claimXp(player);
            default -> { return false; }
        }
        return true;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.KI_TURRET.get());
    }

    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        // La posición en el menú coincide con el índice del handler; solo entra en las ranuras de la página abierta.
        for (int i = KiTurretBlockEntity.SLOT_LENS; i < KiTurretBlockEntity.LOOT_FIRST; i++) {
            if (slots.get(i).isActive() && KiTurretBlockEntity.validFor(i, stack) && moveItemStackTo(stack, i, i + 1, false)) return true;
        }
        return false;
    }
}
