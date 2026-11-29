package com.hmc.zenkai.content.entity.ai;

import com.hmc.zenkai.feature.combat.entity.SkillRole;

import java.util.List;
import java.util.function.Function;

/**
 * Decisión PURA de qué busca un NPC con su próximo ataque (P3.3 del plan de auditorías, 2026-11-29; idea de {@code SagasCombatBrain}
 * de DragonMineZ: separar la decisión, testeable con gametest, de la ejecución). No toca el mundo: recibe un {@link Context} y
 * devuelve una {@link Intent}; las metas ({@link KiAttackGoal}, {@link PhysicalAttackGoal}) filtran su lista de ataques listos por
 * los roles que pide la intención y, si no queda ninguno, siguen con la lista entera (nunca dejan al NPC parado).
 *
 * <p>Prioridad (de mayor a menor):
 * <ol>
 *   <li>{@link Intent#PUNISH}: el rival carga una técnica de ki o se transforma → algo rápido para cortarle. Decisión del usuario:
 *       «castiga si puede»; sin nada rápido listo sigue esquivando como antes ({@link AirCombatBrain}).</li>
 *   <li>{@link Intent#BREAK_GUARD}: el rival bloquea → lo que supera la guardia.</li>
 *   <li>{@link Intent#FINISH}: al rival le queda ≤25 % → el de más daño (lo elige la meta).</li>
 *   <li>{@link Intent#RECOVER}: al propio NPC le queda ≤25 % → pelear desde lejos (defensa, zona, ondas, láser).</li>
 *   <li>{@link Intent#NEUTRAL}: lo de siempre (anti-repetición y azar).</li>
 * </ol>
 *
 * <p>Distancia: el vuelo ya tiene bandas con histéresis ({@link AirCombatBrain}); en tierra, {@link PhysicalAttackGoal} decide
 * «cerca/lejos» con margen para no temblar en el límite (la auditoría de DMZ vio ese temblor en sus bandas sin margen).
 */
public final class NpcCombatBrain {
    private NpcCombatBrain() {}

    public enum Intent { PUNISH, BREAK_GUARD, FINISH, RECOVER, NEUTRAL }

    /** Lo que el NPC sabe del combate en este instante. */
    public record Context(boolean targetCharging, boolean targetTransforming, boolean targetBlocking,
                          double targetHealthFrac, double ownHealthFrac) {}

    public static final double LOW_HEALTH = 0.25;

    public static Intent decide(Context c) {
        if (c.targetCharging() || c.targetTransforming()) return Intent.PUNISH;
        if (c.targetBlocking()) return Intent.BREAK_GUARD;
        if (c.targetHealthFrac() <= LOW_HEALTH) return Intent.FINISH;
        if (c.ownHealthFrac() <= LOW_HEALTH) return Intent.RECOVER;
        return Intent.NEUTRAL;
    }

    /** ¿Encaja un ataque de este rol con la intención? FINISH y NEUTRAL aceptan cualquiera (la meta decide). */
    public static boolean fits(Intent i, SkillRole r) {
        return switch (i) {
            case PUNISH -> r.punishes();
            case BREAK_GUARD -> r.breaksGuard();
            case RECOVER -> r.keepsDistance();
            case FINISH, NEUTRAL -> true;
        };
    }

    /** Filtra {@code pool} por la intención; si no queda nada, devuelve {@code pool} tal cual. */
    public static <T> List<T> filter(Intent i, List<T> pool, Function<T, SkillRole> role) {
        if (i == Intent.FINISH || i == Intent.NEUTRAL) return pool;
        List<T> f = pool.stream().filter(a -> fits(i, role.apply(a))).toList();
        return f.isEmpty() ? pool : f;
    }
}
