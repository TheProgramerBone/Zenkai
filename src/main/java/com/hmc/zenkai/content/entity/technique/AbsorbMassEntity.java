package com.hmc.zenkai.content.entity.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.hmc.zenkai.registry.ModParticles;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.MoverType;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Masa de la técnica ABSORB del Majin (ver {@link MajinAbsorption}): una bola blanda del COLOR DE LA PIEL del Majin que
 * viaja en línea recta y se queda con la PRIMERA criatura que toca. Al impactar el servidor decide si la absorbe
 * ({@link MajinAbsorption#onMassHit}); haya absorbido o no, la masa se acaba ahí. También se acaba al chocar con un
 * bloque o al agotar su alcance. No es un KiProjectileEntity por el mismo motivo que {@link SwordWaveEntity}: aquel vive
 * atado a un KiTechniqueType y al pipeline de daño de ki, y esto es una técnica física con su propia regla.
 *
 * FASES (manda el servidor; el cliente solo interpola). VUELO: la masa sale arrojada. SUELO: si no acertó a nadie, cae y
 * se arrastra despacio hacia la presa absorbible más cercana; pasado un rato vuelve con las manos vacías. CAPULLO: envuelve a la presa, que queda sujeta y encoge durante {@link #COCOON_TICKS}; un golpe fuerte al Majin (o que
 * lo aturdan, lo derriben o se aleje) la suelta. REGRESO: se la lleva viva dentro hasta el dueño; solo al tocarlo muere y
 * paga el premio, y si algo lo corta antes la presa vuelve a donde estaba como si nada. Sin persistencia.
 */
public class AbsorbMassEntity extends Entity implements GeoEntity {

    private static final RawAnimation FLY_ANIM = RawAnimation.begin().thenLoop("fly");
    private static final RawAnimation CRAWL_ANIM = RawAnimation.begin().thenLoop("crawl");
    private static final RawAnimation ENGULF_ANIM = RawAnimation.begin().thenPlayAndHold("engulf");
    private static final RawAnimation COLLAPSE_ANIM = RawAnimation.begin().thenPlay("collapse").thenLoop("ball");
    private static final RawAnimation BALL_ANIM = RawAnimation.begin().thenLoop("ball");
    private final AnimatableInstanceCache animCache = GeckoLibUtil.createInstanceCache(this);

    private static final EntityDataAccessor<Integer> DATA_RGB =
            SynchedEntityData.defineId(AbsorbMassEntity.class, EntityDataSerializers.INT);

    private static final EntityDataAccessor<Integer> DATA_PHASE =
            SynchedEntityData.defineId(AbsorbMassEntity.class, EntityDataSerializers.INT);

    /** Tamaño ORIGINAL de la presa envuelta: con él se escala el capullo (la presa encoge dentro, el capullo no). */
    private static final EntityDataAccessor<Float> DATA_WIDTH =
            SynchedEntityData.defineId(AbsorbMassEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_HEIGHT =
            SynchedEntityData.defineId(AbsorbMassEntity.class, EntityDataSerializers.FLOAT);
    /** Id de la presa que va dentro (-1 si la masa va vacía): el cliente deja de dibujarla cuando el capullo cierra. */
    private static final EntityDataAccessor<Integer> DATA_VICTIM =
            SynchedEntityData.defineId(AbsorbMassEntity.class, EntityDataSerializers.INT);

    /** Tick de la fase capullo en el que la animación ya ha cerrado por completo. */
    public static final int CLOSED_AT = 29;
    /** Ticks que el capullo tarda en recogerse en una bola antes de echar a volar. */
    public static final int COLLAPSE_TICKS = 8;
    /** Cliente: presas que no se dibujan, con el tick de mundo en que su capullo lo pidió por última vez. */
    private static final Map<Integer, Long> HIDDEN = new HashMap<>();
    private int clientPhase = -1;
    private int clientPhaseTicks;

    public static final int FLYING = 0, COCOON = 1, RETURNING = 2, CRAWLING = 3;
    private static final int CRAWL_TICKS = 400;
    private static final double CRAWL_SPEED = 0.08;
    private static final double SEEK_RANGE = 16.0;
    private static final double LEASH = 48.0;
    private LivingEntity quarry;
    public static final int COCOON_TICKS = 40;
    private static final int RETURN_MAX_TICKS = 100;
    private static final double RETURN_SPEED = 1.2;
    /** Cargando una presa viaja más despacio: que se vea cómo se la lleva. */
    private static final double CARRY_SPEED = 0.6;
    private static final double BREAK_DISTANCE = 24.0;
    /** Fracción del body máximo que, perdida de un tick a otro, hace soltar la presa. */
    private static final double BREAK_HIT = 0.10;
    /** Cuánto llega a encoger la presa (fracción de su tamaño). */
    private static final double SHRINK = 0.7;
    private static final ResourceLocation COCOON_SCALE =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "absorb_cocoon");

    private UUID ownerId;
    private int life = 12;
    private LivingEntity victim;
    private boolean victimHeld;
    /** Dónde estaba la presa al envolverla: si la absorción se corta, vuelve ahí como si nada. */
    private Vec3 victimOrigin;
    private int timer;
    private int lastBody;

    public AbsorbMassEntity(EntityType<? extends AbsorbMassEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.noCulling = true;
    }

    /** Solo servidor. {@code velocity} en bloques por tick. */
    public void configure(ServerPlayer owner, int lifeTicks, Vec3 velocity, int rgb) {
        this.ownerId = owner.getUUID();
        this.life = lifeTicks;
        setDeltaMovement(velocity);
        this.entityData.set(DATA_RGB, rgb & 0xFFFFFF);
    }

    public int rgb() { return this.entityData.get(DATA_RGB); }

    @Override
    protected void defineSynchedData(@NotNull SynchedEntityData.Builder builder) {
        builder.define(DATA_RGB, 0xF2A0C4);
        builder.define(DATA_PHASE, FLYING);
        builder.define(DATA_WIDTH, 0.6f);
        builder.define(DATA_HEIGHT, 1.8f);
        builder.define(DATA_VICTIM, -1);
    }

    public int phase() { return this.entityData.get(DATA_PHASE); }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "main", 4, state -> state.setAndContinue(switch (phase()) {
            case COCOON -> ENGULF_ANIM;
            case CRAWLING -> CRAWL_ANIM;
            case RETURNING -> isCarrying() ? COLLAPSE_ANIM : BALL_ANIM;
            default -> FLY_ANIM;
        })));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return animCache; }

    @Override
    public float maxUpStep() { return 1.0f; }

    public float preyWidth() { return this.entityData.get(DATA_WIDTH); }

    public float preyHeight() { return this.entityData.get(DATA_HEIGHT); }

    public boolean isCarrying() { return this.entityData.get(DATA_VICTIM) >= 0; }

    /** Cliente: cuánto lleva en la fase actual, en ticks. */
    public float phaseAge(float partialTick) {
        return phase() == clientPhase ? clientPhaseTicks + partialTick : 0;
    }

    /** Cliente: ¿está esta criatura tapada por completo por un capullo? */
    public static boolean isHiddenInside(Entity e) {
        Long at = HIDDEN.get(e.getId());
        return at != null && Math.abs(e.level().getGameTime() - at) <= 2;
    }

    /** ¿Ya hay una masa envolviendo a esta criatura? */
    public static boolean isCocooned(LivingEntity e) {
        var scale = e.getAttribute(Attributes.SCALE);
        return scale != null && scale.hasModifier(COCOON_SCALE);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) {
            clientPhaseTicks = phase() == clientPhase ? clientPhaseTicks + 1 : 0;
            clientPhase = phase();
            if (isCarrying() && (phase() == RETURNING || clientPhaseTicks >= CLOSED_AT)) {
                HIDDEN.put(this.entityData.get(DATA_VICTIM), level().getGameTime());
            }
            // Goterones de masa: lo que la hace leerse como algo blando que se arrastra.
            if (phase() != COCOON && random.nextInt(phase() == CRAWLING ? 8 : 2) == 0) {
                level().addParticle(ModParticles.spark(rgb(), 0.35f),
                        getX() + (random.nextDouble() - 0.5) * 0.8, getY() + 0.15,
                        getZ() + (random.nextDouble() - 0.5) * 0.8, 0, -0.02, 0);
            }
            return;
        }
        if (!(sl.getEntity(ownerId == null ? new UUID(0, 0) : ownerId) instanceof ServerPlayer owner) || !owner.isAlive()) {
            discard();
            return;
        }
        switch (phase()) {
            case COCOON -> tickCocoon(owner);
            case RETURNING -> tickReturn(owner);
            case CRAWLING -> tickCrawl(sl, owner);
            default -> tickFlight(sl, owner);
        }
    }

    /** ¿Es de este jugador y se puede recoger (no está tragando ni volviendo con una presa)? */
    public boolean isIdleMassOf(UUID owner) {
        return owner.equals(ownerId) && (phase() == FLYING || phase() == CRAWLING);
    }

    private void tickFlight(ServerLevel sl, ServerPlayer owner) {
        Vec3 from = position();
        Vec3 vel = getDeltaMovement();
        Vec3 to = from.add(vel);
        var clip = sl.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean blocked = clip.getType() != HitResult.Type.MISS;
        Vec3 end = blocked ? clip.getLocation() : to;

        // Barrido del tramo recorrido este tick: la primera criatura viva (la más cercana al origen del tramo).
        AABB box = new AABB(from, end).inflate(0.7).expandTowards(0, getBbHeight() * 0.5, 0);
        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, box,
                x -> x != owner && x.isAlive() && !x.isSpectator())) {
            double d = e.position().distanceToSqr(from);
            if (d < bestDist) { bestDist = d; best = e; }
        }
        if (best != null && MajinAbsorption.tryCatch(owner, best)) {
            startCocoon(owner, best);
            return;
        }
        // Falló (criatura que no se deja, pared o fin del alcance): cae al suelo y sigue buscando.
        if (best != null || blocked || --life < 0) {
            setPos(blocked ? end.subtract(vel.normalize().scale(0.6)) : from);
            startCrawl();
            return;
        }
        face(vel);
        setPos(to);
    }

    private void face(Vec3 dir) {
        if (dir.horizontalDistanceSqr() > 1.0e-6) setYRot((float) (Math.toDegrees(Math.atan2(dir.z, dir.x)) - 90.0));
    }

    private void startCrawl() {
        this.entityData.set(DATA_PHASE, CRAWLING);
        this.noPhysics = false;
        setDeltaMovement(Vec3.ZERO);
        quarry = null;
        timer = CRAWL_TICKS;
    }

    private void tickCrawl(ServerLevel sl, ServerPlayer owner) {
        if (--timer <= 0 || owner.distanceTo(this) > LEASH) {
            startReturn();
            return;
        }
        if (timer % 10 == 0 || (quarry != null && !quarry.isAlive())) quarry = findQuarry(sl, owner);

        Vec3 v = getDeltaMovement();
        double vx = 0, vz = 0, vy = isInWater() ? 0.02 : v.y - 0.06;
        if (quarry != null) {
            if (getBoundingBox().inflate(0.15).intersects(quarry.getBoundingBox())) {
                if (MajinAbsorption.tryCatch(owner, quarry)) {
                    startCocoon(owner, quarry);
                    return;
                }
                quarry = null;
            } else {
                Vec3 dir = new Vec3(quarry.getX() - getX(), 0, quarry.getZ() - getZ()).normalize();
                vx = dir.x * CRAWL_SPEED;
                vz = dir.z * CRAWL_SPEED;
                if (horizontalCollision && onGround()) vy = 0.42;
                face(dir);
            }
        }
        setDeltaMovement(vx, vy, vz);
        move(MoverType.SELF, getDeltaMovement());
    }

    /**
     * La presa absorbible más cercana. Ni jugadores ni aldeanos: a esos solo se les traga acertándoles a propósito, que
     * una masa suelta no se coma tu aldea ni a un compañero.
     */
    private LivingEntity findQuarry(ServerLevel sl, ServerPlayer owner) {
        LivingEntity best = null;
        double bestDist = SEEK_RANGE * SEEK_RANGE;
        for (LivingEntity e : sl.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SEEK_RANGE, 6, SEEK_RANGE),
                x -> x.isAlive() && !(x instanceof Player) && !(x instanceof AbstractVillager))) {
            double d = e.distanceToSqr(this);
            if (d < bestDist && MajinAbsorption.refusal(owner, e) == null) { bestDist = d; best = e; }
        }
        return best;
    }

    private void startReturn() {
        this.noPhysics = true;
        setDeltaMovement(Vec3.ZERO);
        timer = RETURN_MAX_TICKS;
        this.entityData.set(DATA_PHASE, RETURNING);
    }

    private void startCocoon(ServerPlayer owner, LivingEntity target) {
        victim = target;
        this.noPhysics = true;
        timer = COCOON_TICKS;
        lastBody = PlayerStatsAttachment.get(owner).getBody();
        this.entityData.set(DATA_PHASE, COCOON);
        setDeltaMovement(Vec3.ZERO);
        // Sujeta desde el capullo hasta llegar al Majin; release() la suelta antes si algo lo corta.
        StunState.hold(target, COCOON_TICKS + RETURN_MAX_TICKS + 2);
        // Un jugador con stun.affect_players apagado no queda sujeto: ahí no se puede leer «se soltó» del aturdimiento.
        victimHeld = StunState.isStunned(target);
        victimOrigin = target.position();
        this.entityData.set(DATA_WIDTH, target.getBbWidth());
        this.entityData.set(DATA_HEIGHT, target.getBbHeight());
        this.entityData.set(DATA_VICTIM, target.getId());
        setPos(victimOrigin.add(0, (target.getBbHeight() - getBbHeight()) * 0.5, 0));
    }

    /** ¿Se ha perdido la presa que lleva dentro? Muerta, escapada, o al Majin lo han castigado demasiado. */
    private boolean gripLost(ServerPlayer owner) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(owner);
        int body = att.getBody();
        boolean lost = victim == null || !victim.isAlive() || victim.isRemoved() || victim.level() != level()
                || (victimHeld && !StunState.isStunned(victim))
                || att.flags().isDowned() || StunState.isStunned(owner)
                || lastBody - body >= Math.max(1.0, att.getBodyMax() * BREAK_HIT);
        lastBody = body;
        return lost;
    }

    private void breakGrip(ServerPlayer owner) {
        owner.displayClientMessage(Component.translatable("messages.zenkai.absorb.broken"), true);
        discard();   // remove() suelta a la presa donde estaba
    }

    private void tickCocoon(ServerPlayer owner) {
        if (gripLost(owner) || owner.distanceTo(victim) > BREAK_DISTANCE) {
            breakGrip(owner);
            return;
        }
        if (--timer > 0) {
            shrink(victim, SHRINK * (1.0 - (double) timer / COCOON_TICKS));
            return;
        }
        startReturn();
    }

    private void tickReturn(ServerPlayer owner) {
        if (victim != null && gripLost(owner)) {
            breakGrip(owner);
            return;
        }
        if (victim != null && timer > RETURN_MAX_TICKS - COLLAPSE_TICKS) {
            timer--;
            drag();
            return;
        }
        Vec3 delta = owner.getEyePosition().add(0, -0.6, 0).subtract(position());
        double speed = victim != null ? CARRY_SPEED : RETURN_SPEED;
        if (delta.length() <= RETURN_SPEED || --timer <= 0) {
            if (victim != null) swallow(owner);
            discard();
            return;
        }
        face(delta);
        setPos(position().add(delta.normalize().scale(speed)));
        if (victim != null) drag();
    }

    /** La presa viaja dentro: sin chocar con nada y sin acumular caída. */
    private void drag() {
        victim.noPhysics = true;
        victim.setDeltaMovement(Vec3.ZERO);
        victim.fallDistance = 0;
        victim.teleportTo(getX(), getY() + (getBbHeight() - victim.getBbHeight()) * 0.5, getZ());
    }

    /** Llegó al Majin: ahora sí muere (su botín cae a tus pies) y se paga el premio. */
    private void swallow(ServerPlayer owner) {
        LivingEntity target = victim;
        Vec3 origin = victimOrigin;
        target.teleportTo(owner.getX(), owner.getY(), owner.getZ());
        release(false);
        MajinAbsorption.Prey prey = MajinAbsorption.consume(owner, target);
        if (prey != null) {
            MajinAbsorption.feed(owner, prey);
            MajinAbsorption.reward(owner, prey);
        } else if (target.isAlive()) target.teleportTo(origin.x, origin.y, origin.z);   // un addon o un tótem la salvó
    }

    private static void shrink(LivingEntity e, double amount) {
        var scale = e.getAttribute(Attributes.SCALE);
        if (scale == null) return;
        scale.addOrUpdateTransientModifier(new AttributeModifier(COCOON_SCALE, -amount,
                AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /** Devuelve a la presa su tamaño y la deja moverse; con {@code restore}, también a donde estaba. */
    private void release(boolean restore) {
        if (victim == null) return;
        var scale = victim.getAttribute(Attributes.SCALE);
        if (scale != null) scale.removeModifier(COCOON_SCALE);
        victim.noPhysics = false;
        victim.fallDistance = 0;
        if (victimHeld) StunState.release(victim, false);
        if (restore && victim.isAlive() && phase() == RETURNING) {
            victim.teleportTo(victimOrigin.x, victimOrigin.y, victimOrigin.z);
        }
        victim = null;
        this.entityData.set(DATA_VICTIM, -1);
    }

    @Override
    public void remove(@NotNull RemovalReason reason) {
        if (!level().isClientSide()) release(true);
        super.remove(reason);
    }

    @Override protected void readAdditionalSaveData(@NotNull CompoundTag tag) { }
    @Override protected void addAdditionalSaveData(@NotNull CompoundTag tag) { }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isInvulnerable() { return true; }
}
