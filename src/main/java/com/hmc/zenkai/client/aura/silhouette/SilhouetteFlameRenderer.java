package com.hmc.zenkai.client.aura.silhouette;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.AuraClientState;
import com.hmc.zenkai.client.aura.compose.AuraStyleManager;
import com.hmc.zenkai.client.fx.FxTargets;
import com.hmc.zenkai.client.fx.GpuProfiler;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.mastery.MasteryEffects;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.io.File;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * CONTORNO DE LLAMA SOBRE LA SILUETA (el "humo" del Legendario/Ikari, 2026-10-26; referencias del usuario
 * {@code aura vfx/smoke.png} y los dos vídeos de esa carpeta): lenguas finas que lamen hacia arriba pegadas
 * al borde REAL del jugador (cuerpo, pelo, ítems, armas a la espalda). Idea vista en el contorno de
 * villanos de DragonMine Z 2.2 (máscara de pantalla + campo + lenguas); código y shaders propios (DMZ es
 * GPLv3).
 * <p>
 * Por frame:
 * <ol>
 *   <li><b>Máscara</b>: entre el Pre y el Post de un jugador cuya forma lleva {@code "silhouette"} en su
 *       estilo se vacían los lotes de render y se compara el depth de la escena de antes y de después:
 *       los píxeles que se ACERCARON a la cámara son los que pintó, y se marcan en {@code mask} con un
 *       color plano = su ranura (canal R). La oclusión sale sola: lo que tapa un bloque no cambia.</li>
 *   <li><b>Campo</b>: por ranura, la cobertura de su máscara promediada en un radio = grosor del contorno
 *       (media resolución). Fuera del cuerpo vale 0 lejos y sube al acercarse al borde.</li>
 *   <li><b>Llama</b>: pasada sobre el principal; el campo se lee desplazado hacia ABAJO una distancia que marca un ruido que
 *       sube, así el borde saca lenguas hacia arriba. Bandas duras (interior clara, exterior del color de fuera), como el resto
 *       del aura.</li>
 * </ol>
 * Se ve siempre que el jugador esté en la forma (con o sin aura), nunca en primera persona propia.
 * Con un shaderpack (Iris/Oculus) la captura funciona igual (medido con Complementary: Iris escribe el
 * depth de las entidades en el del principal), pero la llama se compone en AFTER_LEVEL: en
 * AFTER_ENTITIES la pisaba el compuesto del pack y no se veía nada (2026-10-26).
 * <p>
 * <b>P4.10 (2026-11-27): menos coste con el mismo dibujo.</b> Medido en el banco de VFX (escenario {@code p410}: 6 jugadores con
 * contorno): hasta aquí cada ranura copiaba el depth y marcaba la máscara a pantalla completa, y luego calculaba SU campo y
 * SU llama a pantalla completa (~0,33 ms la captura de 6 y ~0,28 ms de composición por jugador, el coste crecía con N aunque
 * los jugadores ocupasen un rincón). Ahora:
 * <ul>
 *   <li>cada pasada de captura cubre solo el RECTÁNGULO de pantalla del jugador ({@link FxTargets#rectQuad}): la caja del
 *       cuerpo con holgura para el pelo y las armas, más el largo de las lenguas;</li>
 *   <li>UN campo compartido por los N (B = ranura dueña del texel, A = calor) y UNA llama, con los parámetros de cada ranura en
 *       una textura de datos ({@link #SLOT_TEXELS} texels por fila), recortados a la unión de los rectángulos;</li>
 *   <li>con {@code fx.aura_outline_lod}: el contorno se funde entre {@code fx.outline_far_start} y {@code fx.outline_far_end}
 *       (20 y 24 bloques) y no se captura más allá; el campo baja de 1/2 a 1/3 o 1/4 de resolución si los FPS caen de ~45 o
 *       ~30 (a 60 no cambia nada).</li>
 * </ul>
 * El campo se calcula SIEMPRE en AFTER_ENTITIES (también con shaderpack): así sigue vivo para la refracción pegada al cuerpo
 * (P4.10 a, {@code PostFx.distortAfterBloom}) y para la llama de AFTER_LEVEL. La ruta de antes (pantalla completa por
 * jugador) se borró al confirmarlo el usuario; {@code dev.sil_freeze} congela el reloj de las lenguas para comparar capturas.
 * <p>
 * TRAMPAS YA PAGADAS (2026-10-26, medidas con AuraShots modo {@code humo}):
 * <ul>
 *   <li>NO capturar la geometría del jugador: redibujarlo daba CERO vértices (el cuerpo racial y el pelo
 *       GeckoLib no se dibujan dos veces por fotograma) y copiar sus vértices de la fuente del renderer
 *       tampoco vale: GeckoLib escribe en la fuente GLOBAL de Minecraft, no en la que recibe el renderer.
 *       La comparación de depth capta cualquier cosa que pinte.</li>
 *   <li>Volver al principal SIEMPRE con {@code bindWrite(true)}: el campo deja el viewport a media
 *       resolución y con {@code false} el resto del fotograma salía en un cuarto (el jugador desaparecía).</li>
 *   <li>OCLUSIÓN de las lenguas de fuera: la llama se compone sin test de depth, y fuera del cuerpo no
 *       hay depth del jugador con el que comparar. Antes salían ENCIMA de un bloque que tapara al
 *       jugador. Ahora la máscara guarda la distancia lineal de cada píxel del jugador (G), el campo la
 *       propaga al halo y la llama descarta donde la escena está claramente más cerca. La línea clara de
 *       dentro tampoco se pinta en esos cortes.</li>
 *   <li>DEPTH de la llama: se compone en AFTER_ENTITIES y lo translúcido (cristal, agua) y las partículas
 *       van después; sin depth propio, lo que estaba DETRÁS del jugador se pintaba encima de las lenguas.
 *       El shader escribe {@code gl_FragDepth}; en GL eso exige el test de depth ENCENDIDO (en ALWAYS).</li>
 * </ul>
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SilhouetteFlameRenderer {
    private SilhouetteFlameRenderer() {}

    private static final int MAX_SLOTS = 8;
    /** Texels por ranura en la textura de datos: rect, inner+alfa, outer+grosor, up+largo+velocidad, huella+calor+contorno+id. */
    private static final int SLOT_TEXELS = 7;
    /** Grosor del contorno respecto al alto del jugador EN PANTALLA (referencia smoke.png). */
    private static final float THICKNESS_PER_HEIGHT = 0.045f;
    private static final float THICKNESS_MIN_PX = 1f, THICKNESS_MAX_PX = 36f;
    /** Alcance sin {@code fx.aura_outline_lod} (el de antes de P4.10). */
    private static final double MAX_DIST = 64.0;
    /** Holgura de la caja del cuerpo para el rectángulo de captura: pelo de punta, armas a la espalda, capas (bloques). */
    private static final float BOX_SIDE = 0.6f, BOX_TOP = 0.9f, BOX_BOTTOM = 0.15f;
    private static final ResourceLocation NOISE =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/vfx/aura_noise.png");

    /**
     * Una ranura por jugador capturado este frame.
     *
     * @param rect    rectángulo de pantalla que cubre al jugador y sus lenguas, en 0..1 (u0, v0, u1, v1).
     * @param heat    calor 0..1 pegado a su silueta (refracción); 0 = sin calor.
     * @param outline dibuja la llama (false = ranura solo de calor).
     */
    private record Slot(float id, float[] inner, float[] outer, float thickness, float reach, float speed,
                        float alpha, float upX, float upY, float[] rect, float heat, boolean outline,
                        float @Nullable [] mid, float @Nullable [] far) {}

    private static final List<Slot> SLOTS = new ArrayList<>();

    /** Humo MOMENTÁNEO (whileCharging): segundos para aparecer por completo y para apagarse. */
    private static final float RAMP_IN_S = 0.5f, RAMP_OUT_S = 0.9f;
    /** Por jugador: {rampa 0..1, último nanoTime}. Tiempo real, no ticks: se avanza al dibujarlo. */
    private static final Map<Integer, float[]> RAMP = new HashMap<>();
    private static final Map<Integer, Long> RAMP_NANOS = new HashMap<>();
    private static boolean inLevel;
    /** Entre AFTER_SKY y AFTER_ENTITIES de este frame (aunque el contorno esté apagado): las brasas solo nacen en el MUNDO, nunca
     *  en el retrato del HUD ni en el inventario. */
    private static boolean inWorld;

    /** Se están dibujando las entidades del mundo (no un retrato del HUD ni del inventario). */
    public static boolean drawingWorldEntities() { return inWorld; }

    /** Jugador cuya pasada se está copiando a la máscara (entre su Pre y su Post); null = ninguno. */
    private static @Nullable Slot pending;
    /** Captura SUSPENDIDA (halo del Otherworld, nombre): ya marcado lo anterior en la máscara; lo que se dibuje
     *  mientras tanto no cuenta como silueta. Se vuelve a abrir con {@link #resumeCapture} o se cierra en el Post. */
    private static @Nullable Slot suspended;

    /** Calor de aura POR JUGADOR que declara {@code AuraComposer} (poder alto, P4.5) en el frame anterior: el compositor corre
     *  en AFTER_PARTICLES, después de la captura, así que se usa el último valor (un frame de retraso, invisible). */
    private static final Map<Integer, Float> AURA_HEAT = new HashMap<>();
    private static final Map<Integer, Float> AURA_HEAT_NEXT = new HashMap<>();

    /** El campo compartido de ESTE frame es válido (para la refracción) y el calor más alto de sus ranuras. */
    private static boolean fieldValid;
    private static float fieldHeat;

    // ── Resolución dinámica (P4.10) ─────────────────────────────────────────
    private static long lastFrameNanos;
    /** Media móvil del tiempo de frame (segundos). */
    private static float frameEma = 1f / 60f;
    private static int fieldDiv = 2;
    private static long divChangedNanos;

    // ── Depuración (AuraShots) ──────────────────────────────────────────────

    /** Apaga el contorno entero para comparar. */
    public static boolean debugDisabled;
    /** Sin capturar la máscara / sin componer la llama. */
    public static boolean debugNoCapture, debugNoCompose;
    /** Pinta las lenguas sin comparar con la escena (como antes del arreglo de oclusión), para comparar. */
    public static boolean debugNoOcclusion;
    /** La llama no escribe depth (como antes): lo translúcido de detrás vuelve a pintarse encima. */
    public static boolean debugNoDepthWrite;
    /** Si no es null, el próximo compose vuelca máscara y campo a esta carpeta. */
    public static @Nullable File debugDumpDir;

    // ── Shaders ─────────────────────────────────────────────────────────────

    private static ShaderInstance depthShader;
    private static ShaderInstance markShader;
    private static ShaderInstance fieldShader;
    private static ShaderInstance flameShader;

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "aura_silhouette_depth"),
                    DefaultVertexFormat.POSITION_TEX), s -> depthShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "aura_silhouette_mark"),
                    DefaultVertexFormat.POSITION_TEX), s -> markShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "aura_silhouette_field"),
                    DefaultVertexFormat.POSITION_TEX), s -> fieldShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "aura_silhouette_flame"),
                    DefaultVertexFormat.POSITION_TEX), s -> flameShader = s);
        } catch (Exception ex) {
            depthShader = null;
            markShader = null;
            fieldShader = null;
            flameShader = null;
            Zenkai.LOGGER.error("[Zenkai] Los shaders del contorno de silueta NO cargaron ({}).", ex.toString());
        }
    }

    // ── Targets ─────────────────────────────────────────────────────────────

    /** R = ranura, G = distancia lineal del píxel del jugador (RGBA16F: no cabe en 8 bits). */
    private static TextureTarget mask;
    /** Compartido: R = cobertura, G = suma de distancias de lo cubierto, B = ranura, A = calor (RGBA16F). */
    private static TextureTarget field;
    /** Depth de la escena ANTES de dibujar al jugador, copiado a color R32F. Al acabar las entidades se
     *  reutiliza para el depth de lo OPACO + entidades (comparación de oclusión del compose). */
    private static TextureTarget before;
    /** Textura de datos de las ranuras (SLOT_TEXELS × MAX_SLOTS, RGBA32F). */
    private static int slotTex;
    private static final FloatBuffer SLOT_DATA = BufferUtils.createFloatBuffer(SLOT_TEXELS * MAX_SLOTS * 4);
    /** m22 y m32 de la proyección del mundo, para pasar el depth a distancia lineal. */
    private static float projM22 = -1f, projM32 = -0.1f;

    /**
     * Formatos (creación, resize y respaldo en {@link FxTargets}, P4.12): máscara y campo en RGBA16F (la distancia lineal
     * en bloques, hasta {@link #MAX_DIST}, con ~0,03 de precisión); {@code before} en R32F (el depth no cabe en 8 bits: la
     * comparación de antes/después saldría a escalones), con RGBA16F de respaldo.
     */
    private static void ensureTargets(int fullW, int fullH) {
        mask = FxTargets.color(mask, fullW, fullH, GL30.GL_RGBA16F, GL11.GL_NEAREST);
        field = FxTargets.color(field, fullW / fieldDiv, fullH / fieldDiv, GL30.GL_RGBA16F, GL11.GL_LINEAR);
        before = FxTargets.color(before, fullW, fullH, GL30.GL_R32F, GL11.GL_NEAREST);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        mask = FxTargets.destroy(mask);
        field = FxTargets.destroy(field);
        before = FxTargets.destroy(before);
        if (slotTex != 0) {
            GlStateManager._deleteTexture(slotTex);
            slotTex = 0;
        }
        RAMP.clear();
        RAMP_NANOS.clear();
        AURA_HEAT.clear();
        AURA_HEAT_NEXT.clear();
        SilhouetteEmbers.clear();
    }

    // ── Qué jugadores ───────────────────────────────────────────────────────

    /** Contorno de la forma ACTIVA del jugador, o null. Mismo aura_type que usa el aura compuesta.
     *  Beast forzando (overdrive) lleva el suyo, rojo ({@code beast_fury}), que antes era un contorno
     *  sobre las cajas de la pose. */
    public static @Nullable SilhouetteFlameSpec specFor(AbstractClientPlayer p) {
        if (MasteryEffects.isBeastOverdrive(p)) {
            SilhouetteFlameSpec fury = AuraStyleManager.silhouette("beast_fury");
            if (fury != null) return fury;
        }
        FormDef def = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).auraDef();
        return AuraStyleManager.silhouette(def == null ? "default"
                : com.hmc.zenkai.client.aura.compose.AuraVariants.of(p, def.auraType()));
    }

    private static boolean enabled() {
        // fx.quality Apagada quita también el contorno (es una pasada de pantalla propia más); Baja lo conserva.
        return !debugDisabled && ClientConfig.fxQuality().postFx() && depthShader != null && markShader != null && fieldShader != null && flameShader != null;
    }

    private static float tune(KiVfxTuning.Param p) {
        return KiVfxTuning.get(p, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
    }

    /** Pase en el que se compone la llama: AFTER_ENTITIES sin shaderpack (lo translúcido de delante la
     *  tiñe); AFTER_LEVEL con shaderpack, porque lo dibujado antes del compuesto del pack se pierde. */
    private static RenderLevelStageEvent.Stage composeStage() {
        return IrisCompat.shaderPackActive() ? RenderLevelStageEvent.Stage.AFTER_LEVEL
                : RenderLevelStageEvent.Stage.AFTER_ENTITIES;
    }

    /** Framebuffer enganchado al empezar un pase propio: con shaderpack es uno de Iris, no el principal. */
    private static int boundFramebuffer() {
        return FxTargets.boundFramebuffer();
    }

    /** Vuelve al framebuffer de antes (ver {@link FxTargets#restore}). */
    private static void restoreFramebuffer(int fbo, RenderTarget main) {
        FxTargets.restore(fbo, main);
    }

    // ── Calor (P4.10 a) ─────────────────────────────────────────────────────

    /** {@code AuraComposer}: calor 0..1 del aura de este jugador este frame (poder alto). Se aplica en la captura siguiente. */
    public static void declareAuraHeat(int entityId, float heat) {
        if (heat <= 0.02f || IrisCompat.renderingShadowPass()) return;
        AURA_HEAT_NEXT.merge(entityId, Math.min(1f, heat), Math::max);
    }

    /** Campo compartido de este frame si alguna ranura lleva calor (textura de color; A = calor), o 0. Para {@code PostFx}. */
    public static int heatFieldTexture() {
        return fieldValid && fieldHeat > 0.02f && field != null ? field.getColorTextureId() : 0;
    }

    /** Calor más alto de las ranuras de este frame (0..1). */
    public static float heatFieldMax() {
        return fieldValid ? fieldHeat : 0f;
    }

    private static boolean heatAllowed() {
        return ClientConfig.fxAuraHeat() && ClientConfig.fxDistortion() && tune(KiVfxTuning.Param.FX_AURA_HEAT) > 0.01f;
    }

    // ── Frame ───────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
            // Inicio del mundo en este frame: máscara limpia y sin ranuras. Fuera de esta ventana
            // (GUI, retrato del HUD, inventario) no se captura nada.
            SLOTS.clear();
            pending = null;
            fieldValid = false;
            fieldHeat = 0f;
            AURA_HEAT.clear();
            AURA_HEAT.putAll(AURA_HEAT_NEXT);
            AURA_HEAT_NEXT.clear();
            inWorld = true;
            updateFieldDivisor();
            inLevel = enabled();
            if (inLevel) {
                RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
                int fbo = boundFramebuffer();
                ensureTargets(main.width, main.height);
                mask.clear(Minecraft.ON_OSX);
                restoreFramebuffer(fbo, main);
            }
        } else if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            // Fin de la captura (los jugadores ya están dibujados), con o sin shaderpack.
            inLevel = false;
            inWorld = false;
            pending = null;
            // Depth de la escena para la oclusión, AHORA (opaco + entidades, aún sin translúcidos) y no al
            // componer: con shaderpack se compone en AFTER_LEVEL y ahí el depth ya trae el cristal/agua de
            // delante (el contorno entero desaparecía detrás de un cristal) y no el de los bloques (volvía
            // la línea del corte). Se copia en vez de leer el del principal al componer, que es el que
            // está enganchado mientras se pinta la llama (leer y tener enganchada la misma textura es
            // indefinido en GL aunque no se escriba).
            if (!SLOTS.isEmpty() && enabled()) {
                RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
                float[] all = union(false);
                GpuProfiler.begin(GpuProfiler.Stage.SIL_DEPTH_COPY);
                int fbo = boundFramebuffer();
                before.bindWrite(true);
                pass(depthShader, main.getDepthTextureId(), 0, all);
                restoreFramebuffer(fbo, main);
                GpuProfiler.end(GpuProfiler.Stage.SIL_DEPTH_COPY);
                // Campo compartido (P4.10): aquí y no al componer, para que con shaderpack también exista antes del bloom
                // (refracción pegada al cuerpo) y lo use la llama de AFTER_LEVEL.
                GpuProfiler.begin(GpuProfiler.Stage.SIL_FIELD);
                computeField(main);
                restoreFramebuffer(fbo, main);
                GpuProfiler.end(GpuProfiler.Stage.SIL_FIELD);
            }
        }
        if (event.getStage() == composeStage()) {
            if (!SLOTS.isEmpty() && enabled() && !debugNoCompose) {
                GpuProfiler.begin(GpuProfiler.Stage.SIL_COMPOSE);
                compose(event);
                GpuProfiler.end(GpuProfiler.Stage.SIL_COMPOSE);
            }
            SLOTS.clear();
        }
    }

    private static final float[] FULL = {0f, 0f, 1f, 1f};

    /** Unión de los rectángulos de las ranuras (solo las que llevan contorno si {@code outlineOnly}); {0,0,0,0} si no hay. */
    private static float[] union(boolean outlineOnly) {
        float u0 = 1f, v0 = 1f, u1 = 0f, v1 = 0f;
        for (Slot s : SLOTS) {
            if (outlineOnly && !s.outline()) continue;
            u0 = Math.min(u0, s.rect()[0]);
            v0 = Math.min(v0, s.rect()[1]);
            u1 = Math.max(u1, s.rect()[2]);
            v1 = Math.max(v1, s.rect()[3]);
        }
        return u1 <= u0 ? new float[]{0f, 0f, 0f, 0f} : new float[]{u0, v0, u1, v1};
    }

    /**
     * Resolución del campo según los FPS (P4.10 d): media móvil del frame; por debajo de ~45 fps baja a 1/3 y de ~30 a 1/4, con
     * un segundo de espera entre cambios para no oscilar. A 60 fps (y en el banco, sin tope) se queda en 1/2, la de siempre.
     * {@code dev.sil_field_div} lo fuerza para medir.
     */
    private static void updateFieldDivisor() {
        long now = System.nanoTime();
        if (lastFrameNanos != 0L) {
            float dt = Math.min(0.25f, (now - lastFrameNanos) / 1.0e9f);
            frameEma += (dt - frameEma) * 0.05f;
        }
        lastFrameNanos = now;
        int forced = Math.round(tune(KiVfxTuning.Param.DEV_SIL_FIELD_DIV));
        int want;
        if (forced >= 2 && forced <= 4) want = forced;
        else if (!ClientConfig.fxAuraOutlineLod()) want = 2;
        else {
            float fps = 1f / Math.max(1.0e-4f, frameEma);
            // Histéresis: entre 43 y 50 fps se queda como esté; y nunca dos cambios en menos de un segundo.
            if (fps < 28f) want = 4;
            else if (fps < 43f) want = 3;
            else if (fps > 50f) want = 2;
            else want = fieldDiv;
            if (want != fieldDiv && now - divChangedNanos < 1_000_000_000L) want = fieldDiv;
        }
        if (want != fieldDiv) {
            fieldDiv = want;
            divChangedNanos = now;
        }
    }

    /** Abre la captura si la forma del jugador lleva contorno (o calor): vacía los lotes y guarda el depth de antes. LOWEST: con
     *  el modelo ya preparado por las razas. Aquí nacen también sus brasas (P4.10 b). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerPre(RenderPlayerEvent.Pre e) {
        pending = null;
        suspended = null;
        if (!inWorld || e.isCanceled()) return;
        // Iris vuelve a dibujar a cada jugador en su pase de SOMBRAS, desde la luz: ahí no hay contorno.
        if (IrisCompat.renderingShadowPass()) return;
        if (!(e.getEntity() instanceof AbstractClientPlayer p)) return;
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player && mc.options.getCameraType().isFirstPerson()) return;
        if (p.isInvisible()) return;
        double distSq = p.distanceToSqr(mc.gameRenderer.getMainCamera().getPosition());
        SilhouetteFlameSpec spec = specFor(p);
        if (spec != null && spec.embers() != null) SilhouetteEmbers.emit(p, spec, e.getPartialTick(), distSq);
        // Kaioken (P4.10): no es una forma sino un estado sobre cualquiera; el cuerpo se sobrecalienta. Su bloque vive en el estilo
        // "kaioken" y se SUMA al de la forma (brasas rojas y calor), escalado por el nivel.
        float kaioken = com.hmc.zenkai.feature.aura.AuraManager.kaiokenIntensity(
                p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getKaioken());
        SilhouetteFlameSpec kaiSpec = kaioken > 0f ? AuraStyleManager.silhouette("kaioken") : null;
        if (kaiSpec != null && kaiSpec.embers() != null) {
            SilhouetteEmbers.emit(p, kaiSpec, e.getPartialTick(), distSq, ~p.getId(), kaioken, true);
        }

        if (!inLevel || debugNoCapture || SLOTS.size() >= MAX_SLOTS) return;
        boolean lod = ClientConfig.fxAuraOutlineLod();
        double farEnd = lod ? tune(KiVfxTuning.Param.FX_OUTLINE_FAR_END) : MAX_DIST;
        if (distSq > farEnd * farEnd) return;
        float dist = (float) Math.sqrt(distSq);
        float farK = lod ? 1f - smooth(tune(KiVfxTuning.Param.FX_OUTLINE_FAR_START), (float) farEnd, dist) : 1f;

        // Momentáneo (formas divinas): sube al cargar ki/turbo y baja al soltar; a 0 no hay humo.
        float ramp = spec != null && spec.outline()
                ? (spec.whileCharging() ? ramp(p.getId(), AuraClientState.isAuraActive(p)) : 1f) : 0f;
        boolean outline = spec != null && spec.outline() && ramp > 0.01f && farK > 0.01f;
        // Calor pegado a la silueta: el del estilo mientras el aura está encendida y el de las auras de poder alto.
        float heat = 0f;
        if (heatAllowed()) {
            if (spec != null && spec.heat() > 0f && AuraClientState.isAuraActive(p)) heat = spec.heat();
            heat = Math.max(heat, AURA_HEAT.getOrDefault(p.getId(), 0f));
            if (kaiSpec != null) heat = Math.max(heat, kaiSpec.heat() * kaioken);
            heat *= farK;
        }
        if (!outline && heat <= 0.02f) return;
        // Para el corte de cercanía de la refracción: nada más cerca de la cámara que este jugador tiembla por SU calor (el
        // jugador propio en 3ª persona delante de un Legendario no se deforma).
        if (heat > 0.02f) com.hmc.zenkai.client.fx.KiLights.heatSource(
                p.getPosition(e.getPartialTick()).add(0, p.getBbHeight() * 0.5, 0), p.getBbWidth() * 0.5f + 0.3f);

        RenderTarget main = mc.getMainRenderTarget();
        // Alto en pantalla y "arriba" de pantalla del jugador: grosor y dirección de las lenguas.
        Matrix4f mv = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(e.getPoseStack().last().pose());
        Matrix4f proj = RenderSystem.getProjectionMatrix();
        projM22 = proj.m22();
        projM32 = proj.m32();
        float[] feet = toScreen(proj, mv, 0f, 0f, 0f, main);
        float[] head = toScreen(proj, mv, 0f, p.getBbHeight(), 0f, main);
        if (feet[2] <= 0f && head[2] <= 0f) return; // detrás de la cámara
        float dx = head[0] - feet[0], dy = head[1] - feet[1];
        float len = Mth.sqrt(dx * dx + dy * dy);
        float upX = len > 1f ? dx / len : 0f, upY = len > 1f ? dy / len : 1f;
        float specThick = spec != null && spec.outline() ? spec.thickness() : 1f;
        // "idle": sin cargar queda un filo fino; al cargar crece hasta el tamaño del estilo.
        float grown = 1f;
        if (outline && spec.idle() < 1f && !spec.whileCharging()) {
            grown = spec.idle() + (1f - spec.idle()) * ramp(p.getId(), AuraClientState.isAuraActive(p));
        }
        specThick *= grown;
        // Al aparecer, además de la opacidad, crecen el grosor y el largo de las lenguas: "sale" del cuerpo.
        float thickness = Mth.clamp(len * THICKNESS_PER_HEIGHT * specThick * (0.55f + 0.45f * (outline ? ramp : 1f)),
                THICKNESS_MIN_PX, THICKNESS_MAX_PX);
        float id = (SLOTS.size() + 1) / (float) MAX_SLOTS;
        float reach = outline ? spec.reach() * grown * (0.3f + 0.7f * ramp) * (0.3f + 0.7f * farK) : 0f;
        float[] rect = screenRect(p, proj, mv, main, thickness, reach);

        // Lo pendiente se dibuja YA: el depth de antes no debe incluir al jugador ni quedarse sin
        // lo que ya estaba encolado.
        mc.renderBuffers().bufferSource().endBatch();
        // P4.0: se mide la copia, no el endBatch de arriba (ese vuelca geometría ajena que se dibujaría igual).
        GpuProfiler.begin(GpuProfiler.Stage.SIL_CAPTURE);
        int fbo = boundFramebuffer();
        before.bindWrite(true);
        pass(depthShader, main.getDepthTextureId(), 0, rect);
        restoreFramebuffer(fbo, main);
        GpuProfiler.end(GpuProfiler.Stage.SIL_CAPTURE);
        float[][] colors = spec != null ? spec.colors(p) : new float[][]{{1f, 1f, 1f}, {1f, 1f, 1f}};
        float alpha = outline ? spec.alpha() * ramp * farK : 0f;
        pending = new Slot(id, colors[0], colors[1], thickness, reach, outline ? spec.speed() : 1f,
                alpha, upX, upY, rect, Math.min(1f, heat), outline,
                spec != null && spec.mid() != null ? SilhouetteFlameSpec.resolve(spec.mid(), p) : null,
                spec != null && spec.far() != null ? SilhouetteFlameSpec.resolve(spec.far(), p) : null);
    }

    private static float smooth(float a, float b, float x) {
        if (b <= a) return x >= b ? 1f : 0f;
        float t = Mth.clamp((x - a) / (b - a), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /**
     * Rectángulo de pantalla (0..1) que cubre al jugador: las 8 esquinas de su caja con holgura ({@link #BOX_SIDE} y compañía),
     * más el largo máximo de las lenguas, el radio del campo y las motas. Si una esquina queda detrás de la cámara, pantalla
     * completa (la proyección ya no es fiable).
     */
    private static float[] screenRect(AbstractClientPlayer p, Matrix4f proj, Matrix4f mv, RenderTarget main,
                                      float thickness, float reach) {
        float hw = p.getBbWidth() * 0.5f + BOX_SIDE;
        float y0 = -BOX_BOTTOM, y1 = p.getBbHeight() + BOX_TOP;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < 8; i++) {
            float[] s = toScreen(proj, mv, (i & 1) == 0 ? -hw : hw, (i & 2) == 0 ? y0 : y1, (i & 4) == 0 ? -hw : hw, main);
            if (s[2] <= 0.05f) return FULL;
            minX = Math.min(minX, s[0]);
            minY = Math.min(minY, s[1]);
            maxX = Math.max(maxX, s[0]);
            maxY = Math.max(maxY, s[1]);
        }
        // Lengua más larga: (0,35 + 4,2) × largo, con el vaivén lateral (0,8 × 0,5); campo y motas, ~2,5 grosores.
        float margin = thickness * (4.55f * 1.4f * reach + 2.5f) + 4f;
        return new float[]{(minX - margin) / main.width, (minY - margin) / main.height,
                (maxX + margin) / main.width, (maxY + margin) / main.height};
    }

    /** Avanza la rampa del humo momentáneo de un jugador y la devuelve (0..1). Suavizada (smoothstep). */
    private static float ramp(int id, boolean active) {
        long now = System.nanoTime();
        Long last = RAMP_NANOS.put(id, now);
        float dt = last == null ? 0f : Math.min((now - last) / 1.0e9f, 0.25f);
        float[] r = RAMP.computeIfAbsent(id, k -> new float[1]);
        r[0] = Mth.clamp(r[0] + (active ? dt / RAMP_IN_S : -dt / RAMP_OUT_S), 0f, 1f);
        if (r[0] <= 0f && !active) {
            RAMP.remove(id);
            RAMP_NANOS.remove(id);
            return 0f;
        }
        return r[0] * r[0] * (3f - 2f * r[0]);
    }

    /** Cierra la captura: dibuja ya al jugador y marca en la máscara los píxeles cuyo depth se acercó. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPlayerPost(RenderPlayerEvent.Post e) {
        Slot open = pending, closed = suspended;
        pending = null;
        suspended = null;
        if (open != null) markNow(open);
        Slot s = open != null ? open : closed;
        if (s != null) SLOTS.add(s);
    }

    /** Marca en la máscara lo que se ha dibujado desde el último depth de «antes». */
    private static void markNow(Slot s) {
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        mc.renderBuffers().bufferSource().endBatch();
        GpuProfiler.begin(GpuProfiler.Stage.SIL_CAPTURE);
        int fbo = boundFramebuffer();
        mask.bindWrite(true);
        markShader.safeGetUniform("Id").set(s.id());
        markShader.safeGetUniform("ProjParams").set(projM22, projM32);
        pass(markShader, main.getDepthTextureId(), before.getColorTextureId(), s.rect());
        restoreFramebuffer(fbo, main);
        GpuProfiler.end(GpuProfiler.Stage.SIL_CAPTURE);
    }

    /**
     * Deja de contar como silueta lo que se dibuje a partir de AHORA (halo del Otherworld). La máscara sale de
     * comparar el depth de antes y de después del jugador, así que cuanto pinte entre su Pre y su Post
     * (el halo, la placa del nombre) recibía contorno de humo. Se marca lo ya dibujado y se suspende; el que
     * llame decide si reabre ({@link #resumeCapture}) o no (la placa del nombre va la última).
     */
    public static void suspendCapture() {
        Slot s = pending;
        if (s == null) return;
        markNow(s);
        suspended = s;
        pending = null;
    }

    /** Reabre la captura tras {@link #suspendCapture}: vuelca lo suspendido al depth y lo toma como el nuevo «antes». */
    public static void resumeCapture() {
        Slot s = suspended;
        if (s == null) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        mc.renderBuffers().bufferSource().endBatch();
        int fbo = boundFramebuffer();
        before.bindWrite(true);
        pass(depthShader, main.getDepthTextureId(), 0, s.rect());
        restoreFramebuffer(fbo, main);
        pending = s;
        suspended = null;
    }

    /** La placa del nombre (otros jugadores) se dibuja DENTRO del render del jugador: sin esto salía con humo. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onNameTag(RenderNameTagEvent event) {
        suspendCapture();
    }

    /** Quad (del rectángulo {@code rect}, 0..1) con un shader de una o dos texturas, sin blend ni depth. */
    private static void pass(ShaderInstance shader, int tex0, int tex1, float[] rect) {
        RenderSystem.setShader(() -> shader);
        RenderSystem.setShaderTexture(0, tex0);
        if (tex1 != 0) RenderSystem.setShaderTexture(1, tex1);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.rectQuad(rect[0], rect[1], rect[2], rect[3]);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** {x, y en píxeles del principal, w de recorte (> 0 = delante de la cámara)}. */
    private static float[] toScreen(Matrix4f proj, Matrix4f mv, float x, float y, float z, RenderTarget main) {
        Vector4f v = new Vector4f(x, y, z, 1f);
        mv.transform(v);
        proj.transform(v);
        float iw = Math.abs(v.w) > 1.0e-5f ? 1f / v.w : 0f;
        return new float[]{(v.x * iw * 0.5f + 0.5f) * main.width, (v.y * iw * 0.5f + 0.5f) * main.height, v.w};
    }

    // ── Campo compartido y llama (P4.10) ────────────────────────────────────

    /** Sube los parámetros de las ranuras a la textura de datos (una fila por ranura). */
    private static void uploadSlots() {
        if (slotTex == 0) {
            slotTex = GlStateManager._genTexture();
            GlStateManager._bindTexture(slotTex);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL30.GL_CLAMP_TO_EDGE);
            GlStateManager._texParameter(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL30.GL_CLAMP_TO_EDGE);
        }
        SLOT_DATA.clear();
        for (int i = 0; i < MAX_SLOTS; i++) {
            if (i < SLOTS.size()) {
                Slot s = SLOTS.get(i);
                float[] r = s.rect();
                SLOT_DATA.put(r[0]).put(r[1]).put(r[2]).put(r[3]);
                SLOT_DATA.put(s.inner()[0]).put(s.inner()[1]).put(s.inner()[2]).put(s.alpha());
                SLOT_DATA.put(s.outer()[0]).put(s.outer()[1]).put(s.outer()[2]).put(s.thickness());
                SLOT_DATA.put(s.upX()).put(s.upY()).put(s.reach()).put(s.speed());
                SLOT_DATA.put(s.thickness()).put(s.heat()).put(s.outline() ? 1f : 0f).put(s.id());
                boolean bands = s.mid() != null && s.far() != null;
                for (float[] c : new float[][]{s.mid(), s.far()}) {
                    if (bands) SLOT_DATA.put(c[0]).put(c[1]).put(c[2]).put(1f);
                    else SLOT_DATA.put(0f).put(0f).put(0f).put(0f);
                }
            } else {
                for (int k = 0; k < SLOT_TEXELS * 4; k++) SLOT_DATA.put(0f);
            }
        }
        SLOT_DATA.flip();
        GlStateManager._bindTexture(slotTex);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA32F, SLOT_TEXELS, MAX_SLOTS, 0, GL11.GL_RGBA, GL11.GL_FLOAT, SLOT_DATA);
        GlStateManager._bindTexture(0);
    }

    /** Campo de las N ranuras en una pasada, recortada a la unión de sus rectángulos. */
    private static void computeField(RenderTarget main) {
        uploadSlots();
        float[] all = union(false);
        FxTargets.clearAndBind(field);
        RenderSystem.setShader(() -> fieldShader);
        RenderSystem.setShaderTexture(0, mask.getColorTextureId());
        RenderSystem.setShaderTexture(4, slotTex);
        fieldShader.safeGetUniform("MaskTexel").set(1f / mask.width, 1f / mask.height);
        fieldShader.safeGetUniform("SlotCount").set((float) SLOTS.size());
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.rectQuad(all[0], all[1], all[2], all[3]);
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        float h = 0f;
        for (Slot s : SLOTS) h = Math.max(h, s.heat());
        fieldHeat = h;
        fieldValid = true;
        main.bindWrite(true);
    }

    private static float time(RenderLevelStageEvent event) {
        float frozen = tune(KiVfxTuning.Param.DEV_SIL_FREEZE);
        if (frozen >= 0f) return frozen;
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? 0f
                : (float) ((com.hmc.zenkai.client.aura.AuraClock.time(event.getPartialTick().getGameTimeDeltaPartialTick(true)) % 24000.0) / 20.0);
    }

    private static void compose(RenderLevelStageEvent event) {
        float[] all = union(true);
        if (all[2] <= all[0] || !fieldValid) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        // Llama sobre el principal. bindWrite(TRUE): restaura el viewport a pantalla completa.
        main.bindWrite(true);
        RenderSystem.setShader(() -> flameShader);
        RenderSystem.setShaderTexture(0, mask.getColorTextureId());
        RenderSystem.setShaderTexture(1, field.getColorTextureId());
        RenderSystem.setShaderTexture(2, NOISE);
        RenderSystem.setShaderTexture(3, before.getColorTextureId());
        RenderSystem.setShaderTexture(4, slotTex);
        flameShader.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        flameShader.safeGetUniform("Time").set(time(event));
        flameShader.safeGetUniform("SlotCount").set((float) SLOTS.size());
        flameShader.safeGetUniform("ProjParams").set(projM22, projM32);
        flameShader.safeGetUniform("Occlusion").set(debugNoOcclusion ? 0f : 1f);
        // Con shaderpack se compone al final (AFTER_LEVEL): ya no queda nada detrás que necesite el depth.
        flameShader.safeGetUniform("WriteDepth").set(debugNoDepthWrite || IrisCompat.shaderPackActive() ? 0f : 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // El shader escribe gl_FragDepth (el del cuerpo cercano): en GL solo se escribe depth con el
        // test encendido, así que va encendido en ALWAYS (la oclusión ya la resuelve el shader).
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11.GL_ALWAYS);
        RenderSystem.depthMask(true);
        FxTargets.rectQuad(all[0], all[1], all[2], all[3]);
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        if (debugDumpDir != null) {
            Zenkai.LOGGER.info("[Zenkai] Contorno de silueta (depuración): {} ranuras", SLOTS.size());
            dump(mask, new File(debugDumpDir, "mascara.png"));
            dump(field, new File(debugDumpDir, "campo.png"));
            debugDumpDir = null;
        }
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.disableBlend();
        main.bindWrite(true);
    }

    private static void dump(TextureTarget t, File out) {
        try (NativeImage img = new NativeImage(t.width, t.height, false)) {
            RenderSystem.bindTexture(t.getColorTextureId());
            img.downloadTexture(0, false);
            img.flipY();
            out.getParentFile().mkdirs();
            img.writeToFile(out);
        } catch (Exception ex) {
            Zenkai.LOGGER.warn("[Zenkai] Contorno de silueta: no se pudo volcar {}", out, ex);
        }
    }

}
