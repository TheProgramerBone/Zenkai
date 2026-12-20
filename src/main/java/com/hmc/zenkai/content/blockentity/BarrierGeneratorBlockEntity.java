package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.BarrierGeneratorMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.barrier.BarrierFields;
import com.hmc.zenkai.feature.barrier.Protection;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.machine.HostileTargets;
import com.hmc.zenkai.feature.notice.NoticePacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.registry.ModBlockEntities;
import net.minecraft.world.entity.Entity;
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
 * que estén dentro (salvo los tipos de la lista «no expulsar»; a los jugadores solo si está CERRADA, y entonces a los
 * que no sean el dueño ni su party, nunca a creativo ni espectador; decisión del usuario, 2026-12-08) y para los proyectiles de ki que entran desde fuera, que explotan contra ella y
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
    /** El radio se puede recortar de 4 en 4 desde el máximo de la lente, sin bajar de 8 (menos radio = menos FE/t). */
    public static final int RADIUS_STEP = 4, MIN_RADIUS = 8, MAX_CUT = 6;
    /** Ticks mínimos entre dos sonidos de golpe: una salva no suena como una ametralladora. */
    private static final int HIT_SOUND_GAP = 4;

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

    /** Tipos de mob que caben en la lista de no expulsados: tope del paquete de sincronización, no balance. */
    public static final int MAX_ALLOWED = 32;
    /** Cada cuánto se le repite el aviso a quien la cúpula cerrada está echando. */
    private static final int CLOSED_NOTICE_TICKS = 40;

    private boolean active;
    /** Cerrada a jugadores ajenos (apagado de serie). */
    private boolean closed;
    /** Bits de {@link Protection} activados. */
    private int protections = Protection.ALL;
    /** gameTime del primer tick: con cúpulas solapadas manda la más antigua (BarrierGuard). */
    private long placedAt;
    /** Tipos de mob que no se expulsan, en el orden en que se añadieron. */
    private final java.util.LinkedHashSet<ResourceLocation> allowed = new java.util.LinkedHashSet<>();
    private int integrity = -1;
    private int downTicks;
    private long lastHit = Long.MIN_VALUE / 2;
    private int mode = MODE_ALWAYS;
    /** Escalones de {@link #RADIUS_STEP} que se le quitan al radio máximo de la lente. */
    private int radiusCut;
    /** Punto del último golpe respecto al centro, para la onda del cliente. */
    private float hitX, hitY, hitZ;
    private long lastHitSound = Long.MIN_VALUE / 2;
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
                case BarrierGeneratorMenu.D_RADIUS -> radius();
                default -> sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return BarrierGeneratorMenu.DATA_SLOTS; }
    };

    @Override
    protected com.hmc.zenkai.feature.sideconfig.PortSpec portSpec() { return com.hmc.zenkai.feature.sideconfig.PortSpec.POWERED_OPEN_TOP; }

    @Override
    public boolean portFaces3d() { return true; }

    /** Sin tanque que enseñar ni que conectar (su filtro no admite ningún fluido). */
    @Override
    public net.neoforged.neoforge.fluids.capability.IFluidHandler fullFluid() { return null; }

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
        return t < 0 ? 0 : Math.max(MIN_RADIUS, Math.min(BarrierFields.MAX_RADIUS, RADIUS[t]) - radiusCut * RADIUS_STEP);
    }

    /** Agranda o encoge la cúpula un escalón. La integridad no cambia: encoger y volver a agrandar no cura. */
    public void stepRadius(boolean grow) {
        int t = tier();
        if (t < 0) return;
        // El recorte guardado nunca pasa de lo que la lente actual permite, para que «+» responda a la primera.
        int most = (RADIUS[t] - MIN_RADIUS) / RADIUS_STEP;
        int next = Math.max(0, Math.min(most, Math.min(radiusCut, most) + (grow ? -1 : 1)));
        if (next == radiusCut) return;
        radiusCut = next;
        if (level != null && active) BarrierFields.set(level, worldPosition, radius());
        setChanged();
        forceSync();
    }

    /** ¿Atraviesa la cúpula el ki de {@code shooter}? El dueño y su party sí; el resto choca. */
    public boolean letsThrough(@Nullable Entity shooter) {
        java.util.UUID owner = machineLock().owner();
        if (owner == null || !(shooter instanceof Player p) || !(level instanceof ServerLevel sl)) return false;
        if (owner.equals(p.getUUID())) return true;
        PartyManager.Party party = PartyManager.get(sl.getServer()).partyOf(owner);
        return party != null && party.members.contains(p.getUUID());
    }

    /** Señal del comparador: cuánta integridad queda (0 sin cúpula). */
    public int comparatorSignal() {
        int max = maxIntegrity();
        return !active || max <= 0 ? 0 : 1 + (int) (14L * integrity() / max);
    }

    /** Avisa a los vecinos: la señal de redstone depende de si la cúpula está caída. */
    private void signalChanged() {
        if (level != null && !level.isClientSide) level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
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
        if (placedAt == 0) { placedAt = Math.max(1, now); setChanged(); }
        int max = maxIntegrity();
        if (integrity < 0 || integrity > max) integrity = max;   // primera vez, o lente cambiada a menos

        boolean want;
        if (downTicks > 0) {
            downTicks--;
            if (downTicks == 0) { integrity = max; setChanged(); signalChanged(); }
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
        if (now % PUSH_INTERVAL == 0) {
            pushHostiles(sl);
            pushOutsiders(sl, now % CLOSED_NOTICE_TICKS < PUSH_INTERVAL);
        }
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

    /** Empuja hacia fuera a los hostiles que están dentro, salvo los tipos de la lista. */
    public void pushHostiles(ServerLevel sl) {
        double r = radius();
        for (Mob m : sl.getEntitiesOfClass(Mob.class, new AABB(worldPosition).inflate(r), HostileTargets::isHostile)) {
            if (!allowed.contains(BuiltInRegistries.ENTITY_TYPE.getKey(m.getType()))) shove(m);
        }
    }

    /** Cerrada: ¿hay que echar a este jugador? Sin dueño no hay a quién ser ajeno. */
    public boolean shouldExpel(Player p) {
        return closed && machineLock().hasOwner() && !p.isSpectator() && !p.isCreative() && !letsThrough(p);
    }

    /** Empuja fuera a los jugadores ajenos (o a su montura); {@code tell} = avisarles de por qué. */
    public void pushOutsiders(ServerLevel sl, boolean tell) {
        if (!closed) return;
        for (net.minecraft.server.level.ServerPlayer p : sl.players()) {
            if (shouldExpel(p) && shove(p.getRootVehicle()) && tell) {
                NoticePacket.send(p, Component.translatable("message.zenkai.barrier.closed"));
            }
        }
    }

    /** Un empujón horizontal hacia fuera de la cúpula; false si {@code e} ya está fuera. */
    private boolean shove(Entity e) {
        Vec3 d = e.position().subtract(Vec3.atCenterOf(worldPosition));
        double r = radius();
        if (d.lengthSqr() > r * r) return false;
        Vec3 h = new Vec3(d.x, 0, d.z);
        if (h.lengthSqr() < 1.0e-4) h = new Vec3(1, 0, 0);
        h = h.normalize().scale(0.9);
        e.setDeltaMovement(h.x, 0.3, h.z);
        e.hurtMarked = true;
        return true;
    }

    public boolean closed() { return closed; }

    public long placedAt() { return placedAt; }
    public boolean protects(Protection what) { return (protections & what.bit()) != 0; }

    public void toggleProtection(Protection what) {
        protections ^= what.bit();
        setChanged();
        forceSync();
    }

    public java.util.List<ResourceLocation> allowed() { return java.util.List.copyOf(allowed); }

    public void toggleClosed() {
        closed = !closed;
        setChanged();
        forceSync();
    }

    /** Añade o quita un tipo de la lista de no expulsados. False si no cambia nada (desconocido, repetido o lista llena). */
    public boolean setAllowed(ResourceLocation id, boolean add) {
        boolean changed = add
                ? allowed.size() < MAX_ALLOWED && BuiltInRegistries.ENTITY_TYPE.containsKey(id) && allowed.add(id)
                : allowed.remove(id);
        if (changed) {
            setChanged();
            forceSync();
        }
        return changed;
    }

    private net.minecraft.nbt.ListTag allowedTag() {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (ResourceLocation id : allowed) list.add(net.minecraft.nbt.StringTag.valueOf(id.toString()));
        return list;
    }

    private void readAllowed(CompoundTag tag, String key) {
        allowed.clear();
        for (net.minecraft.nbt.Tag t : tag.getList(key, net.minecraft.nbt.Tag.TAG_STRING)) {
            ResourceLocation id = ResourceLocation.tryParse(t.getAsString());
            if (id != null && allowed.size() < MAX_ALLOWED) allowed.add(id);
        }
    }

    /** Un proyectil de fuera choca contra la cúpula en {@code point}: onda, sonido y menos integridad. */
    public void absorb(ServerLevel sl, double amount, Vec3 point) {
        if (!active) return;
        Vec3 rel = point.subtract(Vec3.atCenterOf(worldPosition));
        hitX = (float) rel.x;
        hitY = (float) rel.y;
        hitZ = (float) rel.z;
        if (sl.getGameTime() - lastHitSound >= HIT_SOUND_GAP) {
            lastHitSound = sl.getGameTime();
            // En el punto del golpe y desde el servidor: lo oyen los que estén cerca de ESE lado de la cúpula.
            sl.playSound(null, point.x, point.y, point.z, SoundEvents.SHIELD_BLOCK, SoundSource.BLOCKS, 1.0f, 1.5f);
        }
        absorb(sl, amount);
    }

    /** Resta integridad sin punto de impacto. */
    public void absorb(ServerLevel sl, double amount) {
        if (!active) return;
        lastHit = sl.getGameTime();
        integrity -= (int) Math.ceil(Math.max(1.0, amount));
        if (integrity <= 0) {
            integrity = 0;
            downTicks = DOWN_TICKS;
            setActive(sl, false);
            signalChanged();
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
        tag.putBoolean("SyncClosed", closed);
        tag.putInt("SyncProtect", protections);
        tag.put("SyncAllowed", allowedTag());
        tag.putLong("SyncShowUntil", showUntil);
        tag.putLong("SyncLastHit", lastHit);
        tag.putFloat("SyncHitX", hitX);
        tag.putFloat("SyncHitY", hitY);
        tag.putFloat("SyncHitZ", hitZ);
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
        closed = tag.getBoolean("SyncClosed");
        protections = tag.getInt("SyncProtect");
        readAllowed(tag, "SyncAllowed");
        showUntil = tag.getLong("SyncShowUntil");
        lastHit = tag.getLong("SyncLastHit");
        hitX = tag.getFloat("SyncHitX");
        hitY = tag.getFloat("SyncHitY");
        hitZ = tag.getFloat("SyncHitZ");
    }

    // Lectura de cliente para el render.
    public int clientRadius() { return clientRadius; }
    public float clientIntegrityFraction() { return clientMax <= 0 ? 0f : Math.max(0, integrity) / (float) clientMax; }
    public int clientTier() { return clientTier; }
    public long showUntil() { return showUntil; }
    public long lastHit() { return lastHit; }
    public Vec3 hitOffset() { return new Vec3(hitX, hitY, hitZ); }

    // ── Persistencia y menú ──────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        integrity = tag.contains("Integrity") ? tag.getInt("Integrity") : -1;
        downTicks = tag.getInt("DownTicks");
        mode = tag.getInt("Mode");
        closed = tag.getBoolean("Closed");
        protections = tag.contains("Protections") ? tag.getInt("Protections") : Protection.ALL;
        placedAt = tag.getLong("PlacedAt");
        readAllowed(tag, "Allowed");
        radiusCut = Math.max(0, Math.min(MAX_CUT, tag.getInt("RadiusCut")));
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Integrity", integrity);
        tag.putInt("DownTicks", downTicks);
        tag.putInt("Mode", mode);
        tag.putBoolean("Closed", closed);
        tag.putInt("Protections", protections);
        tag.putLong("PlacedAt", placedAt);
        tag.put("Allowed", allowedTag());
        tag.putInt("RadiusCut", radiusCut);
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
