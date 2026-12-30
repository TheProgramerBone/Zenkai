package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * Nautilo anfibio (los nautilos con tentáculos de Z ep. 44). Emboscador de las cuevas inundadas: cuelga de la bóveda con un
 * farol que imita un hongo lámpara; quien pasa por debajo lo ve apagarse ({@value #FUSE} ticks de aviso) y le cae encima. En
 * tierra es lento y en el agua nada a impulsos; sin objetivo vuelve bajo su sitio, trepa y se enciende. Colgado, cualquier
 * golpe lo tira y uno de ki lo deja aturdido. No se monta ni se domestica: eso es cosa del nautilo de vainilla.
 * <p>
 * Al morder se abraza a su víctima y la aprieta: se suelta si le quitan el {@value #BREAK_PERCENT} % de la vida, con un golpe
 * de ki o a los {@value #GRAB_TICKS} ticks. No monta a nadie: cliente y servidor lo recolocan cada tick sobre la víctima.
 */
public class NamekNautilusEntity extends ZenkaiDefaultMob implements com.hmc.zenkai.feature.combat.GrabStyle.Grabber {
    private static final EntityDataAccessor<Boolean> HANGING =
            SynchedEntityData.defineId(NamekNautilusEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> LIT =
            SynchedEntityData.defineId(NamekNautilusEntity.class, EntityDataSerializers.BOOLEAN);

    /** Id de la entidad abrazada, o -1. */
    private static final EntityDataAccessor<Integer> GRABBED =
            SynchedEntityData.defineId(NamekNautilusEntity.class, EntityDataSerializers.INT);

    /** Lanzando el hilo o trepando por él. Sincronizado: el cliente anima la subida y dibuja el hilo. */
    private static final EntityDataAccessor<Boolean> CLIMBING =
            SynchedEntityData.defineId(NamekNautilusEntity.class, EntityDataSerializers.BOOLEAN);

    /** Ticks del lanzamiento del hilo antes de empezar a subir, y periodo de cada tirón (dos por vuelta del clip). */
    private static final int ANCHOR_TICKS = 14, HEAVE_TICKS = 10;
    private int anchor, climbTicks;

    /** Lo que le distrae si se lo tiras. */
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> BAIT = net.minecraft.tags.ItemTags.create(
            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "nautilus_bait"));

    /** Tope de un agarre a un jugador (por si no acierta la barra) y veneno de cada mordida. */
    public static final int MOD_GRAB_TICKS = 160, POISON_TICKS = 80;
    private boolean modGrab;

    public static final int FUSE = 12;
    public static final int GRAB_TICKS = 80, BREAK_PERCENT = 20;
    private static final int SQUEEZE_EVERY = 20, GRAB_COOLDOWN = 100;
    private static final int STUN_TICKS = 40, CALM_BEFORE_CLIMB = 100;
    /** Cuánto a los lados y hacia abajo alcanza la emboscada. */
    private static final double AMBUSH_SIDE = 2.5, AMBUSH_DEPTH = 12.0;
    /** Aire mínimo bajo el techo para aparecer colgado, y distancia mínima entre dos. */
    private static final int SPAWN_DROP = 4;
    private static final double SPACING = 32.0;

    private static final RawAnimation HANG = RawAnimation.begin().thenLoop("misc.hang");
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation FALL = RawAnimation.begin().thenLoop("misc.fall");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("attack.bite");
    private static final RawAnimation GRAB = RawAnimation.begin().thenLoop("attack.grab");

    private int fuse, stun, calm, pounce;
    /** Comido: no caza ni embosca. Con hambre de bichos: pausa entre presas para no vaciar la cueva. */
    private int fed, huntCooldown;
    public static final int FED_TICKS = 600;
    private static final int HUNT_COOLDOWN = 1200;
    /** Presa que persigue (medusa o rana), comida que está masticando y sitio del techo al que vuelve. */
    private @Nullable LivingEntity prey;
    private @Nullable BlockPos home;
    private int hunting, lunge, eating, returning;
    private ItemStack chewed = ItemStack.EMPTY;
    /** Mordiscos que aguanta una presa y ticks entre uno y otro. */
    private static final int BITES_TO_KILL = 3, BITE_EVERY = 16;
    private int biteCooldown;
    private boolean caught;
    private static final int EAT_TICKS = 30, HOME_REACH = 32, HUNT_TIME = 300, RETURN_TIME = 300;
    private static final RawAnimation LUNGE = RawAnimation.begin().thenPlay("attack.lunge");
    private static final RawAnimation RAM = RawAnimation.begin().thenPlay("attack.ram");

    /** Embestida de concha: desde media distancia toma aire a la vista y sale disparado de espaldas, concha por delante. */
    private static final int RAM_WINDUP = 14, RAM_DASH = 10, RAM_EVERY = 100;
    private static final double RAM_MIN_SQR = 3.5 * 3.5, RAM_MAX_SQR = 11 * 11, RAM_SPEED = 0.85;
    private static final float RAM_DAMAGE = 1.6F;
    private int ram, ramCooldown;
    private Vec3 ramAim = Vec3.ZERO;
    private static final RawAnimation EAT = RawAnimation.begin().thenPlay("misc.eat");
    private static final RawAnimation CLIMB = RawAnimation.begin().thenLoop("move.climb");
    private static final RawAnimation ANCHOR = RawAnimation.begin().thenPlay("misc.anchor");
    private static final RawAnimation ATTACH = RawAnimation.begin().thenPlay("misc.attach");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("move.swim");
    private static final RawAnimation SWIM_IDLE = RawAnimation.begin().thenLoop("misc.swim_idle");
    /** Pausa entre impulsos y entre qué distancias (al cuadrado) merece uno. */
    private static final int JET_EVERY = 30;
    private static final double JET_MIN_SQR = 4.0, JET_MAX_SQR = 144.0, JET_PUSH = 0.55;
    private int jetCooldown;
    private int grabTicks, grabCooldown;
    private float grabTaken;
    private @Nullable LivingEntity victim;

    public NamekNautilusEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        xpReward = 5;
        this.moveControl = new net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl(this, 85, 10, 0.1F, 1.0F, false);
        this.lookControl = new net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl(this, 10);
        setPathfindingMalus(net.minecraft.world.level.pathfinder.PathType.WATER, 0.0F);
    }

    @Override
    protected @NotNull net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(@NotNull Level level) {
        return new net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation(this, level);
    }

    @Override
    public void travel(@NotNull Vec3 input) {
        if (isEffectiveAi() && isInWater() && !isHanging() && !isClimbing() && !isGrabbing()) {
            moveRelative(getSpeed(), input);
            move(net.minecraft.world.entity.MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
            calculateEntityAnimation(false);
        } else {
            super.travel(input);
        }
    }

    @Override
    public boolean canDrownInFluidType(@NotNull net.neoforged.neoforge.fluids.FluidType type) { return false; }

    @Override
    public boolean isPushedByFluid(@NotNull net.neoforged.neoforge.fluids.FluidType type) { return false; }

    /** El chorro: un tirón hacia quien persigue, con burbujas. Solo dentro del agua. */
    private void tickJet() {
        if (jetCooldown > 0) jetCooldown--;
        LivingEntity toward = getTarget() != null ? getTarget() : prey;
        if (jetCooldown > 0 || toward == null || !isInWater() || stun > 0 || eating > 0 || isGrabbing() || isClimbing()) return;
        double d = distanceToSqr(toward);
        if (d < JET_MIN_SQR || d > JET_MAX_SQR || !hasLineOfSight(toward)) return;
        jetCooldown = JET_EVERY;
        setDeltaMovement(getDeltaMovement().add(toward.position().subtract(position()).normalize().scale(JET_PUSH)));
        hasImpulse = true;
        playSound(SoundEvents.SQUID_SQUIRT, 0.7F, 0.7F);
        if (level() instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.BUBBLE, getX(), getY() + 0.5, getZ(), 14, 0.3, 0.2, 0.3, 0.1);
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(HANGING, false);
        builder.define(LIT, true);
        builder.define(GRABBED, -1);
        builder.define(CLIMBING, false);
    }

    public boolean isClimbing() { return entityData.get(CLIMBING); }

    /** Colgado o trepando, los tentáculos y el hilo asoman mucho más allá de su caja: que no desaparezcan al rozar el borde. */
    @Override
    public @NotNull net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        var box = super.getBoundingBoxForCulling();
        return isClimbing() ? box.expandTowards(0, HOME_REACH, 0).inflate(1) : box.inflate(1);
    }

    private void setClimbing(boolean climbing) { entityData.set(CLIMBING, climbing); }

    @Override
    public com.hmc.zenkai.feature.combat.GrabStyle grabStyle() { return com.hmc.zenkai.feature.combat.GrabStyle.CLING; }

    @Override
    public boolean isHolding(@NotNull LivingEntity victim) { return entityData.get(GRABBED) == victim.getId(); }

    public boolean isHanging() { return entityData.get(HANGING); }

    public boolean isLit() { return entityData.get(LIT); }

    public boolean isStunned() { return stun > 0; }

    public boolean isGrabbing() { return entityData.get(GRABBED) >= 0; }

    public @Nullable LivingEntity grabbed() {
        return isGrabbing() && level().getEntity(entityData.get(GRABBED)) instanceof LivingEntity e ? e : null;
    }

    /** Se le echa encima y lo abraza. */
    public void grab(LivingEntity target) {
        letGo();
        entityData.set(GRABBED, target.getId());
        entityData.set(LIT, false);
        grabTicks = 0;
        grabTaken = 0;
        pounce = 0;
        noPhysics = true;
        setNoGravity(true);
        getNavigation().stop();
        playSound(SoundEvents.SLIME_SQUISH, 1.0F, 0.6F);
        // A un jugador lo sujeta el agarre del mod: queda inmóvil y se zafa con la barra (ESPACIO), no solo pegando.
        if (target instanceof net.minecraft.server.level.ServerPlayer player) {
            com.hmc.zenkai.feature.technique.PhysicalCombatServer.startClingGrab(this, player);
            modGrab = com.hmc.zenkai.feature.technique.PhysicalCombatServer.isMobHolding(this);
            // En un choque de haces no se le puede sujetar: tampoco se le engancha.
            if (!modGrab) release();
        }
    }

    private void release() {
        if (!isGrabbing()) return;
        LivingEntity victim = grabbed();
        entityData.set(GRABBED, -1);
        if (modGrab) {
            modGrab = false;
            com.hmc.zenkai.feature.technique.PhysicalCombatServer.endMobGrab(this);
        }
        noPhysics = false;
        setNoGravity(false);
        grabCooldown = GRAB_COOLDOWN;
        if (victim != null) {
            victim.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
            // Vuelve a la altura de sus pies para no quedar dentro de una pared, y se separa.
            setPos(victim.getX(), victim.getY(), victim.getZ());
            Vec3 back = Vec3.directionFromRotation(0, victim.getYHeadRot());
            setDeltaMovement(back.x * 0.4, 0.25, back.z * 0.4);
            hasImpulse = true;
        }
    }

    /** Pegado al pecho de la víctima, mirándola, en los dos lados a la vez (sin el retraso de la interpolación). */
    private void cling(LivingEntity victim) {
        Vec3 ahead = Vec3.directionFromRotation(0, victim.getYHeadRot());
        // Por debajo de los ojos y a un bloque: los tentáculos la rodean sin que la concha le tape la vista.
        double out = victim.getBbWidth() * 0.5 + 0.7;
        setPos(victim.getX() + ahead.x * out, victim.getEyeY() - 1.3, victim.getZ() + ahead.z * out);
        float yaw = victim.getYHeadRot() + 180;
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setDeltaMovement(Vec3.ZERO);
    }

    @Override
    public void tick() {
        super.tick();
        LivingEntity victim = grabbed();
        if (victim != null) cling(victim);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        if (!isGrabbing()) super.lerpTo(x, y, z, yRot, xRot, steps);
    }
    /** Lo deja colgado y encendido donde esté (aparición y gametests). */
    public void hang() {
        entityData.set(HANGING, true);
        entityData.set(LIT, true);
        home = blockPosition();
        returning = 0;
        prey = null;
        setNoGravity(true);
        setDeltaMovement(Vec3.ZERO);
        getNavigation().stop();
        setTarget(null);
        setClimbing(false);
        fuse = 0;
        lightLure();
    }

    /** Dónde cuelga el farol: colgado va boca abajo, así que justo debajo. */
    private BlockPos lurePos() {
        return BlockPos.containing(getX(), getY() - 0.8, getZ());
    }

    /** Luz de verdad mientras cuelga encendido; el bloque se borra solo cuando deja de estarlo. */
    private void lightLure() {
        if (level().isClientSide) return;
        BlockPos at = lurePos();
        if (level().getBlockState(at).isAir()) {
            level().setBlockAndUpdate(at, ModBlocks.NAMEK_LURE_LIGHT.get().defaultBlockState());
        }
    }

    private void darkenLure() {
        BlockPos at = lurePos();
        if (!level().isClientSide && level().getBlockState(at).is(ModBlocks.NAMEK_LURE_LIGHT.get())) {
            level().removeBlock(at, false);
        }
    }

    @Override
    public void remove(@NotNull RemovalReason reason) {
        if (modGrab && !level().isClientSide) com.hmc.zenkai.feature.technique.PhysicalCombatServer.endMobGrab(this);
        if (reason.shouldDestroy()) darkenLure();
        super.remove(reason);
    }

    private void letGo() {
        if (isHanging()) darkenLure();
        entityData.set(HANGING, false);
        setNoGravity(false);
        setClimbing(false);
        fuse = 0;
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.0D);
        // Flotar lo sacaría del agua, que es su casa; a cambio, pasea nadando.
        this.goalSelector.removeAllGoals(g -> g instanceof net.minecraft.world.entity.ai.goal.FloatGoal);
        this.goalSelector.addGoal(6, new net.minecraft.world.entity.ai.goal.RandomSwimmingGoal(this, 1.0D, 40) {
            @Override
            public boolean canUse() { return isInWater() && super.canUse(); }
        });
        this.goalSelector.addGoal(-2, new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this, NamekCrabMotherEntity.class,
                10.0F, 1.0D, 1.4D) {
            @Override
            public boolean canUse() { return !isHanging() && !isGrabbing() && super.canUse(); }

            @Override
            public void start() {
                setTarget(null);
                super.start();
            }
        });
        this.goalSelector.addGoal(-1, new ClingGoal());
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 10, true, false,
                p -> !isHanging() && fed == 0 && distanceToSqr(p) < 100));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, NamekCrabEntity.class, 20, true, false,
                c -> !isHanging() && fed == 0 && distanceToSqr(c) < 64));
    }

    /** Colgado, trepando o aturdido no anda ni mira: le quita los mandos al resto de metas. */
    private final class ClingGoal extends Goal {
        private ClingGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

        @Override
        public boolean canUse() { return isHanging() || isClimbing() || isGrabbing() || stun > 0 || eating > 0 || prey != null || ram > 0; }

        @Override
        public void start() { getNavigation().stop(); }
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (stun > 0) stun--;
        tickRam();
        if (grabCooldown > 0) grabCooldown--;
        if (huntCooldown > 0) huntCooldown--;
        if (fed > 0) {
            fed--;
            setTarget(null);
        } else if (!isHanging() && tickCount % 10 == 0) {
            seekBait();
        }
        if (isGrabbing()) tickGrab();
        else if (isHanging()) tickHanging();
        else if (eating > 0) tickEating();
        else if (!tickHunt()) tickGrounded();
        tickJet();
    }

    /** Persigue a su presa; las que flotan las atrapa de un salto. Devuelve si está en ello. */
    private boolean tickHunt() {
        if (huntCooldown > 0 || fed > 0 || stun > 0 || isClimbing() || getTarget() != null) {
            prey = null;
            return false;
        }
        if (prey == null) {
            if (tickCount % 10 != 0) return false;
            prey = level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, getBoundingBox().inflate(10.0, 8.0, 10.0),
                            m -> isPrey(m) && m.isAlive() && !m.hasCustomName() && hasLineOfSight(m))
                    .stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
            hunting = 0;
            caught = false;
            if (prey == null) return false;
            getNavigation().stop();
        }
        if (!prey.isAlive() || distanceToSqr(prey) > 256 || ++hunting > HUNT_TIME) {
            prey = null;
            huntCooldown = 200;
            return false;
        }
        getLookControl().setLookAt(prey, 30F, 60F);
        if (biteCooldown > 0) biteCooldown--;
        if (!caught && getBoundingBox().inflate(0.6).intersects(prey.getBoundingBox())) caught = true;
        if (caught) {
            // Atrapada entre los tentáculos, delante de la boca: si no, al primer mordisco se escapaba.
            Vec3 mouth = position().add(Vec3.directionFromRotation(0, yBodyRot).scale(0.8));
            prey.setPos(mouth.x, mouth.y + 0.1, mouth.z);
            prey.setDeltaMovement(Vec3.ZERO);
            getNavigation().stop();
            if (biteCooldown > 0) return true;
            biteCooldown = BITE_EVERY;
            triggerAnim(MELEE_CONTROLLER, "bite");
            playSound(SoundEvents.TURTLE_HURT_BABY, 0.7F, 0.7F);
            // La caza a mordiscos: la presa lo acusa y huye. Solo el último la engulle, sin dejar botín.
            float damage = prey.getMaxHealth() / BITES_TO_KILL + 0.1F;
            float left = prey.getHealth() - damage;
            if (left > 0) {
                // El golpe va aparte de la vida: la escala de combate convertía un mordisco en muerte. El daño mínimo da el
                // destello, la huida y la tinta; apuntado antes el agresor, el calamar sabe de quién escapar.
                prey.invulnerableTime = 0;
                prey.setLastHurtByMob(this);
                prey.hurt(damageSources().generic(), 0.01F);
                prey.setHealth(left);
                return true;
            }
            ItemStack bite = new ItemStack(prey instanceof NamekFrogEntity
                    ? com.hmc.zenkai.registry.ModItems.NAMEK_FROG_LEGS.get() : com.hmc.zenkai.registry.ModItems.NAMEK_LAMP_GLAND.get());
            prey.discard();
            prey = null;
            caught = false;
            huntCooldown = HUNT_COOLDOWN;
            chew(bite);
            return true;
        }
        if (lunge > 0) lunge--;
        double dx = prey.getX() - getX(), dz = prey.getZ() - getZ();
        if (lunge == 0 && onGround() && dx * dx + dz * dz < 20) {
            Vec3 to = prey.position().subtract(position());
            setDeltaMovement(to.x * 0.22, Math.max(0.3, Math.min(0.9, to.y * 0.25 + 0.2)), to.z * 0.22);
            hasImpulse = true;
            lunge = 25;
            triggerAnim(MELEE_CONTROLLER, "lunge");
        } else if ((onGround() || isInWater()) && hunting % 10 == 1) {
            getNavigation().moveTo(prey.getX(), isInWater() ? prey.getY() : getY(), prey.getZ(), 1.2D);
        }
        return true;
    }

    private static boolean isPrey(LivingEntity e) {
        return e instanceof NamekJellyfishEntity || e instanceof NamekFrogEntity || e instanceof net.minecraft.world.entity.animal.Squid;
    }

    /** Se para a masticar, con su clip y migas de lo que come. */
    private void chew(ItemStack food) {
        chewed = food;
        eating = EAT_TICKS;
        getNavigation().stop();
        triggerAnim(MELEE_CONTROLLER, "eat");
    }

    public boolean isEating() { return eating > 0; }

    private void tickEating() {
        eating--;
        if (eating % 5 != 0 || !(level() instanceof net.minecraft.server.level.ServerLevel server)) return;
        Vec3 mouth = position().add(Vec3.directionFromRotation(0, yBodyRot).scale(0.7)).add(0, 0.4, 0);
        server.sendParticles(new net.minecraft.core.particles.ItemParticleOption(net.minecraft.core.particles.ParticleTypes.ITEM, chewed),
                mouth.x, mouth.y, mouth.z, 6, 0.1, 0.1, 0.1, 0.05);
        playSound(SoundEvents.GENERIC_EAT, 0.9F, 0.6F);
    }

    /** Comida tirada cerca: suelta a quien tenga, va a por ella y se queda tranquilo un rato. */
    public boolean seekBait() {
        var bait = level().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, getBoundingBox().inflate(5.0),
                i -> i.isAlive() && i.getItem().is(BAIT));
        if (bait.isEmpty()) return false;
        var food = bait.getFirst();
        release();
        if (distanceToSqr(food) > 4.0) {
            setTarget(null);
            getNavigation().moveTo(food, 1.2D);
            return false;
        }
        ItemStack bite = food.getItem().copyWithCount(1);
        food.getItem().shrink(1);
        if (food.getItem().isEmpty()) food.discard();
        fed = FED_TICKS;
        setTarget(null);
        setLastHurtByMob(null);
        chew(bite);
        return true;
    }

    private void tickGrab() {
        LivingEntity victim = grabbed();
        if (victim == null || !victim.isAlive() || victim.level() != level() || distanceToSqr(victim) > 36
                || victim instanceof Player p && (p.isCreative() || p.isSpectator())
                || ++grabTicks > (modGrab ? MOD_GRAB_TICKS : GRAB_TICKS)
                // Se ha zafado con la barra, la evasiva o la Transmisión Instantánea.
                || modGrab && !com.hmc.zenkai.feature.technique.PhysicalCombatServer.isMobHolding(this)) {
            release();
            return;
        }
        if (!modGrab) victim.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 3, false, false), this);
        if (grabTicks % SQUEEZE_EVERY == 0 && super.doHurtTarget(victim)) {
            playSound(SoundEvents.SLIME_SQUISH, 0.8F, 0.5F);
            // La mordida de quien ya te tiene sujeto envenena; el golpe suelto, no.
            victim.addEffect(new MobEffectInstance(MobEffects.POISON, POISON_TICKS, 0), this);
        }
    }

    private void tickHanging() {
        setDeltaMovement(Vec3.ZERO);
        // Le han picado el techo: se cae sin más.
        if (ceilingAbove(1) < 0) {
            letGo();
            return;
        }
        if (tickCount % 10 == 0 && isLit()) lightLure();
        if (fuse > 0) {
            if (--fuse == 0) {
                letGo();
                if (victim != null && victim.isAlive()) setTarget(victim);
                pounce = 60;
                triggerAnim(MELEE_CONTROLLER, "lunge");
            }
            return;
        }
        if (tickCount % 5 != 0) return;
        // Colgado también se deja caer sobre una medusa o una rana que pase por debajo.
        if (huntCooldown == 0 && fed == 0 && !level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                getBoundingBox().inflate(AMBUSH_SIDE, 0, AMBUSH_SIDE).expandTowards(0, -AMBUSH_DEPTH, 0),
                m -> isPrey(m) && m.isAlive() && m.getY() < getY() && hasLineOfSight(m)).isEmpty()) {
            letGo();
            entityData.set(LIT, false);
            return;
        }
        victim = level().getEntitiesOfClass(Player.class, getBoundingBox().inflate(AMBUSH_SIDE, 0, AMBUSH_SIDE)
                        .expandTowards(0, -AMBUSH_DEPTH, 0),
                p -> p.isAlive() && !p.isCreative() && !p.isSpectator() && p.getY() < getY() && hasLineOfSight(p))
                .stream().findFirst().orElse(null);
        if (victim != null) {
            fuse = FUSE;
            entityData.set(LIT, false);
            darkenLure();
            playSound(SoundEvents.SCULK_CLICKING, 1.0F, 0.6F);
        }
    }

    private void tickGrounded() {
        if (pounce > 0) {
            pounce--;
            LivingEntity t = getTarget();
            if (t != null && getBoundingBox().inflate(0.8).intersects(t.getBoundingBox()) && doHurtTarget(t)) {
                pounce = 0;
                if (!isGrabbing()) triggerAnim(MELEE_CONTROLLER, "bite");
            }
            if (onGround()) pounce = 0;
        }
        if (isClimbing()) {
            tickClimb();
            return;
        }
        if (getTarget() != null || stun > 0 || !onGround() && !isInWater()) {
            calm = 0;
        } else if (++calm >= CALM_BEFORE_CLIMB) {
            // Primero vuelve debajo de donde colgaba; si no llega en un rato, trepa donde esté.
            if (home != null && returning < RETURN_TIME) {
                double dx = home.getX() + 0.5 - getX(), dz = home.getZ() + 0.5 - getZ();
                if (dx * dx + dz * dz > 1.0) {
                    if (returning++ % 10 == 0) getNavigation().moveTo(home.getX() + 0.5, getY(), home.getZ() + 0.5, 1.0D);
                    return;
                }
            }
            calm = 0;
            returning = 0;
            if (ceilingAbove(HOME_REACH) > 0) {
                setClimbing(true);
                anchor = ANCHOR_TICKS;
                climbTicks = 0;
                setNoGravity(true);
                getNavigation().stop();
                setPos(Math.floor(getX()) + 0.5, getY(), Math.floor(getZ()) + 0.5);
                triggerAnim(MELEE_CONTROLLER, "anchor");
                playSound(SoundEvents.SPIDER_AMBIENT, 0.6F, 0.6F);
            }
        }
    }

    /** Sube a tirones por el hilo, al compás de los tentáculos; arriba se voltea y se descuelga. */
    private void tickClimb() {
        int gap = ceilingAbove(HOME_REACH);
        if (getTarget() != null || gap < 0 || stun > 0) {
            letGo();
            return;
        }
        if (anchor > 0) {
            anchor--;
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (gap == 0 || verticalCollision && !onGround() && climbTicks > 2 && getDeltaMovement().y <= 0.001) {
            hang();
            triggerAnim(MELEE_CONTROLLER, "attach");
            playSound(SoundEvents.SLIME_SQUISH, 0.8F, 0.8F);
            return;
        }
        double heave = Math.max(0, Math.sin(2 * Math.PI * climbTicks++ / HEAVE_TICKS));
        if (climbTicks % HEAVE_TICKS == 1) playSound(SoundEvents.SLIME_SQUISH_SMALL, 0.4F, 0.7F);
        setDeltaMovement(0, 0.04 + 0.16 * heave, 0);
    }

    /** La embestida: aviso quieto mirando a la víctima y carrera recta, que se esquiva apartándose. */
    private void tickRam() {
        if (ramCooldown > 0) ramCooldown--;
        LivingEntity target = getTarget();
        if (ram == 0) {
            if (ramCooldown > 0 || target == null || isHanging() || isClimbing() || isGrabbing() || stun > 0 || eating > 0
                    || pounce > 0 || !onGround() && !isInWater()) return;
            double d = distanceToSqr(target);
            if (d < RAM_MIN_SQR || d > RAM_MAX_SQR || !hasLineOfSight(target)) return;
            ram = RAM_WINDUP + RAM_DASH;
            ramCooldown = RAM_EVERY;
            getNavigation().stop();
            triggerAnim(MELEE_CONTROLLER, "ram");
            playSound(SoundEvents.PUFFER_FISH_BLOW_UP, 1.0F, 0.6F);
            return;
        }
        if (stun > 0 || isGrabbing() || isHanging()) {
            ram = 0;
            return;
        }
        ram--;
        getNavigation().stop();
        if (ram >= RAM_DASH) {
            // Hasta el final del aviso sigue apuntando; después ya no corrige.
            if (target != null) {
                ramAim = target.position().subtract(position()).normalize();
                float yaw = (float) (net.minecraft.util.Mth.atan2(ramAim.z, ramAim.x) * 180 / Math.PI) - 90;
                setYRot(yaw);
                yBodyRot = yHeadRot = yaw;
            }
            setDeltaMovement(getDeltaMovement().multiply(0, 1, 0));
            if (ram == RAM_DASH) playSound(SoundEvents.SQUID_SQUIRT, 1.0F, 0.6F);
            return;
        }
        setDeltaMovement(ramAim.x * RAM_SPEED, isInWater() ? ramAim.y * RAM_SPEED : getDeltaMovement().y, ramAim.z * RAM_SPEED);
        hasImpulse = true;
        if (level() instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(isInWater() ? net.minecraft.core.particles.ParticleTypes.BUBBLE : net.minecraft.core.particles.ParticleTypes.POOF,
                    getX(), getY() + 0.5, getZ(), 6, 0.3, 0.2, 0.3, 0.02);
        }
        if (target != null && getBoundingBox().inflate(0.4).intersects(target.getBoundingBox())) {
            float damage = (float) getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * RAM_DAMAGE;
            if (target.hurt(damageSources().mobAttack(this), damage)) target.knockback(1.6, -ramAim.x, -ramAim.z);
            playSound(SoundEvents.SHIELD_BLOCK, 1.0F, 0.6F);
            setDeltaMovement(Vec3.ZERO);
            ram = 0;
        } else if (horizontalCollision) {
            ram = 0;
        }
    }

    /** ¿Está en mitad de una embestida? */
    public boolean isRamming() { return ram > 0; }

    /** Bloques de aire entre su coronilla y el techo (0 = pegado), o -1 si no hay techo en ese alcance. */
    private int ceilingAbove(int reach) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        int top = (int) Math.floor(getBoundingBox().maxY + 0.01);
        for (int i = 0; i <= reach; i++) {
            at.set(getX(), top + i, getZ());
            if (level().getBlockState(at).isFaceSturdy(level(), at, net.minecraft.core.Direction.DOWN)) return i;
        }
        return -1;
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        boolean wasHanging = isHanging() || isClimbing();
        float before = getHealth();
        boolean hit = super.hurt(source, amount);
        if (!hit || level().isClientSide) return hit;
        if (source.getEntity() instanceof Player) fed = 0;
        boolean ki = source.typeHolder().unwrapKey().map(k -> k.location().getPath().startsWith("ki_")).orElse(false);
        if (isGrabbing()) {
            grabTaken += before - getHealth();
            if (ki || grabTaken >= getMaxHealth() * BREAK_PERCENT / 100F || isDeadOrDying()) release();
            else return true;
        } else if (wasHanging) {
            letGo();
            entityData.set(LIT, false);
        } else {
            return true;
        }
        if (ki) {
            stun = STUN_TICKS;
            playSound(SoundEvents.TURTLE_HURT, 1.0F, 0.5F);
        }
        return true;
    }

    @Override
    public boolean doHurtTarget(@NotNull Entity target) {
        if (stun > 0 || isGrabbing() || isRamming()) return false;
        boolean hit = super.doHurtTarget(target);
        // Un bloqueo (hit falso) lo para: no hay abrazo.
        if (hit && grabCooldown == 0 && target instanceof LivingEntity living && living.isAlive()
                && !(living instanceof NamekCrabEntity)
                && !(living instanceof NamekFrogEntity) && !(living instanceof NamekJellyfishEntity)) {
            grab(living);
        }
        return hit;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, @NotNull DamageSource source) { return false; }

    @Override
    public boolean isPushable() { return !isHanging() && !isGrabbing() && super.isPushable(); }

    @Override
    protected boolean shouldDespawnInPeaceful() { return true; }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        SpawnGroupData out = super.finalizeSpawn(level, difficulty, reason, data);
        BlockPos ceiling = findCeiling(level, blockPosition(), HOME_REACH);
        if (ceiling != null) {
            moveTo(getX(), ceiling.getY() - getBbHeight(), getZ(), getYRot(), 0);
            hang();
        }
        return out;
    }

    private static @Nullable BlockPos findCeiling(LevelAccessor level, BlockPos from, int reach) {
        BlockPos.MutableBlockPos at = from.mutable();
        for (int i = 0; i <= reach; i++, at.move(0, 1, 0)) {
            BlockState state = level.getBlockState(at);
            if (state.isFaceSturdy(level, at, net.minecraft.core.Direction.DOWN)) return at.immutable();
        }
        return null;
    }

    /**
     * Bajo tierra: ni ve el cielo ni está cerca de la superficie del TERRENO. La altura sale del generador y no del mapa de
     * alturas del mundo, que cuenta hojas y construcciones: bajo un ajisa o la nave, el suelo pasaba por cueva.
     */
    public static boolean underground(net.minecraft.world.level.ServerLevelAccessor level, BlockPos pos) {
        if (level.canSeeSky(pos) || pos.getY() >= level.getHeight(Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ()) - 8) return false;
        var server = level.getLevel();
        var chunks = server.getChunkSource();
        return pos.getY() < chunks.getGenerator().getBaseHeight(pos.getX(), pos.getZ(), Heightmap.Types.OCEAN_FLOOR_WG,
                server, chunks.randomState()) - 8;
    }

    public static boolean checkSpawnRules(EntityType<NamekNautilusEntity> type, ServerLevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        if (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION) return true;
        // Lo barato primero: medir el terreno del generador es lo único que cuesta.
        if (level.getBrightness(LightLayer.BLOCK, pos) > 0 || !level.getBlockState(pos).isAir() || !underground(level, pos)) return false;
        BlockPos ceiling = findCeiling(level, pos, 8);
        if (ceiling == null) return false;
        for (int i = 1; i <= SPAWN_DROP; i++) {
            if (!level.getBlockState(ceiling.below(i)).isAir()) return false;
        }
        return level.getEntitiesOfClass(NamekNautilusEntity.class, new AABB(pos).inflate(SPACING)).isEmpty();
    }

    @Override
    protected String meleeSwingTrigger() { return "bite"; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 6, state -> {
            if (isGrabbing()) return state.setAndContinue(GRAB);
            if (isHanging()) return state.setAndContinue(HANG);
            if (isInWater()) return state.setAndContinue(state.isMoving() ? SWIM : SWIM_IDLE);
            if (isClimbing()) return state.setAndContinue(CLIMB);
            if (!onGround()) return state.setAndContinue(FALL);
            return state.setAndContinue(state.isMoving() ? WALK : IDLE);
        }));
        controllers.add(new AnimationController<>(this, MELEE_CONTROLLER, 1, state -> PlayState.STOP)
                .triggerableAnim("bite", BITE).triggerableAnim("eat", EAT).triggerableAnim("lunge", LUNGE)
                .triggerableAnim("anchor", ANCHOR).triggerableAnim("attach", ATTACH)
                .triggerableAnim("ram", RAM));
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Hanging", isHanging());
        if (home != null) tag.putLong("Home", home.asLong());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.getBoolean("Hanging")) hang();
        else if (isNoGravity()) setNoGravity(false);
        if (tag.contains("Home")) home = BlockPos.of(tag.getLong("Home"));
    }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.TURTLE_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.TURTLE_DEATH; }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 30.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.17D)
                .add(Attributes.ATTACK_DAMAGE, 5.0D)
                .add(Attributes.FOLLOW_RANGE, 20.0D)
                .add(Attributes.STEP_HEIGHT, 1.0D);
    }
}
