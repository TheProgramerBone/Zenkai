package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.feature.sense.ScouterAllyDataPacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * Marcas del modo ALIADOS del scouter (0.7.2; maqueta «A» aprobada por el usuario el 2026-12-07): por cada compañero de
 * party, un rombo sobre la cabeza con nombre y distancia si se ve en pantalla, o la flecha del borde (la del lock-on,
 * LockOnMarkerRenderer.edgePoint) con la distancia al lado si no. El objetivo rastreado va igual pero en rojo.
 * Color de los aliados = tinte del cristal del scouter, como el resto de su interfaz. Cifras por ZenkaiNumbers.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ScouterAllyMarkers {
    private ScouterAllyMarkers() {}

    private static final int TRACK_COLOR = 0xFFE5484D;
    private static final int ARROW_SIZE = 12;
    /** Ancho máximo del nombre bajo el rombo: los nombres de Minecraft caben (16 caracteres) en casi cada caso. */
    private static final int NAME_W = 90;

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui || mc.screen != null) return;
        if (ScouterClientState.mode() != ScouterMode.ALLIES || !ScouterClientState.isScouterUsable(mc)
                || !ScouterClientState.isModeUnlocked(mc, ScouterMode.ALLIES)) return;

        GuiGraphics g = e.getGuiGraphics();
        Camera cam = mc.gameRenderer.getMainCamera();
        int tint = 0xFF000000 | ScouterClientState.scouterTint(mc);
        for (ScouterAllyDataPacket.Mark m : ScouterClientState.allies()) draw(g, mc, cam, m, tint);
        ScouterAllyDataPacket.Mark t = ScouterClientState.tracked();
        if (t != null) draw(g, mc, cam, t, TRACK_COLOR);
    }

    private static void draw(GuiGraphics g, Minecraft mc, Camera cam, ScouterAllyDataPacket.Mark m, int argb) {
        Vec3 world = new Vec3(m.x(), m.y(), m.z());
        Component dist = Component.translatable("scouter.zenkai.meters",
                ZenkaiNumbers.screen(Math.round(cam.getPosition().distanceTo(world))));
        int w = g.guiWidth(), h = g.guiHeight();

        float[] edge = LockOnMarkerRenderer.edgePoint(mc, cam, world, w, h);
        if (edge != null) {
            LockOnMarkerRenderer.drawEdgeArrow(g, mc, cam, world, argb, ARROW_SIZE);
            // La distancia, un poco hacia el centro desde la flecha para no salirse de la pantalla.
            float cx = edge[0] + (w / 2f - edge[0]) * 0.08f, cy = edge[1] + (h / 2f - edge[1]) * 0.08f;
            int tw = mc.font.width(dist);
            g.drawString(mc.font, dist, Math.round(cx - tw / 2f), Math.round(cy - 4), argb, true);
            return;
        }
        float[] s = SenseKiOverlayRenderer.projectWorld(world, w, h);
        if (s == null) return;
        int x = Math.round(s[0]), y = Math.round(s[1]);
        diamond(g, x, y, argb);
        Component name = PanelText.fit(mc.font, Component.literal(m.name()), NAME_W);
        int nw = mc.font.width(name);
        g.drawString(mc.font, name, x - nw / 2, y + 6, argb, true);
        int dw = mc.font.width(dist);
        g.drawString(mc.font, dist, x - dw / 2, y + 16, 0xFFFFFFFF, true);
    }

    /** Rombo de 7×7 con borde oscuro (se lee sobre cielo y sobre nieve). */
    private static void diamond(GuiGraphics g, int cx, int cy, int argb) {
        for (int dy = -4; dy <= 4; dy++) {
            int half = 4 - Math.abs(dy);
            g.fill(cx - half - 1, cy + dy, cx + half + 2, cy + dy + 1, 0xC0101418);
        }
        for (int dy = -3; dy <= 3; dy++) {
            int half = 3 - Math.abs(dy);
            g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, argb);
        }
    }
}
