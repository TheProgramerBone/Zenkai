package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.client.overlay.SenseKiOverlayRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Mira proyectada de la cámara de técnicas firma (P4.3, decisión del usuario del 2026-11-29). Durante el plano la cámara no está
 * en los ojos, así que la cruz de vainilla (centro de la pantalla) miente: se oculta y en su lugar se dibuja una mira en el punto
 * del mundo al que apunta el jugador (rayo de bloques desde los ojos, 64 bloques; si no choca, a 48), proyectado con las matrices
 * de este fotograma ({@link SenseKiOverlayRenderer#projectWorld}). Con objetivo fijado no se dibuja: el marcador del lock-on ya
 * dice adónde va el ki. Además, una línea de puntos sale del jugador en la dirección del disparo (en los planos de frente el
 * punto final queda fuera de cuadro).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SignatureReticle {
    private SignatureReticle() {}

    private static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "signature_reticle");
    private static final double REACH = 64.0, MISS_DIST = 48.0;
    /** Línea de puntería: un punto cada {@code DOT_STEP} bloques hasta {@code DOTS_MAX}. */
    private static final double DOT_STEP_NEAR = 0.6, DOT_STEP = 1.2, DOTS_MAX = 36.0;
    private static final int WHITE = 0xFFFFFFFF, SHADOW = 0xA0000000;

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CROSSHAIR, LAYER_ID, SignatureReticle::render);
    }

    /** La cruz de vainilla no vale durante el plano (no está en los ojos). */
    @SubscribeEvent
    public static void onLayer(RenderGuiLayerEvent.Pre e) {
        if (e.getName().equals(VanillaGuiLayers.CROSSHAIR) && SignatureCameraFx.active()) e.setCanceled(true);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        if (!SignatureCameraFx.active() || LockOnClientState.hasTarget()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui) return;
        float pt = delta.getGameTimeDeltaPartialTick(true);
        Vec3 eye = mc.player.getEyePosition(pt);
        Vec3 look = mc.player.getViewVector(pt);
        BlockHitResult hit = mc.level.clip(new ClipContext(eye, eye.add(look.scale(REACH)),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        Vec3 at = hit.getType() != HitResult.Type.MISS ? hit.getLocation() : eye.add(look.scale(MISS_DIST));
        // Línea de puntos desde el jugador en la dirección del disparo: en los planos de frente (el ¾ del Final Flash) el punto
        // final queda detrás o al lado de la cámara y la mira sola no se ve (capturas del 2026-11-29); la línea sí entra en cuadro.
        double len = Math.min(eye.distanceTo(at), DOTS_MAX);
        int n = 0;
        // Más densa cerca del jugador: la perspectiva separa mucho los puntos cercanos a la cámara (primera versión, un punto cada
        // 1,5 bloques, apenas se leía).
        for (double d = 0.8; d <= len && n < 48; d += d < 6.0 ? DOT_STEP_NEAR : DOT_STEP, n++) {
            float[] q = SenseKiOverlayRenderer.projectWorld(eye.add(look.scale(d)), g.guiWidth(), g.guiHeight());
            if (q == null) continue;
            int a = Math.max(70, 240 - n * 4);
            int qx = Math.round(q[0]), qy = Math.round(q[1]);
            g.fill(qx - 1, qy - 1, qx + 3, qy + 3, (a * 2 / 3) << 24);
            g.fill(qx - 1, qy - 1, qx + 2, qy + 2, (a << 24) | 0xFFFFFF);
        }
        float[] p = SenseKiOverlayRenderer.projectWorld(at, g.guiWidth(), g.guiHeight());
        if (p == null) return;
        int x = Math.round(p[0]), y = Math.round(p[1]);
        // Cruz con hueco central y cuatro esquinas, con sombra de 1 px para leerse sobre el cielo y sobre el ki.
        for (int pass = 0; pass < 2; pass++) {
            int o = pass == 0 ? 1 : 0, c = pass == 0 ? SHADOW : WHITE;
            g.fill(x - 6 + o, y + o, x - 2 + o, y + 1 + o, c);
            g.fill(x + 3 + o, y + o, x + 7 + o, y + 1 + o, c);
            g.fill(x + o, y - 6 + o, x + 1 + o, y - 2 + o, c);
            g.fill(x + o, y + 3 + o, x + 1 + o, y + 7 + o, c);
            g.fill(x + o, y + o, x + 1 + o, y + 1 + o, c);
        }
    }
}
