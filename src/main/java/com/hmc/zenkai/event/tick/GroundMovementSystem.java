package com.hmc.zenkai.event.tick;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.weights.WeightSystem;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * Movimiento en tierra: coste de estamina del turbo y multiplicador de velocidad.
 * La velocidad YA NO sale de DEX. El techo lo pone la habilidad Run (curva speed_mult del
 * datapack) MULTIPLICADA por el factor de estadísticas (poder frente a un recién creado de la
 * raza, P2.10 de 2026-11-27; vale 1,0 al empezar). Motivo de quitar DEX: alimentaba a la vez
 * defensa, velocidad y vuelo, así que cualquier retoque de balance defensivo movía la velocidad
 * de rebote. DEX es puramente defensivo (ver RaceStatTable); el nivel de Run se compra con TP.
 * El TURBO multiplica al final, fuera del escalón de control: así su efecto es visible
 * siempre (+35 %) en lugar de depender del build y del % de poder.
 */
public final class GroundMovementSystem {
    private GroundMovementSystem() {}

    /** Empujón del turbo sobre la velocidad final. Candidato a StatsConfig. */
    private static final double TURBO_SPEED_MULT = 1.35;

    public static void tick(TickCtx c, boolean turboOn) {
        Player p = c.p();
        PlayerStatsAttachment att = c.att();

        boolean control     = p.isSprinting();       // en tierra, Control = esprintar
        boolean groundTurbo = turboOn && control && !p.getAbilities().flying;

        // Solo el turbo cuesta estamina; esprintar normal es gratis.
        if (groundTurbo && p.tickCount % 20 == 0) {
            double drain = ServerConfig.runStaminaDrainPerSecond()
                    * SkillEffects.runStaminaDrainFactor(p);
            if (drain > 0.0) {
                att.addStamina(-(int) Math.max(1, Math.round(drain)));
                if (att.getStamina() <= 0) p.setSprinting(false);
            }
        }

        // Techo = habilidad Run × estadísticas (P2.10), con el tope de config como límite real. Sin niveles de Run no hay bono que
        // multiplicar -> velocidad vanilla, tengas las stats que tengas.
        double maxBonus = SkillEffects.runCeiling(p) - 1.0;
        double moveMult = 1.0 + maxBonus * PerformanceTier.of(control) * att.powerFraction();
        if (groundTurbo) moveMult *= TURBO_SPEED_MULT;

        // Las pesas multiplican al FINAL, después del turbo: la carga te frena vayas como vayas.
        moveMult *= WeightSystem.moveFactor(att.getWeightLoad());

        AttributeInstance moveAttr = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (moveAttr != null) {
            moveAttr.removeModifier(MovementLocks.MOVE_MOD_ID);
            moveAttr.addTransientModifier(new AttributeModifier(
                    MovementLocks.MOVE_MOD_ID, moveMult - 1.0,
                    AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
    }
}