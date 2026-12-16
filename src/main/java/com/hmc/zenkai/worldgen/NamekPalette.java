package com.hmc.zenkai.worldgen;

import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.ColorResolver;

import java.util.HashMap;
import java.util.Map;

/**
 * Colores de la hierba, las hojas de ajisa y la tierra de cada bioma de Namek (2026-12-15, maqueta 1b). La hierba y el
 * follaje van en el propio bioma ({@code grass_color} y {@code foliage_color}); la tierra no tiene campo en vanilla, así
 * que se busca por el color de hierba del bioma, que por eso debe ser ÚNICO en cada paleta. Las texturas son grises y los
 * bloques las tiñen en el cliente ({@code client/world/NamekTintColors}); fuera de Namek (un bloque colocado en el
 * Overworld) sale la paleta de llanura, nunca el verde de vanilla.
 *
 * <p>Los colores son el color MEDIO deseado en pantalla; el tinte real lo calcula {@link #tint}, porque las texturas grises
 * se normalizan a {@link #GRAY_LEVEL} (tools/gen_namek_tints.py).
 */
public final class NamekPalette {
    private NamekPalette() {}

    /** Brillo medio (0-255) de las texturas grises teñibles: el generador y {@link #tint} deben coincidir. */
    public static final int GRAY_LEVEL = 205;

    public record Colors(int grass, int foliage, int dirt) {}

    public static final Colors PLAINS = new Colors(0x19B4C8, 0x2A7EBC, 0xAF8563);
    public static final Colors FOREST = new Colors(0x0E8C8C, 0x1E5F9A, 0x8A6A4E);
    public static final Colors GIANT_FOREST = new Colors(0x0A7A82, 0x174F8A, 0x7A5C44);
    public static final Colors HILLS = new Colors(0x52C4E0, 0x4AA3D6, 0xB8703C);
    public static final Colors SHORE = new Colors(0x62D4B0, 0x3FB8A4, 0xC8B37E);
    public static final Colors SPIRES = new Colors(0x6C9CAC, 0x5C88A8, 0x8C7F6A);
    public static final Colors SWAMP = new Colors(0x3F9468, 0x3F8F7A, 0x5A4838);
    /** El mar usa la de llanura (solo se ve en el borde, por la mezcla de biomas). */
    public static final Colors OCEAN = PLAINS;

    // Cuevas: la de su bioma de arriba con un punto de diferencia. A la vista son iguales (la mezcla de color no debe
    // manchar la hierba al pie de una meseta) y el color de hierba sigue siendo único.
    public static final Colors CRYSTAL_CAVE = new Colors(0x52C4E1, 0x4AA3D6, 0xB8703C);
    public static final Colors SPIRE_CAVE = new Colors(0x6C9CAD, 0x5C88A8, 0x8C7F6A);
    public static final Colors FLOODED_CAVE = new Colors(0x19B4C9, 0x2A7EBC, 0xAF8563);
    public static final Colors NEST_CAVE = new Colors(0x19B4CA, 0x2A7EBC, 0xAF8563);

    private static final Map<Integer, Colors> BY_GRASS = new HashMap<>();
    static {
        for (Colors c : new Colors[]{PLAINS, FOREST, GIANT_FOREST, HILLS, SHORE, SPIRES, SWAMP,
                CRYSTAL_CAVE, SPIRE_CAVE, FLOODED_CAVE, NEST_CAVE}) {
            if (BY_GRASS.put(c.grass(), c) != null) throw new IllegalStateException("Color de hierba repetido en NamekPalette");
        }
    }

    /** La paleta del bioma (por su color de hierba), o la de llanura si no es de Namek. */
    public static Colors of(Biome biome) {
        return biome.getSpecialEffects().getGrassColorOverride().map(g -> BY_GRASS.getOrDefault(g, PLAINS)).orElse(PLAINS);
    }

    /** Color de la TEXTURA GRIS para que se vea {@code target} de media (con tope en 255 por canal). */
    public static int tint(int target) {
        int r = Math.min(255, ((target >> 16) & 255) * 255 / GRAY_LEVEL);
        int g = Math.min(255, ((target >> 8) & 255) * 255 / GRAY_LEVEL);
        int b = Math.min(255, (target & 255) * 255 / GRAY_LEVEL);
        return r << 16 | g << 8 | b;
    }

    // Resolvedores con mezcla de biomas (los mismos que usa vanilla para la hierba): hay que registrarlos en el cliente.
    public static final ColorResolver GRASS = (biome, x, z) -> tint(of(biome).grass());
    public static final ColorResolver FOLIAGE = (biome, x, z) -> tint(of(biome).foliage());
    /** El helecho espiral sigue a la hierba salvo en el pantano, donde va en verde mangle (maqueta 2026-12-16). */
    public static final int SWAMP_FERN = 0x2C6E62;
    public static final ColorResolver FERN = (biome, x, z) -> {
        Colors c = of(biome);
        return tint(c == SWAMP ? SWAMP_FERN : c.grass());
    };
    // La tierra tiene UN solo color en todo Namek (decisión del usuario 2026-12-15): solo la hierba y el follaje cambian
    // con el bioma. El resolvedor se mantiene para que el bloque de hierba (tintindex 1) y la tierra sigan por el mismo
    // camino, pero ignora el bioma; el campo dirt de cada paleta de bioma ya no se usa salvo en PLAINS.
    public static final ColorResolver DIRT = (biome, x, z) -> tint(PLAINS.dirt());
}
