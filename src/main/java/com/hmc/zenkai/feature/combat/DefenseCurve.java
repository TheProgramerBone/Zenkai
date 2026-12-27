package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/**
 * FÓRMULA DE DEFENSA (2026-12-17). Función pura: la usan el golpe real ({@code CombatZenkaiHooks.mitigate}), el daño
 * previsto del HUD y los gametests.
 * <p>
 * {@code r = defensa / daño}, donde la defensa ya viene escalada por golpe/ataque base (ver
 * {@code CombatZenkaiHooks.computeDefense}), así que r equivale a DEF / ataque base del que pega.
 * <ul>
 *   <li>Quien recibe es un NPC: {@code 1/(1+r)}, con el suelo de {@code combat.min_damage_percent}.</li>
 *   <li>Quien recibe es un jugador: igual mientras {@code r <= 1}; con la defensa por encima del ataque, {@code 1/(1+r²)},
 *       y suelo del 2 %. Las dos curvas valen 0,5 en r = 1, así que no hay salto.</li>
 * </ul>
 * La regla del jugador existe porque con {@code 1/(1+r)} una defensa de 5 veces el ataque aún dejaba pasar el 17 %.
 * No se aplica a los NPC para que un jefe defensivo no se vuelva una esponja.
 * <p>
 * COMPENSACIÓN DE FORMA (2026-12-17): la forma multiplica ataque y defensa pero no la vida, así que dos SSJ Blue se
 * mataban de un golpe. En PvP, el daño de Zenkai que recibe un jugador se divide por el MENOR multiplicador de los dos
 * ({@link #formDivisor}): con solo el del que recibe, la forma superior protegía dos veces (defensa y división). El golpe de un NPC se divide entre la forma de la víctima, sin el Kaioken; entorno y daño vanilla quedan como estaban ({@code CombatZenkaiHooks.formDivisorOf}).
 */
public final class DefenseCurve {
    private DefenseCurve() {}

    /** Suelo de daño cuando quien recibe es un jugador. Constante: con el 5 % de config la curva nueva no se notaba. */
    public static final double PLAYER_MIN_DAMAGE = 0.02;
    /** Lo que multiplica un golpe de un mob de ficha automática o del entorno contra un jugador: compensa que su vida va ×2
     *  ({@code PlayerRaceStats.PLAYER_BODY_FACTOR}). Entre jugadores no se aplica nada, y un NPC con ficha propia tampoco lo
     *  lleva: se arma con los puntos de un jugador ({@code EntityStats.playerPunch}). */
    public static final double NPC_VS_PLAYER = 2.0;

    /** Daño que atraviesa la defensa, SIN el suelo ({@link #minFraction}). */
    public static double afterDefense(double dmg, double defense, boolean playerVictim) {
        if (defense <= 0.0 || dmg <= 0.0) return dmg;
        double r = defense / dmg;
        return dmg / (1.0 + (playerVictim && r > 1.0 ? r * r : r));
    }

    /** Divisor del daño PvP: el menor de los dos multiplicadores efectivos de estadísticas (forma, Kaioken, Majin…). Nunca
     *  baja de 1: la fatiga y demás castigos ya recortan ataque o defensa y no deben cobrarse dos veces. */
    public static double formDivisor(double attackerStatMultiplier, double victimStatMultiplier) {
        return Math.max(1.0, Math.min(attackerStatMultiplier, victimStatMultiplier));
    }

    /** ¿Cuenta como jugador en el daño? Un jugador, o el muñeco espejo de «/zenkai debug dummy». */
    public static boolean countsAsPlayer(Entity e) {
        return e instanceof Player || (e instanceof ShadowCloneEntity s && s.countsAsPlayer());
    }

    /** Multiplicador efectivo de estadísticas de quien cuenta como jugador; 1 para el resto. */
    public static double statMultiplierOf(Entity e) {
        if (e instanceof Player p) return PlayerStatsAttachment.get(p).getStatMultiplier();
        if (e instanceof ShadowCloneEntity s && s.countsAsPlayer()) return s.playerFormMultiplier();
        return 1.0;
    }

    /** Cómo de bien entra tu ataque en el objetivo, para el panel de fijado. Se mide sobre la DEFENSA sola: el divisor de
     *  forma no cuenta, porque compensa una vida que no crece y entre dos transformados marcaría «mínimo» sin serlo. */
    public enum Verdict {
        STRONG, EVEN, WEAK, MINIMAL;

        /** {@code through} = fracción del golpe que atraviesa la defensa (0..1). Iguales dan 0,5 = {@link #EVEN}. */
        public static Verdict of(double through) {
            return through >= 0.6 ? STRONG : through >= 0.4 ? EVEN : through >= 0.15 ? WEAK : MINIMAL;
        }
    }

    /** Fracción mínima del golpe que siempre entra. */
    public static double minFraction(boolean playerVictim) {
        return playerVictim ? PLAYER_MIN_DAMAGE : ServerConfig.minDamagePercent();
    }
}
