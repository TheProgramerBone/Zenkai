package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * Depredador de Namek: el dinosaurio de cresta y púas que persigue a Bulma. Cazador de superficie (bordes de llanura y colinas):
 * ataca a cualquier jugador que se le acerque y avisa a los suyos si le pegan.
 * <p>
 * No es humanoide: usa sus propios controladores sobre {@code animations/entity/namek_predator.animation.json} (generado por
 * {@code tools/gen_namek_predator.py}). De paseo camina; en cuanto persigue ({@code isAggressive()}, que viaja al cliente)
 * corre. El mordisco pega a los 0,2 s del clip, que es donde cae el contacto del golpe básico de {@link ZenkaiDefaultMob}.
 * Su PL y su daño salen de la ficha {@code zenkai_entities/namek_predator.json}.
 */
public class NamekPredatorEntity extends ZenkaiDefaultMob {
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("move.run");
    private static final RawAnimation BITE = RawAnimation.begin().thenPlay("attack.bite");
    private static final RawAnimation ROAR = RawAnimation.begin().thenPlay("misc.roar");

    /** Probabilidad de que un intento de aparición natural prospere: es un cazador, no debe haber uno detrás de cada árbol. */
    private static final float NATURAL_SPAWN_CHANCE = 0.2F;

    public NamekPredatorEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        registerCombatGoals(1.2D);
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected String meleeSwingTrigger() { return "bite"; }

    /** Ruge al fijar objetivo (solo al pasar de no tener a tenerlo, no en cada cambio). */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        boolean hadTarget = getTarget() != null;
        super.setTarget(target);
        if (target != null && !hadTarget && !level().isClientSide()) {
            triggerAnim("Roar", "roar");
            playSound(SoundEvents.RAVAGER_ROAR, 1.0F, 1.2F);
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "Move", 4, state -> {
            if (!state.isMoving()) return state.setAndContinue(IDLE);
            return state.setAndContinue(isAggressive() ? RUN : WALK);
        }));
        controllers.add(new AnimationController<>(this, MELEE_CONTROLLER, 1, state -> PlayState.STOP)
                .triggerableAnim("bite", BITE));
        controllers.add(new AnimationController<>(this, "Roar", 2, state -> PlayState.STOP)
                .triggerableAnim("roar", ROAR));
    }

    /** Sobre suelo de hierba o arena de Namek; el resto del reparto lo decide el bioma. */
    public static boolean checkSpawnRules(EntityType<NamekPredatorEntity> type, LevelAccessor level, MobSpawnType reason,
                                          BlockPos pos, RandomSource random) {
        BlockState below = level.getBlockState(pos.below());
        if (!below.is(ModBlocks.NAMEKIAN_GRASS_BLOCK.get()) && !below.is(ModBlocks.NAMEKIAN_SAND.get())) return false;
        return reason != MobSpawnType.NATURAL || random.nextFloat() < NATURAL_SPAWN_CHANCE;
    }

    @Override
    protected SoundEvent getAmbientSound() { return SoundEvents.RAVAGER_AMBIENT; }

    @Override
    protected SoundEvent getHurtSound(@NotNull DamageSource source) { return SoundEvents.RAVAGER_HURT; }

    @Override
    protected SoundEvent getDeathSound() { return SoundEvents.RAVAGER_DEATH; }

    @Override
    protected void playStepSound(@NotNull BlockPos pos, @NotNull BlockState state) {
        playSound(SoundEvents.RAVAGER_STEP, 0.25F, 0.9F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 80.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.28D)
                .add(Attributes.ATTACK_DAMAGE, 8.0D)
                .add(Attributes.FOLLOW_RANGE, 28.0D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.4D)
                .add(Attributes.STEP_HEIGHT, 1.2D);
    }
}
