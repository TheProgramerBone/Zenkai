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
 * Menú de la torreta de ki (0.7.2). this.slots: 0..4 mejoras · 5 lente · 6..41 inventario.
 * LAS COORDENADAS SON PARTE DEL ASSET: tools/gen_lens_machine_screens.py.
 */
public class KiTurretMenu extends KiMachineMenu {

    public static final int D_FLAGS = KiMachineBlockEntity.SHARED_DATA, D_TIER = D_FLAGS + 1, D_TARGETS = D_FLAGS + 2,
            D_INTERVAL = D_FLAGS + 3, D_SHOTS = D_FLAGS + 4;
    public static final int DATA_SLOTS = D_FLAGS + 5;
    public static final int F_FIRING = 1;
    public static final int LENS_X = 71, LENS_Y = 52;

    public KiTurretMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(KiTurretBlockEntity.SLOTS), new SimpleContainerData(DATA_SLOTS),
                ContainerLevelAccess.NULL, buf.readBlockPos());
    }

    public KiTurretMenu(int id, Inventory inv, KiTurretBlockEntity be) {
        this(id, inv, be.items(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos());
    }

    private KiTurretMenu(int id, Inventory inv, IItemHandler machine, ContainerData data, ContainerLevelAccess access, BlockPos pos) {
        super(ModMenuTypes.KI_TURRET.get(), id, data, access, pos, KiTurretBlockEntity.SLOTS,
                KiTurretBlockEntity::validFor, KiTurretBlockEntity::slotLimit);
        addUpgradeSlots(machine);
        addMachineSlot(machine, KiTurretBlockEntity.SLOT_LENS, LENS_X, LENS_Y, -1);
        addPlayerInventory(inv);
        addDataSlots(data);
    }

    public boolean isFiring() { return (data.get(D_FLAGS) & F_FIRING) != 0; }
    public int tier() { return (short) data.get(D_TIER); }
    public int targets() { return data.get(D_TARGETS); }
    public int interval() { return Math.max(1, data.get(D_INTERVAL)); }
    public int shots() { return data.get(D_SHOTS); }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.KI_TURRET.get());
    }

    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        int at = KiMachineBlockEntity.UPGRADE_SLOTS;
        return KiTurretBlockEntity.validFor(KiTurretBlockEntity.SLOT_LENS, stack) && moveItemStackTo(stack, at, at + 1, false);
    }
}
