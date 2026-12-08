package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxBloomPipeline;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.mojang.blaze3d.platform.GlStateManager;
import com.hmc.zenkai.compat.IrisCompat;
import com.hmc.zenkai.config.ClientConfig;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.util.Mth;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Gestor ÚNICO de efectos de pantalla breves (P4.12 de {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}, 2026-11-27): una
 * cola de efectos con duración, un orden fijo de pasadas y un solo sitio donde se copian la escena y se vuelve al framebuffer.
 * Inquilinos: la luz del ki sobre el mundo (P4.8, {@link KiLights}), la onda de choque (P4.6), el fotograma de impacto (P4.7) y
 * la aberración cromática del estampido sónico.
 *
 * <p>Reglas comunes:
 * <ul>
 *   <li>Se compone en AFTER_LEVEL, con o sin shaderpack (con pack, lo anterior a su compuesto se pierde; lección del humo
 *       del Legendario) y nunca en el pase de sombras de Iris. Por defecto funciona TAMBIÉN con shaderpack: solo se apagará
 *       con pack el efecto que se pruebe y falle sin arreglo (decisión del usuario, 2026-11-27). AFTER_LEVEL va antes del GUI:
 *       ningún efecto tapa la HUD.</li>
 *   <li>PASADA PROPIA, nunca {@code GameRenderer.loadEffect}: ese canal es el de los post-efectos de vanilla (la vista de
 *       espectador de un creeper, de una araña…) y cargar uno propio los pisaría.</li>
 *   <li>El reloj de los efectos es TIEMPO DE JUEGO SIN PAUSA: se acumula el tiempo real de cada frame solo si el juego no
 *       está en pausa, así un efecto no se consume con el menú de pausa abierto.</li>
 *   <li>La cola se vacía al salir del mundo y al cambiar de dimensión o reaparecer.</li>
 *   <li>Lo gobierna {@code fx.quality} (Apagada = nada); cada efecto mantiene además su propio interruptor.</li>
 * </ul>
 *
 * <p>La onda de choque NO lee el depth para saber si está tapada: con shaderpack el depth enganchado es del pack y no es
 * fiable. Se proyecta el punto en CPU (detrás de la cámara = no se dibuja) y un rayo de bloques cámara→punto cada pocos
 * frames decide si la tapa una pared (fundido, no corte).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class PostFx {
    private PostFx() {}

    /** Tipos de efecto. El orden de las constantes es el orden de las pasadas: distorsión → fotograma → aberración. La luz del
     *  ki (P4.8) no es un efecto con duración sino una pasada por frame mientras haya fuentes, y va ANTES de los demás. */
    public enum Kind { SHOCKWAVE, IMPACT_FRAME, CHROMATIC }

    /** Estilos del fotograma de impacto (uniform {@code Style}). */
    public static final int STYLE_NORMAL = 0, STYLE_BLACK_FLASH = 1;

    /** Ondas simultáneas como mucho (cuatro vec4 en el shader). */
    private static final int MAX_WAVES = 4;

    private static final class Effect {
        final Kind kind;
        final double start, duration;
        final float strength;
        final @Nullable Vec3 pos;
        final float radius;
        final int style;
        /** Onda: 1 = a la vista, 0 = tapada; se mueve con fundido hacia {@link #visibleTarget}. */
        float visible = 1f, visibleTarget = 1f;
        int frames;

        Effect(Kind kind, double start, double duration, float strength, @Nullable Vec3 pos, float radius, int style) {
            this.kind = kind;
            this.start = start;
            this.duration = duration;
            this.strength = strength;
            this.pos = pos;
            this.radius = radius;
            this.style = style;
        }
    }

    private static final List<Effect> ACTIVE = new ArrayList<>();
    /** Reloj sin pausa, en segundos. */
    private static double clock;
    private static long lastFrameNs = -1;
    /**
     * Cámara lenta de depuración ({@code /zkvfx blackflash ... <lento>}): el reloj avanza a esta fracción del tiempo real
     * hasta que llega a {@link #slowUntil} y vuelve solo a 1. Solo afecta a lo que cuelga de este reloj (efectos de pantalla
     * y {@link BlackFlashFx}); las partículas vainilla siguen a su ritmo de ticks.
     */
    private static double timeScale = 1.0;
    private static double slowUntil = -1.0;
    /** Último fotograma de impacto (reloj sin pausa), para el enfriamiento. */
    private static double lastFrameAt = -1.0e9;

    private static @Nullable ShaderInstance chromaticShader;
    private static @Nullable ShaderInstance shockShader;
    private static @Nullable ShaderInstance frameShader;
    private static @Nullable TextureTarget sceneCopy;
    private static @Nullable ShaderInstance lightsShader;
    private static @Nullable ShaderInstance lightsApplyShader;
    /** Luz del ki de este frame (solo la luz, RGBA16F), a la resolución que marque la calidad. */
    private static @Nullable TextureTarget lightTarget;
    private static @Nullable ShaderInstance distortShader;

    @SubscribeEvent
    public static void onRegisterShaders(RegisterShadersEvent e) {
        chromaticShader = null;
        shockShader = null;
        frameShader = null;
        register(e, "sonic_chromatic", s -> chromaticShader = s);
        register(e, "fx_shockwave", s -> shockShader = s);
        register(e, "fx_impact_frame", s -> frameShader = s);
        lightsShader = null;
        lightsApplyShader = null;
        register(e, "fx_ki_lights", s -> lightsShader = s);
        register(e, "fx_ki_lights_apply", s -> lightsApplyShader = s);
        distortShader = null;
        register(e, "fx_distort", s -> distortShader = s);
    }

    private static void register(RegisterShadersEvent e, String name, Consumer<ShaderInstance> sink) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name);
        try {
            e.registerShader(new ShaderInstance(e.getResourceProvider(), id, DefaultVertexFormat.POSITION_TEX), sink);
        } catch (Exception ex) {
            Zenkai.LOGGER.error("[Zenkai] El shader {} NO cargó ({}): ese efecto de pantalla queda apagado.", id, ex.toString());
        }
    }

    // ------------------------------------------------------------------ API

    /** Aberración cromática radial de {@code seconds} segundos, con caída cuadrática desde {@code strength} (0..1). */
    public static void chromatic(float strength, double seconds) {
        push(new Effect(Kind.CHROMATIC, clock, Math.max(0.01, seconds), strength, null, 0f, 0));
    }

    /**
     * Onda de choque centrada en el punto 3D {@code pos}, con {@code radius} = radio de la detonación en bloques (decide el
     * tamaño en pantalla y hasta qué distancia se ve). Respeta {@code fx.shockwave}.
     */
    public static void shockwave(Vec3 pos, float radius) {
        if (!ClientConfig.fxShockwave()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameRenderer == null) return;
        double maxDist = 32.0 + radius * 6.0;
        if (mc.gameRenderer.getMainCamera().getPosition().distanceToSqr(pos) > maxDist * maxDist) return;
        double secs = Math.max(0.1, tune(KiVfxTuning.Param.FX_SHOCK_SECONDS)) * shockDurationScale(radius);
        push(new Effect(Kind.SHOCKWAVE, clock, secs, shockStrengthScale(radius), pos, Math.max(0.5f, radius), 0));
    }

    /** Fuerza de la distorsión según el radio: ×0,75 en una onda pequeña, ×1,0 hacia radio 3,5 y TOPE FIJO de ×1,35 (a propósito sin opción de
     *  config: es la red de seguridad contra marear; una onda enorme se ve más ancha y más lejos, no más violenta de lo que ya es). */
    static float shockStrengthScale(float radius) {
        return Mth.clamp(0.55f + 0.13f * radius, 0.75f, 1.35f);
    }

    /** Duración según el radio: ×0,9 a ×1,25 (tope fijo, mismo motivo que {@link #shockStrengthScale}). */
    static float shockDurationScale(float radius) {
        return Mth.clamp(0.8f + 0.06f * radius, 0.9f, 1.25f);
    }

    /**
     * Fotograma de impacto (2-3 ticks de blanco y negro). Respeta {@code fx.impact_flashes} y un enfriamiento (2 s de fábrica)
     * para que no se dispare en cadena; el estilo Black Flash se salta el enfriamiento: es raro y es el que más se tiene que ver.
     */
    public static void impactFrame(int style) {
        if (ClientConfig.fxImpactFlashes() == ImpactFlashes.NONE) return;
        double cd = tune(KiVfxTuning.Param.FX_FRAME_COOLDOWN);
        if (style != STYLE_BLACK_FLASH && clock - lastFrameAt < cd) return;
        lastFrameAt = clock;
        double secs = style == STYLE_BLACK_FLASH ? 0.15 : 0.10;
        push(new Effect(Kind.IMPACT_FRAME, clock, secs, 1f, null, 0f, style));
    }

    /** Solo el puente de desarrollo: fotograma de la duración pedida, sin enfriamiento, para fotografiarlo. */
    public static void debugImpactFrame(int style, double seconds) {
        lastFrameAt = clock;
        push(new Effect(Kind.IMPACT_FRAME, clock, Math.max(0.02, seconds), 1f, null, 0f, style));
    }

    private static void push(Effect fx) {
        if (!ClientConfig.fxQuality().postFx()) return;
        if (fx.kind == Kind.SHOCKWAVE) {
            // Varias ondas a la vez (dos explosiones seguidas se ven las dos); pasado el tope se cae la más vieja.
            long n = ACTIVE.stream().filter(e -> e.kind == Kind.SHOCKWAVE).count();
            if (n >= MAX_WAVES) {
                for (int i = 0; i < ACTIVE.size(); i++) {
                    if (ACTIVE.get(i).kind == Kind.SHOCKWAVE) { ACTIVE.remove(i); break; }
                }
            }
        } else {
            // Un efecto del mismo tipo sustituye al anterior: dos estampidos seguidos no suman el doble de separación.
            ACTIVE.removeIf(e -> e.kind == fx.kind);
        }
        ACTIVE.add(fx);
    }

    /** Valor global de un parámetro de calibración de {@code /zkvfx}. */
    private static float tune(KiVfxTuning.Param p) {
        return KiVfxTuning.get(p, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
    }

    public static boolean anyActive() { return !ACTIVE.isEmpty(); }

    public static void clear() { ACTIVE.clear(); timeScale = 1.0; KiLights.clearAll(); }

    /** Reloj sin pausa en segundos (lo usan otros efectos breves para no correr con el juego en pausa). */
    public static double clock() { return clock; }

    /**
     * Solo depuración: los próximos {@code effectSeconds} (medidos en el reloj de los efectos) pasan {@code factor} veces más
     * despacio, para ver efectos de décimas de segundo. Factor 1 o menos = velocidad normal.
     */
    public static void slowMotion(double factor, double effectSeconds) {
        timeScale = factor <= 1.0 ? 1.0 : 1.0 / factor;
        slowUntil = clock + Math.max(0.0, effectSeconds);
    }

    // ------------------------------------------------------------------ reloj y ciclo de vida

    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre e) {
        long now = System.nanoTime();
        if (lastFrameNs >= 0 && !Minecraft.getInstance().isPaused()) {
            clock += Math.min(0.25, (now - lastFrameNs) / 1.0e9) * timeScale;
            if (timeScale != 1.0 && clock >= slowUntil) timeScale = 1.0;
        }
        lastFrameNs = now;
        KiLights.beginFrame();
        KiVfxBloomPipeline.beginFrame();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        clear();
        sceneCopy = FxTargets.destroy(sceneCopy);
        lightTarget = FxTargets.destroy(lightTarget);
    }

    /** Respawn y cambio de dimensión: el jugador local se recrea. */
    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone e) { clear(); }

    // ------------------------------------------------------------------ composición

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL || (ACTIVE.isEmpty() && !KiLights.any())) return;
        if (IrisCompat.renderingShadowPass()) return;
        if (!ClientConfig.fxQuality().postFx()) { clear(); return; }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        if (ClientConfig.fxKiLights() && KiLights.any()) {
            GpuProfiler.begin(GpuProfiler.Stage.KI_LIGHTS);
            drawLights(main, e.getCamera(), e.getProjectionMatrix());
            GpuProfiler.end(GpuProfiler.Stage.KI_LIGHTS);
        }
        ACTIVE.removeIf(fx -> clock - fx.start >= fx.duration);
        if (ACTIVE.isEmpty()) return;

        GpuProfiler.begin(GpuProfiler.Stage.POST_FX);
        drawShockwaves(main, e.getCamera(), e.getProjectionMatrix());
        for (Effect fx : ACTIVE) {
            if (fx.kind != Kind.IMPACT_FRAME) continue;
            drawImpactFrame(main, fx.style);
        }
        for (Effect fx : ACTIVE) {
            if (fx.kind != Kind.CHROMATIC) continue;
            float t = (float) ((clock - fx.start) / fx.duration);
            float fade = (1f - t) * (1f - t);
            drawChromatic(main, fx.strength * fade);
        }
        GpuProfiler.end(GpuProfiler.Stage.POST_FX);
    }

    /** Copia la escena del framebuffer enganchado (de Iris con pack) y dibuja encima un quad con {@code sh} leyendo la copia. */
    private static void drawPass(RenderTarget main, ShaderInstance sh, Consumer<ShaderInstance> uniforms) {
        int fbo = FxTargets.boundFramebuffer();
        sceneCopy = FxTargets.color(sceneCopy, main.width, main.height, GL11.GL_RGBA8, GL11.GL_NEAREST);
        FxTargets.copyColor(fbo, sceneCopy, main);
        uniforms.accept(sh);
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, sceneCopy.getColorTextureId());
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.fullscreenQuad();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    private static void drawChromatic(RenderTarget main, float strength) {
        ShaderInstance sh = chromaticShader;
        if (sh == null || strength <= 0.001f) return;
        drawPass(main, sh, s -> s.safeGetUniform("Strength").set(strength));
    }

    private static void drawImpactFrame(RenderTarget main, int style) {
        ShaderInstance sh = frameShader;
        if (sh == null) return;
        ImpactFlashes mode = ClientConfig.fxImpactFlashes();
        if (mode == ImpactFlashes.NONE) return;
        float contrast = tune(KiVfxTuning.Param.FX_FRAME_CONTRAST);
        drawPass(main, sh, s -> {
            s.safeGetUniform("Mode").set((float) mode.shaderMode());
            s.safeGetUniform("Style").set((float) style);
            s.safeGetUniform("Contrast").set(contrast);
        });
    }

    /** Las ondas activas en UNA pasada (hasta cuatro). */
    private static void drawShockwaves(RenderTarget main, Camera camera, Matrix4f projection) {
        ShaderInstance sh = shockShader;
        if (sh == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 cam = camera.getPosition();
        Matrix4f view = new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf()));
        Matrix4f viewProj = new Matrix4f(projection).mul(view);
        float baseStrength = tune(KiVfxTuning.Param.FX_SHOCK_STRENGTH);
        float baseThick = tune(KiVfxTuning.Param.FX_SHOCK_THICKNESS);
        float aspect = main.height > 0 ? (float) main.width / main.height : 1f;

        float[][] waves = new float[MAX_WAVES][4];
        float[] thick = new float[MAX_WAVES];
        int n = 0;
        for (Effect fx : ACTIVE) {
            if (fx.kind != Kind.SHOCKWAVE || fx.pos == null || n >= MAX_WAVES) continue;
            Vec3 rel = fx.pos.subtract(cam);
            double dist = rel.length();
            // Oclusión: un rayo de bloques cada 4 frames (el primero, al nacer); la visibilidad se funde, no salta.
            if (fx.frames++ % 4 == 0) {
                fx.visibleTarget = occluded(mc, cam, fx.pos) ? 0f : 1f;
                if (fx.frames == 1) fx.visible = fx.visibleTarget;
            }
            fx.visible += (fx.visibleTarget - fx.visible) * 0.35f;

            Vector4f clip = viewProj.transform(new Vector4f((float) rel.x, (float) rel.y, (float) rel.z, 1f));
            if (clip.w <= 0.05f) continue; // detrás de la cámara: de espaldas no se ve
            float u = clip.x / clip.w * 0.5f + 0.5f;
            float v = clip.y / clip.w * 0.5f + 0.5f;

            float t = (float) ((clock - fx.start) / fx.duration);
            float ease = 1f - (1f - t) * (1f - t) * (1f - t);
            // Radio de la detonación en pantalla, en fracciones del alto (m11 = 1/tan(fov/2)).
            float screenR = (float) (projection.m11() * fx.radius / (2.0 * Math.max(0.5, dist)));
            float maxR = Math.min(1.4f, Math.max(0.12f, screenR * 1.3f));
            float radius = maxR * ease;
            double maxDist = 32.0 + fx.radius * 6.0;
            float distFade = (float) Math.max(0.0, 1.0 - dist / maxDist);
            float strength = baseStrength * fx.strength * (1f - t) * (1f - t) * distFade * fx.visible;
            if (strength <= 0.002f) continue;
            // Margen fuera de pantalla: el centro puede quedar fuera y el anillo verse entrar por el borde.
            if (u + radius < -0.2f || u - radius / aspect > 1.2f || v + radius < -0.2f || v - radius > 1.2f) continue;
            waves[n][0] = u;
            waves[n][1] = v;
            waves[n][2] = radius;
            waves[n][3] = strength;
            thick[n] = baseThick * (0.6f + 0.4f * Math.min(1f, maxR / 0.4f)) * (1f - 0.5f * t);
            n++;
        }
        if (n == 0) return;
        drawPass(main, sh, s -> {
            for (int i = 0; i < MAX_WAVES; i++) {
                s.safeGetUniform("Wave" + i).set(waves[i][0], waves[i][1], waves[i][2], waves[i][3]);
            }
            s.safeGetUniform("Thickness").set(thick[0], thick[1], thick[2], thick[3]);
            s.safeGetUniform("Aspect").set(aspect);
        });
    }

    /**
     * Luz del ki sobre el mundo (P4.8). Tres pasos: (1) {@code fx_ki_lights} escribe SOLO la luz en {@link #lightTarget}
     * leyendo el depth principal (con shaderpack, el mismo depth que ya usa el bloom bajo pack); (2) se aplica con mezcla
     * (DST_COLOR, ONE) = escena·(1 + luz·Gain): ilumina como una luz de verdad, más donde hay superficie clara; (3) mezcla
     * «pantalla» (ONE_MINUS_DST_COLOR, ONE) = escena + luz·Fill·(1 − escena): tiñe lo casi negro de una cueva o de la noche y
     * apenas toca lo que ya está claro. Medido en capturas: con solo el paso (2) a ganancia 2,5 la noche ganaba un 20 % (flojo)
     * y a 4-5 el suelo de día quemaba junto a la fuente; repartido entre los dos pasos se lee de noche sin quemar de día. El destino nunca se lee como textura y el
     * depth no está enganchado a {@link #lightTarget}: sin bucle de realimentación.
     */
    private static void drawLights(RenderTarget main, Camera camera, Matrix4f projection) {
        ShaderInstance sh = lightsShader, apply = lightsApplyShader;
        if (sh == null || apply == null) return;
        Vec3 cam = camera.getPosition();
        List<KiLights.Light> lights = KiLights.pick(cam, clock);
        if (lights.isEmpty()) return;

        float radiusMul = tune(KiVfxTuning.Param.FX_LIGHT_RADIUS);
        float[][] a = new float[KiLights.MAX][4], b = new float[KiLights.MAX][4], c = new float[KiLights.MAX][4];
        int n = 0;
        for (KiLights.Light l : lights) {
            a[n][0] = (float) (l.a().x - cam.x); a[n][1] = (float) (l.a().y - cam.y); a[n][2] = (float) (l.a().z - cam.z);
            a[n][3] = l.radius() * radiusMul;
            b[n][0] = (float) (l.b().x - cam.x); b[n][1] = (float) (l.b().y - cam.y); b[n][2] = (float) (l.b().z - cam.z);
            b[n][3] = l.intensity();
            c[n][0] = l.r(); c[n][1] = l.g(); c[n][2] = l.bl();
            n++;
        }
        Matrix4f view = new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf()));
        Matrix4f inv = new Matrix4f(projection).mul(view).invert();
        int mask = KiVfxBloomPipeline.maskTextureThisFrame();

        int fbo = FxTargets.boundFramebuffer();
        int div = ClientConfig.fxQuality() == EffectsQuality.FULL ? 1 : 2;
        lightTarget = FxTargets.color(lightTarget, main.width / div, main.height / div, GL30.GL_RGBA16F, GL11.GL_LINEAR);
        FxTargets.clearAndBind(lightTarget);
        for (int i = 0; i < KiLights.MAX; i++) {
            sh.safeGetUniform("LightA" + i).set(a[i][0], a[i][1], a[i][2], a[i][3]);
            sh.safeGetUniform("LightB" + i).set(b[i][0], b[i][1], b[i][2], b[i][3]);
            sh.safeGetUniform("LightC" + i).set(c[i][0], c[i][1], c[i][2], c[i][3]);
        }
        sh.safeGetUniform("InvViewProj").set(inv);
        sh.safeGetUniform("UseMask").set(mask > 0 ? 1f : 0f);
        sh.setSampler("DepthSampler", main.getDepthTextureId());
        sh.setSampler("MaskSampler", mask > 0 ? mask : main.getDepthTextureId());
        RenderSystem.setShader(() -> sh);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.fullscreenQuad();

        FxTargets.restore(fbo, main);
        RenderSystem.setShader(() -> apply);
        RenderSystem.setShaderTexture(0, lightTarget.getColorTextureId());
        RenderSystem.enableBlend();
        apply.safeGetUniform("Scale").set(tune(KiVfxTuning.Param.FX_LIGHT_GAIN));
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.DST_COLOR, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
        FxTargets.fullscreenQuad();
        float fill = tune(KiVfxTuning.Param.FX_LIGHT_FILL);
        if (fill > 0f) {
            apply.safeGetUniform("Scale").set(fill);
            RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR, GlStateManager.DestFactor.ONE,
                    GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE);
            FxTargets.fullscreenQuad();
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /**
     * Refracción y calor (P4.5). La llama {@code KiVfxBloomPipeline} justo después de componer el bloom, con o sin shaderpack:
     * es el único momento en que existe el glow difuminado ({@code glow}) que hace de campo de calor, y así va en el mismo
     * sitio que el bloom en los dos casos (sin pack AFTER_PARTICLES, con pack AFTER_LEVEL). Sin bloom (calidad Baja, bloom
     * apagado) no hay campo y no hay refracción. La fuerza sale del calor del frame ({@link KiLights#heatThisFrame}): solo ki
     * grande y auras altas.
     */
    public static void distortAfterBloom(RenderTarget main, TextureTarget glow, int mask, Camera camera, Matrix4f projection) {
        ShaderInstance sh = distortShader;
        if (sh == null || !ClientConfig.fxDistortion() || !ClientConfig.fxQuality().postFx()) return;
        if (IrisCompat.renderingShadowPass()) return;
        float heat = KiLights.heatThisFrame(clock);
        float strength = heat * tune(KiVfxTuning.Param.FX_HEAT_STRENGTH);
        // Calor pegado a la silueta (P4.10 a): el campo compartido del contorno (A = calor de cada ranura). Va aunque el ki no
        // caliente nada (un Legendario cargando sin técnica grande).
        int silField = com.hmc.zenkai.client.aura.silhouette.SilhouetteFlameRenderer.heatFieldTexture();
        float silStrength = silField == 0 ? 0f
                : com.hmc.zenkai.client.aura.silhouette.SilhouetteFlameRenderer.heatFieldMax() > 0f
                        ? tune(KiVfxTuning.Param.FX_AURA_HEAT) * tune(KiVfxTuning.Param.FX_HEAT_STRENGTH) : 0f;
        if (strength <= 0.01f && silStrength <= 0.01f) return;
        GpuProfiler.begin(GpuProfiler.Stage.DISTORT);
        float aspect = main.height > 0 ? (float) main.width / main.height : 1f;
        float maxOff = tune(KiVfxTuning.Param.FX_HEAT_MAX);
        int fbo = FxTargets.boundFramebuffer();
        sceneCopy = FxTargets.color(sceneCopy, main.width, main.height, GL11.GL_RGBA8, GL11.GL_NEAREST);
        FxTargets.copyColor(fbo, sceneCopy, main);
        sh.safeGetUniform("GlowTexel").set(1f / glow.width, 1f / glow.height);
        sh.safeGetUniform("Strength").set(strength);
        sh.safeGetUniform("MaxOffset").set(maxOff);
        sh.safeGetUniform("Time").set((float) (clock % 1000.0));
        sh.safeGetUniform("Aspect").set(aspect);
        sh.setSampler("GlowSampler", glow.getColorTextureId());
        sh.setSampler("MaskSampler", mask);
        sh.setSampler("DepthSampler", main.getDepthTextureId());
        sh.setSampler("SilSampler", silField != 0 ? silField : glow.getColorTextureId());
        sh.safeGetUniform("SilStrength").set(silStrength);
        Matrix4f view = new Matrix4f().rotation(camera.rotation().conjugate(new Quaternionf()));
        sh.safeGetUniform("InvViewProj").set(new Matrix4f(projection).mul(view).invert());
        sh.safeGetUniform("NearCut").set(KiLights.nearestHeatDistance(camera.getPosition()));
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, sceneCopy.getColorTextureId());
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        FxTargets.fullscreenQuad();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        GpuProfiler.end(GpuProfiler.Stage.DISTORT);
    }

    /** ¿Un bloque sólido entre la cámara y el punto? Se acorta el rayo un bloque: la detonación suele estar pegada a una cara. */
    private static boolean occluded(Minecraft mc, Vec3 cam, Vec3 pos) {
        if (mc.level == null || mc.player == null) return false;
        Vec3 d = pos.subtract(cam);
        double len = d.length();
        if (len < 1.5) return false;
        Vec3 end = cam.add(d.scale((len - 1.0) / len));
        HitResult hit = mc.level.clip(new ClipContext(cam, end, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() != HitResult.Type.MISS;
    }
}
