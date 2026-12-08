package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.TransmissionBeaconMenu;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.beacon.TransmissionBeacons;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Baliza de Transmisión Instantánea (0.7.2). Un destino fijo y propio en el Overworld para el menú de Transmisión: la ven
 * su dueño y su party. No gasta energía; la LENTE de cristal de Namek decide el coste del salto (base 100 %, súper 75 %,
 * divina 50 %, legendaria 25 %) y sin lente no sirve de destino. Con dueño y candado ({@link LockableMachine}) como las
 * demás máquinas, y su registro en {@link TransmissionBeacons}.
 */
public class TransmissionBeaconBlockEntity extends BlockEntity implements LockableMachine, MenuProvider {

    public static final int SLOT_LENS = 0;

    protected final MachineLock machineLock = new MachineLock(this::setChanged);
    protected final com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry = new com.hmc.zenkai.feature.telemetry.MachineTelemetry();

    private UUID beaconId = UUID.randomUUID();
    private String name = "";

    private final ItemStackHandler lens = new ItemStackHandler(1) {
        @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return NamekLensItem.tierOf(stack) != null; }
        @Override public int getSlotLimit(int slot) { return 1; }
        @Override protected void onContentsChanged(int slot) {
            setChanged();
            syncRegistry();
            if (level != null) com.hmc.zenkai.content.block.LensLook.apply(level, worldPosition, tier());
        }
    };

    private final ContainerData data = new ContainerData() {
        @Override public int get(int i) {
            return switch (i) {
                case TransmissionBeaconMenu.D_TIER -> tier();
                case TransmissionBeaconMenu.D_COUNT -> ownerCount();
                default -> 0;
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return TransmissionBeaconMenu.DATA_SLOTS; }
    };

    public TransmissionBeaconBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.TRANSMISSION_BEACON.get(), pos, state);
    }

    @Override public MachineLock machineLock() { return machineLock; }
    @Override public com.hmc.zenkai.feature.telemetry.MachineTelemetry telemetry() { return telemetry; }
    @Override public MachineStatus telemetryStatus() { return tier() < 0 ? MachineStatus.IDLE : MachineStatus.WORKING; }

    @Override
    public void telemetryExtras(List<Component> out) {
        if (!name.isEmpty()) out.add(Component.literal(name));
    }

    public ItemStackHandler lens() { return lens; }
    public UUID beaconId() { return beaconId; }
    public String name() { return name; }
    public ContainerData containerData() { return data; }

    /** Tier de la lente (0 base .. 3 legendaria) o -1 sin lente. */
    public int tier() {
        KiEnergyType t = NamekLensItem.tierOf(lens.getStackInSlot(SLOT_LENS));
        return t == null ? -1 : t.ordinal();
    }

    private int ownerCount() {
        if (!(level instanceof ServerLevel sl) || machineLock.owner() == null) return 0;
        return TransmissionBeacons.get(sl.getServer()).countOf(machineLock.owner());
    }

    /** Al colocarla: dueño y alta. El tope y la dimensión ya los comprobó el bloque antes de dejar ponerla. */
    public void placedBy(ServerPlayer sp, @Nullable Component customName) {
        machineLock.claim(sp);
        if (customName != null) name = clean(customName.getString());
        syncRegistry();
        setChanged();
    }

    public void rename(String raw) {
        name = clean(raw);
        setChanged();
        if (level instanceof ServerLevel sl) TransmissionBeacons.get(sl.getServer()).rename(beaconId, name);
    }

    public static String clean(String raw) {
        String c = net.minecraft.util.StringUtil.filterText(raw).replace("§", "").strip();
        return c.length() > com.hmc.zenkai.feature.beacon.BeaconRenamePacket.MAX_LENGTH
                ? c.substring(0, com.hmc.zenkai.feature.beacon.BeaconRenamePacket.MAX_LENGTH) : c;
    }

    /** Alta o actualización en el registro (solo en el Overworld y con dueño). */
    private void syncRegistry() {
        if (!(level instanceof ServerLevel sl) || sl.dimension() != Level.OVERWORLD || machineLock.owner() == null) return;
        TransmissionBeacons.get(sl.getServer()).put(new TransmissionBeacons.Entry(beaconId, machineLock.owner(),
                machineLock.ownerName(), name, worldPosition, tier()));
    }

    @Override
    public void onLoad() {
        super.onLoad();
        syncRegistry();
    }

    public void openMenuFor(ServerPlayer sp) {
        if (!com.hmc.zenkai.feature.machinelock.MachineLocks.tryOpen(sp, this)) return;
        sp.openMenu(this, buf -> {
            buf.writeBlockPos(worldPosition);
            buf.writeUtf(name, com.hmc.zenkai.feature.beacon.BeaconRenamePacket.MAX_LENGTH);
            buf.writeVarInt(com.hmc.zenkai.config.ServerConfig.beaconsMaxPerPlayer());
        });
    }

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        machineLock.load(tag);
        if (tag.hasUUID("BeaconId")) beaconId = tag.getUUID("BeaconId");
        name = tag.getString("Name");
        if (tag.contains("Lens")) lens.deserializeNBT(reg, tag.getCompound("Lens"));
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        machineLock.save(tag);
        tag.putUUID("BeaconId", beaconId);
        tag.putString("Name", name);
        tag.put("Lens", lens.serializeNBT(reg));
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("screen.zenkai.transmission_beacon.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new TransmissionBeaconMenu(id, inv, this);
    }
}
