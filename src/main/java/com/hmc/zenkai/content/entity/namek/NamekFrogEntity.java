package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEffects;
import com.hmc.zenkai.registry.ModParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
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
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.EnumSet;

/**
 * Rana de Namek (pantano). El comportamiento sigue al de la rana de vainilla (saltos largos hacia los nenúfares, croar,
 * lengüetazos, huevos en el agua), pero es entidad propia: la de vainilla tiene cableados sus huevos y su renacuajo.
 * <p>
 * Criar no da una ranita: la que criaba queda cargada, va al agua y pone {@link NamekFrogspawnBlock}, que lleva la piel de
 * los dos padres. Las salvajes ponen solas de vez en cuando, con tope de población: de ahí salen los renacuajos que caza el pez.
 * Modelo, pieles y clips: {@code tools/gen_namek_frog.py}.
 */
public class NamekFrogEntity extends Animal implements GeoEntity {
    private static final EntityDataAccessor<Integer> DATA_VARIANT =
            SynchedEntityData.defineId(NamekFrogEntity.class, EntityDataSerializers.INT);

    /** Tick del lengüetazo en el que la chispa queda atrapada: el de máxima extensión de la lengua en misc.tongue. */
    public static final int TONGUE_CATCH_TICK = 3;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation SWIM = RawAnimation.begin().thenLoop("move.swim");
    private static final RawAnimation IDLE_WATER = RawAnimation.begin().thenLoop("misc.idle_water");
    private static final RawAnimation JUMP = RawAnimation.begin().thenPlayAndHold("move.jump");
    private static final RawAnimation CROAK = RawAnimation.begin().thenPlay("misc.croak");
    private static final RawAnimation TONGUE = RawAnimation.begin().thenPlay("misc.tongue");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    /** Piel de la pareja mientras lleva huevos sin poner; null = no lleva. */
    private @Nullable NamekFrogVariant carrying;

    /** Espera entre puestas espontáneas (mínimo y holgura) y tope de ranas y renacuajos cercanos para que ocurra. */
    private static final int WILD_LAY_TICKS = 12000, WILD_LAY_SPREAD = 12000, WILD_LIMIT = 6;
    private static final double WILD_RADIUS = 32.0;
    private int wildLayCooldown = -1;

    public NamekFrogEntity(EntityType<? extends NamekFrogEntity> type, Level level) {
        super(type, level);
        setPathfindingMalus(PathType.WATER, 4.0F);
        setPathfindingMalus(PathType.TRAPDOOR, -1.0F);
        this.moveControl = new SmoothSwimmingMoveControl(this, 85, 10, 0.02F, 0.1F, true);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Animal.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 10.0D)
                .add(Attributes.MOVEMENT_SPEED, 1.0D)
                .add(Attributes.STEP_HEIGHT, 1.0D);
    }

    /** Regla de spawn natural: sobre la hierba o la tierra de Namek (las islas y orillas del pantano). */
    public static boolean checkSpawnRules(EntityType<NamekFrogEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        BlockState below = level.getBlockState(pos.below());
        return below.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get()) || below.is(ModBlocks.NAMEKIAN_DIRT.get());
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

    public boolean isCarryingEggs() {
        return carrying != null;
    }

    /** Deja lista la puesta espontánea en esos ticks (gametests). */
    public void makeBroody(int ticks) { wildLayCooldown = ticks; }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (wildLayCooldown < 0) wildLayCooldown = WILD_LAY_TICKS + random.nextInt(WILD_LAY_SPREAD);
        else if (wildLayCooldown > 0) wildLayCooldown--;
        else {
            wildLayCooldown = WILD_LAY_TICKS + random.nextInt(WILD_LAY_SPREAD);
            tryWildClutch();
        }
    }

    /** Necesita otra rana cerca y sitio en la charca. */
    private void tryWildClutch() {
        if (carrying != null || hasEffect(ModEffects.GENES_REBROTANDO)) return;
        var area = getBoundingBox().inflate(WILD_RADIUS, 8.0, WILD_RADIUS);
        var frogs = level().getEntitiesOfClass(NamekFrogEntity.class, area);
        int tadpoles = level().getEntitiesOfClass(NamekTadpoleEntity.class, area).size();
        if (frogs.size() < 2 || frogs.size() + tadpoles >= WILD_LIMIT) return;
        frogs.stream().filter(other -> other != this).findAny().ifPresent(mate -> carrying = mate.getVariant());
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new EscapeGoal());
        goalSelector.addGoal(0, new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this,
                com.hmc.zenkai.content.entity.TRexEntity.class, 10.0F, 1.2D, 1.5D));
        goalSelector.addGoal(0, new net.minecraft.world.entity.ai.goal.AvoidEntityGoal<>(this,
                NamekNautilusEntity.class, 8.0F, 1.2D, 1.5D));
        goalSelector.addGoal(1, new LayEggsGoal());
        goalSelector.addGoal(2, new BreedGoal(this, 1.0D));
        goalSelector.addGoal(3, new HuntFishGoal());
        goalSelector.addGoal(3, new TemptGoal(this, 1.25D, Ingredient.of(ModBlocks.NAMEK_LAMP_MUSHROOM.get()), false));
        goalSelector.addGoal(4, new TongueGoal());
        goalSelector.addGoal(5, new LongJumpGoal());
        goalSelector.addGoal(6, new RandomStrollGoal(this, 1.0D, 100));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 6.0F));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
    }

    @Override
    protected @NotNull PathNavigation createNavigation(@NotNull Level level) {
        return new AmphibiousPathNavigation(this, level);
    }

    @Override
    public @Nullable SpawnGroupData finalizeSpawn(@NotNull ServerLevelAccessor level, @NotNull DifficultyInstance difficulty,
                                                  @NotNull MobSpawnType reason, @Nullable SpawnGroupData data) {
        if (reason != MobSpawnType.CONVERSION) setVariant(NamekFrogVariant.random(level.getRandom()));
        return super.finalizeSpawn(level, difficulty, reason, data);
    }

    @Override
    public boolean isFood(@NotNull ItemStack stack) {
        return stack.is(ModBlocks.NAMEK_LAMP_MUSHROOM.get().asItem());
    }

    @Override
    public boolean canFallInLove() {
        return carrying == null && super.canFallInLove();
    }

    /** La cría de la rana es el renacuajo: aquí no hay ranas bebé. */
    @Override
    public @Nullable AgeableMob getBreedOffspring(@NotNull ServerLevel level, @NotNull AgeableMob other) {
        return null;
    }

    @Override
    public void setBaby(boolean baby) {}

    @Override
    public void spawnChildFromBreeding(@NotNull ServerLevel level, @NotNull Animal partner) {
        // Sin BabyEntitySpawnEvent (no nace nadie todavía), así que el veto de KiChamberBreeding se repite aquí.
        if (hasEffect(ModEffects.GENES_REBROTANDO) || partner.hasEffect(ModEffects.GENES_REBROTANDO)) {
            resetLove();
            partner.resetLove();
            return;
        }
        carrying = partner instanceof NamekFrogEntity other ? other.getVariant() : getVariant();
        finalizeSpawnChildFromBreeding(level, partner, null);
    }

    /** Pone los huevos sobre el agua de {@code water}. Falso si no lleva o si ahí no caben. */
    public boolean layEggsOn(BlockPos water) {
        if (carrying == null || !canLayOn(water)) return false;
        BlockPos at = water.above();
        BlockState eggs = ModBlocks.NAMEK_FROGSPAWN.get().defaultBlockState()
                .setValue(NamekFrogspawnBlock.PARENT_A, getVariant())
                .setValue(NamekFrogspawnBlock.PARENT_B, carrying);
        level().setBlockAndUpdate(at, eggs);
        level().playSound(null, at, SoundEvents.FROG_LAY_SPAWN, SoundSource.BLOCKS, 1.0F, 1.0F);
        carrying = null;
        return true;
    }

    private boolean canLayOn(BlockPos water) {
        var fluid = level().getFluidState(water);
        return fluid.is(FluidTags.WATER) && fluid.isSource() && level().getBlockState(water.above()).isAir();
    }

    @Override
    public boolean canDrownInFluidType(net.neoforged.neoforge.fluids.@NotNull FluidType type) {
        return type != net.neoforged.neoforge.common.NeoForgeMod.WATER_TYPE.value() && super.canDrownInFluidType(type);
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    protected int calculateFallDamage(float distance, float multiplier) {
        return super.calculateFallDamage(distance, multiplier) - 5;
    }

    @Override
    public void travel(@NotNull Vec3 input) {
        if (isControlledByLocalInstance() && isInWater()) {
            moveRelative(getSpeed(), input);
            move(MoverType.SELF, getDeltaMovement());
            setDeltaMovement(getDeltaMovement().scale(0.9));
        } else {
            super.travel(input);
        }
    }

    /** Huye al agua si le pegan o si alguien corre hacia ella; sin agua cerca, huye en tierra. */
    private class EscapeGoal extends Goal {
        private int ticks;

        EscapeGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private @Nullable Vec3 threat() {
            LivingEntity hitter = getLastHurtByMob();
            if (hitter != null && tickCount - getLastHurtByMobTimestamp() < 100) return hitter.position();
            Player runner = level().getNearestPlayer(getX(), getY(), getZ(), 5.0,
                    e -> e instanceof Player p && p.isSprinting() && !p.isCreative() && !p.isSpectator());
            return runner == null ? null : runner.position();
        }

        @Override
        public boolean canUse() {
            if (isInWater() && getLastHurtByMob() == null) return false;
            Vec3 from = threat();
            if (from == null) return false;
            BlockPos water = BlockPos.findClosestMatch(blockPosition(), 10, 3,
                    p -> level().getFluidState(p).is(FluidTags.WATER)).orElse(null);
            Vec3 to = water != null ? Vec3.atBottomCenterOf(water) : DefaultRandomPos.getPosAway(NamekFrogEntity.this, 10, 4, from);
            return to != null && getNavigation().moveTo(to.x, to.y, to.z, 1.8D);
        }

        @Override
        public void start() {
            ticks = 100;
        }

        @Override
        public boolean canContinueToUse() {
            return --ticks > 0 && !getNavigation().isDone();
        }
    }

    /** Con huevos encima: busca agua con aire arriba, se acerca y los pone. */
    private class LayEggsGoal extends Goal {
        private @Nullable BlockPos water;
        private int ticks;
        private int scan;

        LayEggsGoal() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (carrying == null || --scan > 0) return false;
            // Contador propio y no tickCount % 20: las metas se evalúan tick sí, tick no, y con la paridad cambiada no coincidiría nunca.
            scan = reducedTickDelay(20);
            BlockPos here = blockPosition();
            // Primero agua pegada a la orilla; si no hay, cualquiera.
            water = BlockPos.findClosestMatch(here, 10, 3, p -> canLayOn(p) && nextToLand(p))
                    .or(() -> BlockPos.findClosestMatch(here, 10, 3, NamekFrogEntity.this::canLayOn)).orElse(null);
            return water != null;
        }

        private boolean nextToLand(BlockPos p) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos side = p.relative(d);
                if (level().getFluidState(side).isEmpty() && level().getBlockState(side).isFaceSturdy(level(), side, Direction.UP)) return true;
            }
            return false;
        }

        @Override
        public void start() {
            ticks = 200;
        }

        @Override
        public boolean canContinueToUse() {
            return carrying != null && water != null && ticks > 0 && canLayOn(water);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            if (water == null) return;
            ticks--;
            double dist = position().distanceToSqr(Vec3.atCenterOf(water));
            // Si la ruta no termina de cerrar pero ya está al lado, los pone igual.
            if (dist < 3.0 || (ticks <= 1 && dist < 16.0)) {
                layEggsOn(water);
                getNavigation().stop();
            } else if (getNavigation().isDone()) {
                getNavigation().moveTo(water.getX() + 0.5, water.getY() + 1, water.getZ() + 0.5, 1.0D);
            }
        }
    }

    /** Lengüetazo a una luciérnaga. Las del pantano son partículas, así que la chispa la pone ella. */
    /** El pez pequeño más cercano al alcance de la lengua, o null. */
    private @Nullable net.minecraft.world.entity.animal.AbstractSchoolingFish tonguePrey() {
        return level().getEntitiesOfClass(net.minecraft.world.entity.animal.AbstractSchoolingFish.class, getBoundingBox().inflate(TONGUE_REACH),
                        f -> f.isAlive() && !f.hasCustomName() && !f.fromBucket() && hasLineOfSight(f))
                .stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
    }

    private static final double TONGUE_REACH = 4.0;

    /** Busca peces pequeños a buena distancia, se acerca y los atrapa de un lengüetazo. */
    private class HuntFishGoal extends Goal {
        private net.minecraft.world.entity.animal.AbstractSchoolingFish prey;
        private long next;
        private int ticks, tongue;

        HuntFishGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            if (level().getGameTime() < next || isInLove() || isBaby()) return false;
            prey = level().getEntitiesOfClass(net.minecraft.world.entity.animal.AbstractSchoolingFish.class,
                            getBoundingBox().inflate(12.0, 5.0, 12.0), f -> f.isAlive() && !f.hasCustomName() && !f.fromBucket())
                    .stream().min(java.util.Comparator.comparingDouble(NamekFrogEntity.this::distanceToSqr)).orElse(null);
            if (prey == null) next = level().getGameTime() + 40;
            return prey != null;
        }

        @Override
        public boolean canContinueToUse() { return prey != null && prey.isAlive() && ticks < 200; }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            ticks = 0;
            tongue = 0;
        }

        @Override
        public void stop() {
            prey = null;
            getNavigation().stop();
            next = level().getGameTime() + 60 + random.nextInt(80);
        }

        @Override
        public void tick() {
            if (prey == null) return;
            ticks++;
            getLookControl().setLookAt(prey, 180F, 60F);
            if (tongue > 0) {
                float yaw = (float) (Math.atan2(prey.getZ() - getZ(), prey.getX() - getX()) * 180 / Math.PI) - 90F;
                setYRot(yaw);
                yBodyRot = yaw;
                if (--tongue == 0) {
                    snapAtFish();
                    prey = null;
                }
            } else if (distanceToSqr(prey) <= TONGUE_REACH * TONGUE_REACH && hasLineOfSight(prey)) {
                getNavigation().stop();
                triggerAnim("Action", "tongue");
                playSound(SoundEvents.FROG_TONGUE, 1.2F, 1.0F);
                tongue = 6;
            } else if (ticks % 10 == 1) {
                getNavigation().moveTo(prey, 1.25D);
            }
        }
    }

    /** Atrapa un pez pequeño si lo tiene a tiro. Devuelve si comió. */
    public boolean snapAtFish() {
        var prey = tonguePrey();
        if (prey == null) return false;
        getLookControl().setLookAt(prey, 180F, 60F);
        playSound(SoundEvents.FROG_EAT, 1.4F, 0.9F);
        if (level() instanceof net.minecraft.server.level.ServerLevel server) {
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.SPLASH, prey.getX(), prey.getY() + 0.3, prey.getZ(),
                    16, 0.2, 0.1, 0.2, 0.1);
        }
        prey.discard();
        return true;
    }

    private class TongueGoal extends Goal {
        private int ticks;
        private int cooldown = 100;

        TongueGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            return onGround() && !isInWater() && !isInLove() && getNavigation().isDone();
        }

        @Override
        public void start() {
            ticks = 0;
            triggerAnim("Action", "tongue");
            playSound(SoundEvents.FROG_TONGUE, 0.8F, 1.0F);
        }

        @Override
        public boolean canContinueToUse() {
            return ticks < 10;
        }

        @Override
        public void stop() {
            cooldown = 100 + random.nextInt(150);
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            ticks++;
            if (!(level() instanceof ServerLevel server)) return;
            Vec3 look = Vec3.directionFromRotation(0, yBodyRot);
            Vec3 tip = position().add(look.scale(1.6)).add(0, 0.3, 0);
            if (ticks < TONGUE_CATCH_TICK) {
                server.sendParticles(ModParticles.energyMote(0xFFC24A, 0.6F), tip.x, tip.y, tip.z, 1, 0.02, 0.02, 0.02, 0);
            } else if (ticks == TONGUE_CATCH_TICK) {
                playSound(SoundEvents.FROG_EAT, 0.8F, 1.0F);
            }
        }
    }

    /** Salto largo cada 5-7 s, con preferencia por caer en un nenúfar (como la rana de vainilla). */
    private class LongJumpGoal extends Goal {
        private int cooldown = 100;
        private int ticks;
        private @Nullable BlockPos landing;

        LongJumpGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            if (cooldown > 0) {
                cooldown--;
                return false;
            }
            if (!onGround() || isInWater() || isInLove() || carrying != null) return false;
            landing = pickLanding();
            if (landing == null) cooldown = 20;
            return landing != null;
        }

        private @Nullable BlockPos pickLanding() {
            BlockPos here = blockPosition();
            BlockPos fallback = null;
            for (int i = 0; i < 40; i++) {
                BlockPos p = here.offset(random.nextInt(9) - 4, random.nextInt(4) - 1, random.nextInt(9) - 4);
                if (here.distSqr(p) < 4) continue;
                BlockState at = level().getBlockState(p);
                boolean air = level().getBlockState(p.above()).isAir();
                if (at.is(BlockTags.FROG_PREFER_JUMP_TO) && air) return p;
                if (fallback == null && air && at.getCollisionShape(level(), p).isEmpty() && at.getFluidState().isEmpty()
                        && level().getBlockState(p.below()).isFaceSturdy(level(), p.below(), Direction.UP)) fallback = p;
            }
            return fallback;
        }

        @Override
        public void start() {
            ticks = 0;
            if (landing == null) return;
            getNavigation().stop();
            double dx = landing.getX() + 0.5 - getX(), dz = landing.getZ() + 0.5 - getZ();
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            setYRot(yaw);
            setYBodyRot(yaw);
            setYHeadRot(yaw);
            double rise = Math.max(0, landing.getY() - getY());
            setDeltaMovement(dx / 7.5, 0.5 + rise * 0.1, dz / 7.5);
            hasImpulse = true;
            // La pose va sincronizada: es lo que le dice al cliente que ponga el clip de salto.
            setPose(Pose.LONG_JUMPING);
            playSound(SoundEvents.FROG_LONG_JUMP, 1.0F, 1.0F);
        }

        @Override
        public boolean canContinueToUse() {
            return ticks < 40 && (ticks < 5 || (!onGround() && !isInWater()));
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            ticks++;
        }

        @Override
        public void stop() {
            cooldown = 100 + random.nextInt(40);
            landing = null;
            setPose(Pose.STANDING);
        }
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Variant", getVariant().getSerializedName());
        if (carrying != null) tag.putString("Carrying", carrying.getSerializedName());
        tag.putInt("WildLay", wildLayCooldown);
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        setVariant(NamekFrogVariant.byName(tag.getString("Variant")));
        if (tag.contains("WildLay")) wildLayCooldown = tag.getInt("WildLay");
        carrying = tag.contains("Carrying") ? NamekFrogVariant.byName(tag.getString("Carrying")) : null;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 3, state -> {
            // Por el balanceo de patas y no por state.isMoving(): ese mira la velocidad en el cliente, y la de un mob
            // tan lento se queda por debajo del umbral (la rana se deslizaba sin caminar).
            boolean moving = walkAnimation.speed() > 0.02F;
            if (isInWater()) return state.setAndContinue(moving ? SWIM : IDLE_WATER);
            if (getPose() == Pose.LONG_JUMPING) return state.setAndContinue(JUMP);
            return state.setAndContinue(moving ? WALK : IDLE);
        }));
        controllers.add(new AnimationController<>(this, "Action", 2, state -> PlayState.STOP)
                .triggerableAnim("croak", CROAK)
                .triggerableAnim("tongue", TONGUE));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    /** El saco se infla cada vez que suena: el croar lo decide el servidor. */
    @Override
    public void playAmbientSound() {
        if (isInWater()) return;
        super.playAmbientSound();
        if (!level().isClientSide) triggerAnim("Action", "croak");
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.FROG_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.FROG_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.FROG_DEATH; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.FROG_STEP, 0.15F, 1.0F);
    }
}
