package com.hmc.zenkai.client.aura.silhouette;

import com.google.gson.JsonObject;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.compose.component.AuraComponentTypes;
import com.hmc.zenkai.client.aura.compose.component.TintSpec;
import com.hmc.zenkai.client.aura.flame.AuraFlameColors;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxColors;
import com.hmc.zenkai.feature.aura.AuraColors;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;

import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Contorno de llama sobre la SILUETA real del jugador (el "humo" del Legendario/Ikari, 2026-10-26,
 * referencia del usuario {@code aura vfx/smoke.png}): lenguas finas que lamen hacia arriba pegadas al
 * borde del cuerpo, del pelo y de lo que lleve encima. Bloque {@code "silhouette"} de un estilo de aura
 * ({@code assets/<ns>/zenkai_aura_styles/<aura_type>.json}); se ve SIEMPRE que el jugador esté en esa
 * forma, con o sin el aura encendida.
 * <p>
 * Colores: fijos ({@code "#RRGGBB"}, el Legendario: decisión del usuario) o los del AURA REAL del
 * jugador ({@code "inner"}, {@code "outer"}, {@code "hot"}), para estilos que comparten varias formas de
 * colores distintos (el de {@code god}: Humano blanco, Arcosiano morado, Majin rosa...). Desde el
 * 2026-10-26 es también el contorno de las formas que antes lo llevaban sobre las cajas de la pose
 * (familias divine y electric_flame, Beast forzando).
 *
 * @param inner     color de la banda pegada al cuerpo (la más clara).
 * @param outer     color de las lenguas de fuera.
 * @param thickness multiplicador del grosor del contorno (1 = el de la referencia).
 * @param reach     multiplicador del largo de las lenguas.
 * @param speed     multiplicador de la velocidad a la que suben.
 * @param alpha     opacidad general.
 * @param whileCharging {@code "while_charging": true} = MOMENTÁNEO (formas divinas, pedido del usuario
 *                  2026-10-26): aparece poco a poco al cargar ki, transformarse o en turbo
 *                  (AuraClientState.isAuraActive) y se desvanece poco a poco al soltar. false = siempre
 *                  que esté en la forma (Legendarios, SSJ2/SSJ3, Beast forzando).
 * @param outline   {@code "outline": false} = SIN contorno de humo (P4.10): el bloque solo aporta calor o brasas. Así
 *                  Beast, SSJ4 y Oozaru ganan brasas sin cambiar su look aprobado.
 * @param mid       con {@code "far"}: HALO LISO, un degradado continuo (inner pegada, mid, outer, far la más alejada) en vez de lenguas en dos bandas.
 * @param far       ver {@code mid}.
 * @param idle      fracción del grosor y del largo SIN cargar (1 = siempre igual): el Ultra Instinto es un filo fino
 *                  parado y una llama entera al cargar.
 * @param heat      {@code "heat"} 0..1 (P4.10): temblor del aire pegado a la silueta mientras el aura está encendida
 *                  ({@code PostFx.distortAfterBloom}, campo del contorno). 0 = solo el de las auras fuertes por poder.
 * @param embers    sub-bloque {@code "embers"} (P4.10): brasas y ceniza que suben del cuerpo ({@code KiSmoke}); null = sin.
 */
public record SilhouetteFlameSpec(TintSpec inner, TintSpec outer, float thickness, float reach, float speed, float alpha,
                                  boolean whileCharging, boolean outline, float heat, @Nullable Embers embers,
                                  @Nullable TintSpec mid, @Nullable TintSpec far, float idle) {

    private static final Set<String> KEYS = Set.of("inner", "outer", "thickness", "reach", "speed", "alpha", "while_charging",
            "outline", "heat", "embers", "mid", "far", "idle");

    /**
     * Brasas y ceniza ascendentes (P4.10). Nacen dentro de la caja del cuerpo, nunca por encima de la cabeza (así no tapan la
     * placa del nombre ni el halo del Otherworld: trampa ya pagada con el humo de la silueta).
     *
     * @param rate   brasas por segundo con el aura encendida (×{@code fx.quality} y {@code fx.ember_rate}).
     * @param color  color de las brasas ({@code hot}, {@code outer}, {@code inner} o {@code #RRGGBB}).
     * @param size   medio lado en bloques de cada brasa.
     * @param life   segundos de vida (±30 %).
     * @param rise   velocidad de subida (bloques/s).
     * @param ash    fracción de copos de CENIZA (gris oscuro, no emisivos) sobre el total.
     * @param spread cuánto se abren hacia los lados al nacer (bloques fuera de la caja del cuerpo).
     * @param idle   fracción de la tasa sin cargar (formas con contorno siempre visible: Legendario); 0 = solo con el aura.
     * @param ashColor color de la ceniza ({@code "ash_color"}; gris oscuro por defecto). Ultra Ego la lleva morada (el polvo
     *               del Hakai) y Kid Buu blanca (su vapor).
     * @param burst  brasas de la RÁFAGA al transformarse ({@code TransformFx}); 0 = sin ráfaga. Solo las formas violentas
     *               (Legendario, Beast, Oozaru, Súper Oozaru, Ultra Ego): una transformación tranquila como UI no revienta nada.
     */
    public record Embers(TintSpec color, float rate, float size, float life, float rise, float ash, float spread, float idle,
                         TintSpec ashColor, int burst) {
        private static final Set<String> KEYS = Set.of("color", "rate", "size", "life", "rise", "ash", "spread", "idle",
                "ash_color", "burst");

        static Embers parse(String type, JsonObject o) {
            String unknown = AuraComponentTypes.unknownKeys(o, KEYS);
            if (unknown != null) Zenkai.LOGGER.warn("[Zenkai] Estilo de aura {}: claves de silhouette.embers desconocidas: {}", type, unknown);
            return new Embers(
                    TintSpec.parse(AuraComponentTypes.s(o, "color", "hot")),
                    Mth.clamp(AuraComponentTypes.f(o, "rate", 10f), 0f, 120f),
                    Mth.clamp(AuraComponentTypes.f(o, "size", 0.06f), 0.02f, 0.5f),
                    Mth.clamp(AuraComponentTypes.f(o, "life", 1.4f), 0.2f, 6f),
                    Mth.clamp(AuraComponentTypes.f(o, "rise", 1.2f), 0f, 8f),
                    Mth.clamp(AuraComponentTypes.f(o, "ash", 0.3f), 0f, 1f),
                    Mth.clamp(AuraComponentTypes.f(o, "spread", 0.25f), 0f, 3f),
                    Mth.clamp(AuraComponentTypes.f(o, "idle", 0f), 0f, 1f),
                    TintSpec.parse(AuraComponentTypes.s(o, "ash_color", "#34302D")),
                    Math.round(Mth.clamp(AuraComponentTypes.f(o, "burst", 0f), 0f, 200f)));
        }
    }

    public static SilhouetteFlameSpec parse(String type, JsonObject o) {
        String unknown = AuraComponentTypes.unknownKeys(o, KEYS);
        if (unknown != null) Zenkai.LOGGER.warn("[Zenkai] Estilo de aura {}: claves de silhouette desconocidas: {}", type, unknown);
        return new SilhouetteFlameSpec(
                TintSpec.parse(AuraComponentTypes.s(o, "inner", "hot")),
                TintSpec.parse(AuraComponentTypes.s(o, "outer", "outer")),
                Mth.clamp(AuraComponentTypes.f(o, "thickness", 1f), 0.05f, 4f),
                Mth.clamp(AuraComponentTypes.f(o, "reach", 1f), 0f, 4f),
                Mth.clamp(AuraComponentTypes.f(o, "speed", 1f), 0f, 5f),
                Mth.clamp(AuraComponentTypes.f(o, "alpha", 0.95f), 0f, 1f),
                o.has("while_charging") && o.get("while_charging").getAsBoolean(),
                !o.has("outline") || o.get("outline").getAsBoolean(),
                Mth.clamp(AuraComponentTypes.f(o, "heat", 0f), 0f, 1f),
                o.has("embers") && o.get("embers").isJsonObject() ? Embers.parse(type, o.getAsJsonObject("embers")) : null,
                o.has("mid") ? TintSpec.parse(o.get("mid").getAsString()) : null,
                o.has("far") ? TintSpec.parse(o.get("far").getAsString()) : null,
                Mth.clamp(AuraComponentTypes.f(o, "idle", 1f), 0f, 1f));
    }

    /** {inner, outer} ya resueltos para este jugador: mismas capas y saturación que el aura compuesta
     *  (AuraComposer), así el humo sale del color que tendría su aura. */
    public float[][] colors(Player p) {
        AuraColors.Layers layers = AuraColors.resolveLayers(p);
        float[] in = AuraFlameColors.saturated(layers.inner());
        float[] out = AuraFlameColors.saturated(layers.hasOuter() ? layers.outer() : layers.inner());
        float[] hot = KiVfxColors.derivedHot(out[0], out[1], out[2]);
        return new float[][]{inner.of(in, out, hot), outer.of(in, out, hot)};
    }

    /** Un color del estilo ({@code hot}/{@code outer}/{@code inner}/fijo) resuelto con el aura real del jugador. */
    public static float[] resolve(TintSpec t, Player p) {
        AuraColors.Layers layers = AuraColors.resolveLayers(p);
        float[] in = AuraFlameColors.saturated(layers.inner());
        float[] out = AuraFlameColors.saturated(layers.hasOuter() ? layers.outer() : layers.inner());
        return t.of(in, out, KiVfxColors.derivedHot(out[0], out[1], out[2]));
    }
}
