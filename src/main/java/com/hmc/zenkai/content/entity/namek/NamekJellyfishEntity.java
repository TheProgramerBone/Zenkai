package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * Medusa de cueva: flota despacio bajo tierra; no persigue a nadie, pero rozarla da calambre. Se apaga y se aparta del ki y del nautilo, se arrima al agua
 * curativa, se captura con un frasco de cristal y los peces gigantes se la comen si baja al agua.
 */
public class NamekJellyfishEntity extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<Boolean> LIT =
            SynchedEntityData.defineId(NamekJellyfishEntity.class, EntityDataSerializers.BOOLEAN);
    private static final RawAnimation FLOAT = RawAnimation.begin().thenLoop("misc.float");

    private static final double SPEED = 0.025, FLEE_SPEED = 0.09;
    private static final int DIM_TICKS = 100, MAX_NEAR = 4;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private @Nullable Vec3 goal;
    private int dim, stingCooldown;
    private @Nullable BlockPos crystal;
    private static final int CRYSTAL_SCAN = 60;
    private static final int STING_COOLDOWN = 30, STING_SLOW_TICKS = 40;
    private static final float STING_DAMAGE = 1.0F;

    public NamekJellyfishEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setNoGravity(true);
        xpReward = 2;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(LIT, true);
    }

    public boolean isLit() { return entityData.get(LIT); }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (stingCooldown > 0) stingCooldown--;
        else if (tickCount % 5 == 0) sting();
        if (tickCount % 5 == 0) {
            Vec3 threat = threat();
            if (threat != null) {
                dim = DIM_TICKS;
                Vec3 away = position().subtract(threat);
                away = away.lengthSqr() < 1e-3 ? new Vec3(1, 0, 0) : away.normalize();
                goal = position().add(away.scale(6));
            }
        }
        if (dim == 0 && tickCount % CRYSTAL_SCAN == 1) seekCrystal();
        if (dim > 0) dim--;
        entityData.set(LIT, dim == 0);
        if (dim == 0 && (goal == null || position().distanceToSqr(goal) < 0.5 || horizontalCollision
                || random.nextInt(120) == 0)) {
            goal = wander();
        }
        if (goal != null) {
            Vec3 to = goal.subtract(position());
            if (to.lengthSqr() > 0.25) {
                Vec3 want = to.normalize().scale(dim > 0 ? FLEE_SPEED : SPEED);
                setDeltaMovement(getDeltaMovement().scale(0.85).add(want.scale(0.15)));
                setYRot((float) (Math.atan2(want.z, want.x) * 180 / Math.PI) - 90F);
                yBodyRot = getYRot();
            }
        }
    }

    /** Calambre al rozarla: daño leve y lentitud. Los peces se la comen sin notarlo. */
    public void sting() {
        for (LivingEntity touched : level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.25),
                e -> e != this && e.isAlive() && !(e instanceof NamekJellyfishEntity) && !(e instanceof NamekFishEntity)
                        // Su depredador no lo nota: picado, la tomaba por enemiga y abandonaba la caza.
                        && !(e instanceof NamekNautilusEntity))) {
            if (!touched.hurt(damageSources().sting(this), STING_DAMAGE)) continue;
            touched.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, STING_SLOW_TICKS, 1), this);
            playSound(SoundEvents.BEE_STING, 0.5F, 1.6F);
            stingCooldown = STING_COOLDOWN;
        }
    }

    private boolean isCrystal(BlockPos p) {
        BlockState at = level().getBlockState(p);
        return at.is(ModBlocks.NAMEK_CRYSTAL_ORE.get()) || at.is(ModBlocks.NAMEK_CRYSTAL_CLUSTER.get())
                || at.is(ModBlocks.BUDDING_NAMEK_CRYSTAL.get()) || at.is(ModBlocks.NAMEK_CRYSTAL_BLOCK.get());
    }

    /** El cristal con una cara al aire más cercano; al descubrirlo va hacia él sin esperar a cambiar de rumbo. */
    private void seekCrystal() {
        if (crystal != null && isCrystal(crystal)) return;
        crystal = null;
        for (BlockPos p : BlockPos.withinManhattan(blockPosition(), 10, 6, 10)) {
            if (!isCrystal(p)) continue;
            for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
                if (!level().getBlockState(p.relative(side)).isAir()) continue;
                crystal = p.immutable();
                goal = Vec3.atCenterOf(p.relative(side));
                return;
            }
        }
    }

    /** Ki cargándose, un proyectil de ki o un nautilo cerca. */
    private @Nullable Vec3 threat() {
        AABB near = getBoundingBox().inflate(8);
        for (Player p : level().getEntitiesOfClass(Player.class, near)) {
            if (!p.isSpectator() && p.getData(ZenkaiDataAttachments.PLAYER_STATS.get()).isChargingKi()) return p.position();
        }
        var shots = level().getEntitiesOfClass(KiProjectileEntity.class, near);
        if (!shots.isEmpty()) return shots.getFirst().position();
        var hunters = level().getEntitiesOfClass(NamekNautilusEntity.class, getBoundingBox().inflate(4));
        return hunters.isEmpty() ? null : hunters.getFirst().position();
    }

    /** Un hueco cercano: sobre agua curativa si la ve, y si no, al azar (de vez en cuando baja a ras de agua). */
    private @Nullable Vec3 wander() {
        BlockPos here = blockPosition();
        if (random.nextInt(4) == 0) {
            for (BlockPos p : BlockPos.withinManhattan(here, 7, 5, 7)) {
                if (level().getFluidState(p).getType() == ModFluids.HEALING_WATER.get() && level().getBlockState(p.above()).isAir()) {
                    return Vec3.atCenterOf(p.above(1 + random.nextInt(2)));
                }
            }
        }
        // Con cristal a la vista se quedan rondándolo: su luz ayuda a encontrarlo.
        if (crystal != null) {
            for (int i = 0; i < 12; i++) {
                BlockPos p = crystal.offset(random.nextInt(5) - 2, random.nextInt(4) - 1, random.nextInt(5) - 2);
                if (level().getBlockState(p).isAir()) return Vec3.atCenterOf(p);
            }
        }
        for (int i = 0; i < 10; i++) {
            BlockPos p = here.offset(random.nextInt(9) - 4, random.nextInt(7) - 3, random.nextInt(9) - 4);
            if (!level().getBlockState(p).isAir()) continue;
            // De cueva: no sale flotando a cielo abierto.
            if (level().canSeeSky(p) && !level().canSeeSky(here)) continue;
            // Lejos del suelo seco: no se arrastra.
            BlockState below = level().getBlockState(p.below());
            if (below.isAir() || !below.getFluidState().isEmpty()) return Vec3.atCenterOf(p);
        }
        return null;
    }

    @Override
    public @NotNull InteractionResult mobInteract(@NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(Items.GLASS_BOTTLE) || !isAlive()) return super.mobInteract(player, hand);
        playSound(SoundEvents.BOTTLE_FILL, 1.0F, 1.2F);
        if (!level().isClientSide) {
            player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player,
                    new ItemStack(ModBlocks.NAMEK_JELLYFISH_JAR.get())));
            discard();
        }
        return InteractionResult.sidedSuccess(level().isClientSide);
    }

    public static boolean checkSpawnRules(EntityType<NamekJellyfishEntity> type, ServerLevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        if (reason != MobSpawnType.NATURAL && reason != MobSpawnType.CHUNK_GENERATION) return true;
        return level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).isAir()
                && level.getBrightness(LightLayer.BLOCK, pos) <= 7 && NamekNautilusEntity.underground(level, pos)
                && level.getEntitiesOfClass(NamekJellyfishEntity.class, new AABB(pos).inflate(32)).size() < MAX_NEAR;
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, @NotNull DamageSource source) { return false; }

    @Override
    public boolean isPushable() { return false; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.SLIME_HURT_SMALL; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.SLIME_DEATH_SMALL; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Float", 4, state -> state.setAndContinue(FLOAT)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 6.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.1D);
    }
}
