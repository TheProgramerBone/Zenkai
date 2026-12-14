package com.hmc.zenkai.feature.sideconfig;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.LockableMachine;
import com.hmc.zenkai.feature.chamber.ChamberPiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/** Lo que hace funcionar los puertos de las máquinas: capabilities, expulsión, permiso y sincronía. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class Ports {
    private Ports() {}

    /**
     * Topes de la expulsión de fluido e ítems. Constantes: acotan el coste por tick y no son balance (la energía la empuja
     * cada productor con su propio caudal).
     */
    private static final int EJECT_MB_PER_TICK = 500;
    private static final int EJECT_ITEMS_EVERY = 10;

    // ── Capabilities ─────────────────────────────────────────────────────────

    /**
     * Registra los canales pedidos de una máquina. En una cámara multibloque cada pieza da lo del guía (y una pieza
     * suelta, nada). El grupo de la cara decide qué se ve por ella.
     */
    public static <BE extends BlockEntity & PortMachine> void register(RegisterCapabilitiesEvent event,
            BlockEntityType<BE> type, SideConfigurable.Channel... channels) {
        for (SideConfigurable.Channel channel : channels) {
            switch (channel) {
                case ENERGY -> event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, type, (be, side) -> {
                    PortMachine m = working(be);
                    return m == null ? null : m.energyPort(side);
                });
                case FLUID -> event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, type, (be, side) -> {
                    PortMachine m = working(be);
                    return m == null ? null : m.fluidPort(side);
                });
                case ITEMS -> event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, type, (be, side) -> {
                    PortMachine m = working(be);
                    return m == null ? null : m.itemPort(side);
                });
            }
        }
    }

    private static PortMachine working(PortMachine be) {
        if (!(be instanceof ChamberPiece piece)) return be;
        return piece.chamberLeader() instanceof PortMachine m ? m : null;
    }

    // ── Tick: sincronía pendiente y expulsión ────────────────────────────────

    /** Cada tick de servidor de la máquina que trabaja (en una cámara, el guía). */
    public static void serverTick(PortMachine owner) {
        BlockEntity be = (BlockEntity) owner;
        if (!(be.getLevel() instanceof ServerLevel level)) return;
        if (owner.ownPorts().consumeUnsynced()) sync(level, be.getBlockPos(), owner);
        ejectFluid(level, owner);
        if (level.getGameTime() % EJECT_ITEMS_EVERY == 0) ejectItems(level, owner);
    }

    private static void ejectFluid(ServerLevel level, PortMachine owner) {
        if (!owner.ownPorts().ejects(SideConfigurable.Channel.FLUID)) return;
        int budget = EJECT_MB_PER_TICK;
        List<BlockPos> own = owner.portPositions();
        for (BlockPos from : own) {
            for (Direction d : Direction.values()) {
                if (budget <= 0) return;
                BlockPos to = from.relative(d);
                PortGroup group = owner.portGroup(SideConfigurable.Channel.FLUID, d);
                if (!group.ejects() || own.contains(to) || !level.isLoaded(to)) continue;
                IFluidHandler source = owner.fluidFor(group);   // cada grupo, su tanque y sus caras
                if (source == null) continue;
                IFluidHandler target = level.getCapability(Capabilities.FluidHandler.BLOCK, to, d.getOpposite());
                if (target == null) continue;
                budget -= FluidUtil.tryFluidTransfer(target, source, budget, true).getAmount();
            }
        }
    }

    private static void ejectItems(ServerLevel level, PortMachine owner) {
        if (!owner.ownPorts().ejects(SideConfigurable.Channel.ITEMS)) return;
        IItemHandler source = owner.fullItems();
        if (source == null) return;
        List<BlockPos> own = owner.portPositions();
        for (BlockPos from : own) {
            for (Direction d : Direction.values()) {
                BlockPos to = from.relative(d);
                if (!owner.portGroup(SideConfigurable.Channel.ITEMS, d).ejects() || own.contains(to)
                        || !level.isLoaded(to)) continue;
                IItemHandler target = level.getCapability(Capabilities.ItemHandler.BLOCK, to, d.getOpposite());
                if (target != null) moveOne(source, target);
            }
        }
    }

    /** Una pila por cara y pasada. Lo que se puede sacar lo decide el handler de la máquina (solo sus salidas). */
    private static void moveOne(IItemHandler source, IItemHandler target) {
        for (int i = 0; i < source.getSlots(); i++) {
            ItemStack offered = source.extractItem(i, 64, true);
            if (offered.isEmpty()) continue;
            ItemStack left = ItemHandlerHelper.insertItemStacked(target, offered, true);
            int amount = offered.getCount() - left.getCount();
            if (amount <= 0) continue;
            ItemStack rest = ItemHandlerHelper.insertItemStacked(target, source.extractItem(i, amount, false), false);
            if (!rest.isEmpty()) source.insertItem(i, rest, false);
            return;
        }
    }

    // ── Cámaras multibloque ──────────────────────────────────────────────────

    /** El guía se queda la configuración de un miembro si la suya es la de fábrica; el miembro queda limpio. */
    public static void absorb(PortMachine leader, PortMachine member) {
        if (leader.ownPorts().isDefault() && !member.ownPorts().isDefault()) leader.ownPorts().copyFrom(member.ownPorts());
        member.ownPorts().reset();
    }

    /** El guía se va (lo rompen): su configuración pasa a la pieza siguiente y su ítem sale limpio. */
    public static void handOver(PortMachine leaving, PortMachine successor) {
        successor.ownPorts().copyFrom(leaving.ownPorts());
        leaving.ownPorts().reset();
    }

    // ── Cambios, permiso y sincronía ─────────────────────────────────────────

    static void changed(PortMachine owner) {
        BlockEntity be = (BlockEntity) owner;
        be.setChanged();
        if (!(be.getLevel() instanceof ServerLevel level)) return;
        for (BlockPos p : owner.portPositions()) refresh(level, p);
        sync(level, be.getBlockPos(), owner);
    }

    /** NeoForge cachea capabilities y los cables dibujan su brazo según lo que haya delante. */
    public static void refresh(Level level, BlockPos pos) {
        level.invalidateCapabilities(pos);
        level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
    }

    private static void sync(ServerLevel level, BlockPos pos, PortMachine owner) {
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(pos),
                new PortConfigPacket(pos, owner.ownPorts().write()));
    }

    /** El candado del dueño vale también para los puertos (en una cámara, el del guía). */
    public static boolean canConfigure(ServerPlayer player, BlockEntity be) {
        if (be instanceof PortMachine m && m.portOwner() instanceof LockableMachine lock) {
            return lock.machineLock().canAccess(player);
        }
        return !(be instanceof LockableMachine lock) || lock.machineLock().canAccess(player);
    }

    /** Quien llega al chunk recibe la configuración de las máquinas que no están de fábrica. */
    @SubscribeEvent
    public static void onChunkSent(ChunkWatchEvent.Sent event) {
        for (BlockEntity be : event.getChunk().getBlockEntities().values()) {
            if (be instanceof PortMachine m && !m.ownPorts().isDefault()) {
                PacketDistributor.sendToPlayer(event.getPlayer(),
                        new PortConfigPacket(be.getBlockPos(), m.ownPorts().write()));
            }
        }
    }
}
