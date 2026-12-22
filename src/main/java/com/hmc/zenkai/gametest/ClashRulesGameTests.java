package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.clash.ClashRules;
import com.hmc.zenkai.feature.technique.clash.ClashRules.Outcome;
import com.hmc.zenkai.feature.technique.clash.ClashRules.Params;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Random;

/**
 * Lógica pura del minijuego del choque de haces (cursor, puntuación, comparación y pulsación de los
 * mobs). {@link ClashRules} no toca Minecraft, así que no necesita jugador ni mundo: es el mismo
 * patrón que {@code AuraCeilingGameTests}. Importa porque cliente y servidor comparten estas
 * funciones: si el cursor deja de ser continuo o el bonus se sale de su tope, la barra que el
 * jugador ve y la que evalúa el servidor se desfasan sin ningún error visible.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ClashRulesGameTests {
    private ClashRulesGameTests() {}

    /** Una barra larga, para recorrer la onda de sobra. */
    private static final Params P = new Params(100, 18, ClashRules.SPEED_MEDIUM);
    /** Las tres velocidades con sus periodos por defecto (30 / 18 / 10 ticks por barrido). */
    private static final Params[] SPEEDS = {
            new Params(100, 30, ClashRules.SPEED_SLOW),
            new Params(100, 18, ClashRules.SPEED_MEDIUM),
            new Params(100, 10, ClashRules.SPEED_FAST)};

    private static void near(GameTestHelper h, double expected, double actual, double eps, String what) {
        h.assertTrue(Math.abs(expected - actual) <= eps,
                what + ": se esperaba " + expected + " y salió " + actual);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void paramsAreClamped(GameTestHelper helper) {
        Params bad = new Params(-5, 0, 9);
        helper.assertTrue(bad.duration() == 1, "duration mínima 1, salió " + bad.duration());
        helper.assertTrue(bad.period() == 2, "el periodo no puede bajar de 2 ticks, salió " + bad.period());
        helper.assertTrue(bad.speed() == ClashRules.SPEED_FAST,
                "una velocidad por encima de 2 se recorta a la rápida, salió " + bad.speed());
        helper.assertTrue(new Params(10, 5, -3).speed() == ClashRules.SPEED_SLOW,
                "una velocidad negativa se recorta a la lenta");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void cursorStaysInRangeAndIsContinuous(GameTestHelper helper) {
        for (Params p : SPEEDS) {
            // La onda recorre 2*MAX por periodo: a esa velocidad máxima, en 0.1 tick, un salto mayor sería
            // una discontinuidad.
            double maxStep = 2.0 * ClashRules.MAX / p.period() * 0.1 + 1.0e-6;
            for (double seed : new double[]{0.0, 0.25, 0.5, 0.93}) {
                double prev = ClashRules.cursor(0, seed, p);
                for (int i = 1; i <= 1000; i++) {
                    double t = i * 0.1;
                    double c = ClashRules.cursor(t, seed, p);
                    helper.assertTrue(c >= 0.0 && c <= ClashRules.MAX,
                            "cursor fuera de 0.." + ClashRules.MAX + ": " + c + " (t=" + t + ", seed=" + seed + ")");
                    helper.assertTrue(Math.abs(c - prev) <= maxStep,
                            "salto de " + Math.abs(c - prev) + " puntos entre t=" + (t - 0.1) + " y t=" + t
                                    + " (periodo " + p.period() + ", seed=" + seed + ")");
                    prev = c;
                }
            }
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void cursorShapeAndSeed(GameTestHelper helper) {
        for (Params p : SPEEDS) {
            near(helper, 0.0, ClashRules.cursor(0, 0.0, p), 1e-9, "arranca en 0 con seed 0");
            near(helper, ClashRules.MAX, ClashRules.cursor(p.period() / 2.0, 0.0, p), 1e-6,
                    "a medio barrido llega al máximo (periodo " + p.period() + ")");
            near(helper, 0.0, ClashRules.cursor(p.period(), 0.0, p), 1e-6,
                    "tras un barrido completo vuelve a 0 (periodo " + p.period() + ")");
            near(helper, ClashRules.MAX, ClashRules.cursor(0, 0.5, p), 1e-9,
                    "la seed 0.5 desfasa media vuelta: arranca en el máximo");
        }
        // Más rápida = más barridos en el mismo plazo.
        helper.assertTrue(ClashRules.phase(100, SPEEDS[2]) > ClashRules.phase(100, SPEEDS[0]),
                "la velocidad rápida debe dar más vueltas que la lenta en el mismo plazo");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void noPressIsAttenuatedCursorAtDeadline(GameTestHelper helper) {
        double seed = 0.3;
        double atEnd = ClashRules.cursor(P.duration(), seed, P);
        near(helper, atEnd * 0.5, ClashRules.noPressValue(seed, P, 0.5), 1e-9, "penalización 0.5");
        near(helper, 0.0, ClashRules.noPressValue(seed, P, 0.0), 1e-9, "penalización 0 no puntúa nada");
        near(helper, atEnd, ClashRules.noPressValue(seed, P, 1.0), 1e-9, "penalización 1 deja el cursor tal cual");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void statBonusIsCapped(GameTestHelper helper) {
        near(helper, 0.0, ClashRules.statBonus(1.0, 100.0), 1e-9, "potencias iguales: sin bonus");
        near(helper, 50.0, ClashRules.statBonus(1.5, 100.0), 1e-9, "50 % más de potencia: media escala");
        near(helper, 100.0, ClashRules.statBonus(2.0, 100.0), 1e-9, "el doble de potencia llega al tope");
        near(helper, 100.0, ClashRules.statBonus(50.0, 100.0), 1e-9, "una potencia enorme no pasa del tope");
        near(helper, -100.0, ClashRules.statBonus(0.0, 100.0), 1e-9, "sin potencia, el tope en negativo");
        near(helper, -50.0, ClashRules.statBonus(0.5, 100.0), 1e-9, "la mitad de potencia, media escala negativa");
        near(helper, 0.0, ClashRules.statBonus(Double.NaN, 100.0), 1e-9, "NaN no puede colar un bonus");
        near(helper, 0.0, ClashRules.statBonus(3.0, 0.0), 1e-9, "tope 0 desactiva el bonus");
        near(helper, 0.0, ClashRules.statBonus(3.0, -5.0), 1e-9, "un tope negativo también lo desactiva");
        near(helper, 640.0, ClashRules.score(600.0, 1.4, 100.0), 1e-9, "score = cursor + bonus");
        helper.succeed();
    }

    /** Los ejemplos del diseño (.claude/docs/combate/combate-y-muerte.md, «Choque por equipos») con el bonus por defecto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void outnumberedMultiplierMatchesDesign(GameTestHelper helper) {
        double b = 1.6;
        near(helper, 1.0, ClashRules.outnumberedMultiplier(1, 1, b), 1e-9, "1 contra 1: sin compensación");
        near(helper, 1.6, ClashRules.outnumberedMultiplier(1, 2, b), 1e-9, "2 contra 1: el solo x1,6");
        near(helper, 2.2, ClashRules.outnumberedMultiplier(1, 3, b), 1e-9, "3 contra 1: el solo x2,2");
        near(helper, 1.3, ClashRules.outnumberedMultiplier(2, 3, b), 1e-9, "3 contra 2: cada uno x1,3");
        near(helper, 1.0, ClashRules.outnumberedMultiplier(2, 1, b), 1e-9, "el equipo grande nunca recibe nada");
        near(helper, 1.0, ClashRules.outnumberedMultiplier(3, 3, b), 1e-9, "3 contra 3: igualados");
        near(helper, 1.0, ClashRules.outnumberedMultiplier(1, 3, 1.0), 1e-9, "bonus 1 desactiva la compensación");
        near(helper, 1.0, ClashRules.outnumberedMultiplier(0, 3, b), 1e-9, "un equipo vacío no divide por cero");
        // El equipo pequeño nunca llega a alcanzar el máximo del grande: tiene que jugar mejor.
        for (int big = 2; big <= 3; big++) {
            for (int small = 1; small < big; small++) {
                double maxSmall = small * ClashRules.MAX * ClashRules.outnumberedMultiplier(small, big, b);
                helper.assertTrue(maxSmall < big * ClashRules.MAX,
                        small + " contra " + big + ": el máximo del pequeño (" + maxSmall
                                + ") no debe igualar al del grande");
            }
        }
        helper.succeed();
    }

    /** Un 1 contra 1 puntúa EXACTAMENTE el cursor de cada uno. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oneOnOneIsTheCursor(GameTestHelper helper) {
        var s = ClashRules.teamScores(new double[]{960.0}, new double[]{333.0}, 1.6);
        near(helper, 960.0, s.a(), 1e-9, "lado A");
        near(helper, 333.0, s.b(), 1e-9, "lado B");
        helper.succeed();
    }

    /** El fallo que motivó la regla: ganabas 900 a 850, entraba alguien que no pulsaba y perdías por el ×1,6 del rival. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void uselessHelperIsLeftOut(GameTestHelper helper) {
        var s = ClashRules.teamScores(new double[]{900.0, 0.0}, new double[]{850.0}, 1.6);
        near(helper, 900.0, s.a(), 1e-9, "el aliado conserva lo suyo");
        near(helper, 850.0, s.b(), 1e-9, "el rival no cobra el multiplicador");
        helper.assertTrue(s.countA() == 1, "el ayudante no cuenta");
        var good = ClashRules.teamScores(new double[]{900.0, 900.0}, new double[]{850.0}, 1.6);
        near(helper, 900.0, good.a(), 1e-9, "un ayudante bueno cuenta (puntos por cabeza)");
        near(helper, 680.0, good.b(), 1e-9, "y entonces el solo sí cobra x1,6");
        helper.succeed();
    }

    /** Con cualquier reparto: añadir un ayudante nunca empeora la diferencia de su lado, y la regla es igual para los dos. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void helperNeverHurts(GameTestHelper helper) {
        Random rng = new Random(7L);
        for (int n = 0; n < 4000; n++) {
            double[] a = team(rng, 1 + rng.nextInt(2)), b = team(rng, 1 + rng.nextInt(3));
            double[] more = java.util.Arrays.copyOf(a, a.length + 1);
            more[a.length] = rng.nextDouble() * 1000.0;
            sortHelpers(more);
            var before = ClashRules.teamScores(a, b, 1.6);
            var after = ClashRules.teamScores(more, b, 1.6);
            var mirror = ClashRules.teamScores(b, a, 1.6);
            helper.assertTrue(after.a() - after.b() >= before.a() - before.b() - 1e-6,
                    "el ayudante restó: " + (before.a() - before.b()) + " -> " + (after.a() - after.b()));
            near(helper, before.a() - before.b(), mirror.b() - mirror.a(), 1e-6, "misma regla para los dos lados");
        }
        helper.succeed();
    }

    private static double[] team(Random rng, int n) {
        double[] v = new double[n];
        for (int i = 0; i < n; i++) v[i] = rng.nextDouble() * 1000.0;
        sortHelpers(v);
        return v;
    }

    /** Líder quieto, ayudantes de mayor a menor (lo que hace ClashManager.values). */
    private static void sortHelpers(double[] v) {
        if (v.length > 2 && v[2] > v[1]) { double t = v[1]; v[1] = v[2]; v[2] = t; }
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void helpersAddHalfDamage(GameTestHelper helper) {
        near(helper, 10.0, ClashRules.teamDamage(new double[]{10.0}), 1e-9, "uno solo: su daño entero");
        near(helper, 20.0, ClashRules.teamDamage(new double[]{10.0, 10.0, 10.0}), 1e-9, "tres iguales: 1 + 0,5 + 0,5");
        helper.succeed();
    }

    /** El tiempo que reporta el cliente: nunca del futuro y nunca más atrás que su margen. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void reportedPressIsBounded(GameTestHelper helper) {
        near(helper, 48.5, com.hmc.zenkai.util.MinigameClock.accept(48.5, 50.0, 3.0), 1e-9, "dentro del margen: lo que vio");
        near(helper, 50.0, com.hmc.zenkai.util.MinigameClock.accept(60.0, 50.0, 3.0), 1e-9, "del futuro: se recorta");
        near(helper, 47.0, com.hmc.zenkai.util.MinigameClock.accept(10.0, 50.0, 3.0), 1e-9, "demasiado atrás: se recorta");
        near(helper, 50.0, com.hmc.zenkai.util.MinigameClock.accept(Double.NaN, 50.0, 3.0), 1e-9, "NaN no cuela nada");
        near(helper, 0.0, com.hmc.zenkai.util.MinigameClock.accept(-5.0, 1.0, 3.0), 1e-9, "antes de empezar: cero");
        helper.succeed();
    }

    /** Empujones: tope por ronda (nadie gana en una), final en los extremos o en la última ronda, y empate solo en el centro. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void groundMovesByRounds(GameTestHelper helper) {
        near(helper, 0.25, ClashRules.push(900, 700), 1e-9, "200 puntos de ventaja");
        near(helper, -0.25, ClashRules.push(700, 900), 1e-9, "igual para el otro lado");
        double one = ClashRules.advance(0.0, ClashRules.push(1000, 0));
        helper.assertTrue(!ClashRules.decided(one, 0), "una sola ronda no gana un choque: " + one);
        helper.assertTrue(ClashRules.decided(ClashRules.advance(one, ClashRules.push(1000, 0)), 1), "dos perfectas contra nada, sí");
        helper.assertTrue(!ClashRules.decided(0.5, 1) && ClashRules.decided(0.1, ClashRules.ROUNDS - 1), "si no, hasta la última");
        helper.assertTrue(ClashRules.outcome(0.01) == Outcome.TIE, "en el centro es empate");
        helper.assertTrue(ClashRules.outcome(0.1) == Outcome.A_WINS && ClashRules.outcome(-0.1) == Outcome.B_WINS, "lados");
        helper.succeed();
    }

    /** La potencia y el margen pesan igual en un 3 contra 3: los puntos son por cabeza. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void teamPointsArePerHead(GameTestHelper helper) {
        var one = ClashRules.teamScores(new double[]{900}, new double[]{800}, 1.6);
        var three = ClashRules.teamScores(new double[]{900, 900, 900}, new double[]{800, 800, 800}, 1.6);
        near(helper, one.a() - one.b(), three.a() - three.b(), 1e-9, "misma ventaja por cabeza");
        near(helper, 900.0, three.a(), 1e-9, "y la misma escala");
        helper.succeed();
    }

    /** Remontar no adelanta a nadie, y los golpes de fuera tienen tope. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void comebackAndHitsAreBounded(GameTestHelper helper) {
        near(helper, -0.5, ClashRules.comeback(-0.8), 1e-9, "recupera 0,3");
        near(helper, 0.0, ClashRules.comeback(-0.1), 1e-9, "no pasa del centro");
        near(helper, 0.4, ClashRules.comeback(0.4), 1e-9, "quien va ganando no saca nada");
        double lost = 0.0;
        for (int i = 0; i < 50; i++) lost += ClashRules.hitLoss(lost);
        near(helper, ClashRules.HIT_CAP, lost, 1e-9, "tope de terreno por golpes");
        helper.succeed();
    }

    /** En velocidad lenta hay un solo pico por ronda: tiene que caer donde se pueda ver venir. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyRoundHasAReachablePeak(GameTestHelper helper) {
        Random rng = new Random(3L);
        for (int period : new int[]{30, 18, 10}) {
            Params p = new Params(ClashRules.ROUND_TICKS, period, 0);
            for (int i = 0; i < 500; i++) {
                float seed = ClashRules.roundSeed(rng, p);
                double best = 0;
                for (double t = 8; t <= ClashRules.ROUND_TICKS - 4; t += 0.05) best = Math.max(best, ClashRules.cursor(t, seed, p));
                helper.assertTrue(best > 985, "sin pico alcanzable: " + best + " (periodo " + period + ", fase " + seed + ")");
            }
        }
        helper.succeed();
    }

    /** Cargas del Blast: tres seguidas, y cada una vuelve sola a su ritmo. Con una sola es el enfriamiento de siempre. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chargesRefillOneByOne(GameTestHelper helper) {
        com.hmc.zenkai.feature.technique.KiCombatServer.Recharge r = null;
        for (int i = 0; i < 3; i++) {
            helper.assertTrue(r == null || 100 >= r.readyAt(), "el tiro " + (i + 1) + " debería salir");
            r = com.hmc.zenkai.feature.technique.KiCombatServer.Recharge.spend(r, 100, 3, 40);
        }
        helper.assertTrue(r.left(100) == 0 && r.readyAt() == 140, "vacío; listo a los 40: " + r.readyAt());
        helper.assertTrue(r.left(140) == 1 && r.left(180) == 2 && r.left(219) == 2 && r.left(220) == 3, "una cada 40");
        helper.assertTrue(r.refund().left(100) == 1, "devolver una");
        var single = com.hmc.zenkai.feature.technique.KiCombatServer.Recharge.spend(null, 100, 1, 60);
        helper.assertTrue(single.readyAt() == 160 && single.left(159) == 0 && single.left(160) == 1, "una carga: enfriamiento normal");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mobPressTickRespectsBoundsAndSkill(GameTestHelper helper) {
        double lo = P.duration() * 0.1;
        double seed = 0.37;
        Random rng = new Random(12345L);
        double sumLow = 0, sumHigh = 0;
        int n = 400;
        for (int i = 0; i < n; i++) {
            double tLow = ClashRules.mobPressTick(rng, seed, 0.0, P);
            double tHigh = ClashRules.mobPressTick(rng, seed, 1.0, P);
            helper.assertTrue(tLow >= lo && tLow <= P.duration(),
                    "pulsación de skill 0 fuera de [" + lo + ", " + P.duration() + "]: " + tLow);
            helper.assertTrue(tHigh >= lo && tHigh <= P.duration(),
                    "pulsación de skill 1 fuera de [" + lo + ", " + P.duration() + "]: " + tHigh);
            sumLow += ClashRules.cursor(tLow, seed, P);
            sumHigh += ClashRules.cursor(tHigh, seed, P);
        }
        double avgLow = sumLow / n, avgHigh = sumHigh / n;
        helper.assertTrue(avgHigh > avgLow + 100.0,
                "un mob hábil (skill 1) debería puntuar bastante más que uno torpe: media "
                        + avgHigh + " contra " + avgLow);
        helper.assertTrue(avgHigh > 800.0,
                "con un tick de error la media debería rondar el pico, salió " + avgHigh);
        helper.succeed();
    }
}
