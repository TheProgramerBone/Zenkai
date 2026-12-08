package com.hmc.zenkai.client.gui.menu;

import com.hmc.zenkai.client.gui.ModMenuTypes;
import com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity;
import com.hmc.zenkai.content.item.NamekLensItem;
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
 * Menú de la baliza de Transmisión (0.7.2): una ranura de lente y el inventario. Sobre {@link KiMachineMenu} por su
 * inventario, shift-clic y candado, sin mejoras (la baliza no gasta nada). this.slots: 0 lente · 1..36 inventario.
 * LAS COORDENADAS SON PARTE DEL ASSET: tools/gen_lens_machine_screens.py.
 */
public class TransmissionBeaconMenu extends KiMachineMenu {

    public static final int D_TIER = 0, D_COUNT = 1;
    public static final int DATA_SLOTS = 2;
    public static final int LENS_X = 24, LENS_Y = 76;

    /** Nombre al abrir (para el campo de la cabecera) y tope de balizas, del buffer extra. */
    private final String initialName;
    private final int maxBeacons;

    public TransmissionBeaconMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, new ItemStackHandler(1), new SimpleContainerData(DATA_SLOTS), ContainerLevelAccess.NULL,
                buf.readBlockPos(), buf.readUtf(com.hmc.zenkai.feature.beacon.BeaconRenamePacket.MAX_LENGTH), buf.readVarInt());
    }

    public TransmissionBeaconMenu(int id, Inventory inv, TransmissionBeaconBlockEntity be) {
        this(id, inv, be.lens(), be.containerData(),
                ContainerLevelAccess.create(Objects.requireNonNull(be.getLevel()), be.getBlockPos()), be.getBlockPos(),
                be.name(), com.hmc.zenkai.config.ServerConfig.beaconsMaxPerPlayer());
    }

    private TransmissionBeaconMenu(int id, Inventory inv, IItemHandler lens, ContainerData data, ContainerLevelAccess access,
                                   BlockPos pos, String name, int max) {
        super(ModMenuTypes.TRANSMISSION_BEACON.get(), id, data, access, pos, 1,
                (slot, stack) -> NamekLensItem.tierOf(stack) != null, slot -> 1);
        this.initialName = name;
        this.maxBeacons = max;
        addUpgradeSlots(lens, new int[0]);
        addMachineSlot(lens, TransmissionBeaconBlockEntity.SLOT_LENS, LENS_X, LENS_Y, -1);
        addPlayerInventory(inv);
        addDataSlots(data);
    }

    public String initialName() { return initialName; }
    public int maxBeacons() { return maxBeacons; }
    /** Tier de la lente (0..3) o -1. */
    public int tier() { return (short) data.get(D_TIER); }
    public int ownerCount() { return data.get(D_COUNT); }

    @Override
    public boolean stillValid(@NotNull Player player) {
        return stillValid(access, player, ModBlocks.TRANSMISSION_BEACON.get());
    }

    @Override
    protected boolean moveIntoMachine(ItemStack stack) {
        return NamekLensItem.tierOf(stack) != null && moveItemStackTo(stack, 0, 1, false);
    }
}
