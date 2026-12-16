package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Bucketable;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/** Renacuajo namek: sale de los huevos, se saca en cubeta y a los 20 minutos se hace rana con su misma piel. */
public class NamekTadpoleEntity extends AbstractFish implements GeoEntity {
    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(NamekTadpoleEntity.class, EntityDataSerializers.INT);

    public static final int TICKS_TO_FROG = 24000;
    /** Parte del crecimiento pendiente que adelanta un hongo lámpara. */
    private static final float FEED_GROWTH = 0.1F;

    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("move.swim");
    private static final RawAnimation FLOP = RawAnimation.begin().thenLoop("misc.flop");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private int age;

    public NamekTadpoleEntity(EntityType<? extends NamekTadpoleEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_VARIANT, 0);
    }

    public NamekFrogVariant getVariant() {
        return NamekFrogVariant.byId(entityData.get(DATA_VARIANT));
    }

    public void setVariant(NamekFrogVariant variant) {
        entityData.set(DATA_VARIANT, variant.ordinal());
    }

    public int getGrowth() {
        return age;
    }

    public void setGrowth(int ticks) {
        this.age = ticks;
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!level().isClientSide && isAlive() && ++age >= TICKS_TO_FROG) growUp();
    }

    private void growUp() {
        if (!(level() instanceof ServerLevel server)) return;
        NamekFrogEntity frog = ModEntities.NAMEK_FROG.get().create(server);
        if (frog == null) return;
        frog.moveTo(getX(), getY(), getZ(), getYRot(), getXRot());
        frog.finalizeSpawn(server, server.getCurrentDifficultyAt(frog.blockPosition()), MobSpawnType.CONVERSION, null);
        frog.setVariant(getVariant());
        frog.setNoAi(isNoAi());
        if (hasCustomName()) {
            frog.setCustomName(getCustomName());
            frog.setCustomNameVisible(isCustomNameVisible());
        }
        frog.setPersistenceRequired();
        playSound(SoundEvents.TADPOLE_GROW_UP, 0.15F, 1.0F);
        server.addFreshEntity(frog);
        discard();
    }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (stack.is(ModBlocks.NAMEK_LAMP_MUSHROOM.get().asItem())) {
            stack.consume(1, player);
            age += (int) ((TICKS_TO_FROG - age) * FEED_GROWTH);
            level().addParticle(ParticleTypes.HAPPY_VILLAGER, getRandomX(1.0), getRandomY() + 0.5, getRandomZ(1.0), 0, 0, 0);
            return InteractionResult.sidedSuccess(level().isClientSide);
        }
        return Bucketable.bucketMobPickup(player, hand, this).orElse(super.mobInteract(player, hand));
    }

    /** Nunca desaparece solo: cada renacuajo viene de unos huevos puestos o de una cubeta. */
    @Override
    public boolean fromBucket() {
        return true;
    }

    @Override
    public void setFromBucket(boolean fromBucket) {}

    @Override
    public void saveToBucketTag(@NotNull ItemStack stack) {
        Bucketable.saveDefaultDataToBucketTag(this, stack);
        CustomData.update(DataComponents.BUCKET_ENTITY_DATA, stack, tag -> {
            tag.putInt("Age", age);
            tag.putString("Variant", getVariant().getSerializedName());
        });
    }

    @Override
    public void loadFromBucketTag(@NotNull CompoundTag tag) {
        Bucketable.loadDefaultDataFromBucketTag(this, tag);
        if (tag.contains("Age")) age = tag.getInt("Age");
        if (tag.contains("Variant")) setVariant(NamekFrogVariant.byName(tag.getString("Variant")));
    }

    @Override
    public @NotNull ItemStack getBucketItemStack() {
        return new ItemStack(ModItems.NAMEK_TADPOLE_BUCKET.get());
    }

    @Override
    public @NotNull SoundEvent getPickupSound() {
        return SoundEvents.BUCKET_FILL_TADPOLE;
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putInt("Age", age);
        tag.putString("Variant", getVariant().getSerializedName());
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        age = tag.getInt("Age");
        setVariant(NamekFrogVariant.byName(tag.getString("Variant")));
    }

    @Override
    public boolean shouldDropExperience() {
        return false;
    }

    @Override
    protected SoundEvent getFlopSound() { return SoundEvents.TADPOLE_FLOP; }

    @Override
    protected SoundEvent getAmbientSound() { return null; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.TADPOLE_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.TADPOLE_DEATH; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 4, state -> state.setAndContinue(isInWater() ? SWIM : FLOP)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
