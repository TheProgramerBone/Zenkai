package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.content.block.TransportBlock;
import com.hmc.zenkai.feature.transport.ItemNetwork;
import com.hmc.zenkai.feature.transport.SideMode;
import com.hmc.zenkai.feature.transport.TransportNetwork;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Tubería de ítems (0.7.2). NO guarda nada: lo que entra aparece en el destino en el mismo tick (ver
 * {@link ItemNetwork}), así que romperla nunca pierde objetos. Los modos de cara, la red, el aspecto y la
 * llave son los de cualquier transporte ({@link TransportBlockEntity}).
 */
public class ItemTransportBlockEntity extends TransportBlockEntity {

    private final ItemStackHandler items = new ItemStackHandler(0);
    /** Ticks hasta la siguiente tanda de las caras en Tirar. La cuenta la red; no se guarda. */
    private int pullCooldown;

    public ItemTransportBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ITEM_TRANSPORT.get(), pos, state);
    }

    @Override public TransportBlock.Kind kind() { return TransportBlock.Kind.ITEM; }
    @Override public ItemStackHandler items() { return items; }
    @Override public long capacityLong() { return 0; }
    @Override public TransportNetwork.Accumulator newAccumulator() { return ItemNetwork.accumulator(); }

    public @Nullable ItemNetwork itemNetwork() { return (ItemNetwork) network(); }

    /** Suma un tick y dice si toca tanda (entonces vuelve a empezar). */
    public boolean pullReady(int every) {
        if (++pullCooldown < every) return false;
        pullCooldown = 0;
        return true;
    }

    /**
     * Capability por cara: solo las caras NORMAL se ven desde fuera, y solo para METER (una tolva, la
     * expulsión de una máquina). Para sacar de un inventario está el modo Tirar.
     */
    public @Nullable IItemHandler itemsAt(@Nullable Direction side) {
        if (side != null && mode(side) != SideMode.NORMAL) return null;
        BlockPos from = side == null ? null : worldPosition.relative(side);
        return new IItemHandler() {
            @Override public int getSlots() { return 1; }
            @Override public @NotNull ItemStack getStackInSlot(int slot) { return ItemStack.EMPTY; }
            @Override public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) {
                ItemNetwork net = itemNetwork();
                return net == null ? stack : net.insert(stack, from, simulate);
            }
            @Override public @NotNull ItemStack extractItem(int slot, int amount, boolean simulate) { return ItemStack.EMPTY; }
            @Override public int getSlotLimit(int slot) { return 64; }
            @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return true; }
        };
    }

    @Override
    public Component info() {
        ItemNetwork net = itemNetwork();
        return Component.translatable("messages.zenkai.transport.item_network",
                net == null ? 1 : net.size(), net == null ? 0 : net.destinationCount());
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, ItemTransportBlockEntity be) {
        be.housekeeping();
        ItemNetwork net = be.itemNetwork();
        if (net != null && net.isLeader(be)) net.tick(level);
    }
}
