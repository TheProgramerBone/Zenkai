package com.hmc.zenkai.feature.master.scene;

import java.util.Random;

/** Los pulsos del veneno: de una semilla salen los mismos tiempos en el servidor y en la pantalla. */
public final class KorinPulses {

    /** Latidos que hay que sumar para superarlo: un «bien» vale 1 y un «perfecto», 2. */
    public static final int GOAL = 30;
    /** Al tercer fallo se acaba. */
    public static final int MAX_FAILS = 3;
    /** Pulsos de sobra: la meta entera a base de «bien» y los fallos que se perdonan. */
    public static final int COUNT = GOAL + MAX_FAILS;
    /** Margen en ticks, a cada lado del momento justo, de cada nota. */
    public static final float PERFECT = 1.2f, GOOD = 3.0f;
    /** Margen del servidor para la red. */
    public static final int GRACE = 30;

    /** Ticks que tarda el anillo en cada paso: rápido, medio y lento. */
    private static final int[] TEMPOS = {14, 19, 27};
    /** Cuánto más deprisa se cierra el anillo con la meta ya casi hecha. */
    private static final float PRESSURE = 0.3f;

    private final int[] beats = new int[COUNT];
    private final int[] leads = new int[COUNT];

    public KorinPulses(long seed) {
        Random random = new Random(seed);
        int t = 40, tempo = 1, left = 0;
        for (int i = 0; i < COUNT; i++) {
            // Tandas de unos pocos latidos a un mismo paso; la siguiente cambia siempre de paso, para que se note el tirón.
            if (left-- <= 0) {
                tempo = (tempo + 1 + random.nextInt(TEMPOS.length - 1)) % TEMPOS.length;
                left = 1 + random.nextInt(3);
            }
            leads[i] = TEMPOS[tempo] + random.nextInt(3) - 1;
            // En las tandas rápidas los latidos van seguidos; en las lentas, con aire.
            if (i > 0) t += leads[i] + 3 + random.nextInt(tempo == 0 ? 3 : 7);
            beats[i] = t;
        }
    }

    /** Tick, desde que se bebe, en el que hay que acertar el pulso {@code i}. */
    public int beat(int i) { return beats[i]; }

    /**
     * Ticks que tarda su anillo en llegar a su sitio, con {@code score} latidos ya sumados: cuanto más cerca de ganar, más
     * deprisa. El momento del latido no cambia, así que el servidor no necesita saberlo.
     */
    public float lead(int i, int score) { return leads[i] * (1f - PRESSURE * Math.min(score, GOAL) / GOAL); }
}
