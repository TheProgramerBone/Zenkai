package com.hmc.zenkai.feature.telemetry;

/**
 * Diseño de los monitores pintados en los bloques (P6.5), sin clases de cliente: anchos de los glifos del atlas
 * (tools/gen_machine_monitor_glyphs.py), cómo se compone y centra cada texto y cuántas celdas de un medidor se encienden.
 * Vive aquí para que los gametests comprueben el centrado (regla del usuario: simetría y centrado, márgenes iguales al
 * texel), y el renderer de cliente lo use tal cual.
 */
public final class MonitorLayout {
    private MonitorLayout() {}

    /** Índices del atlas. */
    public static final int G_X = 10, G_PERCENT = 11, G_DASH = 12, G_SPHERE = 13, G_SOLID = 14;
    /** Ancho en texeles de cada glifo; el «%» mide 4 a propósito: «0%», «73%», «100%» = 8, 12, 16 (pares). */
    private static final int[] WIDTHS = {3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 3, 4, 3, 5};
    /** Hueco entre glifos de un número. */
    public static final int GAP = 1;

    // Consola de gravedad: interior de la pantalla 7..24 (18 de ancho); esfera + 2 + «x25».
    public static final int CONSOLE_IN_X0 = 7, CONSOLE_IN_W = 18, CONSOLE_SPHERE_GAP = 2;
    // Cámara de contención: interior de la pantalla 7..24 (18 de ancho).
    public static final int CHAMBER_IN_X0 = 7, CHAMBER_IN_W = 18;

    public static int width(int glyph) { return glyph == G_SOLID ? 8 : WIDTHS[glyph]; }

    public static int[] glyphs(String s) {
        int[] out = new int[s.length()];
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            out[i] = c >= '0' && c <= '9' ? c - '0' : c == 'x' ? G_X : c == '%' ? G_PERCENT : G_DASH;
        }
        return out;
    }

    public static int width(int[] glyphs, int gap) {
        int w = 0;
        for (int g : glyphs) w += width(g);
        return w + Math.max(0, glyphs.length - 1) * gap;
    }

    /** ¿La consola enseña la esfera con esta g? De ×100 en adelante no cabe. */
    public static boolean consoleSphere(int g) { return g < 100; }

    /** Hueco tras la «x»: 1 con esfera; 0 sin ella, para que «x500» mida 14 y se centre como «x5» con esfera. */
    public static int consoleXGap(int g) { return consoleSphere(g) ? 1 : 0; }

    /** Ancho del grupo de la consola (esfera + hueco + «x» + dígitos). */
    public static int consoleGroupWidth(int g) {
        int text = width(G_X) + consoleXGap(g) + width(glyphs(Integer.toString(g)), GAP);
        return (consoleSphere(g) ? width(G_SPHERE) + CONSOLE_SPHERE_GAP : 0) + text;
    }

    /** Primer texel del grupo de la consola, centrado en su interior. */
    public static int consoleStart(int g) { return CONSOLE_IN_X0 + (CONSOLE_IN_W - consoleGroupWidth(g)) / 2; }

    /** Ancho del «N%» de la cámara. */
    public static int chamberTextWidth(int pct) { return width(glyphs(pct + "%"), GAP); }

    /** Primer texel del «N%», centrado en el interior de la pantalla. */
    public static int chamberStart(int pct) { return CHAMBER_IN_X0 + (CHAMBER_IN_W - chamberTextWidth(pct)) / 2; }

    /** Celdas encendidas de un medidor de {@code size}: 0 solo vacío, todas solo lleno, al menos 1 con algo dentro. */
    public static int cells(int pct, int size) {
        if (pct <= 0) return 0;
        if (pct >= 100) return size;
        return Math.max(1, Math.min(size - 1, Math.round(size * pct / 100f)));
    }
}
