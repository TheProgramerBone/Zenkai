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
    /** Cuántos pacientes enseña la lista de la pantalla; los demás van como «+N más». */
    public static final int SHOWN = 3;
    /** Número de pacientes y, desde D_EXTRA, cuatro datos por cada paciente a partir del segundo (id lo/hi, body, stamina). */
    public static final int D_COUNT = D_FLAGS + 8, D_EXTRA = D_FLAGS + 9;
    /** Cupo: columnas ocupadas y columnas totales de la cámara (0.7.2). */
    public static final int D_CUPO = D_EXTRA + 4 * (SHOWN - 1), D_CUPO_MAX = D_CUPO + 1, D_PLAN_DOOR = D_CUPO + 2;
    /** El plano del cupo (CupoView) empieza aquí. */
    public static final int D_PLAN = D_CUPO + 3;
    public static final int DATA_SLOTS = D_PLAN + com.hmc.zenkai.feature.chamber.CupoView.SLOTS;
    /** Botón del menú: cerrar la puerta y empezar (o abrirla y soltar, como el clic en el bloque). */
    public static final int BTN_DOOR = 0;
    public static final int F_HEALING = 1, F_OCCUPIED = 2, F_CRYSTAL = 4, F_FILLING = 8, F_DRAINING = 16;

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
    /** Fases del ciclo de la máquina (llenando / vaciando la cavidad). */
    public boolean isFilling() { return (data.get(D_FLAGS) & F_FILLING) != 0; }
    public boolean isDraining() { return (data.get(D_FLAGS) & F_DRAINING) != 0; }
    /** % por segundo con un decimal. */
    public double ratePercent() { return data.get(D_RATE) / 10.0; }
    public int crystalSeconds() { return data.get(D_CRYSTAL_SECONDS); }
    /** 0 vacío, 1 agua, 2 agua curativa. */
    public int fluidKind() { return data.get(D_FLUID); }
    public int bodyPercent() { return (short) data.get(D_BODY_PCT); }
    public int staminaPercent() { return (short) data.get(D_STAMINA_PCT); }
    /** Id de entidad del paciente en el cliente, o -1. */
    public int occupantEntityId() { return isOccupied() ? wide(D_OCCUPANT_LO, D_OCCUPANT_HI) : -1; }

    public int patientCount() { return data.get(D_COUNT); }
    public int cupoUsed() { return data.get(D_CUPO); }
    public boolean doorOpenData() { return data.get(D_PLAN_DOOR) != 0; }
    /** Lector del plano del cupo (índices de CupoView). */
    public int cupoData(int k) { return data.get(D_PLAN + k); }

    @Override
    public boolean clickMenuButton(@NotNull Player player, int id) {
        if (id != BTN_DOOR || !(player instanceof net.minecraft.server.level.ServerPlayer sp)) return false;
        access.execute((lvl, p) -> {
            if (lvl.getBlockEntity(p) instanceof RecoveryTankBlockEntity piece
                    && piece.chamberLeader() instanceof RecoveryTankBlockEntity tank) tank.toggleDoor(sp);
        });
        return true;
    }
    public int cupoMax() { return Math.max(1, data.get(D_CUPO_MAX)); }

    /** Id de entidad del paciente {@code i} (0..SHOWN-1) en el cliente, o -1 si no hay tantos. */
    public int patientEntityId(int i) {
        if (i >= patientCount()) return -1;
        return i == 0 ? wide(D_OCCUPANT_LO, D_OCCUPANT_HI) : wide(D_EXTRA + 4 * (i - 1), D_EXTRA + 4 * (i - 1) + 1);
    }

    public int patientBody(int i) { return (short) data.get(i == 0 ? D_BODY_PCT : D_EXTRA + 4 * (i - 1) + 2); }
    public int patientStamina(int i) { return (short) data.get(i == 0 ? D_STAMINA_PCT : D_EXTRA + 4 * (i - 1) + 3); }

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
