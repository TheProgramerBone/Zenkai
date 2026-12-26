package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.content.entity.misc.PracticeTargetEntity;
import com.hmc.zenkai.feature.training.TrainingHudPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/**
 * Panel de las pruebas en el mundo (oleadas de Popo y Tiro al blanco): arriba al centro qué toca, cuánto falta y lo ganado, y un
 * aviso grande al cambiar de fase. Maqueta aprobada el 2026-12-26. Los textos llegan hechos en {@link TrainingHudPacket}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class TrainingHud {
    private TrainingHud() {}

    private static final ResourceLocation LAYER = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "training_hud");
    private static final ResourceLocation ARROWS = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/meditation_arrows.png");
    private static final int W = 236, H = 42, Y = 10, BANNER_Y = 66, BANNER_H = 36, PAD = 8, GAP = 4;
    private static final long BANNER_MS = 2000, FADE_MS = 300;
    /** Las flechas no suben ni bajan más: arriba están las barras del jugador y este panel, y abajo la barra de ítems. */
    private static final int EDGE_Y = 68;
    private static final int TRACK = 0xFF3A3442, TRACK_EDGE = 0xFF1C1620;

    private static TrainingHudPacket state;
    private static Component bannerTitle, bannerSub;
    private static long bannerSince, receivedAt;

    public static void receive(TrainingHudPacket pkt) {
        if (pkt.texts().size() < 4) {
            clear();
            return;
        }
        state = pkt;
        receivedAt = Util.getMillis();
        if (pkt.texts().size() >= 6) {
            bannerTitle = pkt.texts().get(4);
            bannerSub = pkt.texts().get(5);
            bannerSince = Util.getMillis();
        }
    }

    private static void clear() {
        state = null;
        bannerTitle = null;
    }

    /** La zona de la prueba en marcha, o null. */
    public static TrainingHudPacket.Zone zone() { return state == null || state.zone().radius() <= 0 ? null : state.zone(); }

    /** Ticks que le quedan para volver a la zona (se cuentan aquí entre packet y packet), o -1 si está dentro. */
    private static int ticksToReturn() {
        int left = state.zone().left();
        return left < 0 ? -1 : Math.max(0, left - (int) ((Util.getMillis() - receivedAt) / 50));
    }

    /** Hasta dónde ocupa arriba, para que los avisos se pongan debajo; 0 = no se ve. */
    public static int bottom() { return state == null ? 0 : Y + H + 2; }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) { e.registerAboveAll(LAYER, TrainingHud::render); }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }

    private static void render(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (state == null || mc.player == null || mc.options.hideGui) return;
        edgeArrows(g, mc, dt.getGameTimeDeltaPartialTick(true));
        Font font = mc.font;
        int x = (g.guiWidth() - W) / 2, right = x + W - PAD, inner = W - 2 * PAD;
        NineSlice.plateFrame(g, x, Y, W, H);
        var t = state.texts();
        PanelText.onDark(g, font, t.get(0), x + PAD, Y + 5, ZenkaiPalette.TEXT);
        PanelText.rightOnDark(g, font, t.get(1), right, Y + 5, ZenkaiPalette.VALUE);
        if (state.bar() >= 0f) {
            segment(g, x + PAD, inner, state.bar(), ZenkaiPalette.GOLD);
        } else {
            int n = Math.max(1, state.steps()), w = (inner - GAP * (n - 1)) / n;
            // Lo que sobra de la división se reparte a los lados: los segmentos quedan centrados.
            int x0 = x + PAD + (inner - n * w - GAP * (n - 1)) / 2;
            for (int i = 0; i < n; i++) {
                segment(g, x0 + i * (w + GAP), w, i <= state.step() ? 1f : 0f, i < state.step() ? ZenkaiPalette.OK : ZenkaiPalette.GOLD);
            }
        }
        PanelText.onDark(g, font, t.get(2), x + PAD, Y + 29, ZenkaiPalette.TEXT_DIM);
        PanelText.rightOnDark(g, font, t.get(3), right, Y + 29, ZenkaiPalette.TEXT);
        int back = ticksToReturn();
        if (back >= 0) {
            // Fijo mientras esté fuera, por delante de cualquier otro aviso, y con la flecha hacia el centro.
            drawBanner(g, font, Component.translatable("hud.zenkai.training.come_back"), Component.translatable("hud.zenkai.training.grace",
                    com.hmc.zenkai.util.ZenkaiNumbers.screen((long) (back + 19) / 20)), ZenkaiPalette.ERROR, 1f);
            var z = state.zone();
            edgeArrow(g, mc, new Vec3(z.x(), mc.gameRenderer.getMainCamera().getPosition().y, z.z()));
        } else {
            banner(g, font);
        }
    }

    private static void segment(GuiGraphics g, int x, int w, float fill, int color) {
        g.fill(x - 1, Y + 18, x + w + 1, Y + 24, TRACK_EDGE);
        g.fill(x, Y + 19, x + w, Y + 23, TRACK);
        g.fill(x, Y + 19, x + Math.round(w * Mth.clamp(fill, 0f, 1f)), Y + 23, color);
    }

    private static void banner(GuiGraphics g, Font font) {
        if (bannerTitle == null) return;
        long age = Util.getMillis() - bannerSince;
        if (age > BANNER_MS + FADE_MS) { bannerTitle = null; return; }
        float a = age > BANNER_MS ? 1f - (age - BANNER_MS) / (float) FADE_MS : 1f;
        drawBanner(g, font, bannerTitle, bannerSub, ZenkaiPalette.GOLD, a);
    }

    private static void drawBanner(GuiGraphics g, Font font, Component title, Component sub, int color, float a) {
        int alpha = Math.max(8, (int) (a * 255)) << 24, cx = g.guiWidth() / 2;
        int w = Math.max(150, Math.max(font.width(title) * 2, font.width(sub)) + 2 * PAD);
        if (a >= 1f) NineSlice.plateFrame(g, cx - w / 2, BANNER_Y, w, BANNER_H);
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(cx, BANNER_Y + 6, 0);
        g.pose().scale(2, 2, 1);
        g.drawString(font, title, -font.width(title) / 2, 0, (color & 0xFFFFFF) | alpha, true);
        g.pose().popPose();
        PanelText.centeredOnDark(g, font, sub, cx, BANNER_Y + 25, (ZenkaiPalette.TEXT & 0xFFFFFF) | alpha);
    }

    /** Una flecha en el borde por cada diana (no aliada) que queda fuera de la vista. */
    private static void edgeArrows(GuiGraphics g, Minecraft mc, float partial) {
        if (mc.level == null) return;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof PracticeTargetEntity t) || t.isAlly() || !t.isOwnedBy(mc.player)) continue;
            edgeArrow(g, mc, t.getPosition(partial).add(0, 0.5, 0));
        }
    }

    /** Flecha hacia {@code point} en el borde de la pantalla, o nada si ya se ve. */
    private static void edgeArrow(GuiGraphics g, Minecraft mc, Vec3 point) {
        var cam = mc.gameRenderer.getMainCamera();
        Vec3 d = point.subtract(cam.getPosition());
        // Coordenadas de cámara: derecha, arriba y adelante.
        double rx = -d.dot(new Vec3(cam.getLeftVector())), uy = d.dot(new Vec3(cam.getUpVector())), fz = d.dot(new Vec3(cam.getLookVector()));
        double tan = Math.tan(Math.toRadians(mc.options.fov().get()) / 2), aspect = g.guiWidth() / (double) g.guiHeight();
        if (fz > 0.1 && Math.abs(rx / fz) < tan * aspect * 0.97 && Math.abs(uy / fz) < tan * 0.97) return;
        double len = Math.max(1.0e-4, Math.hypot(rx, uy)), dx = rx / len, dy = -uy / len;
        double hw = g.guiWidth() / 2.0 - 20, hh = g.guiHeight() / 2.0 - EDGE_Y;
        double k = Math.min(hw / Math.max(1.0e-4, Math.abs(dx)), hh / Math.max(1.0e-4, Math.abs(dy)));
        g.pose().pushPose();
        g.pose().translate(g.guiWidth() / 2.0 + dx * k, g.guiHeight() / 2.0 + dy * k, 0);
        g.pose().mulPose(Axis.ZP.rotation((float) (Math.atan2(dy, dx) + Math.PI / 2)));
        g.blit(ARROWS, -11, -11, 44, 0, 22, 22, 88, 44);   // la dorada que apunta arriba
        g.pose().popPose();
    }
}
