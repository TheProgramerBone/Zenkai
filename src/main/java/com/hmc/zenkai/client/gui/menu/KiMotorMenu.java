package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;
import org.jetbrains.annotations.NotNull;

/**
 * Menú del Motor de Ki (0.7.2). Hasta entonces el motor no tenía menú (su pantalla era solo de ajustes); ahora tiene UN
 * hueco, el de la batería, y el inventario del jugador. Ranura 0 = batería; 1..36 = inventario.
 *
 * No nombra ninguna clase de Create (se registra siempre; solo se abre con Create presente): el servidor le pasa el
 * handler de la batería, que sale del block entity.
 *
 * EL INVENTARIO SOLO SE VE EN SU VISTA: la bandeja de abajo se comparte con los puertos (la cruz de caras), y la pantalla
 * alterna entre las dos. Las ranuras de inventario se desactivan en la vista de puertos ({@link #setInventoryView}, solo
 * cliente: el servidor no mira isActive).
 *
 * LA COORDENADA DE LA RANURA ES PARTE DEL ASSET: su pozo está pintado en ki_motor.png (tools/gen_ki_motor_screen.py) en
 * (BAT_X-1, BAT_Y-1), 18x18.
 */
public class KiMotorMenu extends AbstractContainerMenu {

    /** Centrada en la columna central (63..114, centro 89) y alineada con el pie de la barra de FE y el tanque (136). */
    public static final int BAT_X = 81, BAT_Y = 118;
    public static final int INV_X = 47, INV_Y = 170, HOTBAR_Y = 229;
    public static final int BATTERY_SLOT = 0, INV_FIRST = 1, INV_END = 37;

    private final BlockPos pos;
    private final ContainerLevelAccess access;
    /** Solo cliente: la vista de la pantalla (true = inventario, false = puertos). */
    private boolean inventoryView;

    /** Cliente: el handler es uno vacío y los ítems llegan por la sincronización de ranuras. */
    public KiMotorMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, buf.readBlockPos(), new ItemStackHandler(1));
    }

    public KiMotorMenu(int id, Inventory inv, BlockPos pos, IItemHandler battery) {
        super(ModMenuTypes.KI_MOTOR.get(), id);
        this.pos = pos;
        this.access = ContainerLevelAccess.create(inv.player.level(), pos);

        // Filtro en el Slot además de en el handler: en cliente el handler es uno vacío sin reglas.
        addSlot(new SlotItemHandler(battery, 0, BAT_X, BAT_Y) {
            @Override public boolean mayPlace(@NotNull ItemStack stack) { return KiMachineBlockEntity.isDrainableBattery(stack); }
            @Override public int getMaxStackSize() { return 1; }
            @Override public int getMaxStackSize(@NotNull ItemStack stack) { return 1; }
        });
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(inv, col + row * 9 + 9, INV_X + col * 18, INV_Y + row * 18) {
                    @Override public boolean isActive() { return inventoryView; }
                });
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(inv, col, INV_X + col * 18, HOTBAR_Y) {
                @Override public boolean isActive() { return inventoryView; }
            });
        }
    }

    public BlockPos pos() { return pos; }
    public boolean inventoryView() { return inventoryView; }
    public void setInventoryView(boolean on) { inventoryView = on; }

    @Override
    public @NotNull ItemStack quickMoveStack(@NotNull Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (index == BATTERY_SLOT) {
            if (!moveItemStackTo(stack, INV_FIRST, INV_END, true)) return ItemStack.EMPTY;
        } else if (KiMachineBlockEntity.isDrainableBattery(stack)) {
            if (!moveItemStackTo(stack, BATTERY_SLOT, BATTERY_SLOT + 1, false)) return ItemStack.EMPTY;
        } else {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == original.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, stack);
        return original;
    }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.KI_MOTOR.get());
    }
}
