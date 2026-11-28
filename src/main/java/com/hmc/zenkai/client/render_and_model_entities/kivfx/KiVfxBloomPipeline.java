package com.hmc.zenkai.client.render_and_model_entities.kivfx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.fx.BloomStyle;
import com.hmc.zenkai.client.fx.EffectsQuality;
import com.hmc.zenkai.client.fx.FxTargets;
import com.hmc.zenkai.client.fx.GpuProfiler;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.config.ClientConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4fStack;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Dibujado del VFX de ki + bloom real — rework 2026-09-24 sobre el modelo de dragonminez
 * ({@code KiBloomRenderer}) y dbrebirth, los dos mods de referencia en los que el ki se mantiene
 * correcto con la cámara dentro/cerca de una técnica.
 * <p>
 * ═══ QUÉ HACE ═══ Consume {@link KiVfxFrameQueue} en un stage fijo y reproduce cada técnica
 * DOS veces:
 * <ol>
 *   <li><b>Mundo</b>: en el target que el motor tiene enlazado en ese stage (el principal en
 *       Fast/Fancy, {@code particlesTarget} en Fabulous — la cadena de transparencia lo compone
 *       después ordenando por profundidad).</li>
 *   <li><b>Bloom</b>: en {@code kiScene}, un target propio cuyo DEPTH ATTACHMENT es la propia
 *       textura de depth del render target principal (truco de dbrebirth: compartir, no copiar —
 *       sin blit ni formatos que casar con el stencil opcional de NeoForge). La técnica pasa el
 *       MISMO depth test real que en la pasada del mundo, con el mismo shader y culling: lo que
 *       un bloque o el jugador tapan no brilla, y una cáscara que la cámara tiene dentro no deja
 *       ningún sustituto plano en pantalla.</li>
 * </ol>
 * Después: blur a resolución reducida y composición aditiva con un limitador que conserva el tono
 * (ver ki_bloom_composite.fsh). Dos estilos ({@link BloomStyle}): el CLÁSICO aprobado (gaussiano de 9
 * muestras, dos iteraciones H+V) y el ANCHO (cadena dual-Kawase de 5 niveles con Karis en la primera
 * bajada + estela horizontal), a probar.
 * <p>
 * ═══ COSTE (P4.4, 2026-11-27, medido con el banco de VFX y Java Flight Recorder) ═══ El blur cuesta
 * ~0,2 ms; lo caro era la SEGUNDA reproducción de la cola, toda CPU: escribir de nuevo cada vértice
 * (3,2 ms con cuatro técnicas grandes) y ordenar sus quads. Ahora la pasada de bloom usa mallas de
 * la mitad de anillos y sectores ({@code KiVfxGeometry.low}) y RenderTypes sin ordenar
 * ({@code KiVfxRenderTypes.bloomUnsorted}): 1,0 ms, sin diferencia visible tras el difuminado. Se
 * probaron y descartaron: depth propio copiado, captura a media resolución y un BufferSource propio
 * (mismo coste; ver dev-notes de la 0.7.0). El depth del principal se engancha solo cuando cambia de
 * textura (redimensionar), no cada frame.
 * <p>
 * ═══ TRAMPAS DE GL ═══ Resueltas en {@link FxTargets} (orden clear/bindWrite, color de borrado,
 * formato RGBA16F tras cada resize, useDepth=false para no borrar el depth ajeno enganchado).
 * <p>
 * ═══ SHADERPACKS ═══ Con Iris/Oculus cargado ({@link IrisCompat}) la cola se reproduce en
 * AFTER_LEVEL sobre el principal (lo mismo que hace dragonminez con shaderpack), y desde el
 * 2026-11-27 también el bloom, en el mismo sitio y con la misma ModelView (ver {@link #bloomUnderPack}).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class KiVfxBloomPipeline {
    private KiVfxBloomPipeline() {}

    /** true si alguno de los dos toggles (ki o aura) está encendido, la calidad de efectos permite
     *  bloom Y no hay un shaderpack tipo Iris/Oculus cargado (ver IrisCompat). Qué tareas entran en la
     *  pasada de bloom lo decide cada una según su toggle ({@code KiVfxFrameQueue.replay}); antes solo
     *  miraba el de ki y apagarlo mataba también el bloom del aura (auditoría del 2026-09-30). */
    public static boolean active() {
        return (ClientConfig.kiBloomEnabled() || ClientConfig.auraBloomEnabled())
                && ClientConfig.fxQuality().bloom()
                && (!IrisCompat.shaderPackActive() || bloomUnderPack());
    }

    /** Bloom CON shaderpack (2026-11-27, criterio del usuario: no apagar con pack por adelantado). Hasta esa fecha se
     *  apartaba por una postura conservadora, no por un fallo medido; probado con Complementary en el escenario p40 (bien
     *  ocluido, sin restos de espaldas), se compone en AFTER_LEVEL como la cola. {@code dev.bloom_with_pack} 0 lo vuelve a
     *  apartar si un pack concreto lo rompe. */
    private static boolean bloomUnderPack() {
        return tuned(KiVfxTuning.Param.DEV_BLOOM_WITH_PACK) > 0.5f;
    }

    // ── Shaders ─────────────────────────────────────────────────────────────

    private static ShaderInstance blurShader, compositeShader, downShader, upShader, streakShader;

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id("ki_bloom_blur"),
                    DefaultVertexFormat.POSITION_TEX), s -> blurShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id("ki_bloom_composite"),
                    DefaultVertexFormat.POSITION_TEX), s -> compositeShader = s);
            Zenkai.LOGGER.info("[Zenkai] Shaders de ki_bloom compilados.");
        } catch (Exception ex) {
            blurShader = null;
            compositeShader = null;
            Zenkai.LOGGER.error("[Zenkai] Los shaders de ki_bloom NO cargaron ({}). El bloom no "
                    + "tendrá efecto.", ex.toString());
        }
        // Aparte: si fallan los del bloom ancho, el clásico sigue funcionando.
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id("ki_bloom_down"),
                    DefaultVertexFormat.POSITION_TEX), s -> downShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id("ki_bloom_up"),
                    DefaultVertexFormat.POSITION_TEX), s -> upShader = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id("ki_bloom_streak"),
                    DefaultVertexFormat.POSITION_TEX), s -> streakShader = s);
        } catch (Exception ex) {
            downShader = null;
            upShader = null;
            streakShader = null;
            Zenkai.LOGGER.error("[Zenkai] Los shaders del bloom ancho NO cargaron ({}); se usa el clásico.", ex.toString());
        }
    }

    private static boolean wideAvailable() {
        return downShader != null && upShader != null && streakShader != null;
    }

    // ── Render targets ──────────────────────────────────────────────────────

    /** Resolución completa del principal: su depth attachment ES el depth del principal, y un
     *  attachment de framebuffer tiene que medir lo mismo que el resto. */
    private static TextureTarget kiScene;
    /** Bloom clásico: blur a la resolución que marque la calidad (1/2 o 1/4). */
    private static TextureTarget bloomA, bloomB;
    /** Bloom ancho: cadena de mips (nivel 0 = 1/2 o 1/4 de la pantalla) y la estela horizontal. */
    private static final int WIDE_LEVELS = 5;
    private static final TextureTarget[] MIPS = new TextureTarget[WIDE_LEVELS];
    private static TextureTarget streakA, streakB;
    private static int attachedDepthId = -1;
    private static boolean warnedIncomplete = false;

    /** Framebuffer de {@code kiScene} al que se enganchó el depth: un resize lo recrea (otro id) y el enganche se pierde;
     *  y GL puede devolver el MISMO id de textura de depth tras borrarla, así que comparar solo esa no basta. */
    private static int attachedFbo = -1;

    private static void ensureScene(RenderTarget main) {
        kiScene = FxTargets.color(kiScene, main.width, main.height, GL30.GL_RGBA16F, GL11.GL_LINEAR);
    }

    /**
     * Engancha el depth del principal como depth attachment de {@code kiScene}, SOLO si cambió (al
     * redimensionar, el principal crea otra textura de depth y {@code kiScene} otro framebuffer).
     * @return false si el framebuffer resultante no es completo (el frame se queda sin bloom, nunca se rompe).
     */
    private static boolean attachMainDepth(RenderTarget main) {
        if (attachedDepthId == main.getDepthTextureId() && attachedFbo == kiScene.frameBufferId) return true;
        attachedFbo = kiScene.frameBufferId;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, kiScene.frameBufferId);
        GlStateManager._glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT,
                GL11.GL_TEXTURE_2D, main.getDepthTextureId(), 0);
        boolean ok = GlStateManager.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE;
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
        if (ok) {
            attachedDepthId = main.getDepthTextureId();
        } else if (!warnedIncomplete) {
            warnedIncomplete = true;
            Zenkai.LOGGER.warn("[Zenkai] El target de bloom de ki no acepta el depth del principal; "
                    + "el bloom queda desactivado en este equipo.");
        }
        return ok;
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        kiScene = FxTargets.destroy(kiScene);
        bloomA = FxTargets.destroy(bloomA);
        bloomB = FxTargets.destroy(bloomB);
        for (int i = 0; i < WIDE_LEVELS; i++) MIPS[i] = FxTargets.destroy(MIPS[i]);
        streakA = FxTargets.destroy(streakA);
        streakB = FxTargets.destroy(streakB);
        attachedDepthId = -1;
        attachedFbo = -1;
    }

    // ── Orquestación por frame ──────────────────────────────────────────────

    // Fuerza del composite y codo del limitador suave de ki_bloom_composite.fsh (por debajo de
    // KNEE pasa intacto, por encima tiende a LIMIT escalando los tres canales por igual): viven
    // en KiVfxTuning (BLOOM_INTENSITY/KNEE/LIMIT y los del ancho) para calibrarlos en vivo con /zkvfx.

    /**
     * LOWEST: los listeners que ENCOLAN en este mismo stage (KiVfxChargeRenderer) tienen que
     * correr antes; con la misma prioridad el orden lo decidiría el escaneo de anotaciones.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderLevel(RenderLevelStageEvent event) {
        boolean iris = IrisCompat.shaderPackActive();
        RenderLevelStageEvent.Stage want = iris
                ? RenderLevelStageEvent.Stage.AFTER_LEVEL
                : RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (event.getStage() != want) return;
        // Humo y polvo (P4.9): en el mismo stage que el ki y ANTES de su cola (el ki es luz y va encima). Usa sus propias
        // matrices (no necesita la ModelView de abajo) y deja enganchado el framebuffer que encontró.
        Minecraft mc0 = Minecraft.getInstance();
        RenderTarget p0 = mc0.levelRenderer.getParticlesTarget();
        RenderTarget w0 = (!iris && p0 != null) ? p0 : mc0.getMainRenderTarget();
        com.hmc.zenkai.client.fx.KiSmoke.render(w0, event.getCamera(), event.getProjectionMatrix());
        if (KiVfxFrameQueue.isEmpty()) {
            // Brasas del aura (P4.10): son luz y van DESPUÉS de la cola (el aura translúcida las tapaba); sin cola, aquí mismo.
            com.hmc.zenkai.client.fx.KiSmoke.renderEmbers(w0, event.getCamera(), event.getProjectionMatrix());
            return;
        }
        frameCamera = event.getCamera();
        frameProjection = event.getProjectionMatrix();

        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        // Target del mundo en este stage: particlesTarget en Fabulous, el principal si no.
        RenderTarget particles = mc.levelRenderer.getParticlesTarget();
        RenderTarget world = (!iris && particles != null) ? particles : main;

        KiVfxFrameQueue.sortBackToFront();
        world.bindWrite(true);
        if (iris) {
            // AFTER_LEVEL corre DESPUÉS de que LevelRenderer desapile su ModelView (la rotación
            // de cámara): las matrices encoladas solo llevan la traslación relativa a cámara,
            // así que sin volver a aplicarla aquí las técnicas saldrían sin rotar.
            // Con bloom bajo pack (prueba), su segunda reproducción necesita la MISMA ModelView: va dentro.
            Matrix4fStack mv = RenderSystem.getModelViewStack();
            mv.pushMatrix();
            mv.mul(event.getModelViewMatrix());
            RenderSystem.applyModelViewMatrix();
            try {
                KiVfxFrameQueue.replay(false);
                com.hmc.zenkai.client.fx.KiSmoke.renderEmbers(world, event.getCamera(), event.getProjectionMatrix());
                world.bindWrite(true);
                if (active() && blurShader != null && compositeShader != null) {
                    bloom(main);
                    world.bindWrite(true);
                }
            } finally {
                mv.popMatrix();
                RenderSystem.applyModelViewMatrix();
            }
        } else {
            KiVfxFrameQueue.replay(false);
            com.hmc.zenkai.client.fx.KiSmoke.renderEmbers(world, event.getCamera(), event.getProjectionMatrix());
            world.bindWrite(true);
            if (active() && blurShader != null && compositeShader != null) {
                bloom(main);
                world.bindWrite(true);
            }
        }
        KiVfxFrameQueue.clear();
    }

    /** Color de {@code kiScene} si el bloom se dibujó en ESTE frame (0 si no): máscara del propio ki para los efectos de
     *  pantalla que no deben tocarlo (luz del ki, P4.8; distorsión, P4.5). Lo pone a 0 {@code PostFx} al empezar cada frame. */
    private static int maskThisFrame;
    /** Cámara y proyección del stage en curso, para la refracción (reconstruye la profundidad lineal). */
    private static net.minecraft.client.Camera frameCamera;
    private static org.joml.Matrix4f frameProjection;

    public static int maskTextureThisFrame() { return maskThisFrame; }

    public static void beginFrame() { maskThisFrame = 0; }

    private static void bloom(RenderTarget main) {
        ensureScene(main);
        kiScene.clear(Minecraft.ON_OSX);            // solo color: useDepth=false
        if (!attachMainDepth(main)) return;
        kiScene.bindWrite(true);
        KiVfxFrameQueue.replay(true);
        maskThisFrame = kiScene.getColorTextureId();

        EffectsQuality q = ClientConfig.fxQuality();
        int div = q.bloomDivisor();
        int w = main.width / div, h = main.height / div;
        TextureTarget glow;
        TextureTarget streak = null;
        GpuProfiler.begin(GpuProfiler.Stage.BLOOM_BLUR);
        if (ClientConfig.fxBloomStyle() == BloomStyle.WIDE && wideAvailable()) {
            glow = wide(w, h);
            if (tuned(KiVfxTuning.Param.BLOOM_STREAK) > 0f) streak = streak();
        } else {
            bloomA = FxTargets.color(bloomA, w, h, GL30.GL_RGBA16F, GL11.GL_LINEAR);
            bloomB = FxTargets.color(bloomB, w, h, GL30.GL_RGBA16F, GL11.GL_LINEAR);
            // Dos iteraciones H+V: la primera también reduce de resolución completa a la del blur.
            blurPass(kiScene, bloomA, 1f, 0f);
            blurPass(bloomA, bloomB, 0f, 1f);
            blurPass(bloomB, bloomA, 1f, 0f);
            blurPass(bloomA, bloomB, 0f, 1f);
            glow = bloomB;
        }
        GpuProfiler.end(GpuProfiler.Stage.BLOOM_BLUR);

        GpuProfiler.begin(GpuProfiler.Stage.BLOOM_COMPOSITE);
        compositePass(main, glow, streak);
        GpuProfiler.end(GpuProfiler.Stage.BLOOM_COMPOSITE);
        // Refracción y calor (P4.5): el glow difuminado de este frame es su campo; va aquí para tenerlo con y sin shaderpack.
        com.hmc.zenkai.client.fx.PostFx.distortAfterBloom(main, glow, kiScene.getColorTextureId(), frameCamera, frameProjection);
    }

    // ── Clásico ─────────────────────────────────────────────────────────────

    private static void blurPass(TextureTarget src, TextureTarget dst, float dirX, float dirY) {
        FxTargets.clearAndBind(dst);
        RenderSystem.setShader(() -> blurShader);
        RenderSystem.setShaderTexture(0, src.getColorTextureId());
        blurShader.safeGetUniform("TexelSize").set(1f / src.width, 1f / src.height);
        blurShader.safeGetUniform("BlurDir").set(dirX, dirY);
        drawOpaque();
    }

    // ── Ancho (dual-Kawase) ─────────────────────────────────────────────────

    /** Baja la escena por la cadena y vuelve a subir sumando cada nivel. @return el nivel 0 con el glow. */
    private static TextureTarget wide(int w, int h) {
        for (int i = 0; i < WIDE_LEVELS; i++) {
            MIPS[i] = FxTargets.color(MIPS[i], w >> i, h >> i, GL30.GL_RGBA16F, GL11.GL_LINEAR);
        }
        TextureTarget src = kiScene;
        for (int i = 0; i < WIDE_LEVELS; i++) {
            TextureTarget dst = MIPS[i];
            FxTargets.clearAndBind(dst);
            RenderSystem.setShader(() -> downShader);
            RenderSystem.setShaderTexture(0, src.getColorTextureId());
            downShader.safeGetUniform("TexelSize").set(1f / src.width, 1f / src.height);
            downShader.safeGetUniform("Karis").set(i == 0 ? 1f : 0f);
            drawOpaque();
            src = dst;
        }
        // Subida: cada nivel se SUMA sobre el de arriba (que conserva su propia bajada), pesando bloom.wide_falloff: con
        // peso 1 los cinco niveles sumaban ~5 veces la energía del clásico y lavaban a blanco (primera captura).
        float falloff = tuned(KiVfxTuning.Param.BLOOM_WIDE_FALLOFF);
        for (int i = WIDE_LEVELS - 1; i > 0; i--) {
            TextureTarget low = MIPS[i], high = MIPS[i - 1];
            high.bindWrite(true);
            RenderSystem.setShader(() -> upShader);
            RenderSystem.setShaderTexture(0, low.getColorTextureId());
            upShader.safeGetUniform("TexelSize").set(1f / low.width, 1f / low.height);
            upShader.safeGetUniform("Weight").set(falloff);
            drawAdditive();
        }
        return MIPS[0];
    }

    /** Estela horizontal desde el nivel 1 (la escena difuminada a la mitad de la del glow): dos pasadas con paso creciente. */
    private static TextureTarget streak() {
        TextureTarget src = MIPS[1];
        streakA = FxTargets.color(streakA, src.width, src.height, GL30.GL_RGBA16F, GL11.GL_LINEAR);
        streakB = FxTargets.color(streakB, src.width, src.height, GL30.GL_RGBA16F, GL11.GL_LINEAR);
        float threshold = tuned(KiVfxTuning.Param.BLOOM_STREAK_THRESHOLD);
        streakPass(src, streakA, 1f, threshold);
        streakPass(streakA, streakB, 4f, 0f);
        return streakB;
    }

    private static void streakPass(TextureTarget src, TextureTarget dst, float step, float threshold) {
        FxTargets.clearAndBind(dst);
        RenderSystem.setShader(() -> streakShader);
        RenderSystem.setShaderTexture(0, src.getColorTextureId());
        streakShader.safeGetUniform("TexelSize").set(1f / src.width, 1f / src.height);
        streakShader.safeGetUniform("Step").set(step);
        streakShader.safeGetUniform("Threshold").set(threshold);
        drawOpaque();
    }

    // ── Composición ─────────────────────────────────────────────────────────

    private static void compositePass(RenderTarget main, TextureTarget bloom, TextureTarget streak) {
        main.bindWrite(true);
        boolean wide = ClientConfig.fxBloomStyle() == BloomStyle.WIDE && wideAvailable();
        RenderSystem.setShader(() -> compositeShader);
        RenderSystem.setShaderTexture(0, bloom.getColorTextureId());
        if (streak != null) RenderSystem.setShaderTexture(1, streak.getColorTextureId());
        // De día el bloom suma un halo blanco sobre un cielo ya claro (lavado de día, P4.11): se atenúa con la luz de día.
        compositeShader.safeGetUniform("Intensity").set(tuned(wide
                ? KiVfxTuning.Param.BLOOM_WIDE_INTENSITY : KiVfxTuning.Param.BLOOM_INTENSITY)
                * KiVfxRenderTypes.dayEmitMul(KiVfxTuning.Param.KI_DAY_BLOOM));
        compositeShader.safeGetUniform("Knee").set(tuned(KiVfxTuning.Param.BLOOM_KNEE));
        // Limit > Knee siempre: el shader divide por (Limit - Knee).
        compositeShader.safeGetUniform("Limit").set(Math.max(tuned(KiVfxTuning.Param.BLOOM_LIMIT),
                tuned(KiVfxTuning.Param.BLOOM_KNEE) + 0.01f));
        compositeShader.safeGetUniform("StreakWeight").set(streak != null ? tuned(KiVfxTuning.Param.BLOOM_STREAK) : 0f);
        // Sin depth test a propósito: el bloom es de pantalla y su derrame alrededor de una
        // fuente VISIBLE es correcto. La oclusión ya se resolvió al dibujar en kiScene.
        // ONE, ONE: el shader ya entrega la energía final (alfa 0, el alfa del main no se toca).
        drawAdditive();
    }

    private static float tuned(KiVfxTuning.Param p) {
        return KiVfxTuning.get(p, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
    }

    /** Quad sin mezcla ni depth (escribe el target entero). */
    private static void drawOpaque() {
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.fullscreenQuad();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Quad con mezcla aditiva (ONE, ONE), sin depth. */
    private static void drawAdditive() {
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.fullscreenQuad();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }
}
