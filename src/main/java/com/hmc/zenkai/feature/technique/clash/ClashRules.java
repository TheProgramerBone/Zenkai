package com.hmc.zenkai.feature.technique.clash;

import java.util.Random;

/**
 * Reglas PURAS del minijuego del choque de haces: sin Minecraft, sin estado, sin red. Las
 * comparten cliente y servidor, de modo que la barra que el jugador ve moverse es exactamente la
 * función con la que el servidor evalúa su pulsación. El cliente nunca manda un valor, solo
 * "pulsé"; el servidor lo evalúa con SU tick.
 *
 * La barra va de 0 a 1000 y el cursor sube y baja en onda triangular. La VELOCIDAD (lenta, media o
 * rápida) se sortea UNA vez al empezar el choque y vale para los dos participantes hasta el final:
 * no cambia a mitad del minijuego (como en Dragon Ball Legends), así que la barra es una función
 * lineal del tiempo y no hace falta ninguna fase acumulada.
 *
 * A EMPUJONES (2026-12-22): son {@link #ROUNDS} barras cortas. La diferencia de cada una mueve el punto de choque, que va de
 * -1 (encima del lado A: gana B) a +1 (encima del lado B: gana A). Se revela al cerrar cada ronda y si llega a un extremo acaba ya.
 */
public final class ClashRules {
    private ClashRules() {}

    /** Valor máximo de la barra. */
    public static final int MAX = 1000;

    /** Rango «PERFECT»: a partir de aquí el feedback es dorado. */
    public static final int PERFECT_FROM = 950;

    /** Velocidades posibles del cursor; el índice 0 = lenta. */
    public static final int SPEED_SLOW = 0, SPEED_MEDIUM = 1, SPEED_FAST = 2;

    /** Rondas de un choque, tope de la barra de cada una (acaba antes si ya pulsaron todos) y la pausa en que se ve el empujón: tiene
     *  que dar tiempo a decidir si se remonta (con 30 y 12 «no se alcanza a pensar», usuario 2026-12-22). */
    public static final int ROUNDS = 3, ROUND_TICKS = 45, REVEAL_TICKS = 24;
    /** Puntos de ventaja que recorren medio campo entero (del centro a un extremo) y tope de una ronda: ganar exige al menos dos. */
    private static final double PUSH_SCALE = 800.0, PUSH_MAX = 0.6;
    /** Más cerca del centro que esto, al final, es empate. */
    public static final double TIE_GROUND = 0.02;
    /** Remontada: lo que recupera (sin pasar del centro) y la parte del ki máximo que cuesta. */
    public static final double COMEBACK_GROUND = 0.3, COMEBACK_KI = 0.25;
    /** Golpe de alguien de fuera: terreno que quita, tope por lado y choque, y la parte del daño que sí entra. */
    public static final double HIT_GROUND = 0.05, HIT_CAP = 0.25, HIT_DAMAGE = 0.25;

    /** Terreno que gana A en una ronda (negativo si lo pierde). */
    public static double push(double scoreA, double scoreB) {
        return Math.max(-PUSH_MAX, Math.min(PUSH_MAX, (scoreA - scoreB) / PUSH_SCALE));
    }

    public static double advance(double ground, double push) {
        return Math.max(-1.0, Math.min(1.0, ground + push));
    }

    /** ¿Se acabó al cerrar la ronda {@code round} (0 = la primera)? */
    public static boolean decided(double ground, int round) {
        return Math.abs(ground) >= 1.0 - 1.0e-9 || round >= ROUNDS - 1;
    }

    /** Cuánto crece la mitad de un equipo por cada miembro de más. */
    public static final float LOBE_GROW_PER_MEMBER = 0.45f;
    /** Silencio y esfera encogida entre el «YOU LOSE» y el estallido, en ticks. Va DENTRO de clash.resolve_ticks. */
    public static final int HUSH_TICKS = 3;

    public static float teamLobe(float lobe, int members) { return lobe * (1f + LOBE_GROW_PER_MEMBER * Math.max(0, members - 1)); }

    /**
     * Tamaño final de la mitad que gana. Ganando en minoría se traga a la otra: acaba mayor que las dos juntas. Si no, crece lo
     * justo para que se note quién ganó.
     */
    public static float winnerLobe(float win, float lose, boolean outnumbered) {
        return outnumbered ? Math.max(1.35f * win, 1.1f * (float) Math.hypot(win, lose)) : 1.35f * win;
    }

    public static Outcome outcome(double ground) {
        if (Math.abs(ground) < TIE_GROUND) return Outcome.TIE;
        return ground > 0.0 ? Outcome.A_WINS : Outcome.B_WINS;
    }

    /** Posición tras remontar, vista desde el lado que remonta (negativa = va perdiendo). Nunca pone por delante. */
    public static double comeback(double own) {
        return own >= 0.0 ? own : Math.min(0.0, own + COMEBACK_GROUND);
    }

    public static boolean canComeback(double own) { return own <= -TIE_GROUND; }

    /** Terreno que quita el siguiente golpe de fuera a un lado que ya perdió {@code lost} por esa vía. */
    public static double hitLoss(double lost) {
        return Math.max(0.0, Math.min(HIT_GROUND, HIT_CAP - lost));
    }

    /**
     * Fase inicial de una ronda. No es cualquiera: en velocidad lenta solo hay UN pico por ronda, y si caía en los primeros
     * ticks nadie llegaba a verlo venir. El primer pico útil cae siempre entre el tick 8 y cuatro antes del final.
     */
    public static float roundSeed(Random rng, Params p) {
        double span = Math.max(0.0, Math.min(p.period(), p.duration() - 12.0));
        double x = 0.5 - (8.0 + rng.nextDouble() * span) / p.period();
        return (float) (x - Math.floor(x));
    }

    /**
     * Parámetros del minijuego. Viajan enteros en ClashStartPacket para que el cliente no dependa
     * de que su copia de la config coincida con la del servidor.
     * @param duration ticks totales del plazo
     * @param period   ticks por barrido completo (sube y baja) a la velocidad sorteada
     * @param speed    cuál de las tres velocidades salió ({@link #SPEED_SLOW}...{@link #SPEED_FAST})
     */
    public record Params(int duration, int period, int speed) {
        public Params {
            duration = Math.max(1, duration);
            period = Math.max(2, period);
            speed = Math.max(SPEED_SLOW, Math.min(SPEED_FAST, speed));
        }
    }

    /** Fase en vueltas completas (1.0 = un barrido de subida y bajada). */
    public static double phase(double t, Params p) {
        return t <= 0 ? 0 : t / p.period();
    }

    /**
     * Posición del cursor, 0..{@link #MAX}. `seed` en [0,1) desfasa la onda para que los dos
     * jugadores no vean (ni pulsen) el mismo ritmo.
     */
    public static double cursor(double t, double seed, Params p) {
        double x = phase(t, p) + seed;
        x -= Math.floor(x);
        double tri = x < 0.5 ? 2.0 * x : 2.0 - 2.0 * x;
        return tri * MAX;
    }

    /**
     * Valor de quien NO llegó a pulsar: lo que marcaba el cursor al agotarse el plazo, atenuado.
     * No es un 0 automático para que un lag o una distracción no sea una derrota segura, pero
     * tampoco compensa dejar de jugar.
     */
    public static double noPressValue(double seed, Params p, double penalty) {
        return cursor(p.duration(), seed, p) * penalty;
    }

    /**
     * Bonus por la potencia relativa del haz, en puntos de barra. Acotado a ±cap: la potencia
     * inclina el resultado pero el minijuego sigue siendo el protagonista.
     * @param relative daño propio / daño del rival
     */
    public static double statBonus(double relative, double cap) {
        if (cap <= 0.0 || Double.isNaN(relative)) return 0.0;
        double d = Math.max(-1.0, Math.min(1.0, relative - 1.0));
        return d * cap;
    }

    /** Valor final de un jugador: cursor + bonus. Puede pasar de {@link #MAX}. */
    public static double score(double cursorValue, double relativePower, double bonusCap) {
        return cursorValue + statBonus(relativePower, bonusCap);
    }

    /**
     * Multiplicador de cada miembro del equipo PEQUEÑO en un choque por equipos:
     * {@code 1 + (grande − pequeño) × (bonus − 1) / pequeño}. Con bonus 1,6: un 2 contra 1 deja al
     * que va solo en ×1,6 (máximo 1600 frente a 2000), un 3 contra 2 en ×1,3 por miembro. El equipo
     * igual o mayor siempre ×1, y un 1 contra 1 también: ahí el choque es exactamente el de siempre.
     * @param own   miembros de este equipo
     * @param other miembros del contrario
     * @param bonus {@code clash.outnumbered_bonus} (1 = sin compensación)
     */
    public static double outnumberedMultiplier(int own, int other, double bonus) {
        if (own <= 0 || own >= other || !(bonus > 1.0)) return 1.0;
        return 1.0 + (other - own) * (bonus - 1.0) / own;
    }

    /**
     * Puntuaciones de los dos equipos, SIN el bonus de potencia, y cuántos miembros de cada uno cuentan (líder incluido).
     */
    public record TeamScores(double a, double b, int countA, int countB) {}

    /**
     * Un ayudante NUNCA resta. Meterse en un 1 contra 1 da ×1,6 al rival, así que uno que no pulsaba hacía perder al
     * aliado que iba ganando (y servía para sabotear). Aquí cada lado cuenta con los ayudantes que MÁS le convienen: se
     * calculan las combinaciones («líder + sus k mejores») y cada equipo elige la suya frente a la mejor respuesta del otro.
     * Casi siempre hay una única solución; cuando no, vale el punto medio, que es igual de justo para los dos lados.
     * Un 1 contra 1 tiene una sola combinación: es el cursor de cada uno, tal cual.
     * Los puntos salen POR CABEZA (entre el tamaño del equipo mayor), así que valen de 0 a 1000 sea cual sea el choque y el bonus
     * de potencia y el margen de empate pesan igual en un 3 contra 3 que en un 1 contra 1.
     * @param a,b valores de barra, líder primero y ayudantes de MAYOR a MENOR
     */
    public static TeamScores teamScores(double[] a, double[] b, double bonus) {
        double[] sa = running(a), sb = running(b);
        double low = Double.NEGATIVE_INFINITY, high = Double.POSITIVE_INFINITY;
        int ia = 0, ib = 0;
        for (int i = 0; i < sa.length; i++) {
            double worst = Double.POSITIVE_INFINITY;
            for (int j = 0; j < sb.length; j++) worst = Math.min(worst, margin(sa, sb, i, j, bonus));
            if (worst > low) { low = worst; ia = i; }
        }
        for (int j = 0; j < sb.length; j++) {
            double worst = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < sa.length; i++) worst = Math.max(worst, margin(sa, sb, i, j, bonus));
            if (worst < high) { high = worst; ib = j; }
        }
        int heads = Math.max(ia, ib) + 1;
        double scoreA = sa[ia] * outnumberedMultiplier(ia + 1, ib + 1, bonus) / heads;
        double scoreB = sb[ib] * outnumberedMultiplier(ib + 1, ia + 1, bonus) / heads;
        double fix = ((low + high) * 0.5 - (scoreA - scoreB)) * 0.5;
        return new TeamScores(scoreA + fix, scoreB - fix, ia + 1, ib + 1);
    }

    private static double margin(double[] sa, double[] sb, int i, int j, double bonus) {
        return (sa[i] * outnumberedMultiplier(i + 1, j + 1, bonus) - sb[j] * outnumberedMultiplier(j + 1, i + 1, bonus))
                / (Math.max(i, j) + 1);
    }

    private static double[] running(double[] v) {
        double[] out = new double[v.length];
        double sum = 0.0;
        for (int i = 0; i < v.length; i++) out[i] = sum += v[i];
        return out;
    }

    /** Parte del daño de cada AYUDANTE que lleva el haz de vuelta. El líder pone el suyo entero. Con la suma completa, el
     *  líder perdedor de un 3 contra 3 recibía seis haces de golpe. */
    public static final double HELPER_DAMAGE_SHARE = 0.5;

    /** Daño que aporta un lado al haz de vuelta, líder primero. */
    public static double teamDamage(double[] damages) {
        double d = 0.0;
        for (int i = 0; i < damages.length; i++) d += i == 0 ? damages[i] : damages[i] * HELPER_DAMAGE_SHARE;
        return d;
    }

    /** Resultado de comparar a los dos participantes. */
    public enum Outcome { A_WINS, B_WINS, TIE }

    /** Peor y mejor puntería de un mob, en ticks de error alrededor del pico ({@code clash_skill} 0 y 1). */
    private static final double MOB_ERROR_WORST = 5.2, MOB_ERROR_BEST = 1.0;

    /** {@code clash_skill} de quien no lo declara en su ficha. */
    public static final double DEFAULT_MOB_SKILL = 0.35;

    /**
     * Instante en que un mob «pulsa»: va a por un pico y falla por unos ticks, como una persona. Antes elegía el mejor de varios
     * instantes al azar, así que acertaba igual en la barra rápida que en la lenta y el jugador no: en rápida, uno que falla por
     * 2 ticks ganaba 1 de cada 4 choques a un mob normal. Ahora gana ~80 % sea cual sea la velocidad (simulado: 86 % a un Saibaman
     * con 0,2; 55 % a un jefe con 0,7).
     */
    public static double mobPressTick(Random rng, double seed, double skill, Params p) {
        double first = (0.5 - seed) * p.period();
        first -= Math.floor(first / p.period()) * p.period();
        double soonest = p.duration() * 0.1;
        if (first < soonest) first += p.period();   // ese pico ya pasó: iba a por él y se quedaba a medias
        int peaks = Math.max(1, (int) Math.floor((p.duration() - first) / p.period()) + 1);
        double error = MOB_ERROR_WORST + (MOB_ERROR_BEST - MOB_ERROR_WORST) * Math.max(0.0, Math.min(1.0, skill));
        double t = first + rng.nextInt(peaks) * p.period() + rng.nextGaussian() * error;
        return Math.max(soonest, Math.min(p.duration(), t));
    }
}
