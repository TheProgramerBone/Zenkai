package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.content.entity.ai.TransformationGoal;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.nest.NamekNests;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * La madre de un nido de cangrejos (Z ep. 59-60). Espera enterrada bajo sus huevos, se levanta cuando alguien rompe uno y
 * pelea con pinzazo, barrido, agarre con estampado y embestida desde abajo. Si pierde a quien perseguía vuelve, se entierra
 * y se cura. La población (una por nido, reaparición, huevos) la lleva {@link NamekNests}.
 * <p>
 * El cerebro vive en {@link #customServerAiStep} y no en metas: enterrarse, emerger y soltar un agarre tienen que acabar
 * aunque se quede sin objetivo a mitad. Los ticks de contacto de cada ataque son los de sus clips en
 * {@code tools/gen_namek_crabs.py}; si se retoca uno, se retocan los dos.
 */
public class NamekCrabMotherEntity extends ZenkaiDefaultMob {

    public enum State {
        BURIED, RISING, COMBAT, RETURNING, BURYING, DIGGING, UNDERGROUND, EMERGING;

        /** Sin cuerpo en la superficie: hitbox rasa, no se le apunta ni se la empuja. */
        boolean low() { return this == BURIED || this == BURYING || this == UNDERGROUND; }
    }

    public enum Attack {
        PINCH(14, 22), SWEEP(18, 28), GRAB(16, 20), BURROW(0, 0);

        final int contact, length;

        Attack(int contact, int length) {
            this.contact = contact;
            this.length = length;
        }
    }

    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(NamekCrabMotherEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_ENRAGED =
            SynchedEntityData.defineId(NamekCrabMotherEntity.class, EntityDataSerializers.BOOLEAN);

    private static final String NEST_TAG = "NestCenter", HOME_TAG = "BuriedAt", BURIED_TAG = "Buried";
    private static final ResourceLocation FURY_SPEED_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_crab_mother_fury");

    /** Hasta dónde persigue, medido desde donde se entierra. */
    public static final double LEASH = 60.0;
    private static final int RISE_TICKS = 40, BURY_TICKS = 30, DIG_TICKS = 20, TRACK_TICKS = 38, UNDER_TICKS = 50, EMERGE_TICKS = 16, EMERGE_CONTACT = 4;
    private static final int RETURN_MAX_TICKS = 240, NO_FOE_TICKS = 60, WAKE_GRACE_TICKS = 200;
    private static final int HOLD_TICKS = 50, SLAM_CONTACT = 10, SLAM_LENGTH = 20;
    private static final int GRAB_COOLDOWN = 240, BURROW_COOLDOWN = 220, CHASE_BEFORE_BURROW = 100;
    /** Parte de la vida que hay que quitarle para que suelte a quien tiene en la pinza. */
    private static final float GRAB_BREAK_FRACTION = 0.08f;
    /** Distancia entre cuerpos (no entre centros) a la que ya puede pegar. */
    private static final double MELEE_GAP = 2.3;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation BURIED_ANIM = RawAnimation.begin().thenLoop("misc.buried");
    private static final RawAnimation RISE = RawAnimation.begin().thenPlayAndHold("misc.rise");
    private static final RawAnimation BURY = RawAnimation.begin().thenPlayAndHold("misc.bury");
    private static final RawAnimation DIG = RawAnimation.begin().thenPlayAndHold("misc.dig");
    private static final RawAnimation EMERGE = RawAnimation.begin().thenPlayAndHold("misc.emerge");
    private static final RawAnimation ENRAGE = RawAnimation.begin().thenPlay("misc.enrage");

    /** Centro de la cámara de su nido (clave en {@link NamekNests}); null en una invocada a mano. */
    @Nullable
    private BlockPos nest;
    /** Dónde se entierra. */
    @Nullable
    private BlockPos home;

    @Nullable
    private LivingEntity foe;
    private int stateTicks, noFoeTicks, graceTicks, chaseTicks;
    @Nullable
    private Attack attack;
    @Nullable
    private Attack forced;
    private int attackTicks, cooldown, grabCooldown, burrowCooldown;
    /** Ticks desde que agarró (-1 sin agarre) y desde que empezó a estampar (-1 sin estampar). */
    private int holdTicks = -1, slamTicks = -1;
    @Nullable
    private ServerPlayer held;
    private float healthAtGrab;
    /** Por dónde va bajo tierra. */
    private Vec3 tunnel = Vec3.ZERO;
    /** Multiplicador del golpe que se está aplicando; lo lee el pipeline de daño por {@link #traitMeleeFactor}. */
    private double attackFactor = 1.0;

    public NamekCrabMotherEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        xpReward = 50;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STATE, State.BURIED.ordinal());
        builder.define(DATA_ENRAGED, false);
    }

    public State state() {
        State[] all = State.values();
        return all[Mth.clamp(entityData.get(DATA_STATE), 0, all.length - 1)];
    }

    private void setState(State next) {
        entityData.set(DATA_STATE, next.ordinal());
        stateTicks = 0;
        setInvisible(next == State.UNDERGROUND);
        refreshDimensions();
    }

    public boolean isEnraged() { return entityData.get(DATA_ENRAGED); }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_STATE.equals(key)) refreshDimensions();
    }

    @Override
    protected @NotNull EntityDimensions getDefaultDimensions(@NotNull Pose pose) {
        EntityDimensions full = super.getDefaultDimensions(pose);
        return state().low() ? EntityDimensions.scalable(full.width(), 0.5f) : full;
    }

    /** Ata la madre a la cámara con centro {@code nest}; se entierra en {@code home}. */
    public void setNest(@Nullable BlockPos nest, BlockPos home) {
        this.nest = nest == null ? null : nest.immutable();
        this.home = home.immutable();
    }

    @Nullable
    public BlockPos nest() { return nest; }

    /** Se levanta contra {@code culprit}. Ya levantada, solo cambia de objetivo si no tenía. */
    public void wake(@Nullable LivingEntity culprit) {
        State s = state();
        if (s == State.BURIED || s == State.BURYING) {
            setState(State.RISING);
            graceTicks = WAKE_GRACE_TICKS;
            noFoeTicks = 0;
            foe = culprit;
            playSound(SoundEvents.RAVAGER_ROAR, 1.6f, 0.7f);
        } else {
            if (s == State.RETURNING) setState(State.COMBAT);
            if (!validFoe(foe)) foe = culprit;
        }
    }

    /** Para probar: el siguiente ataque será este, sin mirar distancia ni enfriamientos. */
    public void forceAttack(Attack next) {
        this.forced = next;
        this.cooldown = 0;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        var def = statDef();
        if (def != null && def.hasTransformation()) goalSelector.addGoal(0, new TransformationGoal(this, def.transformations()));
    }

    @Override
    public double traitMeleeFactor() {
        return super.traitMeleeFactor() * attackFactor;
    }

    private boolean validFoe(@Nullable LivingEntity e) {
        if (e == null || !e.isAlive() || e.isRemoved() || e.level() != level()) return false;
        if (e instanceof Player p && (p.isCreative() || p.isSpectator())) return false;
        return home == null || e.distanceToSqr(Vec3.atBottomCenterOf(home)) < LEASH * LEASH;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (home == null) home = blockPosition();
        stateTicks++;
        if (cooldown > 0) cooldown--;
        if (grabCooldown > 0) grabCooldown--;
        if (burrowCooldown > 0) burrowCooldown--;
        if (graceTicks > 0) graceTicks--;

        if (nest != null && tickCount % 40 == 0 && level() instanceof ServerLevel server
                && NamekNests.get(server).isUsurped(nest, getUUID())) {
            discard();
            return;
        }
        if (tickCount % 10 == 0) tickFury();

        State s = state();
        switch (s) {
            case BURIED -> still();
            case RISING -> {
                still();
                dust(position(), 6, 1.6);
                if (stateTicks >= RISE_TICKS) setState(State.COMBAT);
            }
            case COMBAT -> tickCombat();
            case RETURNING -> tickReturn();
            case BURYING -> {
                still();
                dust(position(), 4, 1.6);
                if (stateTicks >= BURY_TICKS) setState(State.BURIED);
            }
            case DIGGING -> {
                still();
                dust(position(), 8, 1.6);
                if (stateTicks >= DIG_TICKS) {
                    tunnel = position();
                    setState(State.UNDERGROUND);
                }
            }
            case UNDERGROUND -> tickUnderground();
            case EMERGING -> tickEmerging();
        }
    }

    private void tickFury() {
        EntityStats stats = ZenkaiStats.entityStats(this);
        boolean fury = stats != null && stats.getStage() > 0;
        entityData.set(DATA_ENRAGED, fury);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        if (!fury) {
            speed.removeModifier(FURY_SPEED_ID);
        } else if (!speed.hasModifier(FURY_SPEED_ID)) {
            speed.addTransientModifier(new AttributeModifier(FURY_SPEED_ID, 0.25, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }

    private void still() {
        getNavigation().stop();
        Vec3 v = getDeltaMovement();
        setDeltaMovement(0, Math.min(v.y, 0), 0);
    }

    private void face(Vec3 point) {
        float yaw = (float) (Mth.atan2(point.z - getZ(), point.x - getX()) * Mth.RAD_TO_DEG) - 90f;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setXRot(0f);
    }

    /** Hueco horizontal entre su cuerpo y el de {@code e}. */
    private double gapTo(LivingEntity e) {
        double dx = e.getX() - getX(), dz = e.getZ() - getZ();
        return Math.sqrt(dx * dx + dz * dz) - (getBbWidth() + e.getBbWidth()) / 2.0;
    }

    private void tickCombat() {
        if (isTransforming()) {
            cancelAttack();
            still();
            return;
        }
        if (!validFoe(foe)) {
            foe = null;
            if (tickCount % 10 == 0 && home != null) {
                Player near = level().getNearestPlayer(getX(), getY(), getZ(), 32.0, e -> e instanceof LivingEntity le && validFoe(le));
                foe = near;
            }
        }
        setTarget(foe);

        if (holdTicks >= 0 || slamTicks >= 0) {
            tickGrab();
            return;
        }
        if (foe == null) {
            cancelAttack();
            still();
            if (++noFoeTicks > NO_FOE_TICKS && graceTicks <= 0) setState(State.RETURNING);
            return;
        }
        noFoeTicks = 0;

        if (attack != null) {
            tickAttack(foe);
            return;
        }
        double gap = gapTo(foe);
        if (forced != null) {
            Attack next = forced;
            forced = null;
            begin(next);
            return;
        }
        if (burrowCooldown <= 0 && (gap > 7.0 || chaseTicks > CHASE_BEFORE_BURROW)) {
            begin(Attack.BURROW);
            return;
        }
        if (gap > MELEE_GAP || Math.abs(foe.getY() - getY()) > 4.0) {
            chaseTicks++;
            if (tickCount % 10 == 0 || getNavigation().isDone()) getNavigation().moveTo(foe, 1.15);
            return;
        }
        chaseTicks = 0;
        face(foe.position());
        still();
        if (cooldown > 0) return;
        int roll = random.nextInt(100);
        if (roll < 25 && grabCooldown <= 0 && foe instanceof ServerPlayer p && !PhysicalCombatServer.isHeld(p)) begin(Attack.GRAB);
        else if (roll < 55) begin(Attack.SWEEP);
        else begin(Attack.PINCH);
    }

    private void begin(Attack next) {
        chaseTicks = 0;
        still();
        if (next == Attack.BURROW) {
            burrowCooldown = BURROW_COOLDOWN;
            playSound(SoundEvents.GRAVEL_BREAK, 1.6f, 0.6f);
            setState(State.DIGGING);
            return;
        }
        attack = next;
        attackTicks = 0;
        if (foe != null) face(foe.position());
        triggerAnim("Attack", next.name().toLowerCase(java.util.Locale.ROOT));
        playSound(SoundEvents.RAVAGER_ATTACK, 1.2f, 1.2f);
    }

    private void tickAttack(LivingEntity target) {
        Attack a = attack;
        if (a == null) return;
        still();
        attackTicks++;
        // Apunta durante el aviso y se compromete los últimos ticks: ahí es cuando se puede esquivar.
        if (attackTicks < a.contact - 4) face(target.position());
        if (attackTicks == a.contact) {
            switch (a) {
                case PINCH -> {
                    if (gapTo(target) < MELEE_GAP + 1.0 && inFront(target, 0.35)) hit(target, 1.0, 0.8, 0.25);
                }
                case SWEEP -> {
                    for (LivingEntity e : victims(MELEE_GAP + 1.8)) {
                        if (inFront(e, -0.25)) hit(e, 0.8, 1.6, 0.4);
                    }
                    playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5f, 0.6f);
                }
                case GRAB -> {
                    if (target instanceof ServerPlayer p && gapTo(p) < MELEE_GAP + 0.8 && inFront(p, 0.35) && !PhysicalCombatServer.isHeld(p)
                            && !com.hmc.zenkai.feature.technique.clash.ClashManager.isLocked(p.getUUID())) {
                        PhysicalCombatServer.startMobGrab(this, p, getBbWidth() / 2.0 + 1.0);
                        held = p;
                        holdTicks = 0;
                        healthAtGrab = getHealth();
                        attack = null;
                        triggerAnim("Attack", "hold");
                        return;
                    }
                }
                case BURROW -> { }
            }
        }
        if (attackTicks >= a.length) {
            attack = null;
            cooldown = isEnraged() ? 8 : 16;
        }
    }

    private void tickGrab() {
        still();
        ServerPlayer p = held;
        if (slamTicks >= 0) {
            slamTicks++;
            if (slamTicks == SLAM_CONTACT && p != null && validFoe(p) && distanceTo(p) < 8.0) {
                hit(p, 1.6, 0.9, 0.15);
                dust(p.position(), 30, 1.2);
                playSound(SoundEvents.GENERIC_EXPLODE.value(), 0.9f, 0.8f);
            }
            if (slamTicks >= SLAM_LENGTH) endGrab();
            return;
        }
        holdTicks++;
        if (p == null || !validFoe(p) || !PhysicalCombatServer.isMobHolding(this)
                || healthAtGrab - getHealth() >= getMaxHealth() * GRAB_BREAK_FRACTION) {
            endGrab();
            return;
        }
        if (holdTicks >= HOLD_TICKS) {
            // Lo suelta al empezar a estampar: el golpe cae sobre alguien ya libre, con su daño normal.
            PhysicalCombatServer.endMobGrab(this);
            holdTicks = -1;
            slamTicks = 0;
            triggerAnim("Attack", "slam");
        }
    }

    private void endGrab() {
        PhysicalCombatServer.endMobGrab(this);
        if (holdTicks >= 0) stopTriggeredAnim("Attack", "hold");
        held = null;
        holdTicks = -1;
        slamTicks = -1;
        grabCooldown = GRAB_COOLDOWN;
        cooldown = 24;
    }

    private void cancelAttack() {
        attack = null;
        if (holdTicks >= 0 || slamTicks >= 0) endGrab();
    }

    private boolean inFront(LivingEntity e, double minDot) {
        Vec3 look = Vec3.directionFromRotation(0, yBodyRot);
        Vec3 to = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
        return to.lengthSqr() < 1.0e-4 || to.normalize().dot(look) > minDot;
    }

    private java.util.List<LivingEntity> victims(double reach) {
        return level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach, 1.5, reach),
                e -> e != this && e.isAlive() && !(e instanceof NamekCrabEntity) && !(e instanceof NamekCrabMotherEntity)
                        && !(e instanceof Player p && (p.isCreative() || p.isSpectator())));
    }

    private void hit(LivingEntity victim, double factor, double push, double lift) {
        boolean landed;
        attackFactor = factor;
        try {
            landed = victim.hurt(damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
        } finally {
            attackFactor = 1.0;
        }
        if (!landed) return;
        Vec3 away = new Vec3(victim.getX() - getX(), 0, victim.getZ() - getZ());
        away = away.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, yBodyRot) : away.normalize();
        victim.setDeltaMovement(victim.getDeltaMovement().add(away.x * push, lift, away.z * push));
        victim.hurtMarked = true;
    }

    private void tickUnderground() {
        still();
        if (stateTicks <= TRACK_TICKS && validFoe(foe)) {
            Vec3 to = foe.position().subtract(tunnel);
            tunnel = to.length() < 0.45 ? foe.position() : tunnel.add(to.normalize().scale(0.45));
        }
        // Mientras sigue, un reguero; ya fijado el punto, el suelo hierve ahí: es el aviso para apartarse.
        if (stateTicks > TRACK_TICKS) dust(tunnel, 24, 2.2);
        else if (stateTicks % 2 == 0) dust(tunnel, 8, 0.8);
        if (stateTicks % 6 == 0) level().playSound(null, BlockPos.containing(tunnel), SoundEvents.GRAVEL_BREAK, getSoundSource(), 1.4f, 0.5f);
        if (stateTicks < UNDER_TICKS) return;
        Vec3 out = emergeSpot(tunnel);
        if (out != null) teleportTo(out.x, out.y, out.z);
        setState(State.EMERGING);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.2f, 0.7f);
    }

    /** El sitio más cercano a {@code wanted} donde cabe de pie, o null. */
    @Nullable
    private Vec3 emergeSpot(Vec3 wanted) {
        EntityDimensions full = getType().getDimensions();
        BlockPos base = BlockPos.containing(wanted);
        for (int ring = 0; ring <= 3; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    for (int dy = 2; dy >= -4; dy--) {
                        BlockPos p = base.offset(dx, dy, dz);
                        if (!level().getBlockState(p.below()).blocksMotion()) continue;
                        Vec3 at = Vec3.atBottomCenterOf(p);
                        var box = full.makeBoundingBox(at);
                        if (level().noCollision(this, box) && !level().containsAnyLiquid(box)) return at;
                    }
                }
            }
        }
        return null;
    }

    private void tickEmerging() {
        still();
        dust(position(), 6, 1.8);
        if (stateTicks == EMERGE_CONTACT) {
            for (LivingEntity e : victims(1.7)) hit(e, 1.3, 0.7, 0.85);
        }
        if (stateTicks >= EMERGE_TICKS) {
            setState(State.COMBAT);
            cooldown = 20;
        }
    }

    private void tickReturn() {
        if (home == null) return;
        setTarget(null);
        foe = null;
        Vec3 spot = Vec3.atBottomCenterOf(home);
        if (position().distanceToSqr(spot) < 6.25 || stateTicks > RETURN_MAX_TICKS) {
            teleportTo(spot.x, spot.y, spot.z);
            heal();
            setState(State.BURYING);
        } else if (stateTicks % 20 == 1) {
            getNavigation().moveTo(spot.x, spot.y, spot.z, 1.2);
        }
    }

    private void heal() {
        setHealth(getMaxHealth());
        EntityStats stats = ZenkaiStats.entityStats(this);
        var def = statDef();
        if (stats != null && def != null) stats.resetStages(def, this);
        tickFury();
    }

    private void dust(Vec3 at, int count, double spread) {
        if (!(level() instanceof ServerLevel server)) return;
        BlockState ground = level().getBlockState(BlockPos.containing(at.x, at.y - 0.3, at.z));
        if (ground.isAir()) ground = ModBlocks.NAMEKIAN_SAND.get().defaultBlockState();
        server.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.2, at.z, count, spread, 0.25, spread, 0.12);
    }

    @Override
    public boolean isInvulnerableTo(@NotNull DamageSource source) {
        if (source.is(DamageTypes.IN_WALL)) return true;
        State s = state();
        if ((s.low() || s == State.RISING) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;
        return super.isInvulnerableTo(source);
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide() && source.getEntity() instanceof LivingEntity attacker && validFoe(attacker)) {
            if (state() == State.RETURNING) setState(State.COMBAT);
            if (!validFoe(foe)) foe = attacker;
        }
        return hurt;
    }

    @Override
    public void die(@NotNull DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel server && !isAlive()) {
            PhysicalCombatServer.endMobGrab(this);
            if (nest != null) NamekNests.get(server).onMotherDied(nest, getUUID(), server.getGameTime());
        }
    }

    @Override
    public void remove(@NotNull Entity.RemovalReason reason) {
        if (!level().isClientSide()) PhysicalCombatServer.endMobGrab(this);
        super.remove(reason);
    }

    @Override
    public boolean isPickable() { return !state().low() && super.isPickable(); }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected void doPush(@NotNull Entity entity) {
        if (!state().low()) super.doPush(entity);
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (nest != null) tag.put(NEST_TAG, NbtUtils.writeBlockPos(nest));
        if (home != null) tag.put(HOME_TAG, NbtUtils.writeBlockPos(home));
        State s = state();
        tag.putBoolean(BURIED_TAG, s == State.BURIED || s == State.BURYING);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        NbtUtils.readBlockPos(tag, NEST_TAG).ifPresent(p -> nest = p);
        NbtUtils.readBlockPos(tag, HOME_TAG).ifPresent(p -> home = p);
        // Una pelea no se guarda: si el mundo se cerró a mitad, vuelve a su sitio.
        setState(!tag.contains(BURIED_TAG) || tag.getBoolean(BURIED_TAG) ? State.BURIED : State.RETURNING);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "State", 3, state -> {
            if (isTransforming()) return state.setAndContinue(ENRAGE);
            return switch (state()) {
                case BURIED -> state.setAndContinue(BURIED_ANIM);
                case RISING -> state.setAndContinue(RISE);
                case BURYING -> state.setAndContinue(BURY);
                case DIGGING, UNDERGROUND -> state.setAndContinue(DIG);
                case EMERGING -> state.setAndContinue(EMERGE);
                case COMBAT, RETURNING -> state.setAndContinue(state.isMoving() ? WALK : IDLE);
            };
        }));
        controllers.add(new AnimationController<>(this, "Attack", 2, state -> PlayState.STOP)
                .triggerableAnim("pinch", RawAnimation.begin().thenPlay("attack.pinch"))
                .triggerableAnim("sweep", RawAnimation.begin().thenPlay("attack.sweep"))
                .triggerableAnim("grab", RawAnimation.begin().thenPlayAndHold("attack.grab"))
                .triggerableAnim("hold", RawAnimation.begin().thenLoop("attack.hold"))
                .triggerableAnim("slam", RawAnimation.begin().thenPlay("attack.slam")));
    }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.TURTLE_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.RAVAGER_DEATH; }

    @Override
    public float getVoicePitch() { return 0.6f; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.6f, 0.6f);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 200.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.26D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.FOLLOW_RANGE, 48.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0D)
                .add(Attributes.STEP_HEIGHT, 1.5D);
    }
}
