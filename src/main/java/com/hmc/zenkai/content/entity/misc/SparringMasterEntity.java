package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

/**
 * Bills o Whis en guardia, solo mientras dura un sparring ({@link com.hmc.zenkai.feature.training.MasterSparring}). Es una Sombra con
 * otro cuerpo: de ella hereda lo que hace falta (solo pelea con su dueño y solo su dueño le hace daño) y pelea con el kit de su ficha.
 * Bills presiona; Whis pelea con el Ultra Instinto perfecto.
 */
public class SparringMasterEntity extends ShadowCloneEntity {
    /**
     * Ultra Instinto perfecto de Whis (usuario, 2026-12-28): nada tuyo le llega salvo que esté aturdido (tu parry abre ese hueco).
     * Cuerpo a cuerpo responde en este orden: contraataque, parry y, si no, esquive; todo lo demás lo esquiva.
     */
    private static final double COUNTER_CHANCE = 0.35, PARRY_CHANCE = 0.35;
    private static final int COUNTER_COOLDOWN_TICKS = 60, PARRY_COOLDOWN_TICKS = 40, DODGE_ANIM_GAP_TICKS = 6;
    private static final String DODGE_CONTROLLER = "Dodge";
    private static final String[] DODGES = {"ui_dodge_lean_left", "ui_dodge_lean_right", "ui_dodge_back", "ui_dodge_duck"};
    /** Sin patadas: asomarían a través de la túnica. */
    private static final String[] COUNTERS = {"ui_counter_palm", "ui_counter_side_left", "ui_counter_side_right"};

    private long counterReadyAt, parryBackAt, dodgeAnimAt;
    private int dodges, counters, punches;

    public SparringMasterEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) { super(type, level); }

    public boolean isWhis() { return getType() == ModEntities.WHIS_SPARRING.get(); }

    public String masterId() { return isWhis() ? "whis" : "bills"; }

    @Override
    public void setOwner(Player owner) {
        super.setOwner(owner);
        setCustomName(Component.translatable("master.zenkai." + masterId()));
    }

    /** Whis solo usa los puños: la patada asomaría a través de la túnica. */
    @Override
    protected String meleeSwingTrigger() {
        return isWhis() ? (punches++ % 2 == 0 ? "punch_r" : "punch_l") : null;
    }

    /** El parry suelto de los NPC no cuenta: el de Whis va dentro de sus reflejos. */
    @Override
    public boolean canParry() { return false; }

    /** Reflejos de Whis ante cualquier golpe de un jugador. true = el golpe no llega. */
    public boolean tryDodge(DamageSource source) {
        if (!isWhis() || level().isClientSide() || !(source.getEntity() instanceof Player attacker)) return false;
        if (StunState.isStunned(this)) return false;
        long now = level().getGameTime();
        boolean melee = source.getDirectEntity() == attacker && !source.is(com.hmc.zenkai.registry.ModDamageTypes.PARRY)
                && !source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) && distanceTo(attacker) < 6.0f;
        if (melee && now >= counterReadyAt && getRandom().nextDouble() < COUNTER_CHANCE) {
            counterReadyAt = now + COUNTER_COOLDOWN_TICKS;
            com.hmc.zenkai.feature.combat.ParryServer.mobCounter(this, attacker);
            triggerAnim(DODGE_CONTROLLER, COUNTERS[counters++ % COUNTERS.length]);
        } else if (melee && now >= parryBackAt && getRandom().nextDouble() < PARRY_CHANCE) {
            parryBackAt = now + PARRY_COOLDOWN_TICKS;
            com.hmc.zenkai.feature.combat.ParryServer.mobParry(this, attacker);
        } else if (now >= dodgeAnimAt) {
            dodgeAnimAt = now + DODGE_ANIM_GAP_TICKS;
            triggerAnim(DODGE_CONTROLLER, DODGES[dodges++ % DODGES.length]);
        }
        markActionUsed(0);   // el hueco que deja tu golpe es suyo
        return true;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        super.registerControllers(controllers);
        AnimationController<SparringMasterEntity> dodge = new AnimationController<>(this, DODGE_CONTROLLER, 1, state -> PlayState.STOP);
        for (String clip : DODGES) dodge.triggerableAnim(clip, RawAnimation.begin().thenPlay("zenkai." + clip));
        for (String clip : COUNTERS) dodge.triggerableAnim(clip, RawAnimation.begin().thenPlay("zenkai." + clip));
        controllers.add(dodge);
    }

    /** No sobrevive a su sesión: si el trozo se descarga o el servidor cae, no queda un dios suelto. */
    @Override
    public boolean shouldBeSaved() { return false; }

    @Override
    public @NotNull Component getName() { return Component.translatable("master.zenkai." + masterId()); }
}
