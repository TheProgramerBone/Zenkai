package com.hmc.zenkai.content.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.constant.DefaultAnimations;

import java.util.function.BiFunction;
import java.util.function.Function;

public class ZenkaiCommonAnimations {

    /**
     * Optionally usable class that holds constants for recommended animation paths
     * <p>
     * Using these won't affect much, but it may help keep some consistency in animation namings
     * <p>
     * Additionally, it encourages use of cached {@link RawAnimation RawAnimations}, to reduce overheads.
     */

    public static final RawAnimation ITEM_ON_USE = RawAnimation.begin().thenPlay("item.use");

    public static final RawAnimation IDLE = RawAnimation.begin().thenLoop("misc.idle");
    public static final RawAnimation LIVING = RawAnimation.begin().thenLoop("misc.living");
    public static final RawAnimation SPAWN = RawAnimation.begin().thenPlay("misc.spawn");
    public static final RawAnimation DIE = RawAnimation.begin().thenPlay("misc.die");
    public static final RawAnimation INTERACT = RawAnimation.begin().thenPlay("misc.interact");
    public static final RawAnimation DEPLOY = RawAnimation.begin().thenPlay("misc.deploy");
    public static final RawAnimation REST = RawAnimation.begin().thenPlay("misc.rest");
    public static final RawAnimation SIT = RawAnimation.begin().thenPlayAndHold("misc.sit");

    public static final RawAnimation KI_CHARGE = RawAnimation.begin().thenPlayAndHold("zenkai.ki_charge");
    public static final RawAnimation KI_ATTACK_1_CHARGE = RawAnimation.begin().thenPlayAndHold("zenkai.ki_attack_1_charge");
    public static final RawAnimation KI_ATTACK_1_RELEASE = RawAnimation.begin().thenPlayAndHold("zenkai.ki_attack_1_release");
    public static final RawAnimation KI_ATTACK_2_CHARGE = RawAnimation.begin().thenPlayAndHold("zenkai.ki_attack_2_charge");
    public static final RawAnimation KI_ATTACK_2_RELEASE = RawAnimation.begin().thenPlayAndHold("zenkai.ki_attack_2_release");
    public static final RawAnimation TRANSFORMATION1 = RawAnimation.begin().thenPlayAndHold("zenkai.transformation1");
    public static final RawAnimation TRANSFORMATION2 = RawAnimation.begin().thenLoop("zenkai.transformation2");
    /** Transformación de un NPC: el arranque (una vez) y luego el temblor en bucle mientras dure. */
    public static final RawAnimation TRANSFORMATION_MOB = RawAnimation.begin()
            .thenPlay("zenkai.transformation1").thenLoop("zenkai.transformation2");
    public static final RawAnimation DODGE1 = RawAnimation.begin().thenPlay("zenkai.dodge1");
    public static final RawAnimation DODGE2 = RawAnimation.begin().thenPlay("zenkai.dodge2");

    public static final RawAnimation WALK = RawAnimation.begin().thenLoop("move.walk");
    public static final RawAnimation SWIM = RawAnimation.begin().thenLoop("move.swim");
    public static final RawAnimation RUN = RawAnimation.begin().thenLoop("move.run");
    public static final RawAnimation DRIVE = RawAnimation.begin().thenLoop("move.drive");
    public static final RawAnimation FLY = RawAnimation.begin().thenLoop("move.fly");
    public static final RawAnimation CRAWL = RawAnimation.begin().thenLoop("move.crawl");
    public static final RawAnimation JUMP = RawAnimation.begin().thenPlay("move.jump");
    public static final RawAnimation SNEAK = RawAnimation.begin().thenLoop("move.sneak");

    public static final RawAnimation ATTACK_CAST = RawAnimation.begin().thenPlay("attack.cast");
    public static final RawAnimation ATTACK_SWING = RawAnimation.begin().thenPlay("attack.swing");
    public static final RawAnimation ATTACK_THROW = RawAnimation.begin().thenPlay("attack.throw");
    public static final RawAnimation ATTACK_BITE = RawAnimation.begin().thenPlay("attack.bite");
    public static final RawAnimation ATTACK_SLAM = RawAnimation.begin().thenPlay("attack.slam");
    public static final RawAnimation ATTACK_STOMP = RawAnimation.begin().thenPlay("attack.stomp");
    public static final RawAnimation ATTACK_STRIKE = RawAnimation.begin().thenPlay("attack.strike");
    public static final RawAnimation ATTACK_FLYING_ATTACK = RawAnimation.begin().thenPlay("attack.flying_attack");
    public static final RawAnimation ATTACK_SHOOT = RawAnimation.begin().thenPlay("attack.shoot");
    public static final RawAnimation ATTACK_BLOCK = RawAnimation.begin().thenPlay("attack.block");
    public static final RawAnimation ATTACK_CHARGE = RawAnimation.begin().thenPlay("attack.charge");
    public static final RawAnimation ATTACK_CHARGE_END = RawAnimation.begin().thenPlay("attack.charge_end");
    public static final RawAnimation ATTACK_POWERUP = RawAnimation.begin().thenPlay("attack.powerup");

    /** Técnicas físicas — clips REALES copiados tal cual de player_animations/phys_*.animation.json
     *  a zenkai_animations.animation.json (mismas claves "zenkai.phys_*" que ya traían esos
     *  archivos), para que un zenkaimob GeckoLib las reproduzca por el motor NATIVO
     *  (AnimationController/triggerAnim) en vez de un sampler propio a mano — ver
     *  PhysicalAttackGoal. */
    public static final RawAnimation PHYS_DASH_PUNCH = RawAnimation.begin().thenPlay("zenkai.phys_dash_punch");
    public static final RawAnimation PHYS_HEAVY_BLOW = RawAnimation.begin().thenPlay("zenkai.phys_heavy_blow");
    /** Pose de carga del heavy blow (2026-11-29): la del jugador, copiada igual; el NPC la sostiene durante el wind-up y el
     *  golpe sale desde ella, como el del jugador. */
    public static final RawAnimation PHYS_HEAVY_BLOW_CHARGE = RawAnimation.begin().thenPlayAndHold("zenkai.phys_heavy_blow_charge");
    public static final RawAnimation PHYS_BARRAGE = RawAnimation.begin().thenPlay("zenkai.phys_barrage");
    public static final RawAnimation PHYS_KIAI = RawAnimation.begin().thenPlay("zenkai.phys_kiai");
    /** Reacciones del cuerpo, clips del jugador copiados con tools/sync_npc_clips.py (ver GrabBodyFx y ClashBodyFx). */
    public static final RawAnimation PHYS_GRABBED = RawAnimation.begin().thenLoop("zenkai.phys_grabbed");
    public static final RawAnimation PHYS_GRABBED_TUG = RawAnimation.begin().thenPlayAndHold("zenkai.phys_grabbed_tug");
    public static final RawAnimation PHYS_THROWN = RawAnimation.begin().thenLoop("zenkai.phys_thrown");
    public static final RawAnimation CLASH_OVERPOWERED = RawAnimation.begin().thenLoop("zenkai.clash_overpowered");
    /** Golpes básicos del JUGADOR (player_animations/phys_punch_r|l, phys_kick), copiados TAL CUAL en zenkai_animations (sin
     *  zenkai_timeline). Los rigs de NPC humanoides tienen un hueso {@code waist} vacío como el del jugador (pivote en la
     *  cadera, padre de tronco, cabeza y brazos), así que el giro de cintura arrastra brazos y cabeza igual que en el jugador.
     *  Regla: los NPC golpean igual que el jugador. */
    public static final RawAnimation PHYS_PUNCH_R = RawAnimation.begin().thenPlay("zenkai.phys_punch_r");
    public static final RawAnimation PHYS_PUNCH_L = RawAnimation.begin().thenPlay("zenkai.phys_punch_l");
    public static final RawAnimation PHYS_KICK = RawAnimation.begin().thenPlay("zenkai.phys_kick");

    /** Guardia — clip real "zenkai.block" (ya vivía en zenkai_animations.animation.json sin
     *  usarse). "hold_on_last_frame" en el JSON: se reproduce una vez y se queda en la pose final
     *  mientras el controlador siga en PlayState.CONTINUE (ver BlockingMob.isBlockingNow en
     *  ZenkaiDefaultMob.registerControllers) — thenPlayAndHold es el equivalente en RawAnimation. */
    public static final RawAnimation ZENKAI_BLOCK = RawAnimation.begin().thenPlayAndHold("zenkai.block");

    /**
     * A basic predicate-based {@link AnimationController} implementation
     * <p>
     * Provide an {@code option A} {@link RawAnimation animation} and an {@code option B} animation, and use the predicate to determine which to play
     * <p>
     * Outcome table:
     * <pre>  true  -> Animation Option A
     * false -> Animation Option B
     * null  -> Stop Controller</pre>
     */
    public static <T extends GeoAnimatable> AnimationController<T> basicPredicateController(T animatable, RawAnimation optionA, RawAnimation optionB, BiFunction<T, AnimationState<T>, Boolean> predicate) {
        return new AnimationController<T>(animatable, "Generic", 10, state -> {
            Boolean result = predicate.apply(animatable, state);

            if (result == null)
                return PlayState.STOP;

            return state.setAndContinue(result ? optionA : optionB);
        });
    }

    /**
     * Generic {@link DefaultAnimations#LIVING living} controller
     * <p>
     * Continuously plays the living animation
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericLivingController(T animatable) {
        return new AnimationController<>(animatable, "Living", 10, state -> state.setAndContinue(LIVING));
    }

    /**
     * Generic {@link DefaultAnimations#DIE die} controller
     * <p>
     * Plays the death animation when dying
     */
    public static <T extends LivingEntity & GeoAnimatable> AnimationController<T> genericDeathController(T animatable) {
        return new AnimationController<>(animatable, "Death", 0, state -> state.getAnimatable().isDeadOrDying() ? state.setAndContinue(DIE) : PlayState.STOP);
    }

    /**
     * Generic {@link DefaultAnimations#IDLE idle} controller
     * <p>
     * Continuously plays the idle animation
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericIdleController(T animatable) {
        return new AnimationController<T>(animatable, "Idle", 10, state -> state.setAndContinue(IDLE));
    }

    /**
     * Generic {@link DefaultAnimations#SPAWN spawn} controller
     * <p>
     * Plays the spawn animation as long as the current {@link GeoAnimatable#getTick tick} of the animatable is {@literal <=} the value provided in {@code ticks}
     * <p>
     * For the {@code objectSupplier}, provide the relevant object for the animatable being animated
     * </p>
     * Recommended:
     * <ul>
     *     <li>{@link software.bernie.geckolib.animatable.GeoEntity GeoEntity}: state -> animatable</li>
     *     <li>{@link software.bernie.geckolib.animatable.GeoBlockEntity GeoBlockEntity}: state -> animatable</li>
     *     <li>{@link software.bernie.geckolib.animatable.GeoReplacedEntity GeoReplacedEntity}: state -> state.getData(DataTickets.ENTITY)</li>
     *     <li>{@link software.bernie.geckolib.animatable.GeoItem GeoItem}: state -> state.getData(DataTickets.ITEMSTACK)</li>
     *     <li>{@code GeoArmor}: state -> state.getData(DataTickets.ENTITY)</li>
     * </ul>
     *
     * @param animatable The animatable the animation is for
     * @param objectSupplier The supplier of the associated object for the {@link GeoAnimatable#getTick} call
     * @param ticks The number of ticks the animation should run for. After this value is surpassed, the animation will no longer play
     */
    public static <T extends GeoAnimatable> AnimationController<T> getSpawnController(T animatable, Function<AnimationState<T>, Object> objectSupplier, int ticks) {
        return new AnimationController<T>(animatable, "Spawn", 0, state -> {
            if (animatable.getTick(objectSupplier.apply(state)) <= ticks)
                return state.setAndContinue(DefaultAnimations.SPAWN);

            return PlayState.STOP;
        });
    }

    /**
     * Generic {@link DefaultAnimations#WALK walk} controller
     * <p>
     * Will play the walk animation if the animatable is considered moving, or stop if not.
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericWalkController(T animatable) {
        return new AnimationController<T>(animatable, "Walk", 0, state -> {
            if (state.isMoving())
                return state.setAndContinue(WALK);

            return PlayState.STOP;
        });
    }

    /** Id del trigger de ataque. El servidor llama triggerAnim(entity, "attack") y este
     *  controlador reproduce el strike UNA vez, reiniciándose en cada llamada. A diferencia
     *  del de 'swinging', no se queda pegado: triggerableAnim registra la animación y el
     *  trigger la relanza aunque sea la misma. */
    public static <T extends LivingEntity & GeoAnimatable> AnimationController<T>
    genericAttackAnimation(T animatable, RawAnimation attackAnimation) {
        return new AnimationController<>(animatable, "Attack", 5, state -> PlayState.STOP)
                .triggerableAnim("attack", attackAnimation);
    }

    /**
     * Generic {@link DefaultAnimations#WALK walk} + {@link DefaultAnimations#IDLE idle} controller
     * <p>
     * Will play the walk animation if the animatable is considered moving, or idle if not
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericWalkIdleController(T animatable) {
        return new AnimationController<T>(animatable, "Walk/Idle", 0, state -> state.setAndContinue(state.isMoving() ? WALK : IDLE));
    }

    /**
     * Generic {@link DefaultAnimations#SWIM swim} controller
     * <p>
     * Will play the swim animation if the animatable is considered moving, or stop if not.
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericSwimController(T entity) {
        return new AnimationController<T>(entity, "Swim", 0, state -> {
            if (state.isMoving())
                return state.setAndContinue(SWIM);

            return PlayState.STOP;
        });
    }

    /**
     * Generic {@link DefaultAnimations#SWIM swim} + {@link DefaultAnimations#IDLE idle} controller
     * <p>
     * Will play the swim animation if the animatable is considered moving, or idle if not
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericSwimIdleController(T animatable) {
        return new AnimationController<T>(animatable, "Swim/Idle", 0, state -> state.setAndContinue(state.isMoving() ? SWIM : IDLE));
    }

    /**
     * Generic {@link DefaultAnimations#FLY walk} controller
     * <p>
     * Will play the fly animation if the animatable is considered moving, or stop if not.
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericFlyController(T animatable) {
        return new AnimationController<T>(animatable, "Fly", 0, state -> state.setAndContinue(FLY));
    }

    /**
     * Generic {@link DefaultAnimations#FLY walk} + {@link DefaultAnimations#IDLE idle} controller
     * <p>
     * Will play the walk animation if the animatable is considered moving, or idle if not
     */
    public static <T extends GeoAnimatable> AnimationController<T> genericFlyIdleController(T animatable) {
        return new AnimationController<T>(animatable, "Fly/Idle", 0, state -> state.setAndContinue(state.isMoving() ? FLY : IDLE));
    }

    /**
     * Controlador de vuelo para la skin de raza del JUGADOR: reproduce {@link #FLY move.fly} cuando el
     * jugador está volando, si no {@link #IDLE misc.idle}. Transición suave (5 ticks).
     * Detección de vuelo:
     *  - jugador local: {@code getAbilities().flying} (fiable).
     *  - otros jugadores: vuelo habilitado + en el aire ({@code isFlyEnabled} llega sincronizado).
     */
    public static <T extends GeoAnimatable> AnimationController<T> playerFlyIdleController(T animatable) {
        return new AnimationController<T>(animatable, "Fly/Idle", 5, state -> {
            Entity e = state.getData(DataTickets.ENTITY);
            return state.setAndContinue(e instanceof Player p && isPlayerFlying(p) ? FLY : IDLE);
        });
    }

    private static boolean isPlayerFlying(Player p) {
        if (p.getAbilities().flying) return true; // fiable para el jugador local
        var att = p.getData(ZenkaiDataAttachments.PLAYER_STATS.get()); // sincronizado (otros jugadores)
        return att.isFlyEnabled() && !p.onGround() && !p.isInWater() && !p.isPassenger();
    }

    /**
     * Generic {@link DefaultAnimations#WALK walk} + {@link DefaultAnimations#RUN run} + {@link DefaultAnimations#IDLE idle} controller
     * <p>
     * If the entity is considered moving, will either walk or run depending on the {@link Entity#isSprinting()} method, otherwise it will idle
     */
    public static <T extends Entity & GeoAnimatable> AnimationController<T> genericWalkRunIdleController(T entity) {
        return new AnimationController<T>(entity, "Walk/Run/Idle", 0, state -> {
            if (state.isMoving()) {
                return state.setAndContinue(entity.isSprinting() ? RUN : WALK);
            }
            else {
                return state.setAndContinue(IDLE);
            }
        });
    }
}