package com.hmc.zenkai.client.aura.compose;

import com.hmc.zenkai.client.aura.compose.AuraBodyParams.Key;
import com.hmc.zenkai.client.aura.compose.component.AuraComponentConfig;
import com.hmc.zenkai.client.aura.compose.component.ElectricityComponent;
import com.hmc.zenkai.client.aura.compose.component.MoteComponent;
import com.hmc.zenkai.client.aura.compose.component.StrandComponent;
import com.hmc.zenkai.client.aura.compose.component.TintSpec;
import com.hmc.zenkai.client.aura.compose.component.WispComponent;
import com.hmc.zenkai.client.aura.flame.AuraFlameTuning;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Registro de FAMILIAS de aura. Cada una dice qué PROGRAMA dibuja el cuerpo, cómo se moldea sobre la
 * llama calibrada y qué componentes lleva por defecto. Referencias de cada una en
 * .claude/referencias/imagenes/aura vfx/ (ver también .claude/docs/combate/auras.md).
 * <p>
 * Crear una familia nueva: una entrada aquí (y, si su geometría no la da ninguno de los programas
 * existentes, un {@link AuraBodyKind} con su shader). Crear una VARIANTE de una familia existente
 * no necesita Java: un JSON en assets/zenkai/zenkai_aura_styles/.
 */
public final class AuraFamilies {

    private AuraFamilies() {}

    private static final Map<String, AuraFamily> FAMILIES = new LinkedHashMap<>();

    /** Blanco azulado de la bioelectricidad canónica (SSJ2/SSJ3). */
    private static final TintSpec ELECTRIC_BLUE = TintSpec.parse("#BFEFFF");

    // CAMPO DE FUEGO (2026-12-20): el conjunto de auras usa el cuerpo AuraBodyKind#FIRE. Lo que distingue a una
    // familia son los números del campo (claves fire_*, que un estilo puede retocar en "body_set") y sus
    // componentes. God, Golden y Blue salen calcadas del anime; las demás aplican la misma anatomía.

    /** Forma del campo y tamaño. Semiancho y altura en bloques a poder base. */
    private record Fire(int mode, float width, float height, float speed, float warp, float amp, float sx,
                        float sy, float rise, float ridge, float shred, float spike, float core) {
        Fire size(float w, float h) { return new Fire(mode, w, h, speed, warp, amp, sx, sy, rise, ridge, shred, spike, core); }

        void apply(AuraBodyParams b) {
            b.set(Key.FIRE_MODE, mode);
            b.set(Key.RADIUS, width);
            b.set(Key.HALF_HEIGHT, height);
            b.set(Key.SPEED, speed);
            b.set(Key.FIRE_WARP, warp);
            b.set(Key.FIRE_AMP, amp);
            b.set(Key.FIRE_SX, sx);
            b.set(Key.FIRE_SY, sy);
            b.set(Key.FIRE_RISE, rise);
            b.set(Key.FIRE_RIDGE, ridge);
            b.set(Key.FIRE_SHRED, shred);
            b.set(Key.FIRE_SPIKE, spike);
            b.set(Key.FIRE_CORE, core);
        }
    }

    //                                    paleta ancho alto  ritmo  warp   amp    sx    sy   sube  crest jirón lengua interior
    private static final Fire GOD =    new Fire(0, 1.13f, 2.30f, 1f,   0.17f, 0.82f, 3.4f, 2.4f, 2.4f, 0f,    0.55f, 1f,    1f);
    private static final Fire GOLDEN = new Fire(1, 1.12f, 2.30f, 1f,   0.20f, 0.56f, 3.1f, 3.4f, 2.2f, 0.55f, 0.20f, 1f,    1f);
    private static final Fire BLUE =   new Fire(2, 1.15f, 2.40f, 1f,   0f,    0f,    1f,   1f,   1f,   0f,    0f,    1f,    0.80f);
    /** SSJ: lenguas en punta con el interior translúcido. */
    private static final Fire SPIKES = new Fire(4, 1.08f, 2.30f, 1.15f, 0f,   0f,    1f,   1f,   1f,   0f,    0f,    1.15f, 0.50f);
    /** Fuego turbulento con los colores de la forma. */
    private static final Fire BLAZE =  new Fire(3, 1.15f, 2.30f, 1.1f, 0.22f, 0.80f, 3.2f, 2.6f, 2.4f, 0.30f, 0.45f, 1f,    0.70f);
    /** Energía serena: contorno de nube redondeada que sube despacio. */
    private static final Fire CALM =   new Fire(3, 1.10f, 2.20f, 0.7f, 0.12f, 0.38f, 2.3f, 1.8f, 1.6f, 0f,    0.10f, 1f,    0.50f);

    private static AuraFamily fire(String id, Fire look, List<AuraComponentConfig> components, String ground,
                                   String transform, AuraTrailSpec trail) {
        return register(new AuraFamily(id, AuraBodyKind.FIRE, AuraInnerSpec.NONE, look::apply, components,
                ground, transform, trail));
    }

    /** Estela estrecha y ondulante de las auras divinas. */
    private static final AuraTrailSpec DIVINE_TRAIL = new AuraTrailSpec(0.55f, 0.3f, 0.55f, 0.4f, 0.5f, false, 18);

    // NIVELES DE KI (decidido por el usuario, 2026-12-20): MORTAL (filo fino, interior casi vacío), SUPER
    // (dos coronas densas en punta) y DIVINO (campo de fuego, arriba). Cada aspecto son solo números: un
    // estilo puede retocar cualquiera en "body_set" (ki_*, ki2_*), incluidos los colores.

    /** Una capa de puntas: ancho y alto relativos, puntas por altura, largo, afilado, interior, filo y blanco. */
    private record Tongues(float w, float h, float freq, float len, float core, float line, float white) {}

    private record Ki(float width, float height, float speed, float rise, float sharp, float curl, float streak,
                      Tongues outer, @Nullable Tongues inner) {
        void apply(AuraBodyParams b) {
            b.set(Key.RADIUS, width);
            b.set(Key.HALF_HEIGHT, height);
            b.set(Key.SPEED, speed);
            b.set(Key.KI_RISE, rise);
            b.set(Key.KI_SHARP, sharp);
            b.set(Key.KI_CURL, curl);
            b.set(Key.KI_STREAK, streak);
            b.set(Key.KI_W, outer.w);
            b.set(Key.KI_H, outer.h);
            b.set(Key.KI_FREQ, outer.freq);
            b.set(Key.KI_LEN, outer.len);
            b.set(Key.KI_CORE, outer.core);
            b.set(Key.KI_LINE, outer.line);
            b.set(Key.KI_WHITE, outer.white);
            b.set(Key.KI2_W, inner == null ? 0f : inner.w);
            if (inner == null) return;
            // Las dos capas de color se funden; el Kaioken las separa (AuraDynamics).
            b.set(Key.KI_BLEND, 0.9f);
            b.set(Key.KI2_H, inner.h);
            b.set(Key.KI2_FREQ, inner.freq);
            b.set(Key.KI2_LEN, inner.len);
            b.set(Key.KI2_CORE, inner.core);
            b.set(Key.KI2_LINE, inner.line);
            b.set(Key.KI2_WHITE, inner.white);
        }
    }

    private static final Ki MORTAL_LOOK = new Ki(1.05f, 2.25f, 1f, 1.5f, 1.5f, 0.80f, 0.14f,
            new Tongues(0.52f, 1.02f, 4.6f, 0.20f, 0.13f, 0.055f, 0.70f), null);
    private static final Ki SUPER_LOOK = new Ki(1.10f, 2.40f, 1.1f, 2.3f, 1.7f, 0.95f, 0.35f,
            new Tongues(0.66f, 1.04f, 3.6f, 0.42f, 0.40f, 0.085f, 0f),
            new Tongues(0.44f, 0.90f, 4.9f, 0.30f, 0.14f, 0.050f, 0.30f));
    /** SSJ2/SSJ3: puntas más largas y rápidas. */
    private static final Ki CHARGED_LOOK = new Ki(1.10f, 2.50f, 1.5f, 2.5f, 1.9f, 1.0f, 0.40f,
            new Tongues(0.64f, 1.04f, 3.8f, 0.52f, 0.36f, 0.075f, 0f),
            new Tongues(0.43f, 0.90f, 5.2f, 0.36f, 0.14f, 0.045f, 0.35f));
    /** SSJ4, Legendarios, naranja namek: ancha y pesada. */
    private static final Ki BLAZE_LOOK = new Ki(1.20f, 2.40f, 1.15f, 2.2f, 1.5f, 0.80f, 0.30f,
            new Tongues(0.72f, 1.04f, 3.0f, 0.46f, 0.48f, 0.095f, 0f),
            new Tongues(0.48f, 0.90f, 4.2f, 0.34f, 0.20f, 0.060f, 0.25f));
    /** Majin: puntas romas y onduladas. */
    private static final Ki ROUND_LOOK = new Ki(1.10f, 2.30f, 0.85f, 1.7f, 1.0f, 0.45f, 0.15f,
            new Tongues(0.70f, 1.02f, 2.7f, 0.30f, 0.45f, 0.100f, 0f),
            new Tongues(0.46f, 0.88f, 3.4f, 0.22f, 0.20f, 0.070f, 0.30f));
    /** Majin malvado: el interior se oscurece en vez de aclararse. */
    private static final Ki WICKED_LOOK = new Ki(1.18f, 2.30f, 0.85f, 1.9f, 1.6f, 0.85f, 0.20f,
            new Tongues(0.70f, 1.03f, 3.2f, 0.42f, 0.62f, 0.080f, -0.70f),
            new Tongues(0.45f, 0.88f, 4.4f, 0.28f, 0.45f, 0.050f, -0.85f));
    /** Místico: muchos trazos finos, sin cuerpo relleno. */
    private static final Ki MYSTIC_LOOK = new Ki(1.05f, 2.45f, 1f, 2.0f, 2.6f, 1.05f, 0.30f,
            new Tongues(0.54f, 1.04f, 8.5f, 0.34f, 0.07f, 0.022f, 0.80f),
            new Tongues(0.40f, 0.86f, 11f, 0.22f, 0.03f, 0.015f, 1f));
    /** Beast: corona exterior ancha y llama clara dentro (los rayos los pone el componente). */
    private static final Ki BEAST_LOOK = new Ki(1.22f, 2.50f, 1.25f, 2.2f, 1.5f, 0.70f, 0.30f,
            new Tongues(0.74f, 1.06f, 3.1f, 0.45f, 0.62f, 0.090f, 0f),
            new Tongues(0.50f, 0.94f, 4.2f, 0.40f, 0.52f, 0.070f, 0.20f));

    /** Energía controlada (Ultra Instinto): columna translúcida; las ondas y las cintas las pone el estilo. */
    private static final Ki CALM_COLUMN = new Ki(1.10f, 2.40f, 0.9f, 1.6f, 1.2f, 0.60f, 0.20f,
            new Tongues(0.66f, 1.05f, 2.6f, 0.22f, 0.07f, 0.060f, 0.55f), null);

    private static AuraFamily ki(String id, Ki look, List<AuraComponentConfig> components, String ground,
                                 String transform, AuraTrailSpec trail) {
        return register(new AuraFamily(id, AuraBodyKind.KI, AuraInnerSpec.NONE, look::apply, components,
                ground, transform, trail));
    }

    /** MORTAL: ki base, Humano (flujo y espíritu), Namek, Arcosiano, Oozaru. */
    public static final AuraFamily MORTAL = ki("mortal", MORTAL_LOOK, List.of(sparks(5f)), "dust", "burst",
            AuraTrailSpec.FLAME);

    /** Majin malvado y caótico. */
    public static final AuraFamily DARK_SUPER = ki("dark_super", WICKED_LOOK, List.of(drift()), "pressure", "heavy",
            new AuraTrailSpec(0.95f, 0.15f, 0.2f, 0.65f, 0.5f, true, 16));

    /** Místico (Potencial Desatado). */
    public static final AuraFamily MYSTIC = ki("mystic", MYSTIC_LOOK, List.of(glints()), "clean", "calm_shift",
            AuraTrailSpec.FLAME);

    /** FLAME: SSJ y cualquier forma sin estilo. */
    public static final AuraFamily FLAME = ki("flame", SUPER_LOOK, List.of(sparks()), "dust", "burst",
            AuraTrailSpec.FLAME);

    /** CANDLE: la llama de agujas anterior, solo para comparar con {@code /zenkaiaura family candle}. */
    public static final AuraFamily CANDLE = register(new AuraFamily("candle", AuraBodyKind.FLAME,
            new AuraInnerSpec(AuraInnerSpec.Mode.TWO_TONE, null,
                    AuraFlameTuning.get(AuraFlameTuning.Param.INNER_SCALE),
                    AuraFlameTuning.get(AuraFlameTuning.Param.INNER_AMP),
                    AuraFlameTuning.get(AuraFlameTuning.Param.INNER_ALPHA), 0.5f, 0.4f),
            AuraFamilies::needleCandle, List.of(strands(48), sparks()), "dust", "burst", AuraTrailSpec.FLAME));

    /** DIVINE: majin, namek, arcosiano y energías en calma; ascuas que suben despacio. */
    public static final AuraFamily DIVINE = ki("divine", ROUND_LOOK, List.of(embers()), "clean", "radiant",
            new AuraTrailSpec(0.75f, 0.1f, 0.5f, 0.5f, 0.7f, false, 16));

    /** CALM: la misma llama serena que DIVINE para formas NO divinas (namek, arcosiano): suelo, estallido y sonido clásicos. */
    public static final AuraFamily CALM_FIRE = ki("calm", MORTAL_LOOK, List.of(sparks(6f)), "dust", "burst",
            AuraTrailSpec.FLAME);

    public static final AuraFamily FIRE_GOD = register(new AuraFamily("fire_god", AuraBodyKind.FIRE,
            AuraInnerSpec.NONE, b -> {
                GOD.apply(b);
                b.set(Key.FIRE_PULSE, 1f);
            },
            List.of(divineEmbers(MoteComponent.Tint.OUTER, 8f), divineEmbers(MoteComponent.Tint.INNER, 5f)),
            "pressure", "radiant", DIVINE_TRAIL));

    public static final AuraFamily FIRE_GOLDEN = fire("fire_golden", GOLDEN, List.of(glints()), "pressure", "burst",
            AuraTrailSpec.FLAME);

    public static final AuraFamily FIRE_BLUE = fire("fire_blue", BLUE, List.of(glints()), "levitate", "radiant",
            DIVINE_TRAIL);

    /** DIVINE_RADIANCE: Blue Evolution, lenguas densas de color profundo con destellos. */
    public static final AuraFamily DIVINE_RADIANCE = fire("divine_radiance",
            new Fire(4, 1.20f, 2.55f, 1f, 0f, 0f, 1f, 1f, 1f, 0f, 0f, 1.2f, 0.88f),
            List.of(glints()), "levitate", "radiant", DIVINE_TRAIL);

    /** ROYAL: Rosé, llamas redondas como las de Golden con los colores de la forma. */
    public static final AuraFamily ROYAL = fire("royal",
            new Fire(3, 1.12f, 2.35f, 0.95f, 0.20f, 0.60f, 3.0f, 3.0f, 2.1f, 0.50f, 0.25f, 1f, 0.82f),
            List.of(glints()), "levitate", "radiant", DIVINE_TRAIL);

    /** DARK_DENSE: Black, Ultra Ego y majin malvado; masa ancha, lenta y negra con el filo vivo. */
    public static final AuraFamily DARK_DENSE = fire("dark_dense",
            new Fire(5, 1.25f, 2.15f, 0.65f, 0.24f, 0.62f, 2.6f, 2.0f, 1.9f, 0.20f, 0.40f, 1f, 0.82f),
            List.of(drift(),
                    new WispComponent.Config(WispComponent.Behavior.SINK, 2.5f, new float[]{1.2f, 1.8f},
                            new float[]{0.12f, 0.18f}, new float[]{0.5f, 0.8f}, 1.2f, 0.09f, TintSpec.OUTER, 0.6f, 0f)),
            "pressure", "heavy", new AuraTrailSpec(0.95f, 0.15f, 0.2f, 0.65f, 0.5f, true, 16));

    /** ELECTRIC_FLAME: SSJ2 y SSJ3, lenguas más largas y rápidas con bioelectricidad blanco azulada. */
    public static final AuraFamily ELECTRIC_FLAME = ki("electric_flame", CHARGED_LOOK,
            List.of(sparks(14f),
                    new ElectricityComponent.Config(7f, 8, 1, new float[]{0.6f, 1.3f}, 0.035f, new float[]{0.08f, 0.2f},
                            ElectricityComponent.Attach.MIXED, ELECTRIC_BLUE, TintSpec.WHITE, 1f, 0.3f, 22f, 1f)),
            "aggressive", "electric_burst", new AuraTrailSpec(0.85f, 0.45f, 0.0f, 0.6f, 0.95f, false, 18));

    /** BLAZE: SSJ4, Oozaru, Legendario, naranja namek; llama turbulenta. */
    public static final AuraFamily BLAZE_FIRE = ki("blaze", BLAZE_LOOK, List.of(sparks()), "dust", "burst",
            AuraTrailSpec.FLAME);

    /** WILD: Beast, la más agitada y ancha. */
    public static final AuraFamily WILD = ki("wild", BEAST_LOOK,
            List.of(new ElectricityComponent.Config(9f, 10, 2, new float[]{0.4f, 0.9f}, 0.03f, new float[]{0.1f, 0.25f},
                            ElectricityComponent.Attach.BODY, TintSpec.INNER, TintSpec.WHITE, 1f, 0.32f, 18f, 1f),
                    sparks(12f)),
            "pressure", "violent", new AuraTrailSpec(1.0f, 0.5f, 0.0f, 0.55f, 0.85f, false, 20));

    /** FLOWING: Ultra Instinct, hebras verticales casi transparentes pegadas al cuerpo. */
    public static final AuraFamily FLOWING = ki("flowing", CALM_COLUMN,
            List.of(new WispComponent.Config(WispComponent.Behavior.FLOW, 5f, new float[]{0.6f, 1.0f},
                            new float[]{0.03f, 0.05f}, new float[]{0.9f, 1.4f}, 3f, 0.06f, TintSpec.INNER, 0.7f, 0.8f),
                    new MoteComponent.Config(MoteComponent.Behavior.GLINT, MoteComponent.Sprite.GLINT, 6f,
                            new float[]{0.4f, 0.8f}, new float[]{0.08f, 0.13f}, new float[]{0.1f, 0.2f},
                            new float[]{0.3f, 0.8f}, new float[]{0.2f, 1.9f}, MoteComponent.Tint.WHITE,
                            new float[]{1f, 1f, 1f}, 1f, 1f, 1f),
                    new MoteComponent.Config(MoteComponent.Behavior.FLOAT, MoteComponent.Sprite.MOTE, 7f,
                            new float[]{0.8f, 1.4f}, new float[]{0.025f, 0.04f}, new float[]{0.6f, 1.1f},
                            new float[]{0.25f, 0.6f}, new float[]{0.0f, 1.6f}, MoteComponent.Tint.INNER,
                            new float[]{1f, 1f, 1f}, 0.9f, 1f, 0.8f)),
            "clean", "calm_shift", new AuraTrailSpec(0.4f, 0.05f, 0.6f, 0.5f, 1.0f, false, 22));

    /**
     * LLAMA DE AGUJAS (2026-09-30, vídeo del usuario comparado con DragonMine Z): sobre la vela
     * calibrada, la silueta que DMZ y el anime tienen y la nuestra no:
     * <ul>
     *   <li>más ESTRECHA (columna poco más ancha que los hombros, no un huevo de dos cuerpos);</li>
     *   <li>base que empieza algo bajo los pies pero no se cierra en capullo: la mitad de abajo,
     *       algo más corta que en la vela, se funde antes de curvarse (el abanico de los pies lo
     *       ponen las agujas del suelo);</li>
     *   <li>más picos, más LARGOS y de LARGO DISTINTO cada uno (peak_var): una corona de dientes
     *       iguales era lo que más alejaba de la referencia;</li>
     *   <li>casi sin pisos de lenguas (freq_y bajo) y poco peso de las puntas en las bandas: los
     *       pisos, de frente, se leían como filas de triángulos DENTRO del aro ("dientes");</li>
     *   <li>interior algo más lleno y con más estrías: el cuerpo queda dentro de la energía.</li>
     * </ul>
     * La textura de trazos finos la ponen las agujas ({@code strands}), no esta superficie.
     */
    static void needleCandle(AuraBodyParams b) {
        b.mul(Key.RADIUS, 0.9f);
        // Base algo por DEBAJO de los pies (pedido del usuario tras probarla, 2026-09-30: le gustaba
        // más que el aura empezara bajo los pies y terminara arriba). Sin volver al capullo: la
        // mitad de abajo sigue más corta que en la vela y se funde antes de cerrarse.
        b.mul(Key.LOWER_HALF, 0.85f);
        b.set(Key.BASE_FADE_LO, -0.95f);
        b.set(Key.BASE_FADE_HI, -0.6f);
        b.set(Key.PEAKS, 26f);
        b.set(Key.PEAK_VAR, 0.6f);
        b.mul(Key.FREQ_Y, 0.35f);
        b.mul(Key.AMP, 1.25f);
        b.mul(Key.TOP_BOOST, 1.3f);
        b.set(Key.CROWN_KNEE, 1.15f);
        b.set(Key.CROWN_SOFT, 0.65f);
        b.mul(Key.TIP, 1.3f);
        b.mul(Key.STREAK, 1.5f);
        // Relleno moderado: el centro usa el tinte CALENTADO (en amarillo, casi blanco); con x2 era
        // un velo blanco sobre la corona y SSJ2/SSJ3 (capturas del 2026-09-30).
        b.mul(Key.ALPHA_CENTER, 1.3f);
        b.set(Key.PEAK_WEIGHT, 0.15f);
        // Borde de la cáscara FINO y menos emisivo: arriba es liso (la corona comprimida) y, visto
        // de espaldas, la banda ancha y brillante dibujaba un arco blanco continuo sobre la cabeza.
        // Las puntas de la corona las ponen las agujas.
        b.set(Key.CEL_RIM, 0.9f);
        b.mul(Key.EMIT_EDGE, 0.7f);
        b.mul(Key.BLOOM, 0.6f);
    }

    private static AuraFamily register(AuraFamily f) {
        FAMILIES.put(f.id(), f);
        return f;
    }

    public static @Nullable AuraFamily get(String id) {
        return FAMILIES.get(id.startsWith("zenkai:") ? id.substring("zenkai:".length()) : id);
    }

    public static Set<String> ids() { return FAMILIES.keySet(); }

    // ── Componentes por defecto ──

    private static AuraComponentConfig sparks() { return sparks(10f); }

    private static AuraComponentConfig strands(int count) {
        // Abiertas hacia fuera (lean) y de largo medio: la lágrima de DMZ. Con lean 0.15 y largos
        // de hasta 1.5 la primera prueba (capturas del 2026-09-30) salió un géiser alto y estrecho.
        return new StrandComponent.Config(count, new float[]{0.25f, 0.6f}, new float[]{0.0f, 1.55f},
                new float[]{0.45f, 1.15f}, 0.07f, 0.32f, new float[]{0.25f, 0.55f}, 0.6f,
                // Núcleo del MISMO tinte (aclarado un poco), no la capa caliente: con el amarillo de
                // SSJ la capa caliente ya es casi blanca, y decenas de agujas solapadas más el bloom
                // lavaban SSJ2/SSJ3 a blanco (capturas del 2026-09-30).
                14, new float[]{0.5f, 1.1f}, TintSpec.OUTER, TintSpec.OUTER, 0.8f, 0.45f);
    }

    private static AuraComponentConfig glints() {
        return new MoteComponent.Config(MoteComponent.Behavior.GLINT, MoteComponent.Sprite.GLINT, 5f,
                new float[]{0.4f, 0.8f}, new float[]{0.07f, 0.11f}, new float[]{0.1f, 0.2f},
                new float[]{0.3f, 0.8f}, new float[]{0.2f, 2.2f}, MoteComponent.Tint.WHITE, new float[]{1f, 1f, 1f},
                1f, 1f, 0.9f);
    }

    private static AuraComponentConfig sparks(float rate) {
        return new MoteComponent.Config(MoteComponent.Behavior.RISE, MoteComponent.Sprite.SPARK, rate,
                new float[]{0.3f, 0.55f}, new float[]{0.05f, 0.08f}, new float[]{2.5f, 4f},
                new float[]{0.25f, 0.7f}, new float[]{0.1f, 1.6f}, MoteComponent.Tint.HOT, new float[]{1f, 1f, 1f},
                1f, 5f, 0.8f);
    }

    private static AuraComponentConfig embers() {
        return new MoteComponent.Config(MoteComponent.Behavior.FLOAT, MoteComponent.Sprite.EMBER, 8f,
                new float[]{1.2f, 2.0f}, new float[]{0.07f, 0.1f}, new float[]{0.5f, 0.9f},
                new float[]{0.35f, 0.9f}, new float[]{0.1f, 1.9f}, MoteComponent.Tint.HOT, new float[]{1f, 1f, 1f},
                1f, 1f, 0.9f);
    }

    /**
     * Brasas divinas de SSG (pedido del usuario, 2026-10-27): destellos carmesí (OUTER) y naranja (INNER)
     * que nacen dentro de la caja del jugador, suben constantes (lo bastante para pasar por encima del aura,
     * como en GokuGod.jpg), derivan de lado y se encogen y
     * apagan en 20-30 ticks. Sustituyen a las ascuas FLOAT y a las chispas RISE en divine_flame.
     */
    private static AuraComponentConfig divineEmbers(MoteComponent.Tint tint, float rate) {
        return new MoteComponent.Config(MoteComponent.Behavior.EMBER, MoteComponent.Sprite.EMBER, rate,
                new float[]{1.2f, 1.5f}, new float[]{0.1f, 0.16f}, new float[]{0.9f, 1.3f},
                new float[]{0.0f, 0.5f}, new float[]{0.4f, 2.2f}, tint, new float[]{1f, 1f, 1f},
                1f, 1f, 0.9f);
    }

    private static AuraComponentConfig drift() {
        return new MoteComponent.Config(MoteComponent.Behavior.DRIFT, MoteComponent.Sprite.MOTE, 5f,
                new float[]{1.6f, 2.6f}, new float[]{0.12f, 0.2f}, new float[]{0.25f, 0.45f},
                new float[]{0.5f, 1.0f}, new float[]{0.2f, 1.7f}, MoteComponent.Tint.OUTER, new float[]{1f, 1f, 1f},
                0.55f, 1f, 0f);
    }
}
