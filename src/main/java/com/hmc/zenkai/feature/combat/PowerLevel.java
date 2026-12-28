package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.entity.EntityArchetype;
import com.hmc.zenkai.feature.player.PlayerRaceStats;

import java.util.EnumMap;

/**
 * Poder de combate. Dos lecturas de los mismos atributos (rediseño desde el canon, 2026-12-26):
 * <ul>
 *   <li><b>Fuerza</b> = √(ataque × aguante). Lineal en las estadísticas y con la forma dentro: la usan las mecánicas (TP, fatiga,
 *       velocidad, jefes) y las etiquetas del scouter y del Ki Sense. Pesas, agarre y lanzamientos usan la
 *       {@link #physical física}, que solo mira STR y CON.</li>
 *   <li><b>PL</b> (lo que se ve) = 10 × (media de los cinco atributos de pelea / 5)^2,6 × forma × ki liberado × pesas × carga.
 *       La forma multiplica DESPUÉS de la curva: ×7 se lee ×7. Es un dato, no decide mecánicas.</li>
 * </ul>
 * A igual PL, quien llega con forma tiene más ataque y defensa que quien llega entrenando. Por eso el NPC no sigue la curva
 * sin más: desde el PL de la primera forma sus atributos suben hasta los de un jugador típico de ese PL ({@link #npcLevel}).
 */
public final class PowerLevel {
    private PowerLevel() {}

    private static final double SECOND_ATTACK = 0.25;
    private static final double BODY_WEIGHT = 0.25;
    private static final double DEFENSE_WEIGHT = 2.0;
    // Lo que vale UN punto de atributo en un humano guerrero: con esto se arman y se miden los NPC.
    static final double POINT_MELEE = 11.27, POINT_DEFENSE = 5.94, POINT_BODY = 64.0, POINT_KI = 8.0, POINT_SPIRIT = 40.0;
    public static final double POINT_DEFENSE_VALUE = POINT_DEFENSE, POINT_BODY_VALUE = POINT_BODY;
    /** Fuerza de alguien con un punto en cada atributo. */
    public static final double STRENGTH_PER_POINT = strength(POINT_MELEE, POINT_KI, POINT_DEFENSE, POINT_BODY);

    /** Vida de un NPC equilibrado por cada punto de fuerza. */
    public static final double BODY_PER_STRENGTH = POINT_BODY / STRENGTH_PER_POINT;

    /** Puñetazo de alguien equilibrado por cada punto de fuerza. */
    public static final double MELEE_PER_STRENGTH = POINT_MELEE / STRENGTH_PER_POINT;

    private static final double CURVE_PL = 10.0, CURVE_POINTS = 5.0, CURVE_EXPONENT = 2.6;
    /** Ley del NPC: igual que la del jugador hasta {@code FROM} (primera forma) y {@code A × PL^B} desde {@code TO}. */
    private static final double NPC_FROM = 1500.0, NPC_TO = 12_000.0, NPC_A = 1.368, NPC_B = 0.515;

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

    /**
     * Fuerza de un NPC, en la misma escala que la de un jugador. {@code punch} es lo que se multiplica su golpe contra un
     * jugador ({@link DefenseCurve#NPC_VS_PLAYER} en las fichas automáticas, 1 en las propias). La vida cuenta una sola vez.
     */
    public static double npcStrength(double melee, double kiPower, double defense, double bodyMax, double punch) {
        return strength(punch * melee, punch * kiPower, defense, bodyMax);
    }

    private static double strength(double melee, double kiPower, double defense, double body) {
        double attack = attack(melee, kiPower);
        double toughness = BODY_WEIGHT * body + DEFENSE_WEIGHT * defense;
        return Math.sqrt(Math.max(0.0, attack) * Math.max(0.0, toughness));
    }

    private static double attack(double melee, double kiPower) {
        return Math.max(melee, kiPower) + SECOND_ATTACK * Math.min(melee, kiPower);
    }

    /** Ataque en puntos de atributo de un humano guerrero. */
    public static double attackLevel(double melee, double kiPower) {
        return attack(melee, kiPower) / attack(POINT_MELEE, POINT_KI);
    }

    /** Aguante en esos mismos puntos: media geométrica de vida y defensa, para que crezca con cualquiera de las dos. */
    public static double toughnessLevel(double defense, double body) {
        return Math.sqrt(Math.max(0.0, defense) / POINT_DEFENSE * Math.max(0.0, body) / POINT_BODY);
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
    public static double npcPhysical(double melee, double bodyMax, double punch) {
        return physical(punch * melee, bodyMax);
    }

    /** Cuerpo de un jugador con esa constitución final. */
    public static double playerBody(double con) {
        return PlayerRaceStats.PLAYER_BODY_FACTOR * (10 + con * ServerConfig.bodyScale());
    }

    /** PL en base de alguien cuyos cinco atributos de pelea suman {@code sum}. MIND no cuenta. */
    public static double shownFromAttributes(double sum) {
        return shownFromPoints(sum / 5.0);
    }

    private static double shownFromPoints(double mean) {
        return mean <= 0.0 ? 0.0 : CURVE_PL * Math.pow(mean / CURVE_POINTS, CURVE_EXPONENT);
    }

    /** Atributo medio de un NPC con ese PL. Creciente en todo el rango: más atributos, más PL. */
    public static double npcLevel(double shown) {
        if (shown <= 0.0) return 0.0;
        double plain = CURVE_POINTS * Math.pow(shown / CURVE_PL, 1.0 / CURVE_EXPONENT);
        if (shown <= NPC_FROM) return plain;
        double ramp = Math.min(1.0, Math.log(shown / NPC_FROM) / Math.log(NPC_TO / NPC_FROM));
        return plain * (1.0 + (Math.max(1.0, NPC_A * Math.pow(shown, NPC_B) / plain) - 1.0) * ramp);
    }

    /** Inversa de {@link #npcLevel}: el PL de un NPC con ese atributo medio. */
    public static double npcShown(double level) {
        if (level <= 0.0) return 0.0;
        if (level <= npcLevel(NPC_FROM)) return shownFromPoints(level);
        if (level >= npcLevel(NPC_TO)) return Math.pow(level / NPC_A, 1.0 / NPC_B);
        double lo = NPC_FROM, hi = NPC_TO;   // en la rampa no hay fórmula cerrada
        for (int i = 0; i < 40; i++) {
            double mid = 0.5 * (lo + hi);
            if (npcLevel(mid) < level) lo = mid; else hi = mid;
        }
        return 0.5 * (lo + hi);
    }

    /** PL de un NPC con esa fuerza, para lo que se escala por fuerza (jefes, sombras). */
    public static long shownFromStrength(double strength) {
        return strength <= 0.0 ? 0L : Math.max(1L, Math.round(npcShown(strength / STRENGTH_PER_POINT)));
    }

    /** Inversa de {@link #shownFromStrength}: la fuerza de un NPC con ese PL. */
    public static double strengthFromShown(double shown) {
        return STRENGTH_PER_POINT * npcLevel(shown);
    }

    /**
     * Cuánto sube el PL mientras se carga una técnica de ki. En el canon, Goku pasa de 416 a 924 (×2,2) cargando el Kamehameha: se
     * lee el multiplicador de daño de la técnica, en proporción a lo cargado. Una técnica floja no lo baja.
     */
    public static double chargeSurge(double techniqueDamage, double ratio) {
        return 1.0 + Math.max(0.0, techniqueDamage - 1.0) * Math.max(0.0, ratio);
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
     * Atributos de un NPC de atributo medio {@code level}, repartidos con la forma del arquetipo (que suma 100: 20 = la media). Cada
     * uno se pasa a lo que vale ese punto en un jugador. Antes se copiaba el reparto tal cual y salían con 6 a 10 veces menos
     * vida que un jugador con su mismo ataque: de ahí las peleas de un golpe. MIND se deja en 0.
     */
    public static EnumMap<ZenkaiAttributes, Integer> npcAttributes(double level, EntityArchetype arch) {
        EnumMap<ZenkaiAttributes, Integer> out = new EnumMap<>(ZenkaiAttributes.class);
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) {
            double point = switch (a) {
                case STRENGTH -> POINT_MELEE;
                case DEXTERITY -> POINT_DEFENSE;
                case CONSTITUTION -> POINT_BODY;
                case WILLPOWER -> POINT_KI;
                case SPIRIT -> POINT_SPIRIT;
                case MIND -> 0.0;
            };
            out.put(a, round(level * arch.shape(a) / 20.0 * point));
        }
        return out;
    }

    /** Atributo medio de una ficha automática, que no tiene ki: golpe, defensa y vida, en puntos de jugador. */
    public static double automaticLevel(double melee, double defense, double body, double punch) {
        return (punch * melee / POINT_MELEE + defense / POINT_DEFENSE + body / POINT_BODY) / 3.0;
    }

    private static int round(double v) {
        return (int) Math.max(0, Math.round(v));
    }
}
