package com.hmc.zenkai.feature.combat;

/**
 * Reglas del agarre de dos (P14-P16, 2026-12-22). Funciones puras: las usan el servidor y los gametests.
 * {@code ratio} es siempre PL del agarrado ÷ PL del agarrador. Los topes son constantes a propósito: protegen de que un
 * agarre sea eterno o imposible.
 */
public final class GrabRules {
    private GrabRules() {}

    /** Zona según el poder, y límites finales con el apretón y la ayuda por fallar. */
    private static final double ZONE_EQUAL = 0.20, ZONE_MIN = 0.14, ZONE_MAX = 0.35, FINAL_MIN = 0.10, FINAL_MAX = 0.45;
    /** Un golpe del agarrador con la aguja en la zona encoge la siguiente. Suave: pegando seguido se acierta casi cada intento. */
    public static final double SQUEEZE_HIT = 0.8;
    private static final double MISS_STEP = 0.05, MISS_CAP = 0.15;
    /** Con tanto poder de más, el agarrado se suelta de un solo tirón. */
    public static final double OVERPOWERED = 5.0;
    /** Lo que se ve la zona antes de que salga la aguja, en unidades de MinigameClock. */
    public static final int PREVIEW_TICKS = 7;
    /** Lo que un mob se agita antes de soltarse. */
    public static final int MOB_WARNING_TICKS = 30;
    private static final int MOB_WEAK = 300, MOB_EQUAL = 50, MOB_FLOOR = 15;
    /** Gasto por segundo (fracción del aguante máximo): empieza así, sube cada segundo y tiene tope. */
    private static final double HOLD_BASE = 0.04, HOLD_GROWTH = 0.008, HOLD_CAP = 0.15;

    public static double baseZone(double ratio) {
        return Math.max(ZONE_MIN, Math.min(ZONE_MAX, ZONE_EQUAL * Math.sqrt(Math.max(0.0, ratio))));
    }

    public static double zone(double ratio, double squeeze, int missesInARow) {
        double z = baseZone(ratio) * squeeze + Math.min(MISS_CAP, MISS_STEP * missesInARow);
        return Math.max(FINAL_MIN, Math.min(FINAL_MAX, z));
    }

    public static int checksNeeded(double ratio, int normal) { return ratio >= OVERPOWERED ? 1 : normal; }

    /** Cuánto aguanta sujeto un mob: 15 s si vale la décima parte o menos, 2,5 s si es igual y casi nada si es muy superior. */
    public static int mobHoldTicks(double ratio) {
        if (ratio >= 1.0) return (int) Math.max(MOB_FLOOR, MOB_EQUAL / ratio);
        double weaker = Math.min(1.0, -Math.log10(Math.max(1.0e-6, ratio)));
        return (int) Math.round(MOB_EQUAL + (MOB_WEAK - MOB_EQUAL) * weaker);
    }

    /** Fracción del aguante MÁXIMO que cuesta sujetar un segundo. Sobre el máximo, para que un PL alto no lo haga gratis. */
    public static double holdCostPerSecond(int ageTicks) {
        return Math.min(HOLD_CAP, HOLD_BASE + HOLD_GROWTH * ageTicks / 20.0);
    }
}
