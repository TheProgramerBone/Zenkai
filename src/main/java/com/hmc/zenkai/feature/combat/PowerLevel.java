package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.entity.EntityArchetype;
import com.hmc.zenkai.feature.player.PlayerRaceStats;

import java.util.EnumMap;

/**
 * Poder de combate. Hay dos lecturas de un mismo dato, y la segunda sale de la primera:
 * <ul>
 *   <li><b>Fuerza</b> = √(ataque × aguante). Lineal en las estadísticas: la usan las mecánicas (TP, fatiga,
 *       velocidad y cualquier comparación entre dos combatientes). Pesas, agarre y lanzamientos usan la
 *       {@link #physical física}, que solo mira STR y CON.</li>
 *   <li><b>PL</b> (lo que se ve) = 10 × (fuerza / referencia)^2,6. La curva es creciente, así que quien marca más PL tiene
 *       más fuerza: no pueden contradecirse.</li>
 * </ul>
 * Ataque = el mayor entre melee y ki más un cuarto del otro. Aguante = un cuarto de la vida más el doble de la defensa.
 * Los dos cuentan igual porque así el número acierta quién gana el duelo (simulado con la curva de defensa real).
 */
public final class PowerLevel {
    private PowerLevel() {}

    private static final double SECOND_ATTACK = 0.25;
    private static final double BODY_WEIGHT = 0.25;
    private static final double DEFENSE_WEIGHT = 2.0;
    /** Un NPC pega y aguanta el doble contra un jugador ({@link DefenseCurve#NPC_VS_PLAYER}). */
    private static final double NPC_FACTOR = DefenseCurve.NPC_VS_PLAYER;
    /** Fuerza de un humano artista marcial recién creado: marca {@link #SHOWN_AT_REFERENCE}. */
    private static final double SHOWN_REFERENCE = 90.8;
    private static final double SHOWN_AT_REFERENCE = 10.0;
    private static final double SHOWN_EXPONENT = 2.6;

    /**
     * Suelo del PL aparente de alguien que está suprimiendo su ki. NO es 0 a propósito: un 0
     * en el scouter se lee como "no hay nadie ahí", y eso es información falsa — hay alguien, y
     * está escondiéndose. Un 5 dice "hay algo, e insignificante", que es justo el engaño.
     */
    public static final long SUPPRESSED_FLOOR = 5L;

    /** Fuerza de un portador de stats que cuenta como jugador. */
    public static long compute(ZenkaiCombatStats s) {
        return compute(s.computeMeleeFinal(), s.computeConFinal(), s.computeDefenseFinal(),
                s.computeKiPowerFinal(), s.computeKiPoolFinal());
    }

    /** Fuerza de un jugador. {@code con} es la constitución final; la reserva de ki no cuenta. */
    public static long compute(double melee, double con, double defense,
                               double kiPower, double kiPool) {
        return Math.round(strength(melee, kiPower, defense, playerBody(con)));
    }

    /** Fuerza de un NPC, en la misma escala que la de un jugador. */
    public static double npcStrength(double melee, double kiPower, double defense, double bodyMax) {
        return strength(NPC_FACTOR * melee, NPC_FACTOR * kiPower, defense, NPC_FACTOR * bodyMax);
    }

    private static double strength(double melee, double kiPower, double defense, double body) {
        double attack = Math.max(melee, kiPower) + SECOND_ATTACK * Math.min(melee, kiPower);
        double toughness = BODY_WEIGHT * body + DEFENSE_WEIGHT * defense;
        return Math.sqrt(Math.max(0.0, attack) * Math.max(0.0, toughness));
    }

    /** Iguala la fuerza física a la total en un humano con los puntos repartidos: pesas y agarre conservan su calibrado. */
    private static final double PHYSICAL_SCALE = 1.38;

    /**
     * Fuerza FÍSICA: solo golpe (STR) y cuerpo (CON), en la misma escala que la total. La usan las pesas, el agarre y los
     * lanzamientos, donde el ki no debería ayudar.
     */
    public static double physical(double melee, double body) {
        return PHYSICAL_SCALE * Math.sqrt(Math.max(0.0, melee) * BODY_WEIGHT * Math.max(0.0, body));
    }

    /** Fuerza física de un NPC. */
    public static double npcPhysical(double melee, double bodyMax) {
        return physical(NPC_FACTOR * melee, NPC_FACTOR * bodyMax);
    }

    /** Cuerpo de un jugador con esa constitución final. */
    public static double playerBody(double con) {
        return PlayerRaceStats.PLAYER_BODY_FACTOR * (10 + con * ServerConfig.bodyScale());
    }

    /** PL visible de una fuerza. */
    public static long shownFromStrength(double strength) {
        if (strength <= 0.0) return 0L;
        return Math.max(1L, Math.round(SHOWN_AT_REFERENCE * Math.pow(strength / SHOWN_REFERENCE, SHOWN_EXPONENT)));
    }

    /** Inversa de {@link #shownFromStrength}. */
    public static double strengthFromShown(double shown) {
        return shown <= 0.0 ? 0.0 : SHOWN_REFERENCE * Math.pow(shown / SHOWN_AT_REFERENCE, 1.0 / SHOWN_EXPONENT);
    }

    /** PL visible de un jugador a partir de sus stats. */
    public static long shown(double melee, double con, double defense, double kiPower, double kiPool) {
        return shownFromStrength(compute(melee, con, defense, kiPower, kiPool));
    }

    /**
     * Cuántas veces supera tu poder al de un personaje RECIÉN CREADO de tu raza (≥ 1; nunca penaliza).
     * Es la base de la velocidad que sale de las estadísticas (P2.10): el techo de Fly/Run se multiplica por
     * {@link #speedFactor}. Se mide contra el recién creado de la propia raza, no contra un número fijo, para que no
     * haga falta calibrar un PL de referencia y todas las razas partan de 1,0 al empezar.
     */
    public static double speedRatio(long pl, long freshPl) {
        if (freshPl <= 0L || pl <= freshPl) return 1.0;
        return (double) pl / (double) freshPl;
    }

    /**
     * Factor de velocidad por estadísticas: {@code 1 + scaling × log10(ratio)}. LOGARÍTMICO a propósito: el tope de atributos
     * es de 200 000, así que el PL se mueve en varios órdenes de magnitud y uno lineal se saldría de cualquier tope en las
     * primeras mejoras. {@code scaling} es lo que sube la velocidad por cada ×10 de poder (los ajustes {@code scaling.fly} y
     * {@code scaling.movement}). Con ratio 1 devuelve exactamente 1,0: un principiante va como antes.
     */
    public static double speedFactor(double ratio, double scaling) {
        return 1.0 + Math.max(0.0, scaling) * Math.log10(Math.max(1.0, ratio));
    }

    /**
     * PL APARENTE: lo que otros leen de ti con la supresión de Ki Control puesta.
     * La fracción se aplica al PL ENTERO, no a tres de sus cinco términos. Antes CON y SPI
     * quedaban fuera de la supresión, así que había un suelo del 24-48% del PL según la forma:
     * un tanque escondiéndose al 0% seguía leyendo casi la mitad de su poder, y bajar al 50%
     * solo tiraba el número un 26%. El control de poder no servía para nada.
     * Los POOLS no se tocan: esconder el ki no te quita corazones ni vacía tu barra, solo
     * cambia lo que el aparato del otro dice.
     *
     * fraction puede superar 1.0 desde que existe la banda de "forzar" (powerPercent > 100%,
     * ver OverdriveSystem): forzar por encima de tu 100% ya no es esconderte, es lo contrario,
     * así que el PL aparente debe leer MÁS que el real, no clavarse en él. Antes había un atajo
     * (fraction >= 1.0 -> realPl) que lo impedía — se quitó a propósito, no reintroducirlo.
     */
    public static long suppress(long realPl, double fraction) {
        if (realPl <= 0L) return 0L;                 // sin raza / sin stats: no hay nada que esconder
        long shown = Math.round(realPl * Math.max(0.0, fraction));
        return Math.max(SUPPRESSED_FLOOR, shown);
    }

    /**
     * Reparte atributos con la forma del arquetipo para alcanzar {@code targetStrength}. La fuerza es proporcional a
     * los atributos (salvo los 10 de cuerpo base), así que basta medir la forma sola y escalar. MIND se deja en 0.
     */
    public static EnumMap<ZenkaiAttributes, Integer> solveAttributes(double targetStrength, EntityArchetype arch,
                                                                     double bodyMult) {
        double unit = npcStrength(arch.shape(ZenkaiAttributes.STRENGTH), arch.shape(ZenkaiAttributes.WILLPOWER),
                arch.shape(ZenkaiAttributes.DEXTERITY),
                arch.shape(ZenkaiAttributes.CONSTITUTION) * bodyMult * ServerConfig.bodyScale());
        double k = unit <= 0 ? 0 : targetStrength / unit;

        EnumMap<ZenkaiAttributes, Integer> out = new EnumMap<>(ZenkaiAttributes.class);
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) {
            out.put(a, a == ZenkaiAttributes.MIND ? 0 : round(k * arch.shape(a)));
        }
        return out;
    }

    private static int round(double v) {
        return (int) Math.max(0, Math.round(v));
    }
}
