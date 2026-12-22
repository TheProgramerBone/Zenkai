package com.hmc.zenkai.client;

/**
 * Rampa de un color de ki para dibujarlo en 2D (iconos de técnica y HUD del choque), con el mismo criterio que el shader:
 * contorno oscuro, medio, color, caliente (casi blanco del mismo tono) y blanco. Colores ARGB opacos.
 *
 * Suelo de brillo: multiplicar gris × color dejaba un ki casi negro invisible sobre las ranuras oscuras; aquí se aclara lo
 * justo para que se lea, sin cambiarle el tono.
 */
public record KiRamp(int dark, int mid, int color, int hot) {
    private static final double FLOOR = 110.0;

    public static KiRamp of(int rgb) {
        double[] c = split(rgb);
        double m = Math.max(1.0, Math.max(c[0], Math.max(c[1], c[2])));
        double lift = m >= FLOOR ? 1.0 : FLOOR / m;
        double[] b = new double[3], h = new double[3];
        for (int i = 0; i < 3; i++) {
            b[i] = c[i] * lift;
            h[i] = 255.0 * Math.pow(c[i] / m, 0.45) * 0.75 + b[i] * 0.1 + 38.0;
        }
        return new KiRamp(join(b, 0.36), join(b, 0.68), join(b, 1.0), join(h, 1.0));
    }

    /** Color apagado (el lado que pierde). */
    public static int dim(int argb, double f) { return join(split(argb), f); }

    /** Mezcla lineal de dos colores opacos. */
    public static int mix(int a, int b, double k) {
        double[] x = split(a), y = split(b);
        for (int i = 0; i < 3; i++) x[i] += (y[i] - x[i]) * k;
        return join(x, 1.0);
    }

    private static double[] split(int rgb) { return new double[]{(rgb >> 16) & 255, (rgb >> 8) & 255, rgb & 255}; }

    private static int join(double[] c, double f) {
        int out = 0xFF;
        for (double v : c) out = (out << 8) | (int) Math.max(0, Math.min(255, Math.round(v * f)));
        return out;
    }
}
