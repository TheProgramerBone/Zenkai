package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.content.entity.namek.NamekMantaEntity;
import com.hmc.zenkai.feature.capsuleship.ShipCargo;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.portal.DimensionTransition;

import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.feature.capsuleship.CapsuleShipFx;
import com.hmc.zenkai.feature.capsuleship.CapsuleShipTravel;
import com.hmc.zenkai.feature.capsuleship.OpenCapsuleShipPayload;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import com.hmc.zenkai.feature.spacepod.SpacePodTransitPayload;
import com.hmc.zenkai.feature.teleport.DimensionEntryTracker;
import com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.util.TeleportUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Nave comunitaria: fija (no se pilota), sin interior, hasta {@link #CAPACITY} pasajeros que viajan juntos entre planetas.
 * El viaje es por fases sincronizadas; cada cliente saca de ellas animación, partículas, temblor y cámara. El servidor
 * decide quién sube, quién manda y dónde se posa. Guía: mundo/teletransporte.md.
 */
public class CapsuleShipEntity extends Entity implements GeoEntity, GuestCarrier {

    public static final int CAPACITY = 16;

    public enum Phase { IDLE, COUNTDOWN, ASCENT, ARRIVING, DESCENT }

    /** Duran lo mismo que sus clips (tools/gen_nave_grande.py). */
    public static final int COUNTDOWN_TICKS = 100;
    public static final int ASCENT_TICKS = 80;
    private static final int TRANSIT_LEAD_TICKS = 12;
    private static final int ARRIVAL_HEIGHT = 72;
    private static final int SETTLE_TICKS = 30;
    private static final int ARRIVAL_TIMEOUT_TICKS = 200;
    /** La puerta termina de abrirse a los 3 s de posarse; hasta entonces no se baja de la fase de toma de tierra. */
    public static final int TOUCHDOWN_TICKS = 60;
    private static final byte LANDED_EVENT = 100;
    private static final byte LIFTOFF_EVENT = 101;

    private static final EntityDataAccessor<Integer> PHASE =
            SynchedEntityData.defineId(CapsuleShipEntity.class, EntityDataSerializers.INT);
    /** {captain, owner, access, ready[]} para el panel de cada cliente. */
    private static final EntityDataAccessor<CompoundTag> CREW =
            SynchedEntityData.defineId(CapsuleShipEntity.class, EntityDataSerializers.COMPOUND_TAG);

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Nullable private UUID owner;
    private Access access = Access.PARTY;
    private final Set<UUID> ready = new HashSet<>();

    /** Ticks desde el último cambio de fase, en los dos lados. */
    private int phaseTicks;
    /** Solo cliente: ticks desde la toma de tierra, o -1. */
    private int landedTicks = -1;
    /** Servidor: tiempo que la puerta sigue abriéndose tras posarse. */
    private int doorTicks;
    private int settledTicks;
    private double startY;
    @Nullable private SpacePodDestination destination;
    @Nullable private BlockPos landing;
    /** Pasajeros que aún no se han vuelto a sentar en el destino. */
    private final Set<UUID> pending = new LinkedHashSet<>();
    /** Mientras el propio viaje los baja: la regla de «en vuelo no se baja» no se aplica. */
    private boolean releasing;

    /** Solo cliente: nave de mentira que enseña la cápsula colocada (null = nave de verdad). */
    public enum Hologram { FITS, BLOCKED }
    @Nullable private Hologram hologram;

    @Nullable public Hologram hologram() { return hologram; }
    public void setHologram(@Nullable Hologram hologram) { this.hologram = hologram; }

    /** Casco (octógono de 4,5 de apotema en tres cajas con la principal), cuatro patas y la rampa por peldaños. */
    private final CapsuleShipPart[] parts = makeParts();

    private int lerpSteps;
    private double lerpX, lerpY, lerpZ;

    public CapsuleShipEntity(EntityType<? extends CapsuleShipEntity> type, Level level) {
        super(type, level);
        this.noCulling = true;
        this.blocksBuilding = true;
        // Ids seguidos para la nave y sus partes: el cliente los deduce del suyo (ver setId), como el dragón del End.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
        placeParts();
    }

    private static final double HULL_BOTTOM = 2.25, HULL_TOP = 8.25;
    private static final int RAMP_STEPS = 5;
    /** A 45° la esquina de la caja principal detiene al jugador a 5,4 del centro: el umbral llega un poco más allá. */
    private static final double DOORSTEP = 5.5;
    private static final double RAMP_NEAR = 4.45, RAMP_FAR = 7.75;

    private CapsuleShipPart[] makeParts() {
        List<CapsuleShipPart> out = new ArrayList<>();
        double height = HULL_TOP - HULL_BOTTOM;
        out.add(new CapsuleShipPart(this, 0, 0, HULL_BOTTOM, 4.5, 1.87, height, false));
        out.add(new CapsuleShipPart(this, 0, 0, HULL_BOTTOM, 1.87, 4.5, height, false));
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sz = -1; sz <= 1; sz += 2) {
                out.add(new CapsuleShipPart(this, sx * 3.8, sz * 3.8, 0, 0.5, 0.5, 3.1, false));
            }
        }
        // Dos cajas cuadradas por peldaño: a 45° siguen cubriendo el ancho de la rampa.
        double tread = (RAMP_FAR - RAMP_NEAR) / RAMP_STEPS;
        for (int i = 0; i < RAMP_STEPS; i++) {
            double top = HULL_BOTTOM * (RAMP_STEPS - i) / RAMP_STEPS;
            for (int s = -1; s <= 1; s += 2) {
                out.add(new CapsuleShipPart(this, RAMP_NEAR + tread * (i + 0.5), s * 0.5, 0, 0.5, 0.5, top, true));
            }
        }
        return out.toArray(CapsuleShipPart[]::new);
    }

    /** Las partes siguen a la nave; también antes de estar en el mundo, para comprobar si cabe. */
    public void placeParts() {
        for (CapsuleShipPart part : parts) part.follow();
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts == null) return;
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override public boolean isMultipartEntity() { return true; }
    @Override public CapsuleShipPart @NotNull [] getParts() { return parts; }

    /** Cabe si ni la caja principal ni el casco tocan bloques (patas y rampa toleran un suelo irregular). */
    public boolean fits() {
        placeParts();
        if (!level().noCollision(this, getBoundingBox())) return false;
        return level().noCollision(this, parts[0].getBoundingBox()) && level().noCollision(this, parts[1].getBoundingBox());
    }

    /** Bajada del todo: en reposo y con la puerta ya abierta tras posarse. */
    public boolean isRampDown() {
        return phase() == Phase.IDLE && (level().isClientSide() ? landedTicks() < 0 : doorTicks <= 0);
    }

    public void setOwner(@Nullable UUID owner) {
        this.owner = owner;
        syncCrew();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(PHASE, 0);
        builder.define(CREW, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PHASE.equals(key) && level().isClientSide()) {
            phaseTicks = 0;
            if (phase() != Phase.IDLE) landedTicks = -1;
        }
    }

    public Phase phase() {
        return Phase.values()[Math.floorMod(entityData.get(PHASE), Phase.values().length)];
    }

    private void setPhase(Phase phase) {
        entityData.set(PHASE, phase.ordinal());
        phaseTicks = 0;
    }

    public int phaseTicks() { return phaseTicks; }

    public boolean isTravelling() { return phase() != Phase.IDLE; }

    /** Desde el despegue no se puede bajar nadie. */
    public boolean isFlying() { return phase().ordinal() >= Phase.ASCENT.ordinal(); }

    public boolean isReleasing() { return releasing; }

    /** El punto de llegada ya decidido, para quien se desconecte en pleno vuelo. */
    @Nullable public SpacePodDestination destination() { return destination; }
    @Nullable public BlockPos landing() { return landing; }

    public static boolean aboard(Entity e) {
        return e.getVehicle() instanceof CapsuleShipEntity;
    }

    // ── Tripulación ──────────────────────────────────────────────────────────

    public CompoundTag crewData() { return entityData.get(CREW); }

    @Nullable
    public UUID captain() {
        CompoundTag tag = crewData();
        return tag.hasUUID("captain") ? tag.getUUID("captain") : null;
    }

    public boolean isReady(UUID id) {
        for (Tag t : crewData().getList("ready", Tag.TAG_STRING)) {
            if (t.getAsString().equals(id.toString())) return true;
        }
        return false;
    }

    /** Quién puede subir además del dueño, que siempre puede. */
    public enum Access {
        ALL, PARTY, NOBODY;

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        /** Null si no existe: el valor llega del cliente. */
        @Nullable
        public static Access byId(String id) {
            for (Access a : values()) if (a.id().equals(id)) return a;
            return null;
        }
    }

    public Access access() {
        Access a = Access.byId(crewData().getString("access"));
        return a == null ? Access.PARTY : a;
    }

    /** El dueño, también en el cliente. */
    public boolean isOwner(UUID id) {
        CompoundTag tag = crewData();
        return tag.hasUUID("owner") && tag.getUUID("owner").equals(id);
    }

    public List<Player> crew() {
        List<Player> out = new ArrayList<>();
        for (Entity e : getPassengers()) if (e instanceof Player p) out.add(p);
        return out;
    }

    /** El dueño si va a bordo; si no, quien lleva más tiempo dentro. */
    private void syncCrew() {
        if (level().isClientSide()) return;
        List<Player> crew = crew();
        CompoundTag tag = new CompoundTag();
        crew.stream().filter(p -> p.getUUID().equals(owner)).findFirst()
                .or(() -> crew.stream().findFirst())
                .ifPresent(p -> tag.putUUID("captain", p.getUUID()));
        if (owner != null) tag.putUUID("owner", owner);
        tag.putString("access", access.id());
        ListTag list = new ListTag();
        ready.forEach(id -> list.add(StringTag.valueOf(id.toString())));
        tag.put("ready", list);
        entityData.set(CREW, tag);
    }

    /** Sin excepción para creativo: probando en creativo con amigos, «equipo» y «nadie» parecían no hacer nada. */
    public boolean mayBoard(ServerPlayer player) {
        if (access == Access.ALL || owner == null || owner.equals(player.getUUID())) return true;
        if (access == Access.NOBODY) return false;
        PartyManager.Party party = PartyManager.get(player.server).partyOf(owner);
        return party != null && party.members.contains(player.getUUID());
    }

    /** Quien ya está a bordo se queda; para bajarlo está {@link #kick}. */
    public void setAccess(ServerPlayer by, Access next) {
        if (!by.getUUID().equals(captain())) return;
        access = next;
        syncCrew();
    }

    public void kick(ServerPlayer by, UUID target) {
        if (!by.getUUID().equals(captain()) || isFlying() || target.equals(by.getUUID())) return;
        for (Player p : crew()) {
            if (p.getUUID().equals(target)) {
                p.stopRiding();
                p.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.kicked"), true);
            }
        }
    }

    @Override
    protected boolean canAddPassenger(@NotNull Entity passenger) {
        if (passenger instanceof Player) return crew().size() < CAPACITY;
        return passenger instanceof Mob && cargo().size() < ShipCargo.CAPACITY;
    }

    // ── Carga ────────────────────────────────────────────────────────────────

    /** Animales y aldeanos a bordo. Van aparte de la tripulación: no mandan, no cuentan como listos ni ocupan su cupo. */
    public List<Mob> cargo() {
        List<Mob> out = new ArrayList<>();
        for (Entity e : getPassengers()) if (e instanceof Mob m) out.add(m);
        return out;
    }

    @Override
    public boolean hasRoomForMob() {
        return isAlive() && !isTravelling() && cargo().size() < ShipCargo.CAPACITY;
    }

    @Override
    public boolean acceptsGuestsFrom(Player player) {
        return !(player instanceof ServerPlayer sp) || mayBoard(sp);
    }

    @Override
    public void boardMob(Mob mob) {
        if (!hasRoomForMob()) return;
        mob.startRiding(this, true);
        for (Player p : level().players()) {
            if (p.distanceToSqr(this) < 256) p.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.cargo",
                    ZenkaiNumbers.screen((long) cargo().size()), ZenkaiNumbers.screen((long) ShipCargo.CAPACITY)), true);
        }
    }

    @Override
    public void unloadMobs(Player by) {
        if (!level().isClientSide() && !isTravelling() && acceptsGuestsFrom(by)) unloadCargo();
    }

    /**
     * Trae la carga a esta nave, que puede estar en otra dimensión. Un mob que no pueda cruzar (otro mod lo veta) se queda
     * donde estaba.
     */
    public void takeCargo(List<Mob> animals) {
        ServerLevel level = (ServerLevel) level();
        for (Mob animal : animals) {
            Entity moved = animal.level() == level ? animal
                    : animal.changeDimension(new DimensionTransition(level, position().add(0, 4.2, 0), Vec3.ZERO,
                            animal.getYRot(), animal.getXRot(), DimensionTransition.DO_NOTHING));
            if (moved != null) moved.startRiding(this, true);
        }
    }

    /** El capitán baja a uno desde el puente de mando, o a todos con {@code target} nulo. Solo antes de despegar. */
    public void unload(ServerPlayer by, @Nullable UUID target) {
        if (!by.getUUID().equals(captain()) || isTravelling()) return;
        for (Mob m : cargo()) {
            if (target == null || m.getUUID().equals(target)) m.stopRiding();
        }
    }

    private void unloadCargo() {
        cargo().forEach(Entity::stopRiding);
    }

    /** Clic con la rienda: sube al animal atado o, sin ninguno, baja la carga. */
    private boolean cargoClick(ServerPlayer player) {
        Mob leashed = ShipCargo.leashedBy(player);
        if (leashed == null && cargo().isEmpty()) return false;
        if (!mayBoard(player)) {
            player.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.not_allowed"), true);
        } else if (leashed == null) {
            unloadCargo();
        } else if (!ShipCargo.allows(leashed, player)) {
            player.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.cargo_no", leashed.getDisplayName()), true);
        } else if (!hasRoomForMob()) {
            player.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.cargo_full"), true);
        } else {
            leashed.dropLeash(true, !player.getAbilities().instabuild);
            boardMob(leashed);
        }
        return true;
    }

    /** La manta no admite rienda: si tu manta te va siguiendo, entra contigo. */
    private void boardFollowingManta(ServerPlayer player) {
        for (NamekMantaEntity manta : level().getEntitiesOfClass(NamekMantaEntity.class, player.getBoundingBox().inflate(16),
                m -> m.isFollowing() && ShipCargo.allows(m, player))) {
            boardMob(manta);
        }
    }

    @Override
    protected void addPassenger(@NotNull Entity passenger) {
        super.addPassenger(passenger);
        if (!level().isClientSide()) {
            syncCrew();
            if (phase() == Phase.IDLE) play(SoundEvents.IRON_TRAPDOOR_CLOSE, 1.0f, 0.6f);
        }
    }

    @Override
    protected void removePassenger(@NotNull Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide()) {
            ready.remove(passenger.getUUID());
            syncCrew();
            // Quien se baja antes de despegar se lleva su manta, que entró siguiéndole.
            if (!releasing && phase() == Phase.IDLE && isAlive() && passenger instanceof Player p) {
                for (Mob m : cargo()) if (m instanceof NamekMantaEntity manta && manta.isOwnedBy(p)) manta.stopRiding();
            }
            if (phase() == Phase.IDLE && isAlive()) play(SoundEvents.IRON_TRAPDOOR_OPEN, 1.0f, 0.6f);
        }
    }

    @Override
    public @NotNull InteractionResult interact(@NotNull Player player, @NotNull InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        if (level().isClientSide()) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;

        if (sp.getVehicle() == this) {
            if (phase() != Phase.IDLE) return InteractionResult.CONSUME;
            if (sp.getUUID().equals(captain())) {
                PacketDistributor.sendToPlayer(sp, new OpenCapsuleShipPayload(getId()));
            } else {
                if (!ready.remove(sp.getUUID())) ready.add(sp.getUUID());
                play(SoundEvents.NOTE_BLOCK_PLING.value(), 0.6f, ready.contains(sp.getUUID()) ? 1.6f : 0.9f);
                syncCrew();
            }
            return InteractionResult.CONSUME;
        }
        if (sp.isPassenger()) return InteractionResult.PASS;
        if (!isTravelling() && sp.getMainHandItem().is(Items.LEAD) && cargoClick(sp)) return InteractionResult.CONSUME;
        if (sp.isShiftKeyDown()) {
            pickUp(sp);
            return InteractionResult.CONSUME;
        }
        if (!isTravelling()) board(sp);
        return InteractionResult.CONSUME;
    }

    private void board(ServerPlayer player) {
        if (!mayBoard(player)) {
            player.displayClientMessage(Component.translatable(access == Access.NOBODY
                    ? "message.zenkai.capsule_ship.closed" : "message.zenkai.capsule_ship.not_allowed"), true);
        } else if (crew().size() >= CAPACITY) {
            player.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.full"), true);
        } else {
            player.startRiding(this, true);
            boardFollowingManta(player);
        }
    }

    /** Quien sube la rampa y llega al umbral entra. Agachado no, para poder asomarse sin subir. */
    private void boardFromRamp() {
        Vec3 front = Vec3.directionFromRotation(0f, getYRot());
        for (ServerPlayer p : level().getEntitiesOfClass(ServerPlayer.class, getBoundingBox().inflate(2.5, 0, 2.5),
                p -> p.isAlive() && !p.isSpectator() && !p.isPassenger() && !p.isShiftKeyDown())) {
            double dx = p.getX() - getX(), dz = p.getZ() - getZ(), dy = p.getY() - getY();
            double forward = dx * front.x + dz * front.z, side = Math.abs(dx * front.z - dz * front.x);
            if (forward > 3 && forward < DOORSTEP && side < 1.1 && dy > HULL_BOTTOM - 0.5 && dy < HULL_BOTTOM + 2) board(p);
        }
    }

    /** Solo vacía y en reposo, y solo el dueño (o creativo). */
    private void pickUp(ServerPlayer player) {
        if (isTravelling()) return;
        if (isVehicle()) {
            if (!cargo().isEmpty()) {
                player.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.cargo_unload_first"), true);
            }
            return;
        }
        if (owner != null && !owner.equals(player.getUUID()) && !player.getAbilities().instabuild) {
            player.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.not_owner"), true);
            return;
        }
        ItemStack stack = new ItemStack(ModItems.CAPSULE_SHIP.get());
        if (!(player.getAbilities().instabuild && player.getInventory().contains(stack))
                && !player.getInventory().add(stack)) {
            player.drop(stack, false);
        }
        play(SoundEvents.ITEM_PICKUP, 0.6f, 0.8f);
        discard();
    }

    // ── Viaje ────────────────────────────────────────────────────────────────

    /** El capitán eligió destino. */
    public void beginLaunch(ServerPlayer by, SpacePodDestination dest) {
        if (phase() != Phase.IDLE || doorTicks > 0 || !by.getUUID().equals(captain())
                || dest.dimension().equals(level().dimension())) return;
        if (CapsuleShipTravel.hasRoof((ServerLevel) level(), position())) {
            by.displayClientMessage(Component.translatable("message.zenkai.capsule_ship.roof"), true);
            return;
        }
        destination = dest;
        landing = null;
        startY = getY();
        setPhase(Phase.COUNTDOWN);
        play(SoundEvents.PISTON_CONTRACT, 2.0f, 0.5f);
        play(ModSounds.SPACE_POD_LAUNCH.get(), 1.4f, 0.75f);
    }

    private void tellCrew(Component message) {
        for (Player p : crew()) p.displayClientMessage(message, true);
    }

    private void tickCountdown() {
        if (crew().isEmpty() || destination == null) {
            setPhase(Phase.IDLE);
            return;
        }
        int left = COUNTDOWN_TICKS - phaseTicks;
        if (left > 0 && left % 20 == 0) {
            tellCrew(Component.literal(Integer.toString(left / 20)));
            play(SoundEvents.NOTE_BLOCK_HAT.value(), 1.0f, 0.8f);
        }
        // La puerta asienta en el marco.
        if (phaseTicks == 38) play(SoundEvents.IRON_DOOR_CLOSE, 2.0f, 0.5f);
        if (phaseTicks == 60) play(ModSounds.SPACE_POD_LAUNCH.get(), 2.0f, 0.55f);
        if (left > 0) return;

        ServerLevel there = ((ServerLevel) level()).getServer().getLevel(destination.dimension());
        if (there == null) {
            setPhase(Phase.IDLE);
            return;
        }
        landing = CapsuleShipTravel.findLanding(there, blockPosition());
        setPhase(Phase.ASCENT);
        level().broadcastEntityEvent(this, LIFTOFF_EVENT);
        play(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.5f);
        play(SoundEvents.FIREWORK_ROCKET_LAUNCH, 3.0f, 0.5f);
    }

    /** Sube despacio al principio, como si le costara, y acelera. */
    private void tickAscent() {
        double t = phaseTicks / (double) ASCENT_TICKS;
        setPos(getX(), getY() + 0.03 + 1.7 * t * t, getZ());
        if (phaseTicks % 8 == 0) play(SoundEvents.FIRECHARGE_USE, 2.5f, 0.45f);
        if (phaseTicks == ASCENT_TICKS - TRANSIT_LEAD_TICKS) {
            for (Player p : crew()) {
                if (p instanceof ServerPlayer sp) PacketDistributor.sendToPlayer(sp, new SpacePodTransitPayload());
            }
        }
        if (phaseTicks >= ASCENT_TICKS) jump();
    }

    /** El salto: la nave se recrea en lo alto del destino (como al cruzar un portal) y los pasajeros van con ella. */
    private void jump() {
        ServerLevel here = (ServerLevel) level();
        ServerLevel there = destination == null ? null : here.getServer().getLevel(destination.dimension());
        if (there == null || landing == null) {
            setPos(getX(), startY, getZ());
            setPhase(Phase.IDLE);
            return;
        }
        List<ServerPlayer> travellers = new ArrayList<>();
        for (Player p : crew()) if (p instanceof ServerPlayer sp) travellers.add(sp);
        Set<UUID> wereReady = new HashSet<>(ready);

        releasing = true;
        List<Mob> animals = cargo();
        animals.forEach(Entity::stopRiding);
        travellers.forEach(Entity::stopRiding);
        CompoundTag data = new CompoundTag();
        saveWithoutId(data);
        remove(RemovalReason.CHANGED_DIMENSION);

        CapsuleShipEntity ship = new CapsuleShipEntity(ModEntities.CAPSULE_SHIP.get(), there);
        ship.load(data);
        double top = Math.max(landing.getY(), Math.min(landing.getY() + ARRIVAL_HEIGHT, there.getMaxBuildHeight() - 12));
        ship.moveTo(landing.getX() + 0.5, top, landing.getZ() + 0.5, getYRot(), 0f);
        ship.destination = destination;
        ship.landing = landing;
        ship.ready.addAll(wereReady);
        ship.setPhase(Phase.ARRIVING);
        travellers.forEach(p -> ship.pending.add(p.getUUID()));
        there.addFreshEntity(ship);

        ship.takeCargo(animals);

        for (ServerPlayer p : travellers) {
            boolean crossing = p.serverLevel() != there;
            if (crossing) DimensionEntryTracker.suppressNextEntry(p);
            p.teleportTo(there, ship.getX(), ship.getY() + 4.0, ship.getZ(), p.getYRot(), p.getXRot());
            p.setPortalCooldown();
            // Igual que con la cápsula: sin esto Namek salía en la Transmisión Instantánea pero no se podía ir.
            if (crossing && !there.dimension().equals(Level.OVERWORLD)) {
                InstantTransmissionAttachment.get(p).setLastEntryPos(there.dimension(), exitSpot(there, ship.position()));
            }
            ZenkaiTriggers.MILESTONE.get().trigger(p, ZenkaiTriggers.Kinds.SPACE_POD_LAUNCH_USED);
        }
    }

    private void tickArriving() {
        ServerLevel level = (ServerLevel) level();
        if (phaseTicks >= 2) {
            pending.removeIf(id -> {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
                if (p == null) return true;                       // se desconectó
                if (p.serverLevel() != level || !p.isAlive()) return false;
                return p.startRiding(this, true);
            });
        }
        if (pending.isEmpty()) settledTicks++;
        if (settledTicks >= SETTLE_TICKS || phaseTicks >= ARRIVAL_TIMEOUT_TICKS) {
            settledTicks = 0;
            pending.clear();
            setPhase(Phase.DESCENT);
            play(SoundEvents.FIRECHARGE_USE, 3.0f, 0.5f);
        }
    }

    /** Cae deprisa y el retrocohete la frena en los últimos bloques. */
    private void tickDescent() {
        double floor = landing == null ? getY() : landing.getY();
        double left = getY() - floor;
        double step = Math.min(left, Mth_clamp(left * 0.07, 0.22, 1.4));
        setPos(getX(), getY() - step, getZ());
        if (phaseTicks % 6 == 1) play(SoundEvents.FIRE_AMBIENT, 4.0f, 0.5f);
        if (getY() - floor <= 0.01 || phaseTicks > 300) {
            setPos(getX(), floor, getZ());
            ready.clear();
            destination = null;
            doorTicks = TOUCHDOWN_TICKS;
            setPhase(Phase.IDLE);
            syncCrew();
            level().broadcastEntityEvent(this, LANDED_EVENT);
            play(SoundEvents.GENERIC_EXPLODE.value(), 2.0f, 0.55f);
            play(ModSounds.FLIGHT_LANDING.get(), 2.0f, 0.55f);
        }
    }

    private static double Mth_clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    @Override
    public void tick() {
        super.tick();
        phaseTicks++;
        placeParts();
        if (level().isClientSide()) {
            tickLerp();
            placeParts();
            if (landedTicks >= 0) landedTicks++;
            CapsuleShipFx.tick(this);
            return;
        }
        for (Entity p : getPassengers()) p.resetFallDistance();
        switch (phase()) {
            case COUNTDOWN -> tickCountdown();
            case ASCENT -> tickAscent();
            case ARRIVING -> tickArriving();
            case DESCENT -> tickDescent();
            case IDLE -> {
                if (doorTicks > 0) {
                    if (--doorTicks == 40) {
                        play(SoundEvents.FIRE_EXTINGUISH, 1.5f, 0.6f);
                        play(SoundEvents.IRON_DOOR_OPEN, 2.0f, 0.5f);
                    }
                    if (doorTicks == 0) unloadCargo();   // puerta abierta: la carga baja sola
                }
                if (isRampDown() && tickCount % 2 == 0) boardFromRamp();
            }
        }
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == LANDED_EVENT) {
            landedTicks = 0;
            CapsuleShipFx.touchdown(this);
        } else if (id == LIFTOFF_EVENT) {
            CapsuleShipFx.liftoff(this);
        } else {
            super.handleEntityEvent(id);
        }
    }

    /** Ticks desde la toma de tierra mientras la puerta se abre, o -1. Solo cliente. */
    public int landedTicks() {
        return landedTicks >= 0 && landedTicks <= TOUCHDOWN_TICKS ? landedTicks : -1;
    }

    // ── Cuerpo ───────────────────────────────────────────────────────────────

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpSteps = steps;
        setRot(yRot, xRot);
    }

    @Override public double lerpTargetX() { return lerpSteps > 0 ? lerpX : getX(); }
    @Override public double lerpTargetY() { return lerpSteps > 0 ? lerpY : getY(); }
    @Override public double lerpTargetZ() { return lerpSteps > 0 ? lerpZ : getZ(); }

    private void tickLerp() {
        if (lerpSteps <= 0) return;
        setPos(getX() + (lerpX - getX()) / lerpSteps, getY() + (lerpY - getY()) / lerpSteps,
                getZ() + (lerpZ - getZ()) / lerpSteps);
        lerpSteps--;
    }

    @Override
    protected void positionRider(@NotNull Entity passenger, @NotNull MoveFunction move) {
        if (hasPassenger(passenger)) move.accept(passenger, getX(), getY() + 4.2, getZ());
    }

    /** Al pie de la rampa; si ahí hay un árbol o una pared, el hueco libre más cercano rodeando la nave. */
    private BlockPos exitSpot(Level level, Vec3 ship) {
        for (int i = 0; i <= 16; i++) {
            int side = (i + 1) / 2 * (i % 2 == 0 ? 1 : -1);
            Vec3 way = Vec3.directionFromRotation(0f, getYRot() + side * 22.5f);
            BlockPos base = BlockPos.containing(ship.x + way.x * 9, ship.y, ship.z + way.z * 9);
            for (int dy = 3; dy >= -6; dy--) {
                BlockPos feet = base.above(dy);
                if (open(level, feet) && open(level, feet.above()) && !open(level, feet.below())) return feet;
            }
        }
        return BlockPos.containing(ship.x, ship.y + 10, ship.z);          // rodeada del todo: encima del techo
    }

    private static boolean open(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    @Override
    public @NotNull Vec3 getDismountLocationForPassenger(@NotNull LivingEntity passenger) {
        return TeleportUtil.footCenter(exitSpot(level(), position()));
    }

    @Override public boolean isPickable() { return !isRemoved(); }
    @Override public boolean canBeCollidedWith() { return true; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean fireImmune() { return true; }
    @Override public boolean hurt(@NotNull DamageSource source, float amount) { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 256 * 256; }

    private void play(SoundEvent sound, float volume, float pitch) {
        level().playSound(null, getX(), getY() + 2, getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    // ── Guardado ─────────────────────────────────────────────────────────────

    @Override
    protected void addAdditionalSaveData(@NotNull CompoundTag tag) {
        if (owner != null) tag.putUUID("Owner", owner);
        tag.putString("Access", access.id());
        tag.putInt("Phase", phase().ordinal());
        tag.putDouble("StartY", startY);
        if (landing != null) tag.putLong("Landing", landing.asLong());
    }

    /** Un viaje cortado por el cierre del servidor no se reanuda: la nave queda posada donde toca. */
    @Override
    protected void readAdditionalSaveData(@NotNull CompoundTag tag) {
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        Access savedAccess = Access.byId(tag.getString("Access"));
        access = savedAccess == null ? Access.PARTY : savedAccess;
        startY = tag.getDouble("StartY");
        Phase saved = Phase.values()[Math.floorMod(tag.getInt("Phase"), Phase.values().length)];
        landing = tag.contains("Landing") ? BlockPos.of(tag.getLong("Landing")) : null;
        if (saved == Phase.ASCENT) setPos(getX(), startY, getZ());
        if ((saved == Phase.ARRIVING || saved == Phase.DESCENT) && landing != null) setPos(getX(), landing.getY(), getZ());
        syncCrew();
    }

    // ── Animación ────────────────────────────────────────────────────────────

    private static RawAnimation clip(String name) {
        return RawAnimation.begin().thenPlayAndHold("animation.capsule_ship." + name);
    }

    private static final RawAnimation PARKED = RawAnimation.begin().thenLoop("animation.capsule_ship.parked");
    private static final RawAnimation FLIGHT = RawAnimation.begin().thenLoop("animation.capsule_ship.flight");
    private static final RawAnimation LAUNCH = clip("launch");
    private static final RawAnimation ASCENT = clip("ascent");
    private static final RawAnimation DESCENT = clip("descent");
    private static final RawAnimation TOUCHDOWN = clip("touchdown");

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "travel", 0, state -> state.setAndContinue(switch (phase()) {
            case COUNTDOWN -> LAUNCH;
            case ASCENT -> ASCENT;
            case ARRIVING -> FLIGHT;
            case DESCENT -> DESCENT;
            case IDLE -> landedTicks() >= 0 ? TOUCHDOWN : PARKED;
        })));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
