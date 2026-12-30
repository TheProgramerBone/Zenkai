package com.hmc.zenkai.feature.radar;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.registry.ModDataComponents;
import net.minecraft.world.item.ItemStack;

import java.util.stream.IntStream;

/**
 * Lo que da cada nivel del Radar del Dragón (1..4). HARDCODEADO como {@code ScouterUpgrade}: el datapack solo pone el
 * precio de subir ({@link RadarUpgradeCost}), nunca el efecto.
 */
public final class RadarTier {
    private RadarTier() {}

    public static final int MAX = 4;

    // Índice = nivel - 1.
    private static final int[] RANGE = {512, 1024, 2048, 4096};
    private static final int[] CAPACITY = {40_000, 80_000, 160_000, 320_000};
    /** FE por tick con el radar encendido y en la mano: unos 8 minutos de batería en el nivel 1 y 13 en el 4. */
    private static final int[] DRAIN = {4, 8, 12, 20};
    /** Colores del botón: el I conserva el gris de la carcasa. */
    private static final int[] COLOR = {0xFFFFFF, 0x4FC3F7, 0x5DF08A, 0xC27BFF};

    /** Radios de la pantalla, de cerca a lejos; el último siempre es el alcance entero del nivel. */
    private static final int[] SCALES = {64, 256, 1024};

    public static int level(ItemStack stack) {
        return clamp(stack.getOrDefault(ModDataComponents.RADAR_LEVEL.get(), 1));
    }

    public static void setLevel(ItemStack stack, int level) {
        stack.set(ModDataComponents.RADAR_LEVEL.get(), clamp(level));
    }

    public static int range(int level)      { return RANGE[clamp(level) - 1]; }
    public static int capacity(int level)   { return ServerConfig.radarCapacity(CAPACITY[clamp(level) - 1]); }
    public static int drain(int level)      { return DRAIN[clamp(level) - 1]; }
    public static int color(int level)      { return COLOR[clamp(level) - 1]; }

    /** Cuántas esferas enseña a la vez. Desde el III son la más cercana de cada estrella, no las siete más cercanas. */
    public static int balls(int level)      { return switch (clamp(level)) { case 1 -> 1; case 2 -> 3; default -> 7; }; }
    public static boolean showsDistance(int level) { return level >= 2; }
    public static boolean showsStars(int level)    { return level >= 3; }
    public static boolean seesPlayers(int level)   { return level >= 4; }

    public static int[] scales(int level) {
        int range = range(level);
        return IntStream.concat(IntStream.of(SCALES).filter(s -> s < range), IntStream.of(range)).toArray();
    }

    private static int clamp(int level) { return Math.max(1, Math.min(MAX, level)); }
}
