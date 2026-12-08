package com.hmc.zenkai.feature.sense;

/**
 * Catálogo de mejoras del scouter. HARDCODEADO a propósito: el datapack solo toca los
 * COSTES (ver ScouterUpgradeCost), nunca los efectos. Un datapack que pudiera regalar
 * alcance infinito no es contenido, es un exploit con formato JSON.
 *
 * El orden del enum ES el orden de la GUI del banco.
 *
 * Los arrays van indexados por NIVEL, con el índice 0 = scouter sin mejorar. Por eso tienen
 * maxLevel+1 entradas: el nivel 0 existe y tiene valores, no es "sin dato".
 */
public enum ScouterUpgrade {
    /** Alcance del raycast de la mira, en bloques. */
    RANGE("range", 5),
    /** PL máximo legible sin sobrecargarse. */
    PL_CAP("pl_cap", 5),
    /** Desbloquea el modo STATS. */
    ANALYZER("analyzer", 1),
    /** Desbloquea el modo MÁS FUERTE. */
    AREA_SCANNER("area_scanner", 1),
    /** Desbloquea el modo RADAR. Sustituye al componente radar_upgrade. */
    DRAGON_RADAR("dragon_radar", 1),
    /**
     * Avisos de tus máquinas a distancia (P6.3): sin energía, sin combustible, sin fluido, salida llena y trabajo
     * terminado. La lectura al MIRAR una máquina no la necesita. VA LA ÚLTIMA a propósito: el banco guarda el trabajo en
     * curso como ordinal de este enum, y meterla en medio cambiaría la mejora de un trabajo guardado.
     */
    TELEMETRY("telemetry", 1),
    /**
     * Radar de aliados (0.7.2): desbloquea el modo ALIADOS (flechas a tu party en la dimensión) y el RASTREO (el más
     * fuerte hallado queda marcado 60 s). Cuatro niveles de alcance, cada uno pagado con la lente de Namek de su tier.
     * Al FINAL por la misma razón que TELEMETRY: el trabajo guardado del banco es el ordinal.
     */
    ALLY_RADAR("ally_radar", 4);

    /** Índice = nivel. El 0 es el scouter de fábrica: ve poco, pero ve. */
    private static final double[] RANGE_BY_LEVEL = { 16.0, 32.0, 48.0, 64.0, 96.0, 128.0 };

    /**
     * Índice = nivel. El tope del nivel 5 es un número normal y grande, no un centinela:
     * Long.MAX_VALUE desborda en cuanto alguien lo multiplica, y -1 obliga a que cada sitio
     * que lea el tope recuerde el caso especial. 1T no se alcanza y no rompe nada.
     */
    private static final long[] PL_CAP_BY_LEVEL = {
            1_500L, 9_000L, 50_000L, 350_000L, 3_000_000L, 1_000_000_000_000L
    };

    /** Índice = nivel. 0 = sin radar; el 4 cubre la dimensión entera (un número grande, no un centinela: ver PL_CAP). */
    private static final double[] ALLY_RANGE_BY_LEVEL = { 0.0, 256.0, 512.0, 1024.0, 60_000_000.0 };

    private final String id;
    private final int maxLevel;

    ScouterUpgrade(String id, int maxLevel) {
        this.id = id;
        this.maxLevel = maxLevel;
    }

    public String id()   { return id; }
    public int maxLevel(){ return maxLevel; }

    /** Clave de traducción del nombre y de la descripción (tooltip del +). */
    public String nameKey() { return "scouter.zenkai.upgrade." + id; }
    public String descKey() { return nameKey() + ".desc"; }

    /** ¿Es de las que solo se desbloquean? Puramente informativo para la GUI. */
    public boolean isBinary() { return maxLevel == 1; }

    /** id -> mejora, o null. Lo usa el cargador del datapack. */
    public static ScouterUpgrade byId(String id) {
        for (ScouterUpgrade u : values()) if (u.id.equals(id)) return u;
        return null;
    }

    // ── Efectos (única fuente de verdad) ─────────────────────────────────────

    public static double rangeFor(int level) {
        return RANGE_BY_LEVEL[clamp(level, RANGE.maxLevel)];
    }

    public static long plCapFor(int level) {
        return PL_CAP_BY_LEVEL[clamp(level, PL_CAP.maxLevel)];
    }

    public static double allyRangeFor(int level) {
        return ALLY_RANGE_BY_LEVEL[clamp(level, ALLY_RADAR.maxLevel)];
    }

    /** ¿Este nivel ya cubre la dimensión entera? (para escribir «∞» en el banco). */
    public static boolean allyRangeUnlimited(int level) {
        return clamp(level, ALLY_RADAR.maxLevel) >= ALLY_RADAR.maxLevel;
    }

    private static int clamp(int level, int max) {
        return Math.max(0, Math.min(max, level));
    }
}