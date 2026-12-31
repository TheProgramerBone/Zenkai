package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.item.component.CustomData;

import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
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
 * Pez gigante de Namek (océano y pantano). Hereda del {@link Animal} de vainilla, como el resto de la fauna pacífica, para
 * que la cría, la edad y la tentación salgan gratis; lo acuático (nado, aire al revés, spawn en agua) se pone aquí.
 * <p>
 * Si le pegan huye; si no consigue quitarse de encima a quien le pegó, da un coletazo. Los adultos salvajes se comen de vez en
 * cuando un renacuajo. También sale pescando
 * ({@code feature/namekfish/NamekFishing}). Modelo, pieles y clips: {@code tools/gen_namek_fish.py}.
 */
public class NamekFishEntity extends Animal implements GeoEntity, Bucketable {
    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(NamekFishEntity.class, EntityDataSerializers.INT);

    public static final double SEA_HEALTH = 24.0, SWAMP_HEALTH = 16.0;
    /** El de pantano mide dos bloques en vez de tres. */
    public static final double SWAMP_SCALE = 2.0 / 3.0;
    public static final float BABY_SCALE = 1.0F / 3.0F;

    /** Ticks desde que arranca el coletazo hasta que pega: 2 de mezcla del controlador + 0,45 s del clip attack.tail. */
    public static final int STRIKE_TICKS = 11;
    private static final int STRIKE_COOLDOWN = 50;
    /** Peces a menos de 48 bloques a partir de los cuales no sale otro grupo. */
    private static final int NEARBY_CAP = 8;
    /** Lo que tiene que llevar con el agresor encima para darse por acorralado. */
    private static final int CORNERED_TICKS = 15;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("move.swim");
    private static final RawAnimation FLOP = RawAnimation.begin().thenLoop("misc.flop");
    private static final RawAnimation JUMP = RawAnimation.begin().thenLoop("move.jump");
    private static final RawAnimation TAIL = RawAnimation.begin().thenPlay("attack.tail");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    /** Alimentado o nacido de una cría: ya es de alguien y no desaparece al alejarse. */
    private boolean kept;
    private int cornered;
    private int strikeTicks;
    private int strikeCooldown;
    private @Nullable LivingEntity strikeTarget;
    /** Espera entre un renacuajo y el siguiente (mínimo y holgura). */
    private static final int FEED_TICKS = 3600, FEED_SPREAD = 2400;
    private int feedCooldown = 600;

    private final NamekFishPart[] parts = {
            new NamekFishPart(this, 0.85F, 0.7F, 1.15F),
            new NamekFishPart(this, 0.7F, 0.7F, -1.2F)
    };

    public NamekFishEntity(EntityType<? extends NamekFishEntity> type, Level level) {
        super(type, level);
        setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 0.02F, 0.1F, true);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
        // Ids seguidos para el pez y sus partes: el cliente los deduce del suyo (ver setId), como el dragón del End.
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

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createMobAttributes()
                .add(Attributes.MAX_HEALTH, SEA_HEALTH)
                .add(Attributes.MOVEMENT_SPEED, 0.9D)
                .add(Attributes.ATTACK_DAMAGE, 2.0D)
                .add(Attributes.FOLLOW_RANGE, 16.0D);
    }

    /**
     * Regla de spawn natural: con agua por lo menos de dos bloques. Sin tirada propia: tan común como el calamar (decisión
     * del usuario, 2026-12-17). El cupo de criaturas acuáticas de vainilla pone el techo; el tope de cercanos, que no se amontonen.
     */
    public static boolean checkSpawnRules(EntityType<NamekFishEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        if (!level.getFluidState(pos).is(FluidTags.WATER)) return false;
        if (!level.getFluidState(pos.below()).is(FluidTags.WATER) && !level.getFluidState(pos.above()).is(FluidTags.WATER)) return false;
        return reason != MobSpawnType.NATURAL
                || level.getEntitiesOfClass(NamekFishEntity.class, new AABB(pos).inflate(48)).size() < NEARBY_CAP;
    }

    /** Talla, vida y piel según de dónde sea. Se llama antes de meterlo al mundo: su ficha paga el TP por la vida máxima. */
    public void setUpFor(boolean swamp) {
        var scale = getAttribute(Attributes.SCALE);
        if (scale != null) scale.setBaseValue(swamp ? SWAMP_SCALE : 1.0);
        var health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null) health.setBaseValue(swamp ? SWAMP_HEALTH : SEA_HEALTH);
        setHealth(getMaxHealth());
        setVariant(NamekFishVariant.random(random, swamp));
        refreshDimensions();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_VARIANT, 0);
    }

    public NamekFishVariant getVariant() {
        return NamekFishVariant.byId(entityData.get(DATA_VARIANT));
    }

    public void setVariant(NamekFishVariant variant) {
        entityData.set(DATA_VARIANT, variant.ordinal());
    }

    @Override
    public float getAgeScale() {
        return isBaby() ? BABY_SCALE : 1.0F;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new PanicGoal(this, 1.8D));
        goalSelector.addGoal(1, new BreedGoal(this, 1.0D));
        goalSelector.addGoal(2, new TemptGoal(this, 1.2D, Ingredient.of(ModBlocks.NAMEK_ALGAE.get()), false));
        goalSelector.addGoal(3, new HuntTadpoleGoal());
        goalSelector.addGoal(3, new LeapGoal());
        goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0D, 40));
    }

    /** Deja listo el hambre en esos ticks (gametests). */
    public void makeHungry(int ticks) { feedCooldown = ticks; }

    /** Nada hasta un renacuajo y se lo traga. No toca los que tienen nombre, y el pez alimentado por alguien no caza. */
    private class HuntTadpoleGoal extends Goal {
        private @Nullable net.minecraft.world.entity.Mob prey;
        private int ticks;

        HuntTadpoleGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            if (feedCooldown > 0 || kept || isBaby() || isInLove() || !isInWater()) return false;
            // Renacuajos, peces pequeños, calamar brillante y la medusa de cueva que haya bajado hasta el agua.
            prey = level().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, getBoundingBox().inflate(12.0, 4.0, 12.0),
                            t -> (t instanceof NamekTadpoleEntity || t instanceof NamekJellyfishEntity
                                    || t instanceof net.minecraft.world.entity.animal.AbstractSchoolingFish
                                    || t instanceof net.minecraft.world.entity.GlowSquid)
                                    && t.isAlive() && t.isInWater() && !t.hasCustomName() && hasLineOfSight(t))
                    .stream().min(java.util.Comparator.comparingDouble(NamekFishEntity.this::distanceToSqr)).orElse(null);
            if (prey == null) feedCooldown = 100;
            return prey != null;
        }

        @Override
        public boolean canContinueToUse() { return prey != null && prey.isAlive() && isInWater() && ticks < 200; }

        @Override
        public void start() { ticks = 0; }

        @Override
        public void stop() {
            if (feedCooldown == 0) feedCooldown = 200;
            prey = null;
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (prey == null) return;
            ticks++;
            getLookControl().setLookAt(prey, 30F, 30F);
            if (inReach(prey)) {
                playSound(SoundEvents.GENERIC_EAT, 0.8F, 0.7F);
                prey.hurt(damageSources().mobAttack(NamekFishEntity.this), Float.MAX_VALUE);
                feedCooldown = FEED_TICKS + random.nextInt(FEED_SPREAD);
                prey = null;
            } else if (ticks % 10 == 1) {
                getNavigation().moveTo(prey, 1.3D);
            }
        }
    }

    @Override
    protected @NotNull PathNavigation createNavigation(@NotNull Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        setUpFor(level.getBiome(blockPosition()).is(ModBiomes.NAMEK_SWAMP));
        // Sin crías en el spawn natural: el alevín sale de criarlos.
        if (data == null) data = new AgeableMob.AgeableMobGroupData(false);
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    @Override
    public boolean isFood(@NotNull ItemStack stack) {
        return stack.is(ModBlocks.NAMEK_ALGAE.get().asItem());
    }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        // Con un cubo de agua se lleva entero, también el adulto: es la forma de mudarlo de planeta.
        var bucketed = Bucketable.bucketMobPickup(player, hand, this);
        if (bucketed.isPresent()) return bucketed.get();
        boolean food = isFood(player.getItemInHand(hand));
        InteractionResult result = super.mobInteract(player, hand);
        if (food && result.consumesAction()) kept = true;
        return result;
    }

    @Override
    public @Nullable AgeableMob getBreedOffspring(@NotNull ServerLevel level, @NotNull AgeableMob other) {
        NamekFishEntity baby = ModEntities.NAMEK_FISH.get().create(level);
        if (baby == null) return null;
        baby.setUpFor(getAttributeBaseValue(Attributes.SCALE) < 1.0);
        NamekFishEntity from = other instanceof NamekFishEntity mate && random.nextBoolean() ? mate : this;
        baby.setVariant(from.getVariant());
        baby.kept = true;
        return baby;
    }

    /** Quien sale de una cubeta es de alguien: no desaparece al alejarse. */
    @Override
    public boolean fromBucket() {
        return kept;
    }

    @Override
    public void setFromBucket(boolean fromBucket) {
        kept = fromBucket;
    }

    @Override
    public @NotNull ItemStack getBucketItemStack() {
        return new ItemStack(ModItems.NAMEK_FISH_BUCKET.get());
    }

    @Override
    public net.minecraft.sounds.@NotNull SoundEvent getPickupSound() {
        return SoundEvents.BUCKET_FILL_FISH;
    }

    @Override
    public void saveToBucketTag(@NotNull ItemStack stack) {
        Bucketable.saveDefaultDataToBucketTag(this, stack);
        CustomData.update(DataComponents.BUCKET_ENTITY_DATA, stack, tag -> {
            tag.putString("Variant", getVariant().getSerializedName());
            tag.putBoolean("Swamp", getAttributeBaseValue(Attributes.SCALE) < 1.0);
            tag.putInt("Age", getAge());
        });
    }

    @Override
    public void loadFromBucketTag(@NotNull CompoundTag tag) {
        // La talla va antes que lo guardado: fija la vida máxima, y el bioma donde se vacía no manda.
        if (tag.contains("Swamp")) setUpFor(tag.getBoolean("Swamp"));
        if (tag.contains("Variant")) setVariant(NamekFishVariant.byName(tag.getString("Variant")));
        if (tag.contains("Age")) setAge(tag.getInt("Age"));
        Bucketable.loadDefaultDataFromBucketTag(this, tag);
        kept = true;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        // Animal dice que nunca; en WATER_CREATURE eso llenaría el cupo para siempre con los salvajes.
        return !kept && !hasCustomName();
    }

    @Override
    public boolean checkSpawnObstruction(@NotNull LevelReader level) {
        return level.isUnobstructed(this);
    }

    @Override
    public float getWalkTargetValue(@NotNull BlockPos pos, @NotNull LevelReader level) {
        return level.getFluidState(pos).is(FluidTags.WATER) ? 10.0F : 0.0F;
    }

    @Override
    public boolean canDrownInFluidType(@NotNull FluidType type) {
        return type != NeoForgeMod.WATER_TYPE.value() && super.canDrownInFluidType(type);
    }

    @Override
    public int getMaxAirSupply() {
        return 400;
    }

    /** El aire al revés, como en {@code WaterAnimal}: se gasta fuera del agua y se recupera dentro. */
    @Override
    public void baseTick() {
        int air = getAirSupply();
        super.baseTick();
        if (!isAlive() || isNoAi()) return;
        if (isInWaterOrBubble()) {
            setAirSupply(getMaxAirSupply());
            return;
        }
        setAirSupply(air - 1);
        if (getAirSupply() == -20) {
            setAirSupply(0);
            hurt(damageSources().dryOut(), 2.0F);
        }
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public void travel(@NotNull Vec3 input) {
        if (isControlledByLocalInstance() && isInWater() && getPose() != Pose.LONG_JUMPING) {
            moveRelative(getSpeed(), input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        } else {
            super.travel(input);
        }
    }

    @Override
    public void aiStep() {
        // En tierra coletea y da brincos, como los peces de vainilla.
        if (!isInWater() && onGround() && verticalCollision && !isNoAi() && random.nextInt(8) == 0) {
            setDeltaMovement(getDeltaMovement().add((random.nextFloat() * 2 - 1) * 0.08, 0.32, (random.nextFloat() * 2 - 1) * 0.08));
            setOnGround(false);
            hasImpulse = true;
            playSound(SoundEvents.SALMON_FLOP, getSoundVolume(), getVoicePitch());
        }
        super.aiStep();
    }

    @Override
    public void tick() {
        super.tick();
        for (NamekFishPart part : parts) part.follow();
        if (!level().isClientSide && strikeTicks > 0 && --strikeTicks == 0) landStrike();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (strikeCooldown > 0) strikeCooldown--;
        if (feedCooldown > 0) feedCooldown--;
        LivingEntity hitter = getLastHurtByMob();
        boolean onTop = hitter != null && hitter.isAlive() && !isBaby() && isInWater()
                && tickCount - getLastHurtByMobTimestamp() < 100 && inReach(hitter)
                && !(hitter instanceof Player p && (p.isCreative() || p.isSpectator()));
        cornered = onTop ? cornered + 1 : 0;
        if (cornered >= CORNERED_TICKS && strikeCooldown == 0 && strikeTicks == 0) startStrike(hitter);
    }

    private boolean inReach(LivingEntity other) {
        return getBoundingBox().inflate(1.9 * getScale() * getAgeScale()).intersects(other.getBoundingBox());
    }

    /** Arranca el coletazo contra {@code target}. El daño no cae aquí sino en {@link #landStrike}, cuando la cola llega. */
    public void startStrike(LivingEntity target) {
        strikeTarget = target;
        strikeTicks = STRIKE_TICKS;
        strikeCooldown = STRIKE_COOLDOWN;
        triggerAnim("Action", "tail");
    }

    private void landStrike() {
        LivingEntity target = strikeTarget;
        strikeTarget = null;
        if (target == null || !target.isAlive() || !isAlive() || !inReach(target)) return;
        if (doHurtTarget(target)) target.knockback(1.2, getX() - target.getX(), getZ() - target.getZ());
        playSound(SoundEvents.DOLPHIN_SPLASH, 1.0F, 0.8F);
    }

    /** Cada tanto, con aire por encima, salta fuera del agua en la dirección en la que iba. */
    private class LeapGoal extends Goal {
        private int ticks;
        private int cooldown = 100;

        @Override
        public boolean canUse() {
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            if (!isInWater() || isBaby() || isInLove() || getLastHurtByMob() != null) return false;
            cooldown = reducedTickDelay(50);
            if (random.nextInt(2) != 0) return false;
            BlockPos.MutableBlockPos up = blockPosition().mutable();
            int depth = 0;
            while (depth < 4 && level().getFluidState(up).is(FluidTags.WATER)) {
                up.move(0, 1, 0);
                depth++;
            }
            if (depth >= 4) return false;
            for (int i = 0; i < 3; i++) {
                BlockState state = level().getBlockState(up.above(i));
                if (!state.isAir()) return false;
            }
            return true;
        }

        @Override
        public void start() {
            ticks = 0;
            getNavigation().stop();
            Vec3 dir = Vec3.directionFromRotation(0, yBodyRot);
            setDeltaMovement(dir.x * 0.55, 0.85, dir.z * 0.55);
            hasImpulse = true;
            // La pose va sincronizada: es lo que le dice al cliente que ponga el clip de salto.
            setPose(Pose.LONG_JUMPING);
            playSound(SoundEvents.DOLPHIN_JUMP, 1.0F, 0.8F);
        }

        @Override
        public boolean canContinueToUse() {
            return ticks < 60 && (ticks < 12 || (!onGround() && !isInWater()));
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            ticks++;
            Vec3 v = getDeltaMovement();
            if (v.horizontalDistanceSqr() > 1.0E-4) {
                setXRot((float) -Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())));
            }
        }

        @Override
        public void stop() {
            cooldown = 300 + random.nextInt(400);
            setXRot(0F);
            setPose(Pose.STANDING);
        }
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Variant", getVariant().getSerializedName());
        tag.putBoolean("Kept", kept);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setVariant(NamekFishVariant.byName(tag.getString("Variant")));
        kept = tag.getBoolean("Kept");
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 4, state -> {
            if (getPose() == Pose.LONG_JUMPING) return state.setAndContinue(JUMP);
            if (!isInWater()) return state.setAndContinue(FLOP);
            return state.setAndContinue(walkAnimation.speed() > 0.02F ? SWIM : IDLE);
        }));
        controllers.add(new AnimationController<>(this, "Action", 2, state -> PlayState.STOP)
                .triggerableAnim("tail", TAIL));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.SALMON_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.SALMON_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.SALMON_DEATH; }

    @Override
    protected @NotNull SoundEvent getSwimSound() { return SoundEvents.FISH_SWIM; }

    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * (isBaby() ? 1.0F : 0.75F);
    }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {}
}
