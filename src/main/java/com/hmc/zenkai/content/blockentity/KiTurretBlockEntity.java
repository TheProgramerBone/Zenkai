package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.client.gui.menu.KiTurretMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.forms.PeakForm;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.machine.TurretCredit;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.machine.HostileTargets;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModParticles;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.world.entity.Mob;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
 * disparo). Una ranura de lente de Namek decide el daño del disparo: como mínimo 6/12/24/18 (Base/Super/Divina/Legendaria) y,
 * si es más, su parte del Blast de tamaño 1 del dueño en su mejor forma (3/5/7/6 %); las dos listas en ServerConfig.
 *
 * Cada segundo (menos con mejoras de velocidad) busca el hostil más cercano (HostileTargets) a {@link #RANGE} bloques
 * con línea de tiro y le lanza un BLAST sin dueño marcado como disparo de máquina: de lleno o con el área solo daña a lo
 * que ella atacaría, nunca a jugadores, mascotas, aldeanos ni animales (KiProjectileEntity.machineMayHit). Solo trabaja con su chunk cargado (es el tick del
 * block entity): una torreta en un chunk sin cargar no dispara ni gasta.
 *
 * Cabezal giratorio (§3.8, 2026-12-08): el cliente lo pinta con {@code KiTurretRenderer}. El servidor solo le cuenta a
 * quién apunta (id de entidad en el tag de sincronización, UN paquete al cambiar de objetivo, nunca por tick) y cada
 * disparo (evento de bloque {@link #EVENT_RECOIL}, para el retroceso). El giro y la interpolación son del cliente.
 */
public class KiTurretBlockEntity extends KiMachineBlockEntity {

    /** Ranura de la lente, tras las cinco de mejora de la base. */
    public static final int SLOT_LENS = UPGRADE_SLOTS;
    // Módulo de torreta y sus mejoras (segunda pantalla): sin el Módulo, las mejoras puestas no hacen nada.
    public static final int SLOT_MODULE = SLOT_LENS + 1, SLOT_RANGE = SLOT_MODULE + 1, SLOT_COLLECTOR = SLOT_RANGE + 1,
            SLOT_LOOT_STORAGE = SLOT_COLLECTOR + 1, SLOT_CRIT = SLOT_LOOT_STORAGE + 1, SLOT_LOOTING = SLOT_CRIT + 1,
            SLOT_LENS_EFFECT = SLOT_LOOTING + 1, SLOT_MULTISHOT = SLOT_LENS_EFFECT + 1;
    /** Almacén de botín: tres filas de nueve; sin mejora de almacenamiento solo la primera. */
    public static final int LOOT_FIRST = SLOT_MULTISHOT + 1, LOOT_ROW = 9, LOOT_SLOTS = 3 * LOOT_ROW;
    public static final int SLOTS = LOOT_FIRST + LOOT_SLOTS;

    /** Alcance extra por mejora, crítico por mejora, su multiplicador y tope de XP guardada: constantes de diseño. */
    public static final int RANGE_PER_UPGRADE = 8, MAX_STORED_XP = 100_000, STUN_TICKS = 10;
    public static final double CRIT_PER_UPGRADE = 0.05, CRIT_MULT = 1.5, KNOCKBACK = 0.9;

    public static final int TARGET_HOSTILE = 0, TARGET_DEFEND = 1;
    public static final int PRIORITY_NEAREST = 0, PRIORITY_STRONGEST = 1, PRIORITY_WEAKEST = 2;
    public static final int REDSTONE_IGNORE = 0, REDSTONE_WITH_SIGNAL = 1, REDSTONE_WITHOUT_SIGNAL = 2;

    /** El ítem de cada ranura del Módulo. */
    private static net.minecraft.world.item.Item moduleItem(int slot) {
        return (slot == SLOT_MODULE ? ModItems.TURRET_MODULE : slot == SLOT_RANGE ? ModItems.TURRET_RANGE_UPGRADE
                : slot == SLOT_COLLECTOR ? ModItems.TURRET_COLLECTOR_UPGRADE : slot == SLOT_LOOT_STORAGE ? ModItems.TURRET_STORAGE_UPGRADE
                : slot == SLOT_CRIT ? ModItems.TURRET_CRIT_UPGRADE : slot == SLOT_LOOTING ? ModItems.TURRET_LOOTING_UPGRADE
                : slot == SLOT_LENS_EFFECT ? ModItems.TURRET_LENS_EFFECT_UPGRADE : ModItems.TURRET_MULTISHOT_UPGRADE).get();
    }

    private static boolean keeps(int slot, ItemStack stack) {
        return slot >= LOOT_FIRST || validFor(slot, stack);
    }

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

    /** Distancia a la que la torreta relee el poder de su dueño (bloques). */
    public static final double OWNER_READ_RANGE = 64;

    /** Daño de un disparo: el suelo de la lente o su parte del ki de tamaño 1 del dueño (sin el recorte por cargas del Blast), lo que sea mayor. */
    public static double shotDamage(int tier, double ownerPower) {
        return Math.max(ServerConfig.turretDamage(tier), ownerDamage(tier, ownerPower));
    }

    /** La parte que pone el dueño, sin contar el mínimo de la lente (la pantalla la enseña aparte). */
    public static double ownerDamage(int tier, double ownerPower) {
        return ownerPower <= 0 ? 0 : ServerConfig.turretPowerShare(tier)
                * KiCombatServer.baseDamage(ownerPower, 1);
    }

    /** Poder de Ki a partir del cual el dueño supera el mínimo de la lente (0 si nunca). */
    public static double powerToBeatFloor(int tier) {
        double perPoint = ownerDamage(tier, 1.0);
        return perPoint <= 0 ? 0 : ServerConfig.turretDamage(tier) / perPoint;
    }

    public static boolean validFor(int slot, ItemStack stack) {
        if (slot < UPGRADE_SLOTS) return upgradeValid(slot, stack);
        if (slot == SLOT_LENS) return NamekLensItem.tierOf(stack) != null;
        // El almacén de botín solo lo llena la propia torreta.
        return slot < LOOT_FIRST && stack.is(moduleItem(slot));
    }

    public static int slotLimit(int slot) {
        if (slot < UPGRADE_SLOTS) return upgradeLimit(slot);
        if (slot >= LOOT_FIRST) return 64;
        if (slot == SLOT_RANGE || slot == SLOT_LOOT_STORAGE) return 2;
        if (slot == SLOT_CRIT) return 4;
        return slot == SLOT_LOOTING ? 3 : 1;
    }

    private int cooldown;
    private int targetMode = TARGET_HOSTILE, priority = PRIORITY_NEAREST, redstoneMode = REDSTONE_IGNORE;
    private int storedXp;
    private boolean firing;
    /** Hostiles a tiro en la última búsqueda (para la pantalla). */
    private int targetsInRange;
    private int shots;
    /** Última lectura del poder de ki del dueño: se conserva cuando se aleja o se desconecta. */
    private double ownerPower;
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
                case KiTurretMenu.D_FLAGS -> (firing ? KiTurretMenu.F_FIRING : 0) | (offByRedstone() ? KiTurretMenu.F_REDSTONE_OFF : 0);
                case KiTurretMenu.D_RANGE -> range();
                case KiTurretMenu.D_SETTINGS -> targetMode | (priority << 2) | (redstoneMode << 4);
                case KiTurretMenu.D_XP_LO -> storedXp & 0xFFFF;
                case KiTurretMenu.D_XP_HI -> (storedXp >>> 16) & 0xFFFF;
                case KiTurretMenu.D_TIER -> tier();
                case KiTurretMenu.D_TARGETS -> targetsInRange;
                case KiTurretMenu.D_INTERVAL -> interval();
                case KiTurretMenu.D_SHOTS -> shots & 0xFFFF;
                case KiTurretMenu.D_DAMAGE_LO -> damageData() & 0xFFFF;
                case KiTurretMenu.D_DAMAGE_HI -> (damageData() >>> 16) & 0xFFFF;
                case KiTurretMenu.D_POWER_LO -> powerData() & 0xFFFF;
                case KiTurretMenu.D_POWER_HI -> (powerData() >>> 16) & 0xFFFF;
                default -> sharedData(i);
            };
        }
        @Override public void set(int i, int v) { }
        @Override public int getCount() { return KiTurretMenu.DATA_SLOTS; }
    };

    public KiTurretBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.KI_TURRET.get(), pos, state, WORKSHOP_LIMITS, SLOTS, KiTurretBlockEntity::validFor,
                KiTurretBlockEntity::keeps, KiTurretBlockEntity::slotLimit);
    }

    public ContainerData containerData() { return data; }

    /** Tier de la lente puesta (0..3) o -1 sin lente. */
    public int tier() {
        KiEnergyType t = NamekLensItem.tierOf(items.getStackInSlot(SLOT_LENS));
        return t == null ? -1 : t.ordinal();
    }

    // ── Módulo de torreta ────────────────────────────────────────────────────

    public boolean hasModule() { return !items.getStackInSlot(SLOT_MODULE).isEmpty(); }

    /** Cuántas hay puestas de una mejora del Módulo (0 sin Módulo). */
    public int moduleCount(int slot) {
        return hasModule() ? Math.min(slotLimit(slot), items.getStackInSlot(slot).getCount()) : 0;
    }

    public int range() { return RANGE + moduleCount(SLOT_RANGE) * RANGE_PER_UPGRADE; }
    public double critChance() { return moduleCount(SLOT_CRIT) * CRIT_PER_UPGRADE; }
    public boolean collects() { return moduleCount(SLOT_COLLECTOR) > 0; }
    public int lootingLevel() { return moduleCount(SLOT_LOOTING); }
    /** Huecos de botín abiertos: una fila más por cada mejora de almacenamiento. */
    public int lootCapacity() { return LOOT_ROW * (1 + moduleCount(SLOT_LOOT_STORAGE)); }

    public int targetMode() { return hasModule() ? targetMode : TARGET_HOSTILE; }
    public int priority() { return hasModule() ? priority : PRIORITY_NEAREST; }
    public int redstoneMode() { return hasModule() ? redstoneMode : REDSTONE_IGNORE; }

    public void cycleTargetMode() { targetMode = (targetMode + 1) % 2; setChanged(); }
    public void cyclePriority() { priority = (priority + 1) % 3; setChanged(); }
    public void cycleRedstone() { redstoneMode = (redstoneMode + 1) % 3; setChanged(); }

    public boolean offByRedstone() {
        int m = redstoneMode();
        if (m == REDSTONE_IGNORE || level == null) return false;
        return level.hasNeighborSignal(worldPosition) != (m == REDSTONE_WITH_SIGNAL);
    }

    public int storedXp() { return storedXp; }

    public void storeXp(int amount) {
        if (amount <= 0) return;
        storedXp = (int) Math.min(MAX_STORED_XP, (long) storedXp + amount);
        setChanged();
    }

    /** Entrega la XP guardada al dueño (o a quien tenga acceso si no hay dueño). */
    public void claimXp(Player p) {
        if (storedXp <= 0 || (machineLock().hasOwner() && !machineLock().isOwner(p))) return;
        p.giveExperiencePoints(storedXp);
        storedXp = 0;
        setChanged();
    }

    /** Guarda lo que quepa de {@code stack} en el almacén y devuelve el sobrante. */
    public ItemStack storeLoot(ItemStack stack) {
        ItemStack left = stack.copy();
        for (int pass = 0; pass < 2 && !left.isEmpty(); pass++) {
            for (int i = LOOT_FIRST; i < LOOT_FIRST + lootCapacity() && !left.isEmpty(); i++) {
                ItemStack cur = items.getStackInSlot(i);
                if (pass == 0) {   // primero completar pilas
                    if (cur.isEmpty() || !ItemStack.isSameItemSameComponents(cur, left)) continue;
                    int n = Math.min(left.getCount(), cur.getMaxStackSize() - cur.getCount());
                    if (n <= 0) continue;
                    items.setStackInSlot(i, cur.copyWithCount(cur.getCount() + n));
                    left.shrink(n);
                } else if (cur.isEmpty()) {
                    items.setStackInSlot(i, left.split(left.getMaxStackSize()));
                }
            }
        }
        return left;
    }

    @Override
    protected com.hmc.zenkai.feature.sideconfig.PortSpec portSpec() { return com.hmc.zenkai.feature.sideconfig.PortSpec.TURRET; }

    @Override
    public boolean portFaces3d() { return true; }

    /** Solo cliente: llega en la etiqueta de sincronía (el inventario no viaja). */
    private boolean clientLootPort;
    /** Solo servidor: lo último que se contó a los clientes. */
    private boolean sentLootPort;

    /**
     * ¿Hay algo que sacar por un puerto de ítems? Con el recolector puesto, o con botín guardado (quitarlo no debe dejar
     * el botín encerrado).
     */
    private boolean lootPort() {
        if (level != null && level.isClientSide) return clientLootPort;
        if (collects()) return true;
        for (int i = LOOT_FIRST; i < LOOT_FIRST + LOOT_SLOTS; i++) if (!items.getStackInSlot(i).isEmpty()) return true;
        return false;
    }

    @Override
    public java.util.List<com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel> sideChannels() {
        var all = super.sideChannels();
        if (lootPort()) return all;
        return all.stream().filter(c -> c != com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel.ITEMS).toList();
    }

    @Override
    public net.neoforged.neoforge.items.IItemHandler fullItems() { return lootHandler(); }

    /** Salida para tuberías y tolvas: solo se SACA, y solo del almacén de botín. */
    public net.neoforged.neoforge.items.IItemHandler lootHandler() {
        return new net.neoforged.neoforge.items.wrapper.RangedWrapper(items, LOOT_FIRST, SLOTS) {
            @Override public @NotNull ItemStack insertItem(int slot, @NotNull ItemStack stack, boolean simulate) { return stack; }
            @Override public boolean isItemValid(int slot, @NotNull ItemStack stack) { return false; }
        };
    }

    /** Señal del comparador: cuánto fluido queda. */
    public int comparatorSignal() {
        int amount = tank.getFluidAmount();
        return amount <= 0 ? 0 : 1 + (int) (14L * amount / Math.max(1, tank.getCapacity()));
    }

    /** Daño del disparo con lo que hay puesto ahora (0 sin lente). */
    public double currentDamage() {
        return tier() < 0 ? 0 : shotDamage(tier(), ownerPower);
    }

    /** El poder leído del dueño, entero, para el desglose de la pantalla. */
    private int powerData() {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(ownerPower));
    }

    /** El daño en décimas, para la pantalla. */
    private int damageData() {
        return (int) Math.min(Integer.MAX_VALUE, Math.round(currentDamage() * 10));
    }

    /**
     * El poder de ki que la torreta le reconoce a un jugador: al 100 % de Ki Control, sin pesas y con la mejor forma que
     * tiene desbloqueada ({@link PeakForm}), lleve lo que lleve. Antes era el del momento y suprimirse o ponerse pesas
     * cerca dejaba la base a medio gas (decisión del usuario, 2026-12-08).
     */
    public static double peakKiPower(Player p) {
        var stats = ZenkaiStats.of(p);
        if (stats instanceof PlayerStatsAttachment att) return att.computeKiPowerWithStatMultiplier(1.0 + PeakForm.statPercent(p));
        return stats == null ? 0 : stats.computeKiPowerFinal();
    }

    /** Relee el poder del dueño si está cerca, en esta dimensión. */
    public void refreshOwnerPower(ServerLevel sl) {
        Player p = TurretCredit.online(sl, machineLock().owner());
        if (p == null || p.level() != sl || p.distanceToSqr(Vec3.atCenterOf(worldPosition)) > OWNER_READ_RANGE * OWNER_READ_RANGE) return;
        double now = peakKiPower(p);
        if (now == ownerPower) return;
        ownerPower = now;
        setChanged();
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
        // La pestaña de puertos del cliente enseña «Ítems» solo cuando hay botín que sacar.
        boolean loot = be.lootPort();
        if (loot != be.sentLootPort) {
            be.sentLootPort = loot;
            level.sendBlockUpdated(pos, be.getBlockState(), be.getBlockState(), 2);
        }
    }

    private void tickTurret(ServerLevel sl) {
        if (sl.getGameTime() % 20 == 0) refreshOwnerPower(sl);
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

    /** ¿Entra en el modo de objetivo? Hostiles siempre; en «defender», además lo que esté atacando al dueño o a su party. */
    private boolean wants(ServerLevel sl, LivingEntity e) {
        if (HostileTargets.isHostile(e)) return true;
        if (targetMode() != TARGET_DEFEND || !e.isAlive() || KiProjectileEntity.isFriendly(e)) return false;
        if (!(e instanceof Mob mob) || !(mob.getTarget() instanceof Player victim)) return false;
        java.util.UUID owner = machineLock().owner();
        if (owner == null) return false;
        if (owner.equals(victim.getUUID())) return true;
        PartyManager.Party party = PartyManager.get(sl.getServer()).partyOf(owner);
        return party != null && party.members.contains(victim.getUUID());
    }

    /** Lo que hay a tiro, ya ordenado por la prioridad elegida. Actualiza {@link #targetsInRange}. */
    private List<LivingEntity> findTargets(ServerLevel sl) {
        Vec3 from = muzzle();
        int range = range();
        List<LivingEntity> found = new ArrayList<>();
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, new AABB(worldPosition).inflate(range),
                candidate -> wants(sl, candidate))) {
            if (e.getBoundingBox().getCenter().distanceToSqr(from) > range * range || !clearShot(sl, from, e)) continue;
            found.add(e);
        }
        targetsInRange = found.size();
        Comparator<LivingEntity> near = Comparator.comparingDouble(e -> e.getBoundingBox().getCenter().distanceToSqr(from));
        found.sort(switch (priority()) {
            case PRIORITY_STRONGEST -> Comparator.<LivingEntity>comparingDouble(KiTurretBlockEntity::strength).reversed().thenComparing(near);
            case PRIORITY_WEAKEST -> Comparator.<LivingEntity>comparingDouble(LivingEntity::getHealth).thenComparing(near);
            default -> near;
        });
        return found;
    }

    /** «El más fuerte»: su PL si tiene stats de Zenkai; si no, el que sale de su vida máxima (como la recompensa de TP). */
    private static double strength(LivingEntity e) {
        var stats = ZenkaiStats.of(e);
        return stats != null ? PowerLevel.compute(stats) : e.getMaxHealth() * ServerConfig.vanillaPowerLevelFactor();
    }

    /** El primer objetivo a tiro según la prioridad, o null. */
    @Nullable
    public LivingEntity findTarget(ServerLevel sl) {
        List<LivingEntity> found = findTargets(sl);
        return found.isEmpty() ? null : found.getFirst();
    }

    /**
     * Un disparo si hay con qué y a quién (gametests y tick): cobra fluido y FE y lanza el proyectil. Null si no disparó.
     */
    @Nullable
    public KiProjectileEntity tryShoot(ServerLevel sl) {
        MachineStatus why = blocker();
        if (why != null) { status = why; targetsInRange = 0; return null; }
        if (offByRedstone()) { status = MachineStatus.IDLE; targetsInRange = 0; return null; }
        List<LivingEntity> targets = findTargets(sl);
        if (targets.isEmpty()) { status = MachineStatus.IDLE; return null; }
        LivingEntity target = targets.getFirst();
        refreshOwnerPower(sl);
        KiProjectileEntity proj = fire(sl, target);
        // Disparo múltiple: un segundo disparo a OTRO objetivo, pagando otra vez fluido y FE.
        if (moduleCount(SLOT_MULTISHOT) > 0 && targets.size() > 1 && blocker() == null) fire(sl, targets.get(1));

        syncTarget(target.getId());
        sl.blockEvent(worldPosition, getBlockState().getBlock(), EVENT_RECOIL, 0);
        status = MachineStatus.WORKING;
        telemetry.completed(sl.getGameTime());
        setChanged();
        return proj;
    }

    /** Lanza un proyectil a {@code target} y lo cobra. */
    private KiProjectileEntity fire(ServerLevel sl, LivingEntity target) {

        Vec3 from = muzzle();
        Vec3 dir = target.getBoundingBox().getCenter().subtract(from).normalize();
        KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
        // Color del disparo = el de la lente (§3.8): antes era un cian fijo que no decía qué lente había.
        double damage = currentDamage();
        if (sl.random.nextDouble() < critChance()) damage *= CRIT_MULT;
        // Vida de 60 ticks: de sobra para el alcance con dos mejoras (32 bloques).
        proj.configure(null, KiTechniqueType.BLAST, KiEnergyType.byOrdinal(tier()).lensRgb(), 1, damage, 60, TechniqueEffect.NONE);
        proj.setMachineSource(worldPosition);
        proj.setMachineTargets(e -> wants(sl, e));
        // Efecto según el FLUIDO que gasta: Súper aturde un instante, Divino perfora, Legendario empuja.
        if (moduleCount(SLOT_LENS_EFFECT) > 0) proj.setMachineFluidEffect(tankType());
        proj.setRefPower(ownerPower);
        proj.setMachineCredit(machineLock().owner());
        proj.markMachineShot(tier() == KiEnergyType.LEGENDARY.ordinal() ? LEGENDARY_AREA : 1.0);
        Vec3 spawn = from.add(dir.scale(0.75));
        proj.setPos(spawn.x, spawn.y, spawn.z);
        proj.setDeltaMovement(dir.scale(KiTechniqueType.BLAST.speed()));
        sl.addFreshEntity(proj);
        sl.playSound(null, from.x, from.y, from.z, ModSounds.KI_ATTACK_RELEASE_1.get(), SoundSource.BLOCKS, 0.35f, 1.5f);
        // Fogonazo en la boca, del color de la lente.
        int rgb = KiEnergyType.byOrdinal(tier()).lensRgb();
        sl.sendParticles(ModParticles.impact(rgb, 0.45f), spawn.x, spawn.y, spawn.z, 1, 0, 0, 0, 0);
        sl.sendParticles(ModParticles.spark(rgb, 0.6f), spawn.x, spawn.y, spawn.z, 3, 0.08, 0.08, 0.08, 0.1);

        pay(fePerShot(), fluidCost(MB_PER_SHOT));
        shots++;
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
        tag.putBoolean("LootPort", lootPort());
        return tag;
    }

    @Override
    public @Nullable net.minecraft.network.protocol.Packet<net.minecraft.network.protocol.game.ClientGamePacketListener> getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void handleUpdateTag(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        targetId = tag.contains("SyncTarget") ? tag.getInt("SyncTarget") : -1;
        clientLootPort = tag.getBoolean("LootPort");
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
        ownerPower = tag.getDouble("OwnerPower");
        targetMode = tag.getInt("TargetMode");
        priority = tag.getInt("Priority");
        redstoneMode = tag.getInt("RedstoneMode");
        storedXp = tag.getInt("StoredXp");
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        super.saveAdditional(tag, reg);
        tag.putInt("Shots", shots);
        tag.putDouble("OwnerPower", ownerPower);
        tag.putInt("TargetMode", targetMode);
        tag.putInt("Priority", priority);
        tag.putInt("RedstoneMode", redstoneMode);
        tag.putInt("StoredXp", storedXp);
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
