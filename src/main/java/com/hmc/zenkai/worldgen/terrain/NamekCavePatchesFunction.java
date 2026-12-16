package com.hmc.zenkai.worldgen.terrain;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;
import org.jetbrains.annotations.NotNull;

/**
 * El eje de rareza del clima de Namek: dice en qué mancha de cueva cae la columna ({@link NamekCavePatches}). Devuelve 0 en
 * cueva normal y 0,5 / 1 / 1,5 en nido / inundada / cristal; la tabla de biomas corta por {@link #band}.
 *
 * <p>El estado (manchas ya calculadas) nace al sembrar la función con la seed del mundo y lo COMPARTEN las copias que
 * {@code NoiseChunk} saca después por chunk: conservan el mismo ruido. Así la clasificación usa siempre las funciones de
 * clima sin envolver en cachés de chunk y no depende de qué chunk pregunte primero.
 */
public final class NamekCavePatchesFunction implements DensityFunction {

    public static final MapCodec<NamekCavePatchesFunction> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            NoiseHolder.CODEC.fieldOf("noise").forGetter(f -> f.noise),
            HOLDER_HELPER_CODEC.fieldOf("continents").forGetter(f -> f.continents),
            HOLDER_HELPER_CODEC.fieldOf("erosion").forGetter(f -> f.erosion),
            HOLDER_HELPER_CODEC.fieldOf("temperature").forGetter(f -> f.temperature),
            HOLDER_HELPER_CODEC.fieldOf("humidity").forGetter(f -> f.humidity)
    ).apply(i, NamekCavePatchesFunction::new));
    public static final KeyDispatchDataCodec<NamekCavePatchesFunction> CODEC = KeyDispatchDataCodec.of(MAP_CODEC);

    private static final double STEP = 0.5;

    private final NoiseHolder noise;
    private final DensityFunction continents, erosion, temperature, humidity;
    private final NamekCavePatches patches;

    public NamekCavePatchesFunction(NoiseHolder noise, DensityFunction continents, DensityFunction erosion,
                                    DensityFunction temperature, DensityFunction humidity) {
        this(noise, continents, erosion, temperature, humidity, null);
    }

    private NamekCavePatchesFunction(NoiseHolder noise, DensityFunction continents, DensityFunction erosion,
                                     DensityFunction temperature, DensityFunction humidity, NamekCavePatches patches) {
        this.noise = noise;
        this.continents = continents;
        this.erosion = erosion;
        this.temperature = temperature;
        this.humidity = humidity;
        this.patches = patches;
    }

    /** Valor del eje para un tipo de cueva ({@code null} = cueva normal). */
    public static double value(NamekCavePatches.Type type) {
        return type == null ? 0.0 : (type.ordinal() + 1) * STEP;
    }

    /** Extremo inferior de la banda del eje que corresponde a un tipo; el superior es este más {@code 0,5}. */
    public static double band(NamekCavePatches.Type type) {
        return value(type) - STEP / 2;
    }

    @Override
    public double compute(FunctionContext context) {
        return patches == null ? 0.0 : value(patches.at(context.blockX(), context.blockZ()));
    }

    @Override
    public void fillArray(double[] array, ContextProvider provider) {
        provider.fillAllDirectly(array, this);
    }

    @Override
    public @NotNull DensityFunction mapAll(Visitor visitor) {
        NoiseHolder seeded = visitor.visitNoise(noise);
        DensityFunction c = continents.mapAll(visitor), e = erosion.mapAll(visitor);
        DensityFunction t = temperature.mapAll(visitor), h = humidity.mapAll(visitor);
        NamekCavePatches state = null;
        if (patches != null && seeded.noise() == noise.noise()) {
            state = patches;
        } else if (seeded.noise() != null) {
            state = new NamekCavePatches(NamekCavePatches.CONFIG, seeded.noise(), c, e, t, h);
        }
        return visitor.apply(new NamekCavePatchesFunction(seeded, c, e, t, h, state));
    }

    @Override
    public double minValue() {
        return 0.0;
    }

    @Override
    public double maxValue() {
        return NamekCavePatches.Type.values().length * STEP;
    }

    @Override
    public @NotNull KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }
}
