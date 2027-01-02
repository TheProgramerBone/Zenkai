package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.TRexEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowParentGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveToBlockGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Saurópodo de Namek: ganado grande de la superficie. Hereda del {@link Animal} de vainilla (cría, edad, tentación) y no de
 * ZenkaiDefaultMob: su PL y su daño salen de la ficha {@code zenkai_entities/namek_sauropod.json}, que vale para cualquier
 * entidad viva.
 * <p>
 * Un adulto al que le pegan huye; si le pegan a una CRÍA, los adultos cercanos cargan contra quien fue. Quien ve un T-Rex
 * despierto o recibe un golpe da la voz de alarma y la manada entera huye junta. De vez en cuando se
 * acerca a un arbusto de baya namek con fruto y se lo come (nunca rompe el arbusto). Modelo, cría y clips:
 * {@code tools/gen_namek_sauropod.py}.
 */
public class NamekSauropodEntity extends Animal implements GeoEntity {
    private static final EntityDataAccessor<Boolean> DATA_RUNNING =
            SynchedEntityData.defineId(NamekSauropodEntity.class, EntityDataSerializers.BOOLEAN);

    /** Radio en el que un adulto se da por enterado de que le pegaron a una cría. */
    public static final double DEFEND_RADIUS = 16.0;
    /** Lo que aguanta persiguiendo desde el último golpe a una cría, y a qué distancia lo deja estar. */
    private static final int DEFEND_TICKS = 300;
    private static final double GIVE_UP_DISTANCE = 28.0;

    /** Duración del clip misc.eat y el tick en que desaparece el fruto. */
    private static final int EAT_TICKS = 60;
    private static final int EAT_BITE_TICK = 30;
    /** Espera entre comidas: mínimo y holgura aleatoria. */
    private static final int EAT_COOLDOWN = 900, EAT_COOLDOWN_SPREAD = 900;
    /** Lo que una comida le quita a la espera para volver a criar (la de vainilla son 6000). */
    public static final int EAT_BREED_BONUS = 2400;
    /** Parte del crecimiento pendiente que adelanta una cría al comer (la misma que alimentarla a mano). */
    private static final float EAT_GROWTH = 0.1F;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("move.run");
    private static final RawAnimation EAT = RawAnimation.begin().thenPlay("misc.eat");
    private static final RawAnimation HEADBUTT = RawAnimation.begin().thenPlay("attack.headbutt");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    /** Hasta dónde llega la voz de alarma, lo que dura la huida y a qué distancia ve a un T-Rex. */
    private static final double ALARM_RADIUS = 24.0, TREX_SIGHT = 16.0;
    private static final int ALARM_TICKS = 140;

    private int eatCooldown;
    private int defendTicks;
    private int alarmTicks;
    private @Nullable net.minecraft.world.phys.Vec3 alarmFrom;

    /** Ticks desde que arranca el testarazo hasta que pega: 3 de mezcla del controlador + 0,5 s del clip attack.headbutt. */
    public static final int STRIKE_TICKS = 13;
    /** Lo que alcanza por fuera del torso: el cuello sale bastante por delante. */
    private static final double STRIKE_REACH = 1.4;
    private int strikeTicks;
    private @Nullable Entity strikeTarget;

    private final NamekSauropodPart[] parts = {
            new NamekSauropodPart(this, 0.9F, 1.2F, 1.55F, 2.05F, 0.5F, 0.55F, 0.62F, 0.9F),
            new NamekSauropodPart(this, 1.0F, 1.0F, 2.35F, 2.95F, 0.55F, 0.55F, 1.02F, 1.22F)
    };

    public NamekSauropodEntity(EntityType<? extends NamekSauropodEntity> type, Level level) {
        super(type, level);
        this.eatCooldown = 200 + random.nextInt(EAT_COOLDOWN_SPREAD);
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
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public net.neoforged.neoforge.entity.PartEntity<?> @NotNull [] getParts() {
        return parts;
    }

    @Override
    public void tick() {
        super.tick();
        for (NamekSauropodPart part : parts) part.follow();
        if (!level().isClientSide && strikeTicks > 0 && --strikeTicks == 0) landStrike();
    }

    private void landStrike() {
        Entity target = strikeTarget;
        strikeTarget = null;
        if (target == null || !target.isAlive() || !isAlive()) return;
        // Margen sobre el alcance con el que empezó: apartarse a tiempo lo esquiva.
        if (getAttackBoundingBox().inflate(0.5).intersects(target.getBoundingBox())) super.doHurtTarget(target);
    }

    @Override
    protected net.minecraft.world.phys.@NotNull AABB getAttackBoundingBox() {
        return super.getAttackBoundingBox().inflate(isBaby() ? 0 : STRIKE_REACH, 0, isBaby() ? 0 : STRIKE_REACH);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.2D)
                .add(Attributes.ATTACK_DAMAGE, 4.0D)
                .add(Attributes.FOLLOW_RANGE, 24.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.5D)
                .add(Attributes.STEP_HEIGHT, 1.0D);
    }

    /**
     * Regla de spawn natural: sobre hierba o arena namek. La de vainilla exige el tag animals_spawnable_on y luz de día.
     * La frecuencia por bioma del spawn en caliente la pone {@code runtimeChance}: con una sola entrada en la lista, el
     * peso del bioma no cambia nada.
     */
    public static boolean checkSpawnRules(EntityType<NamekSauropodEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        BlockState below = level.getBlockState(pos.below());
        if (!below.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get()) && !below.is(ModBlocks.NAMEKIAN_SAND.get())) return false;
        if (reason != MobSpawnType.NATURAL) return true;
        return random.nextFloat() < runtimeChance(level, pos);
    }

    private static float runtimeChance(LevelAccessor level, BlockPos pos) {
        return level.getBiome(pos).is(com.hmc.zenkai.registry.ModBiomes.NAMEK_PLAINS) ? 0.5F : 0.2F;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_RUNNING, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.5D, true));
        goalSelector.addGoal(2, new PanicGoal(this, 1.6D) {
            @Override
            public boolean canUse() {
                return getTarget() == null && super.canUse();
            }
        });
        // Del T-Rex huye en cuanto lo ve, salvo que esté defendiendo a una cría.
        goalSelector.addGoal(2, new HerdFleeGoal());
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, TRexEntity.class, (float) TREX_SIGHT, 1.4D, 1.7D,
                e -> getTarget() == null && !((TRexEntity) e).isAsleep()));
        goalSelector.addGoal(3, new BreedGoal(this, 1.0D));
        goalSelector.addGoal(4, new TemptGoal(this, 1.1D, Ingredient.of(com.hmc.zenkai.registry.ModTags.Items.SAUROPOD_FOOD), false));
        goalSelector.addGoal(5, new FollowParentGoal(this, 1.1D));
        goalSelector.addGoal(6, new EatBerriesGoal());
        goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 1.0D));
        goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
        goalSelector.addGoal(9, new RandomLookAroundGoal(this));
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        // Alguna manada trae cría (nunca el primero: vainilla empieza a tirar desde el segundo).
        if (data == null) data = new AgeableMob.AgeableMobGroupData(0.25F);
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    @Override
    public boolean isFood(@NotNull ItemStack stack) {
        return stack.is(com.hmc.zenkai.registry.ModTags.Items.SAUROPOD_FOOD);
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(@NotNull ServerLevel level, @NotNull AgeableMob other) {
        return ModEntities.NAMEK_SAUROPOD.get().create(level);
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && !level().isClientSide && source.getEntity() instanceof LivingEntity attacker
                && !(attacker instanceof NamekSauropodEntity)
                && !(attacker instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            raiseAlarm(attacker.position());
        }
        if (hurt && !level().isClientSide && isBaby() && source.getEntity() instanceof LivingEntity culprit
                && !(culprit instanceof NamekSauropodEntity)
                && !(culprit instanceof Player p && (p.isCreative() || p.isSpectator()))) {
            for (NamekSauropodEntity adult : level().getEntitiesOfClass(NamekSauropodEntity.class,
                    getBoundingBox().inflate(DEFEND_RADIUS), e -> e.isAlive() && !e.isBaby())) {
                adult.defendAgainst(culprit);
            }
        }
        return hurt;
    }

    /** Avisa a la manada (y a sí mismo) de un peligro en {@code danger}. No se reenvía: un solo aviso, sin ecos. */
    private void raiseAlarm(net.minecraft.world.phys.Vec3 danger) {
        boolean heard = false;
        for (NamekSauropodEntity other : level().getEntitiesOfClass(NamekSauropodEntity.class,
                getBoundingBox().inflate(ALARM_RADIUS, 8.0, ALARM_RADIUS), LivingEntity::isAlive)) {
            heard |= other.alarmTicks == 0 && other != this;
            other.alarmTicks = ALARM_TICKS;
            other.alarmFrom = danger;
        }
        if (heard) playSound(SoundEvents.SNIFFER_SCENTING, 2.0F, 0.6F);
    }

    public boolean isAlarmed() { return alarmTicks > 0; }

    /** Huir juntos del peligro anunciado. Quien está defendiendo a una cría no escucha. */
    private class HerdFleeGoal extends net.minecraft.world.entity.ai.goal.Goal {
        HerdFleeGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE)); }

        @Override
        public boolean canUse() { return alarmTicks > 0 && alarmFrom != null && getTarget() == null; }

        @Override
        public void tick() {
            if (!getNavigation().isDone() || alarmFrom == null) return;
            var away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(NamekSauropodEntity.this, 16, 7, alarmFrom);
            if (away != null) getNavigation().moveTo(away.x, away.y, away.z, 1.7D);
        }
    }

    private void defendAgainst(LivingEntity culprit) {
        setTarget(culprit);
        defendTicks = DEFEND_TICKS;
    }

    @Override
    public boolean doHurtTarget(@NotNull Entity target) {
        // El daño no cae aquí sino en landStrike, en el fotograma en que la cabeza llega.
        if (strikeTicks > 0) return false;
        strikeTarget = target;
        strikeTicks = STRIKE_TICKS;
        triggerAnim("Action", "headbutt");
        return true;
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (eatCooldown > 0) eatCooldown--;
        if (alarmTicks > 0) alarmTicks--;
        else if (tickCount % 20 == 0) {
            var rexes = level().getEntitiesOfClass(TRexEntity.class, getBoundingBox().inflate(TREX_SIGHT, 6.0, TREX_SIGHT),
                    rex -> rex.isAlive() && !rex.isAsleep() && getSensing().hasLineOfSight(rex));
            if (!rexes.isEmpty()) raiseAlarm(rexes.getFirst().position());
        }
        if (strikeTicks > 0) {
            // Se planta mientras carga el golpe: sin esto seguía corriendo con el cuello echado atrás.
            getNavigation().stop();
            getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0);
            if (strikeTarget != null) getLookControl().setLookAt(strikeTarget, 30F, 30F);
        }
        LivingEntity target = getTarget();
        if (target != null && (--defendTicks <= 0 || !target.isAlive() || distanceToSqr(target) > GIVE_UP_DISTANCE * GIVE_UP_DISTANCE)) {
            setTarget(null);
        }
        boolean running = !getNavigation().isDone() && getMoveControl().getSpeedModifier() > 1.25D;
        if (running != entityData.get(DATA_RUNNING)) entityData.set(DATA_RUNNING, running);
    }

    /** Adelanta la próxima comida (comando de pruebas y gametests). */
    public void makeHungry(int ticks) {
        this.eatCooldown = ticks;
    }

    /**
     * Se come el fruto del arbusto en {@code pos}: lo deja en la etapa a la que vuelve al cosecharlo. Falso si ya no hay
     * fruto o si mobGriefing está apagado.
     */
    public boolean eatBerriesAt(BlockPos pos) {
        Level level = level();
        BlockState state = level.getBlockState(pos);
        if (!hasFruit(state) || !EventHooks.canEntityGrief(level, this)) return false;
        BlockState next = state.setValue(SweetBerryBushBlock.AGE, 1);
        level.setBlock(pos, next, Block.UPDATE_CLIENTS);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(this, next));
        level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.NEUTRAL, 1.0F, 0.7F);
        int age = getAge();
        if (age < 0) {
            ageUp(getSpeedUpSecondsWhenFeeding(-age), true);
        } else if (age > 0) {
            setAge(Math.max(0, age - EAT_BREED_BONUS));
        }
        return true;
    }

    private static boolean hasFruit(BlockState state) {
        return state.is(ModBlocks.NAMEK_BERRY_BUSH.get()) && state.getValue(SweetBerryBushBlock.AGE) >= 2;
    }

    public static int getSpeedUpSecondsWhenFeeding(int ticksUntilAdult) {
        return (int) (ticksUntilAdult / 20 * EAT_GROWTH);
    }

    /** Ir hasta un arbusto con fruto, bajar el cuello y comérselo a mitad del clip. */
    private class EatBerriesGoal extends MoveToBlockGoal {
        private int eating;
        private int scan;

        EatBerriesGoal() {
            super(NamekSauropodEntity.this, 1.0D, 12, 3);
        }

        @Override
        public boolean canUse() {
            if (eatCooldown > 0 || isInLove() || getTarget() != null || --scan > 0) return false;
            // Contador propio y no tickCount % 20: las metas se evalúan tick sí, tick no, y con la paridad cambiada no coincidiría nunca.
            scan = reducedTickDelay(20);
            if (!EventHooks.canEntityGrief(level(), NamekSauropodEntity.this)) return false;
            return findNearestBlock();
        }

        @Override
        public boolean canContinueToUse() {
            if (getTarget() != null) return false;
            return eating > 0 || super.canContinueToUse();
        }

        @Override
        public void start() {
            super.start();
            eating = 0;
        }

        @Override
        public void stop() {
            super.stop();
            eating = 0;
            // También si no llegó: un arbusto inalcanzable no debe tenerlo intentándolo sin parar.
            eatCooldown = EAT_COOLDOWN + random.nextInt(EAT_COOLDOWN_SPREAD);
        }

        /** El hocico llega bastante por delante del cuerpo: no hace falta pisar el arbusto. */
        @Override
        public double acceptedDistance() {
            return isBaby() ? 1.6D : 2.9D;
        }

        @Override
        protected boolean isValidTarget(@NotNull LevelReader level, @NotNull BlockPos pos) {
            return hasFruit(level.getBlockState(pos));
        }

        @Override
        public void tick() {
            if (eating > 0) {
                getNavigation().stop();
                getLookControl().setLookAt(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5);
                if (eating == EAT_TICKS - EAT_BITE_TICK) eatBerriesAt(blockPos);
                eating--;
                return;
            }
            super.tick();
            if (isReachedTarget() && hasFruit(level().getBlockState(blockPos))) {
                eating = EAT_TICKS;
                getNavigation().stop();
                double dx = blockPos.getX() + 0.5 - getX(), dz = blockPos.getZ() + 0.5 - getZ();
                float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
                setYRot(yaw);
                setYBodyRot(yaw);
                setYHeadRot(yaw);
                triggerAnim("Action", "eat");
            }
        }
    }

    @Override
    public void addAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("EatCooldown", eatCooldown);
    }

    @Override
    public void readAdditionalSaveData(@NotNull net.minecraft.nbt.CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("EatCooldown")) eatCooldown = tag.getInt("EatCooldown");
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 6, state -> {
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(entityData.get(DATA_RUNNING) ? RUN : WALK);
        }));
        controllers.add(new AnimationController<>(this, "Action", 3, state -> PlayState.STOP)
                .triggerableAnim("eat", EAT)
                .triggerableAnim("headbutt", HEADBUTT));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.SNIFFER_IDLE; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.SNIFFER_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.SNIFFER_DEATH; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.SNIFFER_STEP, isBaby() ? 0.08F : 0.2F, isBaby() ? 1.3F : 0.8F);
    }
}
