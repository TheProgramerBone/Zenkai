package com.hmc.zenkai.worldgen;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Medición analítica de las menas de Namek (2026-12-15): el servidor de gametests no genera la dimensión, así que en vez de contar
 * bloques se cruza la distribución de altura de cada feature de mena con el suelo real del mapa ({@link DimensionMap}). Una veta
 * «cuenta» si su altura queda por debajo del suelo de su columna (dentro de la roca); lo que queda por encima es una veta perdida
 * en el aire. Resultado: vetas EFECTIVAS por chunk, en total y por bioma, para el reparto actual y el candidato. Mide la oferta de
 * vetas, no el tamaño de cada una; no hace falta tocar {@code ModPlacedFeatures} para probar una banda nueva.
 */
final class OreBandReport {
    private OreBandReport() {}

    /** Forma de la distribución de altura de {@code HeightRangePlacement}. */
    enum Shape { UNIFORM, TRIANGLE }

    record Spec(String name, double veins, Shape shape, int lo, int hi) {}

    /** Reparto ANTERIOR a 2026-12-15 (copia del Overworld; la veta de carbón «bajo» era 1 cada 20 chunks = 0,05). */
    static final List<Spec> CURRENT = List.of(
            new Spec("carbon_alto", 30, Shape.UNIFORM, 80, 160),
            new Spec("carbon_bajo", 0.05, Shape.TRIANGLE, 0, 192),
            new Spec("hierro_alto", 90, Shape.TRIANGLE, 80, 192),
            new Spec("hierro_medio", 10, Shape.TRIANGLE, -24, 56),
            new Spec("hierro_pequeno", 10, Shape.UNIFORM, -64, 72),
            new Spec("cobre", 20, Shape.TRIANGLE, -16, 112),
            new Spec("redstone", 12, Shape.UNIFORM, -64, 15),
            new Spec("lapis", 6, Shape.TRIANGLE, -64, 32),
            new Spec("piedra_sagrada", 14, Shape.UNIFORM, 0, 128));

    /** Reparto APLICADO (espejo de {@code ModPlacedFeatures}; el carbón y hierro altos y la piedra sagrada solo en sus biomas). */
    static final List<Spec> CANDIDATE = List.of(
            new Spec("carbon_alto(colinas,agujas)", 10, Shape.UNIFORM, 70, 150),
            new Spec("carbon_base", 14, Shape.TRIANGLE, 30, 130),
            new Spec("cristal_namek", 3, Shape.TRIANGLE, -48, 48),
            new Spec("hierro_alto(colinas,agujas)", 30, Shape.TRIANGLE, 70, 150),
            new Spec("hierro_medio", 10, Shape.TRIANGLE, -24, 56),
            new Spec("hierro_pequeno", 10, Shape.UNIFORM, -64, 72),
            new Spec("cobre", 24, Shape.TRIANGLE, -8, 110),
            new Spec("redstone", 12, Shape.TRIANGLE, -64, 20),
            new Spec("lapis", 6, Shape.TRIANGLE, -32, 50),
            new Spec("piedra_sagrada(3 biomas)", 8, Shape.UNIFORM, 40, 128));

    /** Probabilidad de que una altura de la distribución caiga por debajo de {@code ground} (dentro de la roca). */
    static double below(Spec s, int ground) {
        int top = Math.min(s.hi(), ground - 2); // al menos 2 bloques de roca por encima de la veta
        if (top < s.lo()) return 0;
        double total = 0, in = 0;
        for (int y = s.lo(); y <= s.hi(); y++) {
            double w = s.shape() == Shape.UNIFORM ? 1 : 1 + Math.min(y - s.lo(), s.hi() - y); // triángulo
            total += w;
            if (y <= top) in += w;
        }
        return in / total;
    }

    static String report(String[] biome, int[] floor, int sea) {
        StringBuilder sb = new StringBuilder();
        for (var set : List.of(Map.entry("ACTUAL", CURRENT), Map.entry("CANDIDATO", CANDIDATE))) {
            Map<String, double[]> byBiome = new TreeMap<>();
            Map<String, Integer> area = new TreeMap<>();
            for (int i = 0; i < floor.length; i++) area.merge(biome[i], 1, Integer::sum);
            List<String> names = new ArrayList<>();
            for (Spec s : set.getValue()) names.add(s.name());
            for (int i = 0; i < floor.length; i += 2) {
                double[] row = byBiome.computeIfAbsent(biome[i], k -> new double[set.getValue().size() + 1]);
                row[row.length - 1]++;
                for (int k = 0; k < set.getValue().size(); k++) {
                    Spec s = set.getValue().get(k);
                    row[k] += s.veins() * below(s, floor[i]);
                }
            }
            sb.append(String.format(Locale.ROOT, "%n  MENAS %s: vetas EFECTIVAS por chunk (dentro de la roca) / intentadas%n", set.getKey()));
            sb.append(String.format(Locale.ROOT, "  %-26s", "veta (intentadas)"));
            byBiome.keySet().forEach(b -> sb.append(String.format(Locale.ROOT, "%12s", b.replace("namek_", ""))));
            sb.append('\n');
            for (int k = 0; k < set.getValue().size(); k++) {
                Spec s = set.getValue().get(k);
                sb.append(String.format(Locale.ROOT, "  %-26s", s.name() + " (" + (s.veins() % 1 == 0 ? (int) s.veins() : s.veins()) + ")"));
                for (double[] row : byBiome.values()) sb.append(String.format(Locale.ROOT, "%12.1f", row[k] / row[row.length - 1]));
                sb.append('\n');
            }
        }
        return sb.toString();
    }
}
