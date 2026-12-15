package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.overlay.SenseKiClientState;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.jetbrains.annotations.Nullable;

/**
 * Viñeta de presencia (P4.2 de {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}, 2026-11-29): los bordes de la pantalla se
 * oscurecen poco a poco cuando hay cerca un poder ABRUMADOR (categoría {@code STRENGTH_OVERWHELMING}, x4 o más, del escaneo
 * del Ki Sense). Es la presión del anime antes de que el rival se mueva.
 *
 * <p>Reglas:
 * <ul>
 *   <li>SOLO con el sentir el ki encendido (misma condición que {@code SenseKiOverlayRenderer}): sin sentido no hay dato de
 *       fuerza relativa y no se inventa. El scouter no la activa: el scouter mide, no siente.</li>
 *   <li>Primera capa de GUI propia del mod ({@link RegisterGuiLayersEvent}), encima de {@code CAMERA_OVERLAYS} (calabaza,
 *       nieve en polvo, portal) y DEBAJO del resto de la HUD: nunca tapa barras ni texto.</li>
 *   <li>Pleno a 8 bloques o menos, nada a 32 o más, con curva suave entre medias. La subida tarda ~1 s y la bajada ~2 s
 *       (suavizado exponencial con el reloj de {@link PostFx}: pausa con el juego). Histéresis en el corte x4: la presencia que
 *       ya oscurecía sigue contando mientras sea SUPERIOR, para que un rival justo en el límite no la haga parpadear.</li>
 *   <li>{@code fx.presence_vignette} la apaga; {@code fx.quality} Apagada también. Visible con shaderpack (es GUI).</li>
 *   <li>Dibujo: una textura de degradado radial generada en memoria (sin bandas, a diferencia de las bandas de
 *       {@code LongTransformScene.vignette}) estirada a la pantalla con filtrado lineal.</li>
 * </ul>
 * Negra a 0,35 de opacidad máxima: elegida por el usuario en la maqueta del 2026-11-29 frente a 0,5 y frente a teñirla del
 * color del aura del fuerte. {@code /zkvfx presence <0..1> [segundos]} la fuerza para verla sin rival;
 * {@code /zkvfx set fx.presence_max} ajusta la intensidad en vivo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class PresenceVignette {
    private PresenceVignette() {}

    private static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "presence_vignette");
    private static final ResourceLocation TEX_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "dynamic/presence_vignette");
    private static final int TEX = 128;

    private static final double FULL_AT = 8.0, NONE_AT = 32.0;
    /** Constantes de tiempo (s): 3·tau ≈ 95 %, así que sube en ~1 s y baja en ~2 s. */
    private static final double TAU_UP = 0.33, TAU_DOWN = 0.67;

    private static @Nullable DynamicTexture texture;
    /** Objetivo 0..1 calculado cada tick y valor suavizado por frame. */
    private static float target, value;
    private static int latchedId = -1;
    /** Ticks que lleva oscureciendo la presencia actual: la viñeta es un PULSO, no un estado (ver {@link #pulse}). */
    private static int pulseTicks;
    private static double lastClock = -1;
    private static final double[] DIST = new double[1];

    /** Pleno durante 4 s, baja en 3 s hasta un residuo y ahí se queda: las esquinas (y la HUD de vida, que vive en la
     *  esquina) vuelven a verse aunque el fuerte siga cerca. Pedido del usuario, 2026-12-02. */
    private static final int HOLD_TICKS = 80, FADE_TICKS = 60;
    private static final float RESIDUAL = 0.25f;

    private static float pulse(int ticks) {
        if (ticks <= HOLD_TICKS) return 1f;
        float k = Mth.clamp((ticks - HOLD_TICKS) / (float) FADE_TICKS, 0f, 1f);
        return 1f - (1f - RESIDUAL) * k * k * (3f - 2f * k);
    }

    /** {@code /zkvfx presence}: valor forzado hasta {@link #debugUntil} (reloj de PostFx); < 0 = sin forzar. */
    private static float debugLevel = -1f;
    private static double debugUntil;

    public static void debugForce(float level, double seconds) {
        debugLevel = Mth.clamp(level, 0f, 1f);
        debugUntil = PostFx.clock() + Math.max(0.1, seconds);
    }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS, LAYER_ID, PresenceVignette::render);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        target = 0f;
        if (debugLevel >= 0f) {
            if (PostFx.clock() < debugUntil) { target = debugLevel; return; }
            debugLevel = -1f;
        }
        if (mc.player == null || mc.level == null || !enabled()) { latchedId = -1; pulseTicks = 0; return; }
        boolean sense = SenseKiClientState.isOn()
                && SkillEffects.senseLevel(mc.player) > 0 && SenseKiClientState.level() > 0;
        if (!sense) { latchedId = -1; pulseTicks = 0; return; }
        var eye = mc.player.getEyePosition();
        int id = SenseKiClientState.nearestAtLeast(eye.x, eye.y, eye.z, SenseKiDataPacket.STRENGTH_OVERWHELMING,
                latchedId, SenseKiDataPacket.STRENGTH_SUPERIOR, DIST);
        // Presencia nueva (o ninguna): el pulso vuelve a empezar. Mientras sea la misma, solo avanza.
        if (id < 0 || id != latchedId) pulseTicks = 0;
        latchedId = id;
        if (id < 0) return;
        pulseTicks++;
        double d = Math.sqrt(DIST[0]);
        float t = (float) Mth.clamp((NONE_AT - d) / (NONE_AT - FULL_AT), 0.0, 1.0);
        target = t * t * (3f - 2f * t) * pulse(pulseTicks);
    }

    private static boolean enabled() {
        return ClientConfig.fxPresenceVignette() && ClientConfig.fxQuality().postFx();
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        double now = PostFx.clock();
        double dt = lastClock < 0 ? 0 : Math.max(0, now - lastClock);
        lastClock = now;
        if (!enabled() && debugLevel < 0f) { value = 0f; return; }
        double tau = target > value ? TAU_UP : TAU_DOWN;
        value += (float) ((target - value) * (1.0 - Math.exp(-dt / tau)));
        if (value < 0.004f) return;

        float max = KiVfxTuning.get(KiVfxTuning.Param.FX_PRESENCE_MAX,
                (com.hmc.zenkai.feature.technique.KiTechniqueType) null);

        ensureTexture();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        // Sin escribir profundidad: cada capa de GUI va 200 más adelante en Z que la anterior, y la HUD propia se pinta
        // en RenderGuiEvent.Post a Z=0. Con profundidad escrita, las barras de vida, stamina y ki que caían bajo la
        // viñeta no pasaban la prueba y DESAPARECÍAN mientras hubiera un rival abrumador cerca.
        RenderSystem.depthMask(false);
        g.setColor(0f, 0f, 0f, Mth.clamp(value * max, 0f, 1f));
        g.blit(TEX_ID, 0, 0, g.guiWidth(), g.guiHeight(), 0f, 0f, TEX, TEX, TEX, TEX);
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** Degradado radial blanco con alfa (el color lo pone {@code setColor}): transparente en el centro, opaco en las esquinas. */
    private static void ensureTexture() {
        if (texture != null) return;
        NativeImage img = new NativeImage(TEX, TEX, false);
        for (int y = 0; y < TEX; y++) {
            for (int x = 0; x < TEX; x++) {
                float nx = (x + 0.5f) / TEX * 2f - 1f, ny = (y + 0.5f) / TEX * 2f - 1f;
                float rr = (float) Math.sqrt(nx * nx + ny * ny);
                float t = Mth.clamp((rr - 0.55f) / (1.25f - 0.55f), 0f, 1f);
                int a = Math.round(t * t * (3f - 2f * t) * 255f);
                img.setPixelRGBA(x, y, (a << 24) | 0xFFFFFF);
            }
        }
        texture = new DynamicTexture(img);
        texture.setFilter(true, false);
        Minecraft.getInstance().getTextureManager().register(TEX_ID, texture);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        target = value = 0f;
        latchedId = -1;
        debugLevel = -1f;
    }
}
