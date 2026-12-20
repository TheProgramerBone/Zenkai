package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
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
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Menú del generador de barrera (0.7.2). this.slots: 0 almacenamiento · 1 eficiencia · 2 batería · 3 lente · 4..39
 * inventario. Dos páginas (principal y «Ajustes», donde no hay ranuras de máquina). Botones por clickMenuButton (red vanilla del menú: ya valida que el jugador tenga ESTE menú
 * abierto, y solo lo abre quien pasa el candado). LAS COORDENADAS SON PARTE DEL ASSET: tools/gen_lens_machine_screens.py.
 */
public class BarrierGeneratorMenu extends KiMachineMenu {

    public static final int D_FLAGS = KiMachineBlockEntity.SHARED_DATA, D_TIER = D_FLAGS + 1, D_INT_LO = D_FLAGS + 2,
            D_INT_HI = D_FLAGS + 3, D_MAX_LO = D_FLAGS + 4, D_MAX_HI = D_FLAGS + 5, D_DOWN_SECONDS = D_FLAGS + 6,
            D_MODE = D_FLAGS + 7, D_FE_TICK = D_FLAGS + 8,
            D_RADIUS = D_FLAGS + 9;
    public static final int DATA_SLOTS = D_FLAGS + 10;
    public static final int F_ACTIVE = 1, F_DOWN = 2;
    public static final int BTN_MODE = 0, BTN_SMALLER = 1, BTN_BIGGER = 2, BTN_CLOSED = 3, BTN_PAGE_MAIN = 4, BTN_PAGE_SETTINGS = 5;
    /** BTN_PROTECT + ordinal de {@code Protection}. */
    public static final int BTN_PROTECT = 6;
    public static final int TAB_MAIN = 0, TAB_SETTINGS = 1;
    public static final int LENS_X = 42, LENS_Y = 52;
    public static final int MACHINE_SLOTS = BarrierGeneratorBlockEntity.UPGRADES.length + 1;

    @Nullable private final BarrierGeneratorBlockEntity be;

    public BarrierGeneratorMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(BarrierGeneratorBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos(), null);
    }

    public BarrierGeneratorMenu(int id, Inventory inv, BarrierGeneratorBlockEntity be) {
        this(id, inv, be.items(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos(), be);
    }

    private BarrierGeneratorMenu(int id, Inventory inv, IItemHandler machine, ContainerData data, ContainerLevelAccess access,
                                 BlockPos pos, @Nullable BarrierGeneratorBlockEntity be) {
        super(ModMenuTypes.BARRIER_GENERATOR.get(), id, data, access, pos, MACHINE_SLOTS,
                BarrierGeneratorBlockEntity::validFor, BarrierGeneratorBlockEntity::slotLimit);
        this.be = be;
        // Tira lateral (2026-12-09): almacenamiento y eficiencia a la tira; la batería bajo la barra de FE (página principal).
        addUpgradeSlotsBatteryOn(machine, TAB_MAIN, BarrierGeneratorBlockEntity.UPGRADES);
        addMachineSlot(machine, BarrierGeneratorBlockEntity.SLOT_LENS, LENS_X, LENS_Y, TAB_MAIN);
        addPlayerInventory(inv);
        addDataSlots(data);
    }

    public boolean isActive() { return (data.get(D_FLAGS) & F_ACTIVE) != 0; }
    public boolean isDown() { return (data.get(D_FLAGS) & F_DOWN) != 0; }
    public int tier() { return (short) data.get(D_TIER); }
    public int integrity() { return wide(D_INT_LO, D_INT_HI); }
    public int maxIntegrity() { return wide(D_MAX_LO, D_MAX_HI); }
    public int downSeconds() { return data.get(D_DOWN_SECONDS); }
    public int mode() { return data.get(D_MODE); }
    public int feUpkeep() { return data.get(D_FE_TICK); }
    public int radius() { return data.get(D_RADIUS); }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id == BTN_PAGE_MAIN || id == BTN_PAGE_SETTINGS) {
            setTab(id == BTN_PAGE_SETTINGS ? TAB_SETTINGS : TAB_MAIN);
            return true;
        }
        if (be == null) return false;
        var protect = com.hmc.zenkai.feature.barrier.Protection.values();
        if (id >= BTN_PROTECT && id < BTN_PROTECT + protect.length) {
            be.toggleProtection(protect[id - BTN_PROTECT]);
            return true;
        }
        switch (id) {
            case BTN_MODE -> be.cycleMode();
            case BTN_SMALLER, BTN_BIGGER -> be.stepRadius(id == BTN_BIGGER);
            case BTN_CLOSED -> be.toggleClosed();
            default -> { return false; }
        }
        return true;
    }

    public void setTab(int page) { this.tab = page == TAB_SETTINGS ? TAB_SETTINGS : TAB_MAIN; }

    /** Solo en el servidor (lo llama {@code BarrierAllowPacket}). */
    public void allow(net.minecraft.resources.ResourceLocation entity, boolean add) {
        if (be != null) be.setAllowed(entity, add);
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.BARRIER_GENERATOR.get());
    }

    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        int at = BarrierGeneratorBlockEntity.UPGRADES.length;
        return slots.get(at).isActive() && BarrierGeneratorBlockEntity.validFor(BarrierGeneratorBlockEntity.SLOT_LENS, stack)
                && moveItemStackTo(stack, at, at + 1, false);
    }
}
