package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import java.util.List;

/**
 * Indicadores en el borde de la pantalla hacia lo percibido que queda fuera de vista (Ki Sense
 * nivel 1+: «una marca de dirección cuando queda fuera de la vista»). Responde a "¿hacia dónde?"
 * sin decir "¿a cuántos bloques?": solo dirección, con el color por propiedad del eco. Reutiliza la
 * flecha del lock-on (LockOnMarkerRenderer#drawEdgeArrow), que se calcula con los vectores de la
 * cámara y no depende del GUI Scale.
 *
 * Sigue el orden de prioridad de SenseKiClientState.select (no la distancia a secas): quien te fija
 * o un jefe lejano pasan antes que el mob de al lado. Tope de flechas para que un enjambre no
 * emborrone el borde. El objetivo fijado y los avisos del lock-on ya tienen su propia flecha.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SenseKiEdgeIndicators {
    private SenseKiEdgeIndicators() {}

    private static final int MAX_ARROWS = 6;
    private static final int ARROW_SIZE = 12;
    private static final float ALPHA = 0.9f;
    /** Por intención, en el orden de SenseKiFlames. */
    private static final int[] ARROW_COLORS = {0xE85C46, 0x63C8D6, 0x4CBE6E, 0xD8CCFF};
    /** Quien te fija late más vivo en el borde: es una presión, no un dato. */
    private static final float THREAT_PULSE_SPEED = 0.45f;

    /** Después de las llamas: quien ya enseña la suya no necesita flecha. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderGui(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.options.hideGui) return;
        if (!SenseKiClientState.isOn()) return;
        int level = SenseKiClientState.level();
        if (level < 1) return;
        List<SenseKiPresence> sel = SenseKiClientState.selected();
        if (sel.isEmpty()) return;

        GuiGraphics g = e.getGuiGraphics();
        Camera cam = mc.gameRenderer.getMainCamera();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        float time = mc.level.getGameTime() + pt;
        long now = System.nanoTime();
        float fade = SenseKiClientState.fadeIn();
        int lockedId = LockOnClientState.targetId();

        int drawn = 0;
        for (SenseKiPresence p : sel) { // ya viene de mayor a menor prioridad
            if (drawn >= MAX_ARROWS) break;
            if (p.id == lockedId || LockOnClientState.alerts().contains(p.id)) continue;
            if (p.id == mc.player.getId() || p.onScreen) continue;

            SenseKiDataPacket.Entry en = p.entry;
            float a = ALPHA * fade * p.lifeAlpha(now);
            if (level >= 4 && en.has(SenseKiDataPacket.FLAG_TARGETING_YOU)) {
                a *= 0.7f + 0.3f * Mth.sin(time * THREAT_PULSE_SPEED);
            }
            int kind = SenseKiClientState.intentOf(en);
            int argb = (Mth.clamp((int) (a * 255f), 0, 255) << 24) | ARROW_COLORS[kind];
            Vec3 at = p.anchor(mc, pt, now);
            float[] edge = LockOnMarkerRenderer.edgePoint(mc, cam, at, g.guiWidth(), g.guiHeight());
            if (edge == null || !LockOnMarkerRenderer.drawEdgeArrow(g, mc, cam, at, argb, ARROW_SIZE)) continue;
            // La llama, hacia dentro de la flecha: de dónde viene y cuánto pesa, de un vistazo.
            float dx = g.guiWidth() / 2f - edge[0], dy = g.guiHeight() / 2f - edge[1];
            float len = Math.max(1f, Mth.sqrt(dx * dx + dy * dy));
            int strength = Math.min(en.strength(), SenseKiDataPacket.STRENGTH_SUPERIOR);
            SenseKiFlames.draw(g, Math.round(edge[0] + dx / len * 18f),
                    Math.round(edge[1] + dy / len * 18f) + SenseKiFlames.height(strength) / 2,
                    strength, kind, time, p.id, 1f, a, true);
            drawn++;
        }
    }
}
