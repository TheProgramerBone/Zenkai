package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.KiTurretMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.machine.HostileTargets;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Torreta de ki (0.7.2; cifras aprobadas por el usuario el 2026-12-07). Sobre {@link KiMachineBlockEntity}: tanque de
 * fluido de Ki (con la tolerancia de siempre), FE y las cinco mejoras (velocidad = cadencia, eficiencia = menos mB por
 * disparo). Una ranura de lente de Namek decide el daño del disparo: 6/12/20/28 (Base/Super/Divina/Legendaria, ServerConfig).
 *
 * Cada segundo (menos con mejoras de velocidad) busca el hostil más cercano (HostileTargets) a {@link #RANGE} bloques
 * con línea de tiro y le lanza un BLAST sin dueño marcado como disparo de máquina: nunca daña a jugadores ni mascotas,
 * ni de lleno ni con el área (KiProjectileEntity.markMachineShot). Solo trabaja con su chunk cargado (es el tick del
 * block entity): una torreta en un chunk sin cargar no dispara ni gasta.
 *
 * Cabezal giratorio (§3.8, 2026-12-08): el cliente lo pinta con {@code KiTurretRenderer}. El servidor solo le cuenta a
 * quién apunta (id de entidad en el tag de sincronización, UN paquete al cambiar de objetivo, nunca por tick) y cada
 * disparo (evento de bloque {@link #EVENT_RECOIL}, para el retroceso). El giro y la interpolación son del cliente.
 */
public class KiTurretBlockEntity extends KiMachineBlockEntity {

    /** Ranura de la lente, tras las cinco de mejora de la base. */
    public static final int SLOT_LENS = UPGRADE_SLOTS;
    public static final int SLOTS = SLOT_LENS + 1;

    /** Tope de alcance (bloques). Constante: es lo que cuesta buscar objetivos, no balance. */
    public static final int RANGE = 16;
    /** Ticks entre disparos sin mejoras; el mínimo con velocidad al tope. */
    public static final int BASE_INTERVAL = 20, MIN_INTERVAL = 5;
    /** Sin objetivo, cada cuánto vuelve a mirar. */
    private static final int SEARCH_INTERVAL = 10;
    /** Coste por disparo (el fluido se rebaja con eficiencia). */
    public static final int MB_PER_SHOT = 25;
    /**
     * FE por disparo según la lente (base, súper, divina, legendaria), tabla de §3.8 aprobada el 2026-12-08: constante de
     * diseño, no opción. La Legendaria cuesta como la Divina («igual pero distinta»): menos daño, más área.
     */
    private static final int[] FE_PER_SHOT = { 100, 200, 300, 300 };
    /** Área de la explosión de la Legendaria (la fuerza bruta de su escalón): ×1,5. */
    public static final double LEGENDARY_AREA = 1.5;

    /** FE de un disparo con la lente del tier (sin lente: la de la Base, para el aviso de energía). */
    public static int fePerShot(int tier) { return FE_PER_SHOT[Math.max(0, Math.min(FE_PER_SHOT.length - 1, tier))]; }

    public int fePerShot() { return fePerShot(tier()); }
    /** Evento de bloque de un disparo (retroceso del cabezal en el cliente). */
    public static final int EVENT_RECOIL = 1;
    /** Altura de los cañones (centro del cabezal del modelo, y = 11 de 16). La comparte el renderer. */
    public static final double MUZZLE_Y = 11.0 / 16.0;

    public static boolean validFor(int slot, ItemStack stack) {
        if (slot < UPGRADE_SLOTS) return upgradeValid(slot, stack);
        return slot == SLOT_LENS && NamekLensItem.tierOf(stack) != null;
    }

    public static int slotLimit(int slot) {
        if (slot < UPGRADE_SLOTS) return upgradeLimit(slot);
        return 1;
    }

    private int cooldown;
    private boolean firing;
    /** Hostiles a tiro en la última búsqueda (para la pantalla). */
    private int targetsInRange;
    private int shots;
    /** Objetivo actual (id de entidad, -1 = ninguno): en el servidor, el último sincronizado; en el cliente, el recibido. */
    private int targetId = -1;
    /** Cliente: tick del mundo del último disparo, para el retroceso. */
    private long recoilTick = Long.MIN_VALUE / 2;
    /** Cliente: ángulos actuales del cabezal (grados) y el instante del último fotograma; los mueve el renderer. */
    public float renderYaw = Float.NaN, renderPitch;
    public long renderNanos;

    private final ContainerData data = new ContainerData() {
        @Override
        public int get(int i) {
            return switch (i) {
                case KiTurretMenu.D_FLAGS -> firing ? KiTurretMenu.F_FIRING : 0;
                case KiTurretMenu.D_TIER -> tier();
                case KiTurretMenu.D_TARGETS -> targetsInRange;
                case KiTurretMenu.D_INTERVAL -> interval();
                case KiTurretMenu.D_SHOTS -> shots & 0xFFFF;
                default -> sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return KiTurretMenu.DATA_SLOTS; }
    };

    public KiTurretBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KI_TURRET.get(), pos, state, WORKSHOP_LIMITS, SLOTS, KiTurretBlockEntity::validFor,
                KiTurretBlockEntity::validFor, KiTurretBlockEntity::slotLimit);
    }

    public ContainerData containerData() { return data; }

    /** Tier de la lente puesta (0..3) o -1 sin lente. */
    public int tier() {
        KiEnergyType t = NamekLensItem.tierOf(items.getStackInSlot(SLOT_LENS));
        return t == null ? -1 : t.ordinal();
    }

    public int interval() {
        return Math.max(MIN_INTERVAL, BASE_INTERVAL / speedStep());
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    public static void serverTick(Level level, BlockPos pos, BlockState state, KiTurretBlockEntity be) {
        be.tickShared(level, pos);
        if (level instanceof ServerLevel sl) be.tickTurret(sl);
        setLit(level, pos, state, be.firing);
        com.hmc.zenkai.content.block.LensLook.apply(level, pos, be.tier());
        com.hmc.zenkai.feature.telemetry.MachineTelemetry.tick(level, pos, be);
    }

    private void tickTurret(ServerLevel sl) {
        if (cooldown > 0) { cooldown--; return; }
        firing = false;
        KiProjectileEntity shot = tryShoot(sl);
        cooldown = shot != null ? interval() : SEARCH_INTERVAL;
        firing = shot != null;
        if (shot == null) syncTarget(-1);
    }

    /** Manda el objetivo al cliente solo si cambia (un paquete por cambio). */
    private void syncTarget(int id) {
        if (id == targetId || level == null) return;
        targetId = id;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 2);
    }

    /** Por qué no puede disparar ahora (también rellena {@link #status}); null si tiene con qué. */
    @Nullable
    private MachineStatus blocker() {
        if (tier() < 0) return MachineStatus.BLOCKED;
        KiEnergyType t = tankType();
        if (t == null || tank.getFluidAmount() < fluidCost(MB_PER_SHOT)) return MachineStatus.NO_FLUID;
        if (!tolerates(t)) return MachineStatus.BLOCKED;
        if (energy.get() < fePerShot()) return MachineStatus.NO_ENERGY;
        return null;
    }

    /** Punto de salida: el centro del cabezal, sobre la base. */
    private Vec3 muzzle() {
        return Vec3.atBottomCenterOf(worldPosition).add(0, MUZZLE_Y, 0);
    }

    /** ¿Se ve el centro de {@code e} desde la boca sin bloques en medio (sin contar la propia torreta)? */
    private boolean clearShot(ServerLevel sl, Vec3 from, LivingEntity e) {
        Vec3 to = e.getBoundingBox().getCenter();
        Vec3 start = from.add(to.subtract(from).normalize().scale(0.75));
        HitResult hit = sl.clip(new ClipContext(start, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS;
    }

    /** El hostil más cercano a tiro, o null. Actualiza {@link #targetsInRange}. */
    @Nullable
    public LivingEntity findTarget(ServerLevel sl) {
        Vec3 from = muzzle();
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        int count = 0;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(RANGE),
                HostileTargets::isHostile)) {
            double d = e.getBoundingBox().getCenter().distanceToSqr(from);
            if (d > RANGE * RANGE || !clearShot(sl, from, e)) continue;
            count++;
            if (d < bestD) { bestD = d; best = e; }
        }
        targetsInRange = count;
        return best;
    }

    /**
     * Un disparo si hay con qué y a quién (gametests y tick): cobra fluido y FE y lanza el proyectil. Null si no disparó.
     */
    @Nullable
    public KiProjectileEntity tryShoot(ServerLevel sl) {
        MachineStatus why = blocker();
        if (why != null) { status = why; targetsInRange = 0; return null; }
        LivingEntity target = findTarget(sl);
        if (target == null) { status = MachineStatus.IDLE; return null; }

        Vec3 from = muzzle();
        Vec3 dir = target.getBoundingBox().getCenter().subtract(from).normalize();
        KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
        // Color del disparo = el de la lente (§3.8): antes era un cian fijo que no decía qué lente había.
        proj.configure(null, KiTechniqueType.BLAST, KiEnergyType.byOrdinal(tier()).lensRgb(), 1, ServerConfig.turretDamage(tier()), 40, TechniqueEffect.NONE);
        proj.markMachineShot(tier() == KiEnergyType.LEGENDARY.ordinal() ? LEGENDARY_AREA : 1.0);
        Vec3 spawn = from.add(dir.scale(0.75));
        proj.setPos(spawn.x, spawn.y, spawn.z);
        proj.setDeltaMovement(dir.scale(KiTechniqueType.BLAST.speed()));
        sl.addFreshEntity(proj);
        sl.playSound(null, from.x, from.y, from.z, SoundEvents.BLAZE_SHOOT, SoundSource.BLOCKS, 0.5f, 1.6f);

        pay(fePerShot(), fluidCost(MB_PER_SHOT));
        syncTarget(target.getId());
        sl.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_RECOIL, 0);
        shots++;
        status = MachineStatus.WORKING;
        telemetry.completed(sl.getGameTime());
        setChanged();
        return proj;
    }

    // ── Cliente: objetivo y retroceso ────────────────────────────────────────

    /** Cliente: id de la entidad a la que apunta, o -1. */
    public int clientTarget() { return targetId; }

    /** Cliente: ticks desde el último disparo (para el retroceso). */
    public long ticksSinceShot(long gameTime) { return gameTime - recoilTick; }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == EVENT_RECOIL) {
            if (level != null && level.isClientSide) recoilTick = level.getGameTime();
            return true;
        }
        return super.triggerEvent(id, param);
    }

    /**
     * Solo el objetivo viaja al cliente: el tag de sincronización NO lleva el inventario, y {@link #handleUpdateTag}/
     * {@link #onDataPacket} leen únicamente {@code SyncTarget} (el loadAdditional por defecto vaciaría las ranuras del
     * cliente con un tag sin «Items», como ya se vio en la barrera).
     */
    @Override
    public @NotNull CompoundTag getUpdateTag(HolderLookup.@NotNull Provider reg) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("SyncTarget", targetId);
        return tag;
    }

    @Override
    public @Nullable net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        targetId = tag.contains("SyncTarget") ? tag.getInt("SyncTarget") : -1;
    }

    @Override
    public void onDataPacket(@NotNull net.minecraft.network.Connection net,
                             @NotNull net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket pkt,
                             HolderLookup.@NotNull Provider reg) {
        handleUpdateTag(pkt.getTag(), reg);
    }

    // ── Persistencia y menú ──────────────────────────────────────────────────

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.loadAdditional(tag, reg);
        shots = tag.getInt("Shots");
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Shots", shots);
    }

    @Override
    public @NotNull Component getDisplayName() {
        return Component.translatable("screen.zenkai.ki_turret.title");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int id, @NotNull Inventory inv, @NotNull Player player) {
        return new KiTurretMenu(id, inv, this);
    }
}
