package com.hmc.zenkai.client.telemetry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.overlay.ScouterClientState;
import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.content.blockentity.MachineStatus;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.telemetry.MachineReadoutPacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Dibujo de la telemetría del scouter (P6.3; maqueta aprobada por el usuario el 2026-11-29):
 * - LECTURA a la derecha de la mira, como las gafas de Create: placa oscura con franja superior del color del cristal del
 *   scouter, título, dueño y candado, una fila por FE y por tanque (etiqueta, barra de 44 px y valor), el estado con su
 *   punto de color y su % con una barra fina, y las líneas propias de la máquina. Solo sin pantalla abierta.
 * - AVISOS arriba a la derecha: tira oscura con franja izquierda roja (problema) o verde (terminado), los 3 últimos, con
 *   fundido el último medio segundo. También encima de las pantallas: un aviso que llega con un cofre abierto no se pierde.
 * Cifras con ZenkaiNumbers (Guía: gui/gui.md, «Cifras de las screens»). La placa se ensancha con el contenido: un valor largo («12K / 16K mB»)
 * no se monta sobre la barra.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class TelemetryOverlay {
    private TelemetryOverlay() {}

    private static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "telemetry");

    private static final int PAD = 5, LH = 11, BAR_W = 44, BAR_H = 4, MIN_W = 110;
    private static final int BG = ZenkaiTechPalette.TOOLTIP_BG, EDGE = ZenkaiTechPalette.STEEL_DARK;
    private static final long FADE_MS = 500L;

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(LAYER_ID, TelemetryOverlay::renderLayer);
    }

    private static void renderLayer(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null) return;
        if (mc.screen == null) {
            MachineReadoutPacket r = ClientTelemetry.current();
            if (r != null) drawReadout(g, mc, r);
            drawAlerts(g, mc);
        }
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post e) {
        GuiGraphics g = e.getGuiGraphics();
        g.pose().pushPose();
        g.pose().translate(0, 0, 500);
        drawAlerts(g, Minecraft.getInstance());
        g.pose().popPose();
    }

    // ── Lectura ──────────────────────────────────────────────────────────────

    /** Una fila de depósito: etiqueta, fracción, color de la barra (y su brillo) y valor. */
    private record Row(Component label, float fraction, int fill, int hi, String value) {}

    private static void drawReadout(GuiGraphics g, Minecraft mc, MachineReadoutPacket r) {
        Font f = mc.font;
        Component title = Component.literal(r.title().getString().toUpperCase(java.util.Locale.ROOT));

        Component ownerLine = null;
        if (r.locked()) {
            ownerLine = Component.translatable("telemetry.zenkai.readout.locked", r.ownerName());
        } else if (r.lockMode() >= 0) {
            ownerLine = Component.translatable("telemetry.zenkai.readout.owner", r.ownerName()).append(" · ")
                    .append(Component.translatable(MachineLock.Mode.byId(r.lockMode()).langKey()));
        }

        List<Row> rows = new ArrayList<>();
        if (!r.locked()) {
            if (r.hasEnergy()) {
                float fr = r.energyCap() > 0 ? r.energy() / (float) r.energyCap() : 0f;
                boolean starving = r.status() == MachineStatus.NO_ENERGY.ordinal();
                rows.add(new Row(Component.literal("FE"), fr,
                        starving ? ZenkaiTechPalette.LED_RED : ZenkaiTechPalette.LED_GREEN_MID, 0,
                        ZenkaiNumbers.screen(r.energy()) + " / " + ZenkaiNumbers.screen(r.energyCap())));
            }
            for (int i = 0; i < r.fluids().size(); i++) rows.add(fluidRow(r.fluids().get(i), r.fluidCaps().get(i)));
        }

        MachineStatus status = r.locked() || r.status() < 0 ? null : MachineStatus.byId(r.status());
        boolean showProgress = status != null && r.progress() >= 0f
                && (status == MachineStatus.WORKING || r.progress() > 0f);
        String pct = showProgress ? Math.round(Math.min(1f, r.progress()) * 100) + " %" : null;
        Component statusText = status == null ? null : Component.translatable(status.langKey());

        // Ancho: el mayor de cada pieza.
        int labelW = 0;
        for (Row row : rows) labelW = Math.max(labelW, f.width(row.label()));
        int barX = PAD + labelW + 4;
        int w = Math.max(MIN_W, f.width(title) + PAD * 2);
        if (ownerLine != null) w = Math.max(w, f.width(ownerLine) + PAD * 2);
        for (Row row : rows) w = Math.max(w, barX + BAR_W + 6 + f.width(row.value()) + PAD);
        if (statusText != null) w = Math.max(w, PAD + 7 + f.width(statusText) + (pct == null ? 0 : 8 + f.width(pct)) + PAD);
        for (Component e : r.extras()) w = Math.max(w, f.width(e) + PAD * 2);

        int lines = 1 + (ownerLine != null ? 1 : 0) + rows.size() + (statusText != null ? 1 : 0)
                + (r.locked() ? 0 : r.extras().size());
        int h = 4 + lines * LH + (showProgress ? 4 : 0) + 2;

        int x = g.guiWidth() / 2 + 12;
        int y = g.guiHeight() / 2 - h / 2;
        if (x + w > g.guiWidth() - 2) x = g.guiWidth() - 2 - w;
        y = Math.max(2, Math.min(y, g.guiHeight() - 2 - h));

        int tint = 0xFF000000 | ScouterClientState.scouterTint(mc);
        g.fill(x, y, x + w, y + h, BG);
        g.fill(x, y, x + w, y + 2, tint);
        g.fill(x, y + h - 1, x + w, y + h, EDGE);
        g.fill(x, y + 2, x + 1, y + h - 1, EDGE);
        g.fill(x + w - 1, y + 2, x + w, y + h - 1, EDGE);

        int cy = y + 5;
        g.drawString(f, title, x + PAD, cy, ZenkaiTechPalette.CYAN_HI, true);
        cy += LH;
        if (ownerLine != null) {
            g.drawString(f, ownerLine, x + PAD, cy,
                    r.locked() ? ZenkaiTechPalette.LED_RED : ZenkaiTechPalette.DIM_ON_SCREEN, true);
            cy += LH;
        }
        for (Row row : rows) {
            g.drawString(f, row.label(), x + PAD, cy, ZenkaiTechPalette.DIM_ON_SCREEN, true);
            bar(g, x + barX, cy + 2, BAR_W, BAR_H, row.fraction(), row.fill(), row.hi());
            g.drawString(f, row.value(), x + w - PAD - f.width(row.value()), cy, ZenkaiTechPalette.TEXT_ON_SCREEN, true);
            cy += LH;
        }
        if (statusText != null) {
            int col = statusColor(status);
            g.fill(x + PAD + 1, cy + 2, x + PAD + 4, cy + 5, col);
            g.drawString(f, statusText, x + PAD + 7, cy, col, true);
            if (pct != null) g.drawString(f, pct, x + w - PAD - f.width(pct), cy, ZenkaiTechPalette.TEXT_ON_SCREEN, true);
            cy += LH;
            if (showProgress) {
                bar(g, x + PAD + 1, cy - 1, w - PAD * 2 - 2, 1, r.progress(), ZenkaiTechPalette.CYAN, 0);
                cy += 4;
            }
        }
        if (!r.locked()) {
            for (Component e : r.extras()) {
                g.drawString(f, e, x + PAD, cy, ZenkaiTechPalette.DIM_ON_SCREEN, true);
                cy += LH;
            }
        }
    }

    /** Fila de un tanque: «Ki» para los fluidos de Ki (y un tanque vacío), el nombre del fluido para el resto. */
    private static Row fluidRow(FluidStack fs, int cap) {
        KiEnergyType ki = fs.isEmpty() ? null : KiEnergyType.ofFluid(fs.getFluid());
        Component label;
        int fill;
        if (fs.isEmpty() || ki != null) {
            label = Component.literal("Ki");
            fill = ki != null ? ki.argb() : ZenkaiTechPalette.KI_BASE;
        } else {
            label = fs.getHoverName();
            fill = 0xFF000000 | IClientFluidTypeExtensions.of(fs.getFluid()).getTintColor(fs);
        }
        float fr = cap > 0 ? fs.getAmount() / (float) cap : 0f;
        return new Row(label, fr, fill, ZenkaiTechPalette.withAlpha(0xFFFFFF, 70),
                ZenkaiNumbers.screen((long) fs.getAmount()) + " / " + ZenkaiNumbers.screen((long) cap) + " mB");
    }

    private static int statusColor(MachineStatus s) {
        if (s == MachineStatus.WORKING) return ZenkaiTechPalette.LED_GREEN_MID;
        if (s.alerts() || s == MachineStatus.BLOCKED || s == MachineStatus.NO_LENS
                || s == MachineStatus.NO_SEED || s == MachineStatus.NO_CATALYST) return ZenkaiTechPalette.LED_RED;
        if (s == MachineStatus.STANDBY) return ZenkaiTechPalette.CYAN_HI;
        return ZenkaiTechPalette.DIM_ON_SCREEN;
    }

    private static void bar(GuiGraphics g, int x, int y, int w, int h, float fr, int fill, int hi) {
        g.fill(x - 1, y - 1, x + w + 1, y + h + 1, EDGE);
        g.fill(x, y, x + w, y + h, ZenkaiTechPalette.BAR_BG);
        int n = Math.round(w * Math.max(0f, Math.min(1f, fr)));
        if (n <= 0) return;
        g.fill(x, y, x + n, y + h, fill);
        if (hi != 0 && h > 1) g.fill(x, y, x + n, y + 1, hi);
    }

    // ── Avisos ───────────────────────────────────────────────────────────────

    private static void drawAlerts(GuiGraphics g, Minecraft mc) {
        Font f = mc.font;
        long now = System.currentTimeMillis();
        int y = 4;
        for (ClientTelemetry.Alert a : ClientTelemetry.alerts()) {
            long left = ClientTelemetry.ALERT_MS - (now - a.receivedMs());
            if (left <= 0) continue;
            float alpha = left < FADE_MS ? left / (float) FADE_MS : 1f;
            Component msg = ClientTelemetry.alertText(a.packet());
            if (a.packet().suppressed() > 0) {
                msg = msg.copy().append(" ").append(Component.translatable("telemetry.zenkai.alert.more",
                        a.packet().suppressed()));
            }
            int w = f.width(msg) + 12;
            int x = g.guiWidth() - 4 - w;
            boolean done = a.packet().kind() == com.hmc.zenkai.feature.telemetry.MachineTelemetry.Alert.DONE;
            int accent = done ? ZenkaiTechPalette.LED_GREEN_MID : ZenkaiTechPalette.LED_RED;
            g.fill(x, y, x + w, y + 13, fade(BG, alpha));
            g.fill(x, y, x + 2, y + 13, fade(accent, alpha));
            int textA = Math.max(4, Math.round(255 * alpha));
            g.drawString(f, msg, x + 6, y + 3, (textA << 24) | (ZenkaiTechPalette.TEXT_ON_SCREEN & 0xFFFFFF), true);
            y += 15;
        }
    }

    private static int fade(int argb, float alpha) {
        int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
        return (a << 24) | (argb & 0xFFFFFF);
    }
}
