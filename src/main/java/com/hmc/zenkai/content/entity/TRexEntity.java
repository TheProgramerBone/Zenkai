package com.hmc.zenkai.content.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekSauropodEntity;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * T-Rex: el dinosaurio de cresta y púas que persigue a Bulma (hay uno solo; aparece en Namek y en el páramo rocoso del Overworld). Cazador solitario:
 * ataca a cualquier jugador que se le acerque y, de vez en cuando, caza un saurópodo.
 * <p>
 * Dos ataques: el mordisco, con aviso y solo por delante (es el golpe básico de {@link ZenkaiDefaultMob} con clip propio), y el
 * coletazo a quien se le pone detrás. Al fijar un objetivo lejano se planta y ruge.
 * <p>
 * Mide unos doce bloques de largo (el modelo dibujado a escala {@link #SIZE}): la caja de la entidad es el torso, y cabeza, cuello y cola son {@link HitboxPart}. Modelo y clips:
 * {@code tools/gen_trex.py}; los ticks de contacto de aquí son los segundos de contacto de allí. Su PL y su daño salen de la
 * ficha {@code zenkai_entities/trex.json}.
 */
public class TRexEntity extends ZenkaiDefaultMob {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("move.run");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("attack.bite");
    private static final RawAnimation TAIL = RawAnimation.begin().thenPlay("attack.tail");
    private static final RawAnimation ROAR = RawAnimation.begin().thenPlay("misc.roar");

    /** Tamaño sobre el modelo de gen_trex.py. Las medidas de abajo son del modelo a 1 y se multiplican por {@code getScale()}. */
    private static final double SIZE = 1.2;
    /**
     * Acelerón de caza. Sin él nunca alcanza a su presa: el saurópodo huye a 0,2 x 1,7 = 0,34 y el T-Rex persigue a
     * 0,26 x 1,2 = 0,31.
     */
    private static final AttributeModifier HUNT_SPRINT = new AttributeModifier(
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "trex_hunt"), 0.4, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);

    /** Contacto de cada clip en ticks, más el de transición del controlador (BITE_CONTACT y TAIL_CONTACT en gen_trex.py). */
    public static final int BITE_CONTACT_TICKS = 10, TAIL_CONTACT_TICKS = 11;
    private static final int BITE_TICKS = 20, TAIL_TICKS = 23, ROAR_TICKS = 33;
    private static final int TAIL_COOLDOWN = 70, ROAR_COOLDOWN = 400;
    /** Más cerca que esto no pierde el tiempo rugiendo: muerde. */
    private static final double ROAR_MIN_DISTANCE = 7.0;

    /** Centro de la boca por delante del cuerpo al morder, y media anchura de la zona que alcanza. */
    private static final double MOUTH_FORWARD = 3.1, MOUTH_HALF = 1.1;
    /** Hasta dónde barre la cola, medido desde el centro del cuerpo. */
    private static final double TAIL_REACH = 6.0;

    /** Bloques/s a los que el pie apoyado no patina en cada clip (los imprime gen_trex.py). */
    private static final double WALK_PACE = 2.1, RUN_PACE = 5.6;

    /** Entre caza y caza de saurópodos: de 10 a 20 minutos, para que no vacíe la llanura. */
    private static final int HUNT_COOLDOWN = 12000;
    /** Lo que insiste tras una presa antes de dejarla. */
    private static final int HUNT_TICKS = 600;

    /** Parte de los intentos de aparición que prosperan al generar el terreno y en caliente: un cazador no puede ser común. */
    private static final float GENERATION_SPAWN_CHANCE = 0.5F, NATURAL_SPAWN_CHANCE = 0.1F;
    /** En caliente no sale otro si ya hay uno a esta distancia. */
    private static final double TERRITORY = 96.0;

    private final HitboxPart<?>[] parts = {
            new HitboxPart<>(this, 1.9F, 2.1F, 2.75F, 2.0F),   // cabeza
            new HitboxPart<>(this, 1.3F, 1.5F, 1.6F, 2.0F),    // cuello
            new HitboxPart<>(this, 1.5F, 1.8F, -2.0F, 1.1F),   // cola, de la base a la punta
            new HitboxPart<>(this, 1.2F, 1.3F, -3.4F, 1.1F),
            new HitboxPart<>(this, 1.0F, 1.0F, -4.6F, 1.2F),
            new HitboxPart<>(this, 0.8F, 0.8F, -5.6F, 1.2F)
    };

    private int roarTicks, roarCooldown;
    private int tailTicks, tailCooldown;
    private float plantedYaw;
    private int huntCooldown = -1;
    private int huntTicks;
    /** Cliente: ritmo del clip de paso. Cambia por escalones, porque GeckoLib lo multiplica por el tiempo del ciclo y saltaría. */
    private double pace, stride = 1.0;

    public TRexEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        // Ids seguidos para el animal y sus partes: el cliente los deduce del suyo (ver setId), como el dragón del End.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
    }

    @Override
    public void setId(int id) {
        super.setId(id);
        if (parts == null) return;
        for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() { return true; }

    @Override
    public net.neoforged.neoforge.entity.PartEntity<?> @NotNull [] getParts() { return parts; }

    /** El modelo sale mucho de la caja: con la de serie desaparecería con la cabeza o la cola todavía en pantalla. */
    @Override
    public @NotNull AABB getBoundingBoxForCulling() {
        double s = getScale();
        return getBoundingBox().inflate(5.5 * s, 2.5 * s, 5.5 * s);
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.2D);
        // Sin avisar a otros: es un cazador solitario.
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, NamekSauropodEntity.class, 20, true, false,
                prey -> huntCooldown == 0));
    }

    @Override
    protected String meleeSwingTrigger() { return "bite"; }

    @Override
    protected int meleeContactTicks() { return BITE_CONTACT_TICKS; }

    @Override
    protected int meleeSwingTicks() { return BITE_TICKS; }

    /** Rugiendo o dando el coletazo: plantado y sin morder (los clips se pisarían). */
    private boolean busy() { return roarTicks > 0 || tailTicks > 0; }

    // ── Mordisco: donde está la boca ─────────────────────────────────────────

    private Vec3 ahead(double blocks) {
        double yaw = Math.toRadians(yBodyRot);
        return position().add(-Math.sin(yaw) * blocks, 0, Math.cos(yaw) * blocks);
    }

    /** Del torso a la boca. La de vainilla mide lo mismo en cualquier dirección y no llegaba ni a medio cuello. */
    @Override
    protected @NotNull AABB getAttackBoundingBox() {
        double s = getScale(), half = MOUTH_HALF * s;
        Vec3 mouth = ahead(MOUTH_FORWARD * s);
        return getBoundingBox().minmax(new AABB(mouth.x - half, getY(), mouth.z - half,
                mouth.x + half, getY() + 3.4 * s, mouth.z + half));
    }

    /** ¿Está en el arco de delante? 0 = justo al costado, 1 = justo delante. */
    private double frontness(Entity e) {
        Vec3 to = new Vec3(e.getX() - getX(), 0, e.getZ() - getZ());
        if (to.lengthSqr() < 1.0E-4) return 1.0;
        return to.normalize().dot(ahead(1.0).subtract(position()));
    }

    @Override
    public boolean isWithinMeleeAttackRange(@NotNull LivingEntity target) {
        return !busy() && frontness(target) > 0.5 && super.isWithinMeleeAttackRange(target);
    }

    /** Sin el margen de serie: el aviso dura medio segundo y apartarse tiene que servir. */
    @Override
    protected boolean meleeStillReaches(LivingEntity t) {
        return frontness(t) > 0.4 && getAttackBoundingBox().intersects(t.getHitbox());
    }

    @Override
    public void startMeleeSwing(LivingEntity target) {
        super.startMeleeSwing(target);
        playSound(SoundEvents.RAVAGER_ATTACK, 1.0F, 0.75F);
    }

    @Override
    protected void onMeleeContact() {
        playSound(SoundEvents.EVOKER_FANGS_ATTACK, 1.0F, 0.6F);
    }

    // ── Rugido, coletazo y caza ──────────────────────────────────────────────

    /** Ruge al fijar un objetivo lejano, como mucho una vez cada {@link #ROAR_COOLDOWN} ticks: perderlo un momento no lo repite. */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        LivingEntity before = getTarget();
        super.setTarget(target);
        if (level().isClientSide() || getTarget() == before) return;
        huntTicks = 0;
        if (before instanceof NamekSauropodEntity) rest();
        LivingEntity now = getTarget();
        if (now != null && before == null && roarCooldown <= 0 && !busy() && distanceTo(now) > ROAR_MIN_DISTANCE) {
            roarTicks = ROAR_TICKS;
            roarCooldown = ROAR_COOLDOWN;
            triggerAnim("Roar", "roar");
            playSound(SoundEvents.RAVAGER_ROAR, 2.5F, 0.65F);
        }
    }

    private void rest() { huntCooldown = HUNT_COOLDOWN + random.nextInt(HUNT_COOLDOWN); }

    /** Deja lista la próxima caza en esos ticks (comando de pruebas y gametests). */
    public void makeHungry(int ticks) { huntCooldown = ticks; }

    public int huntCooldown() { return huntCooldown; }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (huntCooldown < 0) huntCooldown = random.nextInt(HUNT_COOLDOWN);
        else if (huntCooldown > 0) huntCooldown--;
        if (roarCooldown > 0) roarCooldown--;
        if (tailCooldown > 0) tailCooldown--;

        LivingEntity target = getTarget();
        if (target instanceof NamekSauropodEntity && ++huntTicks > HUNT_TICKS) {
            setTarget(null);
            target = null;
        }
        sprint(target instanceof NamekSauropodEntity);

        if (tailTicks > 0) {
            tailTicks--;
            plant();
            setYRot(plantedYaw);
            setYBodyRot(plantedYaw);
            setYHeadRot(plantedYaw);
            if (TAIL_TICKS - tailTicks == TAIL_CONTACT_TICKS) landTail();
        } else if (roarTicks > 0) {
            roarTicks--;
            plant();
            if (target != null) getLookControl().setLookAt(target, 30F, 30F);
        } else if (target != null && isWithinMeleeAttackRange(target)) {
            // Ya lo tiene en la boca: si siguiera andando lo dejaría debajo del pecho.
            plant();
            getLookControl().setLookAt(target, 30F, 30F);
        }
        if (!busy() && tailCooldown <= 0 && !isMeleeStrikePlaying() && !StunState.isStunned(this) && target != null && inTailArc(target)) {
            tailWhip();
        }
    }

    private void sprint(boolean on) {
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.hasModifier(HUNT_SPRINT.id()) == on) return;
        if (on) speed.addTransientModifier(HUNT_SPRINT);
        else speed.removeModifier(HUNT_SPRINT.id());
    }

    private void plant() {
        getNavigation().stop();
        getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
    }

    /** Detrás, al alcance de la cola y a su altura. */
    private boolean inTailArc(Entity e) {
        double dy = e.getY() - getY();
        double s = getScale();
        return frontness(e) < -0.35 && e.position().subtract(position()).horizontalDistance() < TAIL_REACH * s
                && dy > -1.5 && dy < 3.0 * s;
    }

    /** Coletazo: se planta, y al pasar la cola pega y lanza a lo que tenga detrás. Público para los gametests. */
    public void tailWhip() {
        tailTicks = TAIL_TICKS;
        tailCooldown = TAIL_COOLDOWN;
        plantedYaw = yBodyRot;
        triggerAnim("Tail", "tail");
        playSound(SoundEvents.RAVAGER_ATTACK, 1.0F, 0.6F);
    }

    private void landTail() {
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5F, 0.5F);
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(TAIL_REACH * getScale(), 1.0, TAIL_REACH * getScale()),
                e -> e != this && e.isAlive() && !(e instanceof TRexEntity) && inTailArc(e))) {
            if (e != getTarget() && !canAttack(e)) continue;
            if (hurtWithoutSwing(e)) e.knockback(1.6, getX() - e.getX(), getZ() - e.getZ());
        }
    }

    @Override
    public void tick() {
        super.tick();
        for (HitboxPart<?> part : parts) part.follow();
        if (level().isClientSide()) tickStride();
    }

    private void tickStride() {
        double moved = Math.hypot(getX() - xo, getZ() - zo) * 20;
        pace += (moved - pace) * 0.2;
        double want = Mth.clamp(pace / ((isAggressive() ? RUN_PACE : WALK_PACE) * getScale()), 0.6, 2.0);
        if (Math.abs(want - stride) > 0.2) stride = want;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 4, state -> {
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(isAggressive() ? RUN : WALK);
        }).setAnimationSpeedHandler(rex -> rex.pace < 0.2 ? 1.0 : rex.stride));
        controllers.add(new AnimationController<>(this, "Roar", 2, state -> PlayState.STOP).triggerableAnim("roar", ROAR));
        controllers.add(new AnimationController<>(this, "Tail", 1, state -> PlayState.STOP).triggerableAnim("tail", TAIL));
        // El último gana en los huesos que comparten: el mordisco nunca queda tapado.
        controllers.add(new AnimationController<>(this, MELEE_CONTROLLER, 1, state -> PlayState.STOP).triggerableAnim("bite", BITE));
    }

    // ── Aparición y guardado ─────────────────────────────────────────────────

    /** Como los animales: los que nacen con el terreno siguen ahí cuando llega el jugador. */
    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) { return false; }

    /** Sobre suelo natural; el resto del reparto lo decide el bioma. */
    public static boolean checkSpawnRules(EntityType<TRexEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        BlockState below = level.getBlockState(pos.below());
        if (!below.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get()) && !below.is(ModBlocks.NAMEKIAN_SAND.get())
                && !below.is(ModBlocks.ROCKY_BLOCK.get())
                && !below.is(BlockTags.DIRT) && !below.is(BlockTags.SAND)) return false;
        if (reason == MobSpawnType.CHUNK_GENERATION) return random.nextFloat() < GENERATION_SPAWN_CHANCE;
        if (reason != MobSpawnType.NATURAL) return true;
        return random.nextFloat() < NATURAL_SPAWN_CHANCE
                && level.getEntitiesOfClass(TRexEntity.class, new AABB(pos).inflate(TERRITORY)).isEmpty();
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("HuntCooldown", huntCooldown);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("HuntCooldown")) huntCooldown = tag.getInt("HuntCooldown");
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.RAVAGER_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.RAVAGER_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.RAVAGER_DEATH; }

    /** Voz más grave que la del devastador, del que son los sonidos. */
    @Override
    public float getVoicePitch() { return super.getVoicePitch() * 0.75F; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.RAVAGER_STEP, 0.6F, 0.65F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 80.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.26D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.FOLLOW_RANGE, 28.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8D)
                .add(Attributes.STEP_HEIGHT, 1.5D)
                .add(Attributes.SCALE, SIZE);
    }
}
