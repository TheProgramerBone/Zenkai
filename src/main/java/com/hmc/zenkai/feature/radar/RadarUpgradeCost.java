package com.hmc.zenkai.feature.radar;

import com.hmc.zenkai.feature.sense.ScouterUpgradeCost;

import java.util.List;

/**
 * Precio de subir el radar en el banco de mejoras: {@code data/zenkai/zenkai_radar_upgrades.json}, {@code levels[0]} = del
 * I al II. Lo carga y lo sincroniza {@code ScouterUpgradeManager} junto a los precios del scouter.
 */
public final class RadarUpgradeCost {
    private RadarUpgradeCost() {}

    private static volatile List<ScouterUpgradeCost> levels = List.of();

    public static void replace(List<ScouterUpgradeCost> costs) { levels = List.copyOf(costs); }
    public static List<ScouterUpgradeCost> snapshot() { return levels; }

    /** Coste de llegar a {@code level} (2..4). Gratis si el datapack no lo define, como las mejoras del scouter. */
    public static ScouterUpgradeCost forLevel(int level) {
        int i = level - 2;
        return i >= 0 && i < levels.size() ? levels.get(i) : ScouterUpgradeCost.FREE;
    }
}
