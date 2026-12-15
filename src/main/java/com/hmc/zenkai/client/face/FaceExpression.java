package com.hmc.zenkai.client.face;

import com.hmc.zenkai.client.aura.AuraClock;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.face.FaceCatalog;
import com.hmc.zenkai.feature.race.face.FaceCategory;
import com.hmc.zenkai.feature.race.face.FaceLayer;
import com.hmc.zenkai.feature.race.face.FacePartDef;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Expresiones de la cara, calculadas en el CLIENTE desde la entidad, sin red propia (parpadeo, daño, cansancio, sueño,
 * muerte, transformación, aturdimiento, Kaioken y disparo de haz). Cómo funciona: {@code .claude/docs/jugador/customizacion-cara.md},
 * «Expresiones y variants». El único punto que las consume es {@code FaceOverlayGeoLayer}, que pide {@link #current} y luego
 * {@link #layersFor} por categoría.
 *
 * OJOS y BOCA tienen su propia expresión (así el parpadeo no apaga la boca de dolor ni al revés):
 * <ul>
 *   <li>OJOS (la de arriba manda): DEAD &gt; SLEEP &gt; HURT &gt; STUNNED &gt; BLINK &gt; TIRED &gt; NEUTRAL.</li>
 *   <li>BOCA: DEAD &gt; HURT &gt; CHARGING &gt; SHOUT &gt; STUNNED &gt; STRAIN &gt; TIRED &gt; NEUTRAL (dormir no toca la boca).</li>
 * </ul>
 * QUÉ SE PINTA. Cada rasgo puede traer su propia variante ({@code "variants": {"blink": [...]}} en su JSON, ver
 * {@link FacePartDef#variant}); sin ella se usa la capa GENÉRICA de {@code textures/customization/face/expression/}
 * ({@code tools/gen_face_expressions.py}, aprobadas el 2026-12-11 tras la auditoría de expresiones) o un rasgo del catálogo:
 * <ul>
 *   <li>Ojos BLINK/SLEEP → ojo cerrado (blink propio o {@code eyes/closed}) más las cejas del elegido.</li>
 *   <li>Ojos HURT → ojos apretados {@code ><} ({@code hurt_eyes}) más las cejas del elegido. Antes usaba el parpadeo y el
 *       dolor se leía igual que parpadear o dormir.</li>
 *   <li>Ojos TIRED → el ojo ELEGIDO con un párpado encima ({@code tired_lid}). Antes se cambiaba entero por
 *       {@code eyes/sleepy}: el jugador perdía su ojo y en Namek salía un ojo que esa raza tiene vetado.</li>
 *   <li>Ojos DEAD → el ojo elegido SIN iris (en blanco), para que no se confunda con dormir.</li>
 *   <li>Ojos STUNNED → en blanco con las pupilas perdidas ({@code stun_eyes}) más las cejas del elegido.</li>
 *   <li>Boca HURT y STRAIN (Kaioken) → dientes apretados ({@code grit}); CHARGING (transformándose) → {@code mouth/yell};
 *       SHOUT (soltando un haz, choque de haces) → {@code mouth/shout}, distinto del grito de transformarse;
 *       STUNNED → {@code mouth/wavy}; TIRED → jadeo ({@code pant}); DEAD → boca entreabierta ({@code dead_mouth}).</li>
 * </ul>
 * Claves de variante: {@code blink}, {@code hurt}, {@code tired}, {@code charge}, {@code dead}, {@code stun},
 * {@code strain}, {@code shout}.
 *
 * PARPADEO: el reloj es el del cliente ({@link AuraClock}), el momento sale de un hash del id de la entidad y del
 * ciclo (100 ticks = 5 s; el parpadeo cae en un punto distinto de cada ciclo y cierra 4 ticks), así que dos jugadores
 * no parpadean a la vez.
 */
public final class FaceExpression {
    private FaceExpression() {}

    public enum Expression { NEUTRAL, TIRED, CHARGING, BLINK, HURT, SLEEP, DEAD, STUNNED, STRAIN, SHOUT }

    /** Expresión de los ojos y de la boca en este fotograma. */
    public record State(Expression eyes, Expression mouth) {
        public static final State NEUTRAL = new State(Expression.NEUTRAL, Expression.NEUTRAL);
    }

    private static final int CYCLE = 100, BLINK_TICKS = 4, MIN_START = 20, SPREAD = 70;
    /** Por debajo de esta fracción de estamina la cara se ve cansada (solo hay dato fiable del jugador local). */
    private static final float TIRED_BELOW = 0.15f;

    private static final ResourceLocation EYES_CLOSED = ResourceLocation.fromNamespaceAndPath("zenkai", "eyes/closed");
    private static final ResourceLocation MOUTH_YELL = ResourceLocation.fromNamespaceAndPath("zenkai", "mouth/yell");
    private static final ResourceLocation MOUTH_SHOUT = ResourceLocation.fromNamespaceAndPath("zenkai", "mouth/shout");
    private static final ResourceLocation MOUTH_WAVY = ResourceLocation.fromNamespaceAndPath("zenkai", "mouth/wavy");

    // Capas genéricas (tools/gen_face_expressions.py). No son rasgos del catálogo: no salen en la pantalla de Apariencia.
    private static final List<FaceLayer> HURT_EYES = List.of(layer("hurt_eyes/stroke", FaceLayer.Color.HAIR));
    private static final List<FaceLayer> TIRED_LID = List.of(layer("tired_lid/skin", FaceLayer.Color.SKIN),
            layer("tired_lid/stroke", FaceLayer.Color.HAIR));
    private static final List<FaceLayer> STUN_EYES = List.of(layer("stun_eyes/white", FaceLayer.Color.NONE),
            layer("stun_eyes/pupil", FaceLayer.Color.NONE));
    private static final List<FaceLayer> GRIT = List.of(layer("grit/skin", FaceLayer.Color.SKIN),
            layer("grit/teeth", FaceLayer.Color.NONE));
    private static final List<FaceLayer> PANT = List.of(layer("pant/skin", FaceLayer.Color.SKIN),
            layer("pant/interior", FaceLayer.Color.NONE));
    private static final List<FaceLayer> DEAD_MOUTH = List.of(layer("dead_mouth/skin", FaceLayer.Color.SKIN),
            layer("dead_mouth/interior", FaceLayer.Color.NONE));

    private static FaceLayer layer(String path, FaceLayer.Color color) {
        return new FaceLayer(ResourceLocation.fromNamespaceAndPath("zenkai",
                "textures/customization/face/expression/" + path + ".png"), color, 0);
    }

    public static State current(Player p, float partialTick) {
        boolean dead = p.isDeadOrDying(), sleep = p.isSleeping(), hurt = pain(p);
        boolean tired = tired(p), stunned = stunned(p);
        // Forma hacia la que se transforma (carga o escena larga): el Ultra Instinto no grita (transform_face, ver FormDef).
        com.hmc.zenkai.feature.forms.FormDef target = transformTarget(p);
        boolean calm = target != null && target.calmTransformFace();
        boolean eyesShut = target != null && target.closesEyesWhileTransforming() || concentrating(p);
        Expression eyes = dead ? Expression.DEAD : sleep ? Expression.SLEEP : hurt ? Expression.HURT
                : stunned ? Expression.STUNNED
                : eyesShut || blinking(p, partialTick) ? Expression.BLINK : tired ? Expression.TIRED : Expression.NEUTRAL;
        Expression mouth = dead ? Expression.DEAD : sleep ? Expression.NEUTRAL : hurt ? Expression.HURT
                : charging(p) && !calm ? Expression.CHARGING
                : shouting(p) ? Expression.SHOUT
                : stunned ? Expression.STUNNED
                : kaioken(p) ? Expression.STRAIN
                : tired ? Expression.TIRED : Expression.NEUTRAL;
        return new State(eyes, mouth);
    }

    /**
     * ¿Cierra los ojos por transformarse hacia una forma serena (UI Señal)? FaceOverlayGeoLayer lo respeta aunque la mezcla de colores
     * del cambio de forma congele el resto de expresiones de los ojos: sin esto la escena los dejaba abiertos (capturas 2026-11-13).
     */
    public static boolean eyesShutForTransform(Player p) {
        com.hmc.zenkai.feature.forms.FormDef target = transformTarget(p);
        return !p.isDeadOrDying() && (target != null && target.closesEyesWhileTransforming() || concentrating(p));
    }

    /** Concentrado en el Sentir Ki: ojos cerrados. El propio jugador no espera a que la marca vuelva del servidor. */
    private static boolean concentrating(Player p) {
        if (p == net.minecraft.client.Minecraft.getInstance().player
                && com.hmc.zenkai.client.overlay.SenseKiClientState.focusing()) return true;
        return p.level().getGameTime() < PlayerStatsAttachment.get(p).flags().getSenseFocusUntil();
    }

    /**
     * Forma de destino de la transformación en curso: la de la carga ({@code getHoldTargetForm}) o, si no hay carga, la de la
     * escena larga que aún dura (la del Oozaru llega sin carga y la escena sigue tras el cambio). null = no se está transformando.
     */
    private static com.hmc.zenkai.feature.forms.FormDef transformTarget(Player p) {
        var att = p.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get());
        ResourceLocation id = att.getHoldTargetForm();
        if (id == null) id = com.hmc.zenkai.client.longtransform.LongTransformScene.activeForm(p.getId());
        return com.hmc.zenkai.feature.forms.FormDef.get(id);
    }

    /** Cuántos ticks se queda la cara de dolor tras un golpe fuerte. */
    private static final int PAIN_TICKS = 14;

    /** Por jugador: {vida del último muestreo, tick de cliente hasta el que dura el dolor, último tick muestreado}. */
    private static final java.util.Map<Integer, float[]> PAIN = new java.util.HashMap<>();

    /**
     * Dolor SOLO si UN golpe quita al menos {@code face.pain_threshold_percent} de la vida máxima (15 % por defecto):
     * con 1 de daño sobre 20 de vida no hay cara de dolor. El cliente no ve el daño de un golpe, solo la vida que se
     * sincroniza, así que se mide la CAÍDA de vida entre dos ticks consecutivos del cliente (curar no cuenta). Se muestrea
     * una vez por tick de cliente aunque se pida varias veces por fotograma.
     */
    private static boolean pain(Player p) {
        long now = AuraClock.ticks();
        float health = p.getHealth(), max = Math.max(1f, p.getMaxHealth());
        float[] s = PAIN.get(p.getId());
        if (s == null) {
            PAIN.put(p.getId(), new float[]{health, 0f, now});
            return false;
        }
        if ((long) s[2] != now) {
            float drop = s[0] - health;
            float threshold = com.hmc.zenkai.config.ClientConfig.facePainThresholdPercent() / 100f;
            if (drop > 0f && drop >= max * threshold) s[1] = now + PAIN_TICKS;
            s[0] = health;
            s[2] = now;
        }
        return now < (long) s[1];
    }

    /** Vacía el estado por jugador (salir del mundo). */
    public static void clear() { PAIN.clear(); }

    /**
     * La «cara de carga» ahora es el GRITO de la transformación (boca abierta): la de cargar ki con boca decidida no
     * convenció (2026-11-01). Cargar ki sin transformarse ya no cambia la cara.
     */
    private static boolean charging(Player p) {
        return p.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).isTransforming();
    }

    /** Aturdido y a la vista (StunClientState: llega a quien lo ve y al propio jugador; el oculto no cambia la cara). */
    private static boolean stunned(Player p) {
        return com.hmc.zenkai.client.combat.StunClientState.showsStun(p.getId());
    }

    /** Kaioken encendido (estado de la forma, sincronizado a los demás como el aura roja): dientes apretados. */
    private static boolean kaioken(Player p) {
        return p.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).getKaioken().isOn();
    }

    /**
     * Soltando un haz o en choque de haces (ActionStateClient, que llega a los demás): grito corto con {@code mouth/shout}.
     * Cargar la técnica no grita: como con cargar ki, el usuario no quiso cara de carga (2026-11-01).
     */
    private static boolean shouting(Player p) {
        var st = com.hmc.zenkai.client.action.ActionStateClient.of(p.getId());
        return st.inClash() || (st.type() == com.hmc.zenkai.feature.action.ActionType.KI_TECHNIQUE
                && st.phase() == com.hmc.zenkai.feature.action.ActionPhase.RELEASING);
    }

    private static boolean blinking(Player p, float partialTick) {
        // Desfase por jugador para que no coincidan los ciclos de dos jugadores con ids cercanos.
        long t = AuraClock.ticks() + (p.getId() * 37L & 0x7F);
        long cycle = Math.floorDiv(t, (long) CYCLE);
        float within = (int) Math.floorMod(t, (long) CYCLE) + partialTick;
        int start = MIN_START + Math.floorMod(hash(p.getId(), cycle), SPREAD);
        return within >= start && within < start + BLINK_TICKS;
    }

    private static boolean tired(Player p) {
        PlayerStatsAttachment st = PlayerStatsAttachment.get(p);
        int max = st.getStaminaMax();
        return max > 0 && st.getStamina() < max * TIRED_BELOW;
    }

    /**
     * Capas con que se pinta {@code part} (de la categoría dada) bajo esta expresión. Las normales de la raza si la
     * expresión no cambia esa categoría o si el rasgo ya ES lo que la expresión pondría (ojo ya cerrado, etc.).
     */
    public static List<FaceLayer> layersFor(State state, FaceCategory category, FacePartDef part, Race race) {
        List<FaceLayer> normal = part.layersFor(race);
        if (category == FaceCategory.EYES) {
            return switch (state.eyes()) {
                case TIRED -> tiredEyes(part, normal);
                case BLINK, SLEEP -> eyes(part, race, "blink", EYES_CLOSED, normal);
                case HURT -> overEyes(part, "hurt", HURT_EYES, normal);
                case STUNNED -> overEyes(part, "stun", STUN_EYES, normal);
                case DEAD -> deadEyes(part, normal);
                case CHARGING -> eyes(part, race, "charge", null, normal);
                default -> normal;
            };
        }
        if (category == FaceCategory.MOUTH) {
            return switch (state.mouth()) {
                case HURT -> mouth(part, "hurt", GRIT, normal);
                case STRAIN -> mouth(part, "strain", GRIT, normal);
                case TIRED -> mouth(part, "tired", PANT, normal);
                case DEAD -> mouth(part, "dead", DEAD_MOUTH, normal);
                case CHARGING -> mouth(part, race, "charge", MOUTH_YELL, normal);
                case SHOUT -> mouth(part, race, "shout", MOUTH_SHOUT, normal);
                case STUNNED -> mouth(part, race, "stun", MOUTH_WAVY, normal);
                default -> normal;
            };
        }
        return normal;
    }

    /** Ojo cerrado (parpadeo, sueño): variante propia del rasgo o el genérico {@code eyes/closed}, con las cejas del elegido. */
    private static List<FaceLayer> eyes(FacePartDef part, Race race, String variant, ResourceLocation fallback,
                                        List<FaceLayer> normal) {
        if (part.id().equals(fallback) || part.id().equals(EYES_CLOSED)) return normal;
        List<FaceLayer> own = part.variant(variant);
        boolean keepsOwn = "charge".equals(variant);
        List<FaceLayer> out = new ArrayList<>();
        // El trazo de ceja del ojo elegido no baja con el párpado.
        if (!keepsOwn) for (FaceLayer l : normal) if (l.eyebrow()) out.add(l);
        if (own != null) {
            out.addAll(own);
            return out;
        }
        if (fallback == null) return normal;
        FacePartDef generic = FaceCatalog.get(fallback);
        if (generic == null) return normal;
        out.addAll(generic.layersFor(race));
        return out;
    }

    /** Ojos que SUSTITUYEN al elegido (dolor, aturdido): variante propia o capas genéricas, conservando sus cejas. */
    private static List<FaceLayer> overEyes(FacePartDef part, String variant, List<FaceLayer> generic, List<FaceLayer> normal) {
        List<FaceLayer> out = new ArrayList<>();
        for (FaceLayer l : normal) if (l.eyebrow()) out.add(l);
        List<FaceLayer> own = part.variant(variant);
        out.addAll(own != null ? own : generic);
        return out;
    }

    /** Cansancio: variante propia del rasgo (sustituye) o el ojo ELEGIDO con el párpado genérico encima. */
    private static List<FaceLayer> tiredEyes(FacePartDef part, List<FaceLayer> normal) {
        List<FaceLayer> own = part.variant("tired");
        if (own != null) return own;
        if (part.id().equals(EYES_CLOSED)) return normal;
        List<FaceLayer> out = new ArrayList<>(normal);
        out.addAll(TIRED_LID);
        return out;
    }

    /** Muerto: variante propia o el ojo elegido sin iris (en blanco). */
    private static List<FaceLayer> deadEyes(FacePartDef part, List<FaceLayer> normal) {
        List<FaceLayer> own = part.variant("dead");
        if (own != null) return own;
        List<FaceLayer> out = new ArrayList<>();
        for (FaceLayer l : normal) {
            FaceLayer.Color c = l.color();
            if (c != FaceLayer.Color.EYE && c != FaceLayer.Color.EYE_LEFT && c != FaceLayer.Color.EYE_RIGHT) out.add(l);
        }
        return out;
    }

    /** Boca con capas genéricas de expression/. */
    private static List<FaceLayer> mouth(FacePartDef part, String variant, List<FaceLayer> generic, List<FaceLayer> normal) {
        List<FaceLayer> own = part.variant(variant);
        return own != null ? own : generic;
    }

    /** Boca con un rasgo del catálogo como genérico (yell, shout, wavy). */
    private static List<FaceLayer> mouth(FacePartDef part, Race race, String variant, ResourceLocation fallback,
                                         List<FaceLayer> normal) {
        if (part.id().equals(fallback)) return normal;
        List<FaceLayer> own = part.variant(variant);
        if (own != null) return own;
        FacePartDef generic = FaceCatalog.get(fallback);
        return generic == null ? normal : generic.layersFor(race);
    }

    private static int hash(int id, long cycle) {
        long h = id * 0x9E3779B97F4A7C15L + cycle * 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 31);
        h *= 0x94D049BB133111EBL;
        h ^= (h >>> 29);
        return (int) (h & 0x7FFFFFFF);
    }
}
