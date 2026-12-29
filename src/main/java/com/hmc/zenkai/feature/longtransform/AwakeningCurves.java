package com.hmc.zenkai.feature.longtransform;

/**
 * Curvas de la escena de un DESPERTAR por furia, en ticks desde su inicio: pelo que se levanta, respiro antes del estallido y volumen
 * del entorno. Sin nada de cliente, para poder probarlas. Elegidas por el usuario (2026-12-29). Guía: jugador/rage-forms.md.
 */
public final class AwakeningCurves {
    private AwakeningCurves() {}

    /** Estallido y final de la escena. */
    public static final int BURST = FirstTransformations.LONG_SCENE_TICKS, END = FirstTransformations.LONG_SCENE_TOTAL_TICKS;
    /** El respiro: los últimos 0,6 s antes del estallido. */
    public static final int BREATH = BURST - 12;
    /** Grados que se dobla cada mechón hacia el cielo en lo más alto. */
    public static final float HAIR_LIFT_DEG = 34f;
    private static final float SLOW = 0.06f, DUCKED = 0.25f;
    private static final int HAIR_FROM = 26, HAIR_JOLT = 54;

    /** Cuánto se levanta el pelo (0..1, con un tirón en el pulso y un rebote hacia abajo al soltarse en el estallido). */
    public static float hairLift(float age) {
        if (age <= HAIR_FROM || age >= END) return 0f;
        if (age >= BURST) return -0.25f * (float) Math.exp(-(age - BURST) * 0.3f);
        float jolt = age < HAIR_JOLT ? 0f : 0.18f * Math.min(1f, (age - HAIR_JOLT) / 2f) * (float) Math.exp(-(age - HAIR_JOLT) * 0.25f);
        return smooth((age - HAIR_FROM) / 50f) + jolt;
    }

    /** Velocidad de partículas y fuego del aura: 1 normal; casi parados en el respiro. */
    public static float speed(float age) {
        if (age < BREATH || age >= BURST) return 1f;
        return 1f + (SLOW - 1f) * smooth((age - BREATH) / 3f);
    }

    /** Volumen de música, ambiente, bloques y criaturas. */
    public static float surroundings(float age) {
        if (age >= END) return 1f;
        if (age >= BURST) return smooth((age - BURST - 6f) / (END - BURST - 6f));
        return (1f + (DUCKED - 1f) * smooth(age / 20f)) * breathVolume(age);
    }

    /** Volumen de lo demás (la propia escena, golpes, auras, y el clima en el estallido): solo calla en el respiro. */
    public static float breathVolume(float age) {
        return age < BREATH || age >= BURST ? 1f : 1f - smooth((age - BREATH) / 3f);
    }

    /** Volumen del clima: baja como el entorno, pero vuelve de golpe en el estallido para que se oiga el trueno de la escena. */
    public static float weather(float age) {
        return age >= BURST ? 1f : surroundings(age);
    }

    private static float smooth(float x) {
        x = Math.max(0f, Math.min(1f, x));
        return x * x * (3f - 2f * x);
    }
}
