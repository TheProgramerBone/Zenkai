package com.hmc.zenkai.feature.transport;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.ItemTransportBlockEntity;
import com.hmc.zenkai.content.blockentity.TransportBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Red de tuberías de ítems. A diferencia de las de energía y fluido no tiene búfer: cada objeto pasa del
 * origen al destino de una vez, o se queda donde estaba.
 *
 * <ul>
 *   <li>DESTINOS: cualquier inventario frente a una cara Normal o Empujar. Se reparten por turnos.</li>
 *   <li>ORÍGENES: las caras en Tirar, que sacan {@link ServerConfig#itemPipeRate()} objetos cada
 *       {@link #PULL_EVERY} ticks. Y lo que otros metan por una cara Normal.</li>
 *   <li>Nada vuelve al bloque del que salió.</li>
 * </ul>
 */
public final class ItemNetwork extends TransportNetwork {

    public static final int PULL_EVERY = 10;

    /** Un inventario al que se puede entregar, por una cara concreta. */
    private record Destination(BlockPos pos, IItemHandler handler) {}

    /** A qué destino le toca primero. */
    private int turn;
    /** Corta los ciclos: otra tubería (de otro mod) que devuelva aquí lo que se le está entregando. */
    private boolean inserting;

    private ItemNetwork(List<TransportBlockEntity> members) {
        super(members, 0);
    }

    public static Accumulator accumulator() {
        return new Accumulator() {
            @Override public boolean admit(TransportBlockEntity be) { return true; }
            @Override public TransportNetwork create(List<TransportBlockEntity> members, long capacity) {
                return new ItemNetwork(members);
            }
        };
    }

    @Override protected double fillFraction() { return 0; }
    @Override protected void writeShares() { }

    private List<Destination> destinations() {
        List<Destination> out = new ArrayList<>();
        for (TransportBlockEntity m : members) {
            Level level = m.getLevel();
            if (level == null) continue;
            for (Direction d : Direction.values()) {
                if (!m.mode(d).canGive()) continue;
                BlockPos np = m.getBlockPos().relative(d);
                if (contains(np) || !level.isLoaded(np)) continue;
                if (level.getBlockEntity(np) instanceof TransportBlockEntity) continue;
                IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, np, d.getOpposite());
                if (h != null) out.add(new Destination(np, h));
            }
        }
        return out;
    }

    public int destinationCount() { return destinations().size(); }

    /** Reparte {@code stack} entre los destinos menos el de {@code from}; devuelve lo que no cupo. */
    private ItemStack route(List<Destination> dests, ItemStack stack, @Nullable BlockPos from, boolean simulate) {
        ItemStack rest = stack;
        for (int i = 0; i < dests.size() && !rest.isEmpty(); i++) {
            Destination dst = dests.get((turn + i) % dests.size());
            if (dst.pos().equals(from)) continue;
            rest = ItemHandlerHelper.insertItemStacked(dst.handler(), rest, simulate);
        }
        return rest;
    }

    /** Entrega desde fuera (una cara Normal). */
    public ItemStack insert(ItemStack stack, @Nullable BlockPos from, boolean simulate) {
        if (inserting || stack.isEmpty() || !isValid()) return stack;
        inserting = true;
        try {
            ItemStack rest = route(destinations(), stack.copy(), from, simulate);
            if (!simulate && rest.getCount() != stack.getCount()) turn = (turn + 1) & 0xFFFF;
            return rest;
        } finally {
            inserting = false;
        }
    }

    @Override
    protected void tickTransfer(Level level) {
        List<Destination> dests = null;
        for (TransportBlockEntity m : members) {
            if (!((ItemTransportBlockEntity) m).pullReady(PULL_EVERY)) continue;
            for (Direction d : Direction.values()) {
                if (m.mode(d) != SideMode.PULL) continue;
                BlockPos np = m.getBlockPos().relative(d);
                if (contains(np) || !level.isLoaded(np)) continue;
                IItemHandler source = level.getCapability(Capabilities.ItemHandler.BLOCK, np, d.getOpposite());
                if (source == null) continue;
                if (dests == null) dests = destinations();
                if (!dests.isEmpty()) pull(level, m.getBlockPos(), np, source, dests);
            }
        }
    }

    /** Una tanda de una cara en Tirar. Solo saca lo que ya sabe que cabe en algún destino. */
    private void pull(Level level, BlockPos pipe, BlockPos from, IItemHandler source, List<Destination> dests) {
        int budget = ServerConfig.itemPipeRate();
        boolean moved = false;
        inserting = true;
        try {
            for (int slot = 0; slot < source.getSlots() && budget > 0; slot++) {
                ItemStack offer = source.extractItem(slot, budget, true);
                if (offer.isEmpty()) continue;
                int fits = offer.getCount() - route(dests, offer, from, true).getCount();
                if (fits <= 0) continue;
                ItemStack got = source.extractItem(slot, fits, false);
                if (got.isEmpty()) continue;
                ItemStack rest = route(dests, got, from, false);
                // La simulación puede prometer de más (dos caras sobre el mismo inventario): se devuelve.
                if (!rest.isEmpty()) rest = ItemHandlerHelper.insertItemStacked(source, rest, false);
                if (!rest.isEmpty()) {
                    Containers.dropItemStack(level, pipe.getX() + 0.5, pipe.getY() + 0.5, pipe.getZ() + 0.5, rest);
                }
                budget -= got.getCount();
                moved = true;
            }
        } finally {
            inserting = false;
        }
        if (moved) turn = (turn + 1) & 0xFFFF;
    }
}
