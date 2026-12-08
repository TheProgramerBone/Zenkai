package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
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
 * Menú del Tanque de recuperación (0.7.2). Ranuras en this.slots: 0 almacenamiento · 1 batería (solo esas dos mejoras,
 * {@link KiMachineMenu#addUpgradeSlots(IItemHandler, int...)}) · 2 cristal de Namek · 3..38 inventario y hotbar.
 * LAS COORDENADAS SON PARTE DEL ASSET: tools/gen_recovery_tank_screen.py.
 */
public class RecoveryTankMenu extends KiMachineMenu {

    public static final int D_FLAGS = KiMachineBlockEntity.SHARED_DATA, D_RATE = D_FLAGS + 1, D_CRYSTAL_SECONDS = D_FLAGS + 2,
            D_FLUID = D_FLAGS + 3, D_BODY_PCT = D_FLAGS + 4, D_STAMINA_PCT = D_FLAGS + 5,
            D_OCCUPANT_LO = D_FLAGS + 6, D_OCCUPANT_HI = D_FLAGS + 7;
    public static final int DATA_SLOTS = D_FLAGS + 8;
    public static final int F_HEALING = 1, F_OCCUPIED = 2, F_CRYSTAL = 4;

    /** Ranuras de máquina EN EL MENÚ: dos mejoras y el cristal. */
    public static final int MACHINE_SLOTS = RecoveryTankBlockEntity.UPGRADES.length + 1;

    // ── Layout (== tools/gen_recovery_tank_screen.py) ────────────────────────
    public static final int CRYSTAL_X = 71, CRYSTAL_Y = 52;

    public RecoveryTankMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(RecoveryTankBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    public RecoveryTankMenu(int id, Inventory inv, RecoveryTankBlockEntity be) {
        this(id, inv, be.items(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos());
    }

    private RecoveryTankMenu(int id, Inventory inv, IItemHandler machine, ContainerData data, ContainerLevelAccess access,
                             BlockPos pos) {
        super(ModMenuTypes.RECOVERY_TANK.get(), id, data, access, pos, MACHINE_SLOTS,
                RecoveryTankBlockEntity::validFor, RecoveryTankBlockEntity::slotLimit);
        addUpgradeSlots(machine, RecoveryTankBlockEntity.UPGRADES);
        addMachineSlot(machine, RecoveryTankBlockEntity.SLOT_CRYSTAL, CRYSTAL_X, CRYSTAL_Y, -1);
        addPlayerInventory(inv);
        addDataSlots(data);
    }

    // ── Lectura ──────────────────────────────────────────────────────────────
    public boolean isHealing() { return (data.get(D_FLAGS) & F_HEALING) != 0; }
    public boolean isOccupied() { return (data.get(D_FLAGS) & F_OCCUPIED) != 0; }
    public boolean crystalBurning() { return (data.get(D_FLAGS) & F_CRYSTAL) != 0; }
    /** % por segundo con un decimal. */
    public double ratePercent() { return data.get(D_RATE) / 10.0; }
    public int crystalSeconds() { return data.get(D_CRYSTAL_SECONDS); }
    /** 0 vacío, 1 agua, 2 agua curativa. */
    public int fluidKind() { return data.get(D_FLUID); }
    public int bodyPercent() { return (short) data.get(D_BODY_PCT); }
    public int staminaPercent() { return (short) data.get(D_STAMINA_PCT); }
    /** Id de entidad del paciente en el cliente, o -1. */
    public int occupantEntityId() { return isOccupied() ? wide(D_OCCUPANT_LO, D_OCCUPANT_HI) : -1; }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.RECOVERY_TANK.get());
    }

    /** Shift-clic del inventario: los cristales a su ranura. */
    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        int at = RecoveryTankBlockEntity.UPGRADES.length;
        return RecoveryTankBlockEntity.validFor(RecoveryTankBlockEntity.SLOT_CRYSTAL, stack) && moveItemStackTo(stack, at, at + 1, false);
    }
}
