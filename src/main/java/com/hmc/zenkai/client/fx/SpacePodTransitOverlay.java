package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.mojang.math.Axis;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

/**
 * Transición de estrellas del viaje en nave: tapa el salto de dimensión. Se pinta como capa del HUD y también encima de la
 * pantalla de carga de vanilla; no se va hasta que esa pantalla se ha cerrado.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SpacePodTransitOverlay {
    private SpacePodTransitOverlay() {}

    private static final int FADE_IN = 10;
    private static final int FADE_OUT = 14;
    /** Mínimo a pantalla completa, aunque el destino cargue al instante. */
    private static final int MIN_HOLD = 30;
    /** Red de seguridad: ninguna carga deja las estrellas puestas para siempre. */
    private static final int MAX_AGE = 600;
    private static final int STARS = 170;

    private static int age = -1;
    private static int fadeOutFrom = -1;

    public static void start() {
        age = 0;
        fadeOutFrom = -1;
    }

    private static void stop() {
        age = -1;
        fadeOutFrom = -1;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        if (age < 0) return;
        age++;
        boolean loading = Minecraft.getInstance().screen instanceof ReceivingLevelScreen;
        if (fadeOutFrom < 0 && (age >= MAX_AGE || (age >= FADE_IN + MIN_HOLD && !loading))) fadeOutFrom = age;
        if (fadeOutFrom >= 0 && age - fadeOutFrom >= FADE_OUT) stop();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        stop();
    }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "space_pod_transit"),
                SpacePodTransitOverlay::renderLayer);
    }

    private static void renderLayer(GuiGraphics g, DeltaTracker dt) {
        if (Minecraft.getInstance().screen == null) render(g, dt.getGameTimeDeltaPartialTick(false));
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post e) {
        if (e.getScreen() instanceof ReceivingLevelScreen) render(e.getGuiGraphics(), e.getPartialTick());
    }

    private static void render(GuiGraphics g, float partial) {
        if (age < 0) return;
        float t = age + partial;
        float alpha = fadeOutFrom < 0
                ? Mth.clamp(t / FADE_IN, 0f, 1f)
                : Mth.clamp(1f - (t - fadeOutFrom) / FADE_OUT, 0f, 1f);
        int a = (int) (alpha * 255);
        if (a < 5) return;

        int w = g.guiWidth(), h = g.guiHeight();
        g.fill(0, 0, w, h, (a << 24) | 0x05060F);

        // Cada estrella sale del centro por su rayo, más larga y brillante cuanto más lejos.
        float reach = Mth.sqrt(w * w + h * h) * 0.5f;
        RandomSource r = RandomSource.create(7L);
        var pose = g.pose();
        for (int i = 0; i < STARS; i++) {
            float angle = r.nextFloat() * 360f;
            float speed = 0.012f + r.nextFloat() * 0.03f;
            float phase = Mth.frac(r.nextFloat() + t * speed);
            int color = i % 4 == 0 ? 0x9FDCFF : 0xFFFFFF;
            float dist = 4 + phase * phase * reach;
            int len = 2 + (int) (phase * phase * 28);
            int starAlpha = (int) (a * Mth.clamp(phase * 2.5f, 0f, 1f));
            if (starAlpha < 5) continue;
            pose.pushPose();
            pose.translate(w / 2f, h / 2f, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            g.fill((int) dist, 0, (int) dist + len, 1, (starAlpha << 24) | color);
            pose.popPose();
        }
    }
}
