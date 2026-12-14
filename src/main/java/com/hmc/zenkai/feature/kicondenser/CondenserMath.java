package com.hmc.zenkai.feature.kicondenser;

import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import org.jetbrains.annotations.Nullable;

/**
 * Las cuentas del Condensador de Ki (FE → Ki Normal), separadas del block entity para que las compartan la pantalla y los
 * gametests. Los multiplicadores son constantes por la regla de «pocas opciones»: lo que se balancea por mundo es la
 * producción base y el FE por tick (ServerConfig).
 */
public final class CondenserMath {
    private CondenserMath() {}

    /** Sin lente (o con la lente en blanco) va a medio gas: el primero no obliga a pasar por la cámara de contención. */
    public static final double NO_LENS = 0.5;
    /** Bono nocturno, solo en dimensiones con ciclo de día. */
    public static final double NIGHT = 1.25;
    /**
     * Un mB de Super por cada tantos mB de Normal en biomas ricos. Cuenta mB y no tiempo, así las mejoras de velocidad lo
     * aceleran igual; 1 mB de Super vale 8 FE, muy por debajo de la FE que cuestan 200 mB de Normal.
     */
    public static final int TRACE_EVERY_MB = 200;
    /** Unidades del acumulador de producción: millonésimas de mB. */
    public static final long MICRO = 1_000_000L;

    public static final TagKey<Biome> KI_RICH = tag("ki_rich"), KI_FANTASTIC = tag("ki_fantastic"), KI_POOR = tag("ki_poor");

    private static TagKey<Biome> tag(String name) {
        return TagKey.create(Registries.BIOME, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("zenkai", name));
    }

    /** Escalón de bioma. El orden del enum viaja por ContainerData. */
    public enum Environment {
        NORMAL(1.0), RICH(1.5), FANTASTIC(1.25), POOR(0.75);

        public final double factor;

        Environment(double factor) { this.factor = factor; }

        public boolean traces() { return this == RICH || this == FANTASTIC; }

        public String langKey() { return "screen.zenkai.ki_condenser.env." + name().toLowerCase(java.util.Locale.ROOT); }

        public static Environment byOrdinal(int i) { return i >= 0 && i < values().length ? values()[i] : NORMAL; }
    }

    /** Multiplicador de la lente; {@code null} = sin lente. La lente nunca cambia el tipo que sale. */
    public static double lensFactor(@Nullable KiEnergyType lens) {
        if (lens == null) return NO_LENS;
        return switch (lens) {
            case BASE -> 1.0;
            case SUPER -> 2.0;
            case DIVINE -> 4.0;
            case LEGENDARY -> 3.0;
        };
    }

    /** Rico gana siempre; si no, se aplica el mayor de los escalones en los que esté. */
    public static Environment environment(Holder<Biome> biome) {
        if (biome.is(KI_RICH)) return Environment.RICH;
        if (biome.is(KI_FANTASTIC)) return Environment.FANTASTIC;
        if (biome.is(KI_POOR)) return Environment.POOR;
        return Environment.NORMAL;
    }

    /** De noche según el reloj (no según la luz: una tormenta no cuenta). */
    public static boolean isNight(Level level) {
        if (level.dimensionType().hasFixedTime()) return false;
        long t = Math.floorMod(level.getDayTime(), 24_000L);
        return t >= 13_000 && t < 23_000;
    }

    /** Lo que se produce en un tick, en millonésimas de mB. */
    public static long microMbPerTick(double baseMbPerSecond, @Nullable KiEnergyType lens, Environment env, boolean night,
                                      int speedStep) {
        double mb = baseMbPerSecond / 20.0 * lensFactor(lens) * env.factor * (night ? NIGHT : 1.0) * speedStep;
        return Math.round(mb * MICRO);
    }

    /** Trazas que caen al producir {@code mb} de Normal: cuántos mB de Super y el acumulador que queda. */
    public record Traces(int superMb, int acc) {}

    /** Con el tanque de trazas sin sitio, el sobrante se pierde (el acumulador no crece sin fin). */
    public static Traces traces(int acc, int mb, int room) {
        int total = Math.max(0, acc) + Math.max(0, mb);
        int made = Math.min(total / TRACE_EVERY_MB, Math.max(0, room));
        return new Traces(made, total % TRACE_EVERY_MB);
    }
}
