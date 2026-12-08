package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.BarrierGeneratorMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.barrier.BarrierFields;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.machine.HostileTargets;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Set;

/**
 * Generador de barrera (0.7.2; cifras aprobadas por el usuario el 2026-12-07). Sobre {@link KiMachineBlockEntity} sin
 * tanque (solo FE) y con tres mejoras: almacenamiento, eficiencia (menos FE de mantenimiento) y batería. La lente de
 * Namek decide el radio de la cúpula (12/20/32/24, tope fijo en BarrierFields.MAX_RADIUS) y su integridad
 * (1000/2500/6000/12000, ServerConfig). Mantenerla cuesta 20 FE/t por cada 8 bloques de radio.
 *
 * Con la cúpula en pie: frena los spawns hostiles del mundo dentro (y el nido de Saibaman), empuja fuera a los hostiles
 * que estén dentro (nunca a jugadores) y para los proyectiles de ki que entran desde fuera, que explotan contra ella y
 * le restan integridad (los de dentro salen libres). Sin golpes en 5 s regenera un 1 % por segundo; a 0 cae y no vuelve
 * hasta pasados 60 s. Visualización: Siempre / Al colocar (10 s) / Oculta; los daños se ven aunque esté oculta.
 */
public class BarrierGeneratorBlockEntity extends KiMachineBlockEntity {

    public static final int SLOT_LENS = UPGRADE_SLOTS;
    public static final int SLOTS = SLOT_LENS + 1;
    public static final int[] UPGRADES = { KiContainmentChamberBlockEntity.SLOT_STORAGE, SLOT_EFFICIENCY, SLOT_BATTERY };

    // §3.8 (2026-12-08, «Legendaria igual pero distinta»): la Divina cubre más (32) y la Legendaria aguanta más
    // (integridad en ServerConfig) con un radio intermedio (24). El FE/t sale del radio: 30/50/80/60.
    public static final int[] RADIUS = { 12, 20, 32, 24 };
    /** FE por tick por cada 8 bloques de radio. */
    public static final int FE_PER_8_BLOCKS = 20;
    public static final int REGEN_DELAY = 100, DOWN_TICKS = 1200, SHOW_ON_PLACE_TICKS = 200;
    private static final int PUSH_INTERVAL = 5;

    public static final int MODE_ALWAYS = 0, MODE_ON_PLACE = 1, MODE_HIDDEN = 2;

    /** Generadores cargados en el cliente, para el render de la cúpula (patrón de GravityChamberBlockEntity). */
    public static final Set<BarrierGeneratorBlockEntity> CLIENT_LOADED = Collections.newSetFromMap(new java.util.WeakHashMap<>());

    public static boolean validFor(int slot, ItemStack stack) {
        for (int u : UPGRADES) if (u == slot) return upgradeValid(slot, stack);
        return slot == SLOT_LENS && NamekLensItem.tierOf(stack) != null;
    }

    public static int slotLimit(int slot) {
        if (slot < UPGRADE_SLOTS) return upgradeLimit(slot);
        return 1;
    }

    private boolean active;
    private int integrity = -1;
    private int downTicks;
    private long lastHit = Long.MIN_VALUE / 2;
    private int mode = MODE_ALWAYS;
    private long showUntil;
    /** Lo último enviado al cliente, para no mandar una actualización por tick. */
    private int syncedIntegrity = -2;
    private long lastSync;

    // Copia de cliente (getUpdateTag).
    private int clientRadius, clientMax, clientTier = -1;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case BarrierGeneratorMenu.D_FLAGS -> (active ? BarrierGeneratorMenu.F_ACTIVE : 0) | (downTicks > 0 ? BarrierGeneratorMenu.F_DOWN : 0);
                case BarrierGeneratorMenu.D_TIER -> tier();
                case BarrierGeneratorMenu.D_INT_LO -> Math.max(0, integrity) & 0xFFFF;
                case BarrierGeneratorMenu.D_INT_HI -> (Math.max(0, integrity) >>> 16) & 0xFFFF;
                case BarrierGeneratorMenu.D_MAX_LO -> maxIntegrity() & 0xFFFF;
                case BarrierGeneratorMenu.D_MAX_HI -> (maxIntegrity() >>> 16) & 0xFFFF;
                case BarrierGeneratorMenu.D_DOWN_SECONDS -> (downTicks + 19) / 20;
                case BarrierGeneratorMenu.D_MODE -> mode;
                case BarrierGeneratorMenu.D_FE_TICK -> feUpkeep();
                default -> sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return BarrierGeneratorMenu.DATA_SLOTS; }
    };

    public BarrierGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.BARRIER_GENERATOR.get(), pos, state, WORKSHOP_LIMITS, SLOTS, BarrierGeneratorBlockEntity::validFor,
                BarrierGeneratorBlockEntity::validFor, BarrierGeneratorBlockEntity::slotLimit, s -> false);
    }

    public ContainerData containerData() { return data; }
    public boolean isActive() { return active; }
    public boolean isDown() { return downTicks > 0; }
    public int integrity() { return Math.max(0, integrity); }
    public int mode() { return mode; }

    public int tier() {
        KiEnergyType t = NamekLensItem.tierOf(items.getStackInSlot(SLOT_LENS));
        return t == null ? -1 : t.ordinal();
    }

    public int radius() {
        int t = tier();
        return t < 0 ? 0 : Math.min(BarrierFields.MAX_RADIUS, RADIUS[t]);
    }

    public int maxIntegrity() {
        int t = tier();
        return t < 0 ? 0 : ServerConfig.barrierIntegrity(t);
    }

    /** FE por tick para mantener la cúpula, con el descuento de eficiencia. */
    public int feUpkeep() {
        int base = radius() * FE_PER_8_BLOCKS / 8;
        return (int) Math.round(base * Math.max(0.0, 1.0 - efficiencyUpgrades() * EFFICIENCY_PER_UPGRADE));
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, BarrierGeneratorBlockEntity be) {
        be.tickShared(level, pos);
        if (level instanceof ServerLevel sl) be.tickBarrier(sl);
        setLit(level, pos, state, be.active);
        com.hmc.zenkai.content.block.LensLook.apply(level, pos, be.tier());
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    private void tickBarrier(ServerLevel sl) {
        long now = sl.getGameTime();
        int max = maxIntegrity();
        if (integrity < 0 || integrity > max) integrity = max;   // primera vez, o lente cambiada a menos

        boolean want;
        if (downTicks > 0) {
            downTicks--;
            if (downTicks == 0) { integrity = max; setChanged(); }
            want = false;
            status = MachineStatus.BLOCKED;
        } else if (max <= 0) {
            want = false;
            status = MachineStatus.BLOCKED;
        } else if (!energy.spend(feUpkeep())) {
            want = false;
            status = MachineStatus.NO_ENERGY;
        } else {
            want = true;
            status = MachineStatus.WORKING;
        }
        setActive(sl, want);
        if (!active) { syncIfNeeded(now); return; }

        BarrierFields.set(sl, worldPosition, radius());   // también si la lente cambió de radio
        if (now - lastHit >= REGEN_DELAY && now % 20 == 0 && integrity < max) {
            integrity = Math.min(max, integrity + Math.max(1, max / 100));
            setChanged();
        }
        if (now % PUSH_INTERVAL == 0) pushHostiles(sl);
        syncIfNeeded(now);
    }

    private void setActive(ServerLevel sl, boolean on) {
        if (on == active) return;
        active = on;
        if (on) {
            BarrierFields.set(sl, worldPosition, radius());
            showUntil = sl.getGameTime() + SHOW_ON_PLACE_TICKS;
            sl.playSound(null, worldPosition, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.8f, 1.4f);
        } else {
            BarrierFields.remove(sl, worldPosition);
        }
        setChanged();
        forceSync();
    }

    /** Empuja hacia fuera a los hostiles que están dentro. Jugadores nunca (HostileTargets ya los excluye). */
    public void pushHostiles(ServerLevel sl) {
        Vec3 c = Vec3.atCenterOf(worldPosition);
        double r = radius();
        for (Mob m : sl.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(r), HostileTargets::isHostile)) {
            Vec3 d = m.position().subtract(c);
            if (d.lengthSqr() > r * r) continue;
            Vec3 h = new Vec3(d.x, 0, d.z);
            if (h.lengthSqr() < 1.0e-4) h = new Vec3(1, 0, 0);
            h = h.normalize().scale(0.9);
            m.setDeltaMovement(h.x, 0.3, h.z);
            m.hurtMarked = true;
        }
    }

    /** Un proyectil de fuera choca contra la cúpula. */
    public void absorb(ServerLevel sl, double amount) {
        if (!active) return;
        lastHit = sl.getGameTime();
        integrity -= (int) Math.ceil(Math.max(1.0, amount));
        if (integrity <= 0) {
            integrity = 0;
            downTicks = DOWN_TICKS;
            setActive(sl, false);
            sl.playSound(null, worldPosition, SoundEvents.BEACON_DEACTIVATE, SoundSource.BLOCKS, 1.0f, 0.8f);
        }
        setChanged();
        syncIfNeeded(sl.getGameTime());
    }

    public void cycleMode() {
        mode = (mode + 1) % 3;
        if (level != null) showUntil = level.getGameTime() + SHOW_ON_PLACE_TICKS;
        setChanged();
        forceSync();
    }

    /** Gametests: acaba la caída ya. */
    public void endCooldownForTests() { if (downTicks > 0) downTicks = 1; }

    // ── Ciclo de vida ────────────────────────────────────────────────────────

    @Override
    public void onLoad() {
        super.onLoad();
        if (level != null && level.isClientSide) CLIENT_LOADED.add(this);
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        CLIENT_LOADED.remove(this);
        if (level != null && !level.isClientSide) BarrierFields.remove(level, worldPosition);
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        CLIENT_LOADED.remove(this);
        if (level != null && !level.isClientSide) BarrierFields.remove(level, worldPosition);
        active = false;
    }

    // ── Sincronía con el cliente (solo lo que pinta la cúpula) ───────────────

    private void forceSync() {
        syncedIntegrity = -2;
        if (level != null) syncIfNeeded(level.getGameTime());
    }

    private void syncIfNeeded(long now) {
        if (level == null || level.isClientSide) return;
        int shown = active ? integrity : -1;
        if (shown == syncedIntegrity) return;
        if (syncedIntegrity != -2 && now - lastSync < 10 && (shown >= 0) == (syncedIntegrity >= 0)) return;
        syncedIntegrity = shown;
        lastSync = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    public @NotNull CompoundTag getUpdateTag(@NotNull HolderLookup.Provider reg) {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("SyncActive", active);
        tag.putInt("SyncRadius", radius());
        tag.putInt("SyncIntegrity", integrity());
        tag.putInt("SyncMax", maxIntegrity());
        tag.putInt("SyncTier", tier());
        tag.putInt("SyncMode", mode);
        tag.putLong("SyncShowUntil", showUntil);
        tag.putLong("SyncLastHit", lastHit);
        return tag;
    }

    @Override
    public @Nullable Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        readSync(tag);
    }

    @Override
    public void onDataPacket(@NotNull Connection net, @NotNull ClientboundBlockEntityDataPacket pkt, HolderLookup.@NotNull Provider reg) {
        readSync(pkt.getTag());
    }

    private void readSync(CompoundTag tag) {
        active = tag.getBoolean("SyncActive");
        clientRadius = tag.getInt("SyncRadius");
        integrity = tag.getInt("SyncIntegrity");
        clientMax = tag.getInt("SyncMax");
        clientTier = tag.getInt("SyncTier");
        mode = tag.getInt("SyncMode");
        showUntil = tag.getLong("SyncShowUntil");
        lastHit = tag.getLong("SyncLastHit");
    }

    // Lectura de cliente para el render.
    public int clientRadius() { return clientRadius; }
    public float clientIntegrityFraction() { return clientMax <= 0 ? 0f : Math.max(0, integrity) / (float) clientMax; }
    public int clientTier() { return clientTier; }
    public long showUntil() { return showUntil; }
    public long lastHit() { return lastHit; }

    // ── Persistencia y menú ──────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        integrity = tag.contains("Integrity") ? tag.getInt("Integrity") : -1;
        downTicks = tag.getInt("DownTicks");
        mode = tag.getInt("Mode");
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Integrity", integrity);
        tag.putInt("DownTicks", downTicks);
        tag.putInt("Mode", mode);
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("screen.zenkai.barrier_generator.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new BarrierGeneratorMenu(id, inv, this);
    }
}
