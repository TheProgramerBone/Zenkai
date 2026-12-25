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
        BLOOM_INTENSITY("bloom.intensity", 0.85f, false),
        BLOOM_KNEE("bloom.knee", 0.5f, false),
        BLOOM_LIMIT("bloom.limit", 0.9f, false),
        BLOOM_BODY("bloom.body", 0.25f, true),
        EMIT_BODY("emit.body", 0.30f, true),
        EMIT_CORE("emit.core", 0.85f, true),
        EMIT_GLOW("emit.glow", 0.80f, false),
        EMIT_SOFT("emit.soft", 0.40f, false),
        CORE_WHITE_MUL("shell.core_white", 1f, true),
        CORE_ALPHA_MUL("core.alpha", 1f, true),
        CORE_WORLD_ALPHA("core.world_alpha", 0.55f, true),
        HALO_ALPHA_MUL("halo.alpha", 1f, true),
        TRAIL_ALPHA_MUL("trail.alpha", 1f, true),
        BEAM_PULSE("beam.pulse", 1f, true),
        AURA_BLOOM_CORE("aura.bloom_core", 0.70f, false),
        AURA_BLOOM_MASS("aura.bloom_mass", 0.15f, false),
        AURA_BLOOM_SPARKS("aura.bloom_sparks", 1.0f, false),
        // Bloom ANCHO (BloomStyle.WIDE, P4.4 2026-11-27): a calibrar con el usuario.
        // Primera calibración (2026-11-27): con peso 1 por nivel y fuerza 0,55 la cadena sumaba ~5 veces la energía del
        // clásico y lavaba a blanco el centro del escenario p40.
        BLOOM_WIDE_INTENSITY("bloom.wide_intensity", 0.35f, false),
        BLOOM_WIDE_FALLOFF("bloom.wide_falloff", 0.55f, false),
        BLOOM_STREAK("bloom.streak", 0.30f, false),
        BLOOM_STREAK_THRESHOLD("bloom.streak_threshold", 0.45f, false),
        // A/B de las optimizaciones de P4.4 (2026-11-27), medidas en el escenario p40 del banco de VFX.
        DEV_BLOOM_SORT("dev.bloom_sort", 0f, false),
        DEV_BLOOM_LOD("dev.bloom_lod", 0f, false),
        // Encendido con pack desde el 2026-11-27: probado con Complementary en el escenario p40 (resplandor bien ocluido,
        // nada de espaldas). Criterio del usuario: apagar con pack solo lo que falle. 0 = apartarlo con pack (como antes).
        DEV_BLOOM_WITH_PACK("dev.bloom_with_pack", 1f, false),
        // Onda de choque y fotograma de impacto (P4.6/P4.7, 2026-11-27): a calibrar con el usuario.
        // Primera calibración con capturas (2026-11-27): con 0,35/0,06 el anillo apenas ondulaba una franja a 9 bloques.
        FX_SHOCK_STRENGTH("fx.shock_strength", 1.5f, false),
        FX_SHOCK_THICKNESS("fx.shock_thickness", 0.09f, false),
        FX_SHOCK_SECONDS("fx.shock_seconds", 0.6f, false),
        FX_FRAME_CONTRAST("fx.frame_contrast", 1f, false),
        FX_FRAME_COOLDOWN("fx.frame_cooldown", 2f, false),
        FX_LIGHT_GAIN("fx.light_gain", 1.5f, false),
        FX_LIGHT_RADIUS("fx.light_radius", 1f, false),
        FX_LIGHT_FILL("fx.light_fill", 0.5f, false),
        // P4.2 (2026-11-29): viñeta de presencia junto a un poder abrumador (con Ki Sense encendido).
        FX_PRESENCE_MAX("fx.presence_max", 0.35f, false),
        FX_HEAT_STRENGTH("fx.heat_strength", 1f, false),
        FX_HEAT_MAX("fx.heat_max", 0.006f, false),
        FX_HEAT_AURA_POWER("fx.heat_aura_power", 1.8f, false),
        // Humo y polvo propios (P4.9, 2026-11-27): a calibrar con el usuario.
        FX_SMOKE_SIZE("fx.smoke_size", 1f, false),
        FX_SMOKE_LIFE("fx.smoke_life", 1f, false),
        FX_SMOKE_SOFT("fx.smoke_soft", 0.8f, false),
        FX_SMOKE_TEXEL("fx.smoke_texel", 0.0156f, false),
        PX_TEXEL("px.texel", 1f, false),
        PX_ALPHA("px.alpha", 1f, false),
        PX_CORE("px.core", 0.55f, false),
        PX_BLOOM("px.bloom", 0.7f, false),
        FX_SMOKE_EDGE("fx.smoke_edge", 1.0f, false),
        FX_SMOKE_TINT("fx.smoke_tint", 1f, false),
        // Aura (P4.10, 2026-11-27): contorno de silueta compartido, calor pegado al cuerpo, brasas y luz en el suelo.
        FX_OUTLINE_FAR_START("fx.outline_far_start", 20f, false),
        FX_OUTLINE_FAR_END("fx.outline_far_end", 24f, false),
        FX_AURA_HEAT("fx.aura_heat", 1f, false),
        FX_EMBER_RATE("fx.ember_rate", 1f, false),
        FX_AURA_LIGHT_GROUND("fx.aura_light_ground", 1f, false),
        DEV_SIL_FREEZE("dev.sil_freeze", -1f, false),
        DEV_SIL_FIELD_DIV("dev.sil_field_div", 0f, false),
        // P4.11, cuerpo de los haces (maqueta del 2026-11-28, aprobada por el usuario: flujo animado, núcleo fino con más
        // color, borde más limpio y sin la línea dura junto a la cabeza). Solo afectan a formas con eje (haces, hélice);
        // las esferas siguen como estaban. Valores de antes: streak 0,22, swirl/diamonds/hot_wide/tip_fade 0, edge_jag y
        // core_scale 1. Se descartó el alfa en escalones (pixel art): el borde quedaba escalonado y tosco.
        KI_STREAK("ki.streak", 0.25f, true),
        KI_SWIRL("ki.swirl", 0.15f, true),
        KI_FLOW_SPEED("ki.flow_speed", 1f, true),
        KI_DIAMONDS("ki.diamonds", 0f, true),
        KI_DIAMOND_GAP("ki.diamond_gap", 3f, true),
        KI_EDGE_JAG("ki.edge_jag", 0.15f, true),
        KI_HOT_WIDE("ki.hot_wide", 0.7f, true),
        KI_CORE_SCALE("ki.core_scale", 0.65f, true),
        KI_TIP_FADE("ki.tip_fade", 1.2f, true),
        KI_ROOT_FLARE("ki.root_flare", 0.6f, true),
        // Extras de P4.11 aprobados por el usuario (2026-11-28): cabeza de los haces más grande y chorro de chispas hacia
        // atrás, como en los juegos 3D de Dragon Ball. Antes 1 y 0.
        KI_HEAD_SCALE("ki.head_scale", 1.3f, true),
        KI_SPARK_JET("ki.spark_jet", 1f, true),
        // 0 desde P4.11 (2026-11-28): el borde de la envolvente de la bola del origen asomaba por detrás del arranque y de
        // noche dibujaba un arco oscuro «(»; con 0,4 aún se veía. La bola sigue con su cáscara y su núcleo.
        // Lavado de día (2026-11-28, intensidad «fuerte» elegida por el usuario en la maqueta): a pleno día (luz del cielo en la
        // cámara) las capas dejan de sumar luz y TAPAN, y el bloom baja; de noche, bajo techo o en cuevas no cambia nada. Antes
        // 0 los tres: la luz sumada sobre un cielo claro saturaba a blanco la hélice del Makankosappo, las estelas y los haces.
        KI_DAY_COVER("ki.day_cover", 1f, false),
        KI_DAY_BLOOM("ki.day_bloom", 0.8f, false),
        KI_DAY_BODY("ki.day_body", 0.6f, false),
        // P4.13 (2026-11-28): hélice del Makankosappo barrida sobre el camino ENTERO del haz (tubos lisos, elegidos en la maqueta).
        KI_HELIX_PITCH("ki.helix_pitch", 2.2f, true),
        KI_HELIX_TUBE("ki.helix_tube", 0.24f, true),
        KI_HELIX_SPIN("ki.helix_spin", 1.2f, true),
        // 2026-12-01 (Spiral «de luz»): las hebras eran tubos de borde duro. Fracción de encare a partir de la cual un vértice de
        // la hebra va a alfa completo; por debajo se funde hacia la silueta. 0 = borde duro de antes.
        KI_HELIX_SOFT("ki.helix_soft", 0.6f, true),
        KI_ORIGIN_ENVELOPE("ki.origin_envelope", 0f, true),
        // 2026-12-01 (arco de la cabeza del Final Flash y media luna de la bola de carga de los haces): las ESFERAS de una técnica
        // con eje (cabeza, bola del origen, bola de carga) se sombreaban con el fresnel de tubo (V sin su componente a lo largo
        // del eje), pensado para el cuerpo del haz. En una esfera eso deja franjas transparentes donde la normal mira por el eje
        // y la envolvente se leía como un disco con un arco; en la carga el eje ni siquiera era el suyo (el último que fijó otro
        // haz). 0 = esferas como esferas; 1 = como antes, para comparar.
        KI_ROUND_AXIAL("ki.round_axial", 0f, false),
        KI_HEAD_ENVELOPE("ki.head_envelope", 0.7f, true),
        // 2026-12-01 (el «cuadrado transparente» con hueco antes de la cabeza): la envolvente del cuerpo de un haz es un cono que
        // va de `cone` veces la cáscara en las manos al radio de la envolvente de la cabeza. 0 = el tubo recto de antes.
        KI_ENVELOPE_CONE("ki.envelope_cone", 1.15f, true),
        // Cielo y clima de Namek (1c): interruptores por efecto para aislar un problema en vivo. 0 = apagado.
        NAMEK_SKY("namek.sky", 1f, false),
        NAMEK_RAIN("namek.rain", 1f, false),
        NAMEK_FOG("namek.fog", 1f, false),
        NAMEK_WIND("namek.wind", 1f, false),
        KI_MOUTH("ki.mouth", 1f, true),
        KI_ENVELOPE_TIP_FADE("ki.envelope_tip_fade", 0.6f, true);

        public final String key;
        public final float def;
        public final boolean perTechnique;

        /** La ayuda de cada uno está en lang: {@code command.zenkai.vfx.param.<key>}. */
        Param(String key, float def, boolean perTechnique) {
            this.key = key;
            this.def = def;
            this.perTechnique = perTechnique;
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
