package com.hmc.zenkai.client.render_and_model_entities.kivfx;

import com.hmc.zenkai.feature.technique.KiTechniqueType;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * Parámetros de CALIBRACIÓN del VFX de ki ajustables en vivo con {@code /zkvfx} (ver
 * {@link KiVfxTuningCommand}) — pedido del usuario 2026-09-24 para calibrar en UNA sesión en vez
 * de un ciclo recompilar → grabar vídeo → ajustar un número.
 * <p>
 * Solo memoria del cliente: nada se guarda en disco. {@code /zkvfx dump} imprime (y escribe en
 * latest.log) los valores distintos del de fábrica, que es lo que se copia después al código.
 * <p>
 * Cada parámetro es GLOBAL (vale para cualquier técnica) o además admite OVERRIDE POR TÉCNICA. Los
 * {@code MUL} multiplican el valor de la tabla de {@link KiVfxProfile}; el resto son absolutos.
 */
public final class KiVfxTuning {
    private KiVfxTuning() {}

    public enum Param {
        // 0.9 -> 0.85 y emit.body 0.35 -> 0.30 (pasada de arte 2026-09-24): la capa caliente de la
        // rampa ya alimenta bloom y emisión; con los valores de antes el conjunto subía de brillo.
        BLOOM_INTENSITY("bloom.intensity", 0.85f, false, "fuerza del composite del bloom"),
        BLOOM_KNEE("bloom.knee", 0.5f, false, "por debajo, el bloom pasa intacto"),
        BLOOM_LIMIT("bloom.limit", 0.9f, false, "techo al que tiende el bloom"),
        BLOOM_BODY("bloom.body", 0.25f, true, "peso del cuerpo (no núcleo) en la pasada de bloom"),
        EMIT_BODY("emit.body", 0.30f, true, "emisión del cuerpo de la cáscara: 0 tapa, 1 suma luz"),
        EMIT_CORE("emit.core", 0.85f, true, "emisión en la banda de núcleo de la cáscara"),
        EMIT_GLOW("emit.glow", 0.80f, false, "emisión de halo, núcleo explícito y núcleo de estela"),
        EMIT_SOFT("emit.soft", 0.40f, false, "emisión de la capa exterior de estela y rayos"),
        CORE_WHITE_MUL("shell.core_white", 1f, true, "MUL sobre coreWhite (blanqueo del núcleo)"),
        CORE_ALPHA_MUL("core.alpha", 1f, true, "MUL sobre el alfa del núcleo explícito"),
        CORE_WORLD_ALPHA("core.world_alpha", 0.55f, true, "alfa del núcleo explícito en el mundo"),
        HALO_ALPHA_MUL("halo.alpha", 1f, true, "MUL sobre el alfa del halo"),
        TRAIL_ALPHA_MUL("trail.alpha", 1f, true, "MUL sobre el alfa de la estela"),
        BEAM_PULSE("beam.pulse", 1f, true, "MUL sobre el pulso de grosor del haz anclado (0 = quieto)"),
        AURA_BLOOM_CORE("aura.bloom_core", 0.70f, false, "peso del núcleo del aura en el bloom"),
        AURA_BLOOM_MASS("aura.bloom_mass", 0.15f, false, "peso de la masa del aura en el bloom"),
        AURA_BLOOM_SPARKS("aura.bloom_sparks", 1.0f, false, "peso de chispas y rayos del aura en el bloom"),
        // Bloom ANCHO (BloomStyle.WIDE, P4.4 2026-11-27): a calibrar con el usuario.
        // Primera calibración (2026-11-27): con peso 1 por nivel y fuerza 0,55 la cadena sumaba ~5 veces la energía del
        // clásico y lavaba a blanco el centro del escenario p40.
        BLOOM_WIDE_INTENSITY("bloom.wide_intensity", 0.35f, false, "fuerza del bloom ancho (sustituye a bloom.intensity)"),
        BLOOM_WIDE_FALLOFF("bloom.wide_falloff", 0.55f, false, "peso de cada nivel más ancho de la cadena (0..1: más alto, glow más ancho)"),
        BLOOM_STREAK("bloom.streak", 0.30f, false, "fuerza de la estela horizontal del bloom ancho (0 = sin estela)"),
        BLOOM_STREAK_THRESHOLD("bloom.streak_threshold", 0.45f, false, "solo lo más brillante que esto deja estela"),
        // A/B de las optimizaciones de P4.4 (2026-11-27), medidas en el escenario p40 del banco de VFX.
        DEV_BLOOM_SORT("dev.bloom_sort", 0f, false, "1 = el bloom vuelve a ordenar los quads como antes de P4.4 (A/B)"),
        DEV_BLOOM_LOD("dev.bloom_lod", 0f, false, "1 = el bloom usa las mallas de detalle completo como antes de P4.4 (A/B)"),
        // Encendido con pack desde el 2026-11-27: probado con Complementary en el escenario p40 (resplandor bien ocluido,
        // nada de espaldas). Criterio del usuario: apagar con pack solo lo que falle. 0 = apartarlo con pack (como antes).
        DEV_BLOOM_WITH_PACK("dev.bloom_with_pack", 1f, false, "0 = el bloom se aparta con shaderpack (como antes del 2026-11-27)"),
        // Onda de choque y fotograma de impacto (P4.6/P4.7, 2026-11-27): a calibrar con el usuario.
        // Primera calibración con capturas (2026-11-27): con 0,35/0,06 el anillo apenas ondulaba una franja a 9 bloques.
        FX_SHOCK_STRENGTH("fx.shock_strength", 1.5f, false, "fuerza de la distorsión de la onda de choque"),
        FX_SHOCK_THICKNESS("fx.shock_thickness", 0.09f, false, "grosor del anillo, en fracción del alto de pantalla"),
        FX_SHOCK_SECONDS("fx.shock_seconds", 0.6f, false, "duración de la onda de choque en segundos"),
        FX_FRAME_CONTRAST("fx.frame_contrast", 1f, false, "contraste del fotograma de impacto (más alto, menos gris)"),
        FX_FRAME_COOLDOWN("fx.frame_cooldown", 2f, false, "segundos mínimos entre dos fotogramas de impacto"),
        FX_LIGHT_GAIN("fx.light_gain", 1.5f, false, "luz del ki sobre el mundo (P4.8): cuánto aclara la escena"),
        FX_LIGHT_RADIUS("fx.light_radius", 1f, false, "luz del ki: multiplicador del alcance de cada fuente"),
        FX_LIGHT_FILL("fx.light_fill", 0.5f, false, "luz del ki: tinte en mezcla pantalla (fuerte en lo oscuro, suave en lo claro)"),
        FX_HEAT_STRENGTH("fx.heat_strength", 1f, false, "refracción y calor (P4.5): fuerza del desplazamiento"),
        FX_HEAT_MAX("fx.heat_max", 0.006f, false, "refracción: desplazamiento máximo en fracción de pantalla (tope)"),
        FX_HEAT_AURA_POWER("fx.heat_aura_power", 1.8f, false, "refracción: poder del aura (powerF) desde el que calienta"),
        // Humo y polvo propios (P4.9, 2026-11-27): a calibrar con el usuario.
        FX_SMOKE_SIZE("fx.smoke_size", 1f, false, "humo/polvo: multiplicador del tamaño de cada nube"),
        FX_SMOKE_LIFE("fx.smoke_life", 1f, false, "humo/polvo: multiplicador de la vida de cada nube"),
        FX_SMOKE_SOFT("fx.smoke_soft", 0.8f, false, "humo/polvo: bloques de fundido contra la geometría (0 = corte duro)"),
        FX_SMOKE_TEXEL("fx.smoke_texel", 0.125f, false, "humo/polvo: lado de cada píxel en bloques (0,125 = dos texels de bloque)"),
        FX_SMOKE_EDGE("fx.smoke_edge", 0.6f, false, "humo/polvo: brillo del borde (1 = sin borde oscuro)"),
        FX_SMOKE_TINT("fx.smoke_tint", 1f, false, "humo/polvo: fuerza del tinte de la luz del ki cercano"),
        // Aura (P4.10, 2026-11-27): contorno de silueta compartido, calor pegado al cuerpo, brasas y luz en el suelo.
        FX_OUTLINE_FAR_START("fx.outline_far_start", 20f, false, "contorno de silueta: bloques desde los que se funde (con fx.aura_outline_lod)"),
        FX_OUTLINE_FAR_END("fx.outline_far_end", 24f, false, "contorno de silueta: bloques desde los que no se dibuja ni se captura"),
        FX_AURA_HEAT("fx.aura_heat", 1f, false, "calor pegado a la silueta del aura: fuerza del temblor (0 = nada)"),
        FX_EMBER_RATE("fx.ember_rate", 1f, false, "brasas y ceniza del aura: multiplicador de la tasa"),
        FX_AURA_LIGHT_GROUND("fx.aura_light_ground", 1f, false, "luz del aura: refuerzo sobre el suelo al cargar pisándolo"),
        DEV_SIL_FREEZE("dev.sil_freeze", -1f, false, "segundo fijo del reloj del contorno para capturas A/B (< 0 = reloj normal)"),
        DEV_SIL_FIELD_DIV("dev.sil_field_div", 0f, false, "fuerza el divisor del campo de silueta (2, 3, 4; 0 = automático por FPS)");

        public final String key;
        public final float def;
        public final boolean perTechnique;
        public final String help;

        Param(String key, float def, boolean perTechnique, String help) {
            this.key = key;
            this.def = def;
            this.perTechnique = perTechnique;
            this.help = help;
        }

        @Nullable
        public static Param byKey(String key) {
            for (Param p : values()) if (p.key.equalsIgnoreCase(key)) return p;
            return null;
        }
    }

    private static final float[] GLOBAL = new float[Param.values().length];
    private static final Map<KiTechniqueType, Map<Param, Float>> OVERRIDES = new EnumMap<>(KiTechniqueType.class);

    static { resetAll(); }

    /** Valor efectivo para {@code type} (override si lo hay, si no el global). {@code type} null
     *  = solo el global. */
    public static float get(Param p, @Nullable KiTechniqueType type) {
        if (type != null && p.perTechnique) {
            Map<Param, Float> m = OVERRIDES.get(type);
            if (m != null) {
                Float v = m.get(p);
                if (v != null) return v;
            }
        }
        return GLOBAL[p.ordinal()];
    }

    /** Atajo para el caso habitual: el tipo sale del perfil que ya tiene el renderer. */
    public static float get(Param p, KiVfxProfile profile) {
        return get(p, KiVfxProfile.typeOf(profile));
    }

    public static void setGlobal(Param p, float v) { GLOBAL[p.ordinal()] = v; }

    public static void setFor(KiTechniqueType type, Param p, float v) {
        OVERRIDES.computeIfAbsent(type, k -> new EnumMap<>(Param.class)).put(p, v);
    }

    public static void resetAll() {
        for (Param p : Param.values()) GLOBAL[p.ordinal()] = p.def;
        OVERRIDES.clear();
    }

    public static void reset(KiTechniqueType type) { OVERRIDES.remove(type); }

    /** Líneas {@code clave = valor} de lo que difiere de fábrica — lo que hay que pasar al código. */
    public static String dump() {
        StringBuilder sb = new StringBuilder();
        for (Param p : Param.values()) {
            float v = GLOBAL[p.ordinal()];
            if (v != p.def) sb.append(String.format(Locale.ROOT, "%s = %.3f (fábrica %.3f)%n", p.key, v, p.def));
        }
        for (Map.Entry<KiTechniqueType, Map<Param, Float>> e : OVERRIDES.entrySet()) {
            for (Map.Entry<Param, Float> o : e.getValue().entrySet()) {
                sb.append(String.format(Locale.ROOT, "%s[%s] = %.3f%n",
                        o.getKey().key, e.getKey().name().toLowerCase(Locale.ROOT), o.getValue()));
            }
        }
        return sb.length() == 0 ? "(todo en valores de fábrica)" : sb.toString().trim();
    }
}
