package com.hmc.zenkai.util;

import java.util.Arrays;

/**
 * Estadística de las mediciones de VFX (P4.0 de {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}): media, mediana, percentiles
 * y la comparación «dos tandas coinciden» que decide si el escenario fijo es repetible.
 *
 * <p>Sin nada de GL ni de cliente a propósito: la usa {@code client/fx/GpuProfiler}, pero vive en {@code util} para que un
 * gametest (servidor) la pueda probar sin cargar clases de render.
 */
public final class FxStats {
    private FxStats() {}

    /** Serie de muestras (una por frame), creciendo sin cajas. */
    public static final class Series {
        private double[] v = new double[256];
        private int n;

        public void add(double x) {
            if (n == v.length) v = Arrays.copyOf(v, n * 2);
            v[n++] = x;
        }

        public int size() { return n; }

        public double[] values() { return Arrays.copyOf(v, n); }

        public double mean() { return FxStats.mean(values()); }
        public double median() { return percentile(values(), 50); }
        public double p95() { return percentile(values(), 95); }
        public double max() { return FxStats.max(values()); }
    }

    public static double mean(double[] v) {
        if (v.length == 0) return 0;
        double s = 0;
        for (double x : v) s += x;
        return s / v.length;
    }

    public static double max(double[] v) {
        double m = 0;
        for (double x : v) m = Math.max(m, x);
        return m;
    }

    /** Percentil por rango más cercano sobre una copia ordenada ({@code p} de 0 a 100). Vacío = 0. */
    public static double percentile(double[] v, double p) {
        if (v.length == 0) return 0;
        double[] s = v.clone();
        Arrays.sort(s);
        int rank = (int) Math.ceil(p / 100.0 * s.length);
        return s[Math.max(0, Math.min(s.length - 1, rank - 1))];
    }

    /**
     * ¿Coinciden dos medidas? Dentro de {@code relTol} (0,05 = ±5 %) del mayor, o a menos de {@code absFloor} en absoluto: una
     * etapa de 0,02 ms que pasa a 0,03 ms es un +50 % que no significa nada (ruido del temporizador), por eso el suelo absoluto.
     */
    public static boolean matches(double a, double b, double relTol, double absFloor) {
        double diff = Math.abs(a - b);
        return diff <= absFloor || diff <= relTol * Math.max(Math.abs(a), Math.abs(b));
    }
}
