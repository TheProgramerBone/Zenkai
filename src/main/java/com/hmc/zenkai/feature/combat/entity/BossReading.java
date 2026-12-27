package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.DefenseCurve;
import com.hmc.zenkai.feature.combat.PowerLevel;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;

/**
 * Lo que un jugador le pide a un jefe para que la pelea sea pareja. Los niveles van en puntos de atributo de un humano guerrero y SIN
 * forma, que se aplica aparte: la forma se iguala entera y de lo entrenado solo una parte ({@link #FOLLOW}).
 *
 * @param strength  fuerza con forma y con el poder que puede liberar
 * @param offense   nivel de su ataque
 * @param toughness nivel de su aguante: media geométrica de vida y defensa
 * @param defense   defensa liberable
 * @param body      vida máxima
 * @param race      cuánto más aguanta su raza por su vida (humano guerrero = 1)
 * @param release   parte del poder que puede liberar
 * @param form      multiplicador de la forma, sin Kaioken
 * @param shown     PL en base
 */
record BossReading(double strength, double offense, double toughness, double defense, double body, double race,
                   double release, double form, double shown) {

    static final BossReading NONE = new BossReading(0, 0, 0, 0, 0, 1, 1, 1, 0);

    /** Parte del crecimiento por atributos que el jefe acompaña (exponente). Con 1, entrenar no cambiaba nada. */
    private static final double FOLLOW = 0.8;
    /**
     * El jefe acompaña a quien entrena hasta que tiene tantas veces su nivel; desde ahí se le supera, para que crecer se note también
     * sin formas (que no cuentan). Es el mismo punto donde su TP deja de subir. Con {@code tools/boss_cap_sim.py}: Naga queda atrás
     * hacia 1M de TP y Warden sigue parejo a 5M; con ×3 o ×4 ningún jefe aguantaba a 5M y con ×12 Naga seguía dando pelea a 1M.
     */
    static final double REACH = BossFight.MAX_REWARD_SCALE;
    /** A quien está por debajo del jefe se le puede pedir como mucho este extra sobre su propio nivel. */
    private static final double BELOW = 1.1;
    /** Golpes normales que aguanta un humano guerrero del nivel del jefe, y cómo crecen con su aguante. */
    private static final double HITS = 10.0, HITS_GROWTH = 0.4, HITS_FLOOR = 0.7;
    private static final double CURVE = 2.6;

    static BossReading of(PlayerStatsAttachment att, double strength, double release, double form) {
        var s = att.raceStats();
        double defense = s.computeDefenseFinal();
        double body = PowerLevel.playerBody(s.computeConFinal());
        double perPoint = s.computeConFinal() / Math.max(1.0, s.getAttributeWithArmor(ZenkaiAttributes.CONSTITUTION));
        return new BossReading(strength, PowerLevel.attackLevel(s.computeMeleeFinal(), s.computeKiPowerFinal()),
                PowerLevel.toughnessLevel(defense, body), defense * release, body,
                Math.sqrt(perPoint * com.hmc.zenkai.feature.player.PlayerRaceStats.PLAYER_BODY_FACTOR / PowerLevel.POINT_BODY_VALUE),
                release, form, att.getShownBase());
    }

    /** Un humano guerrero con los puntos repartidos. */
    static BossReading balanced(double base, double strength) {
        double level = base / PowerLevel.STRENGTH_PER_POINT;
        return new BossReading(strength, level, level, level * PowerLevel.POINT_DEFENSE_VALUE, level * PowerLevel.POINT_BODY_VALUE, 1.0, 1.0,
                base > 0.0 ? strength / base : 1.0, PowerLevel.shownFromAttributes(level * 5.0));
    }

    /** La misma persona con {@code k} veces su forma: cada cosa que pide es lineal en ella. */
    BossReading scaled(double k) {
        return new BossReading(strength * k, offense, toughness, defense, body, race, release, form * k, shown);
    }

    /** Parte de ese nivel que el jefe llega a ver ({@link #REACH}). */
    private static double seen(double own, double boss) {
        return own <= 0.0 ? 1.0 : Math.min(1.0, REACH * boss / own);
    }

    /** Cuánto sigue el jefe a alguien de nivel {@code own}: 1 = lo iguala. */
    private static double follow(double own, double boss) {
        if (own <= 0.0) return 0.0;
        double seen = seen(own, boss);
        return seen * Math.min(BELOW, Math.pow(own * seen / boss, FOLLOW - 1.0));
    }

    /** Nivel de vida y defensa del jefe: sale solo del ataque del jugador, así que aguantar más no lo endurece. */
    double guardLevel(double boss) {
        return offense * follow(offense, boss) * release * form;
    }

    /** Golpes normales que debe aguantar hasta el alcance del jefe. Solo puede crecer con la vida y la defensa. */
    double hits(double boss) {
        return HITS * race * Math.max(HITS_FLOOR, Math.pow(toughness * seen(toughness, boss) / boss, HITS_GROWTH));
    }

    /** Ataque del jefe con el que esos golpes lo matan, con su defensa y la división por la forma ya contadas. */
    double attack(double boss, double punch) {
        if (body <= 0.0) return 0.0;
        // Pasado el alcance pega como a quien fue el jugador en ese punto: lo entrenado después es ventaja suya.
        double seen = seen(toughness, boss), guard = defense * seen;
        double wanted = body * seen / hits(boss) / punch;
        double lo = wanted, hi = wanted + guard + 1.0;
        while (DefenseCurve.afterDefense(hi, guard, true) < wanted) hi *= 2.0;
        for (int i = 0; i < 40; i++) {
            double mid = 0.5 * (lo + hi);
            if (DefenseCurve.afterDefense(mid, guard, true) < wanted) lo = mid; else hi = mid;
        }
        return hi * form;
    }

    /** Fuerza que se lee del jefe: la del jugador, menos lo que este le saca por haber entrenado. */
    double matchedStrength(double boss) {
        return strength * follow(strength / form / PowerLevel.STRENGTH_PER_POINT / release, boss);
    }

    /** Lo mismo en PL, con la escala del jugador: quien te iguala marca lo que tú. */
    double matchedShown(double boss) {
        double own = strength / form / PowerLevel.STRENGTH_PER_POINT / release;
        return shown * release * form * Math.pow(follow(own, boss), CURVE);
    }
}
