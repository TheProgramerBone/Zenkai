package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * Cangrejo de cueva de Namek (Z ep. 59-60). Neutral: no busca pelea; la empieza si le pegan a uno (avisa a los demás) o si se
 * rompe un huevo de su nido ({@code feature/nest/NamekNestSystem}). Vive atado a la cámara de su nido; uno sin nido (huevo de
 * spawn) se porta igual pero sin punto al que volver. Sin pelea, va de vez en cuando a repasar los huevos.
 * <p>
 * Su rig no es humanoide: controladores propios sobre {@code animations/entity/namek_crab.animation.json}
 * (generado por {@code tools/gen_namek_crabs.py}).
 */
public class NamekCrabEntity extends ZenkaiDefaultMob {
    private static final String HOME_TAG = "NestCenter";
    /** Radio alrededor del centro de la cámara por el que se mueve sin objetivo: la cámara entera y sus madrigueras. */
    public static final int HOME_RADIUS = 26;
    /** Más lejos que esto de cualquier jugador se descarta; el nido los repone al volver. */
    private static final double DESPAWN_DISTANCE = 80.0;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation SIDE = RawAnimation.begin().thenLoop("move.side");
    private static final RawAnimation PINCH = RawAnimation.begin().thenPlay("attack.pinch");
    private static final RawAnimation EMERGE = RawAnimation.begin().thenPlay("misc.emerge");

    @Nullable
    private BlockPos nest;

    /** Espera entre un repaso de huevos y el siguiente: mínimo y holgura. */
    private static final int TEND_TICKS = 300, TEND_SPREAD = 500;
    private TendEggsGoal tendGoal;
    private int eggsTended;

    public NamekCrabEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
        xpReward = 5;
    }

    /** Ata el cangrejo a la cámara con ese centro. */
    public void setNest(BlockPos center) {
        this.nest = center.immutable();
        restrictTo(this.nest, HOME_RADIUS);
    }

    @Nullable
    public BlockPos nest() { return nest; }

    /** Clip de salir de la madriguera; llamar con la entidad ya en el mundo. */
    public void playEmerge() {
        triggerAnim("Emerge", "emerge");
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.15D);
        this.tendGoal = new TendEggsGoal();
        this.goalSelector.addGoal(4, tendGoal);
        this.goalSelector.addGoal(5, new MoveTowardsRestrictionGoal(this, 0.9D));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
    }

    /** Sin pelea, va de vez en cuando hasta un huevo del nido y lo repasa con la pinza. No lo toca de verdad: el bloque no cambia. */
    private final class TendEggsGoal extends Goal {
        private @Nullable BlockPos egg;
        private int ticks, tending, wait = 100 + random.nextInt(TEND_SPREAD);

        private TendEggsGoal() { setFlags(java.util.EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override
        public boolean canUse() {
            if (getTarget() != null || --wait > 0) return false;
            wait = reducedTickDelay(TEND_TICKS + random.nextInt(TEND_SPREAD));
            var eggs = BlockPos.betweenClosedStream(blockPosition().offset(-12, -4, -12), blockPosition().offset(12, 4, 12))
                    .filter(p -> level().getBlockState(p).is(ModBlocks.NAMEK_PEARL_EGGS.get()))
                    .map(BlockPos::immutable).toList();
            egg = eggs.isEmpty() ? null : eggs.get(random.nextInt(eggs.size()));
            return egg != null;
        }

        @Override
        public boolean canContinueToUse() {
            return getTarget() == null && egg != null && ticks < 300 && level().getBlockState(egg).is(ModBlocks.NAMEK_PEARL_EGGS.get());
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void start() {
            ticks = 0;
            tending = 0;
        }

        @Override
        public void stop() {
            egg = null;
            getNavigation().stop();
        }

        @Override
        public void tick() {
            if (egg == null) return;
            ticks++;
            Vec3 at = Vec3.atBottomCenterOf(egg);
            getLookControl().setLookAt(at.x, at.y + 0.5, at.z);
            if (tending == 0 && position().distanceToSqr(at) > 4.0) {
                if (getNavigation().isDone()) getNavigation().moveTo(at.x, at.y, at.z, 0.8D);
                return;
            }
            getNavigation().stop();
            // Dos repasos con la pinza, separados un segundo, y se va.
            if (tending % 20 == 0) {
                if (tending == 40) {
                    egg = null;
                    return;
                }
                triggerAnim(MELEE_CONTROLLER, "pinch");
                playSound(SoundEvents.SNIFFER_EGG_PLOP, 0.4F, 1.4F);
                eggsTended++;
            }
            tending++;
        }
    }

    /** Repasos dados a huevos (gametests). */
    public int eggsTended() { return eggsTended; }

    /** Deja listo el próximo repaso en esos ticks (gametests). */
    public void makeAttentive() { if (tendGoal != null) tendGoal.wait = 0; }

    @Override
    protected String meleeSwingTrigger() { return "pinch"; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // isAggressive() viaja al cliente (lo pone MeleeAttackGoal): de paseo anda de lado, persiguiendo va de frente.
        controllers.add(new AnimationController<>(this, "Move", 4, state -> {
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(isAggressive() ? WALK : SIDE);
        }));
        controllers.add(new AnimationController<>(this, MELEE_CONTROLLER, 1, state -> PlayState.STOP)
                .triggerableAnim("pinch", PINCH));
        controllers.add(new AnimationController<>(this, "Emerge", 0, state -> PlayState.STOP)
                .triggerableAnim("emerge", EMERGE));
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return distanceToClosestPlayer > DESPAWN_DISTANCE * DESPAWN_DISTANCE;
    }

    @Override
    public void addAdditionalSaveData(@NotNull CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (nest != null) tag.put(HOME_TAG, NbtUtils.writeBlockPos(nest));
    }

    @Override
    public void readAdditionalSaveData(@NotNull CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        // Vanilla no guarda restrictTo: se rehace a partir del centro.
        NbtUtils.readBlockPos(tag, HOME_TAG).ifPresent(this::setNest);
    }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.TURTLE_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.TURTLE_DEATH; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.SPIDER_STEP, 0.12F, 1.5F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 40.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.27D)
                .add(Attributes.ATTACK_DAMAGE, 5.0D)
                .add(Attributes.FOLLOW_RANGE, 24.0D)
                .add(Attributes.STEP_HEIGHT, 1.0D);
    }
}
