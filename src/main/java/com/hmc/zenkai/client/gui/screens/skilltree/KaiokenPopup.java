package com.hmc.zenkai.client.gui.screens.skilltree;

import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.feature.aura.AuraColors;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.wheel.WheelSelectPacket;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/**
 * Popup del Kaioken en «Mis habilidades» (pedido del usuario 2026-12-09, maqueta elegida por AskUser): escoger el Kaioken
 * como se escoge una forma, sin depender de la rueda, igual que las armas de ki se meten o sacan de ella desde el árbol.
 * Tres cosas:
 *  - ESCALÓN elegido (◀ x10 ▶): con el interruptor puesto, la tecla de transformar salta DIRECTO a él (pedido del
 *    usuario tras probarlo: «que arranque en el x20»). «Paso a paso» (OFF) = sube de uno en uno, como antes.
 *    Guardado en PlayerFormAttachment.kaiokenCap.
 *  - Mostrar en la rueda: con la casilla quitada el interruptor desaparece de la rueda.
 *  - Interruptor: el mismo que la hoja de la rueda; aquí para quien lo sacó de ella.
 * Los tres viajan por WheelSelectPacket (KAIOKEN_CAP, KAIOKEN_WHEEL, KAIOKEN): el servidor revalida y sincroniza la forma.
 * Se pinta sin widgets (encima del lienzo del árbol, después del resto) y consume sus propios clics.
 */
final class KaiokenPopup {

    static final int W = 156;
    static final int H = 104;
    private static final int PAD = 8;
    private static final int ARROW = 12;
    private static final int ROW_H = 16;
    private static final int KAIOKEN_ARGB = 0xFF000000 | AuraColors.KAIOKEN_RGB;

    private boolean open;
    private int x, y;

    boolean isOpen() { return open; }
    void close() { open = false; }
    void toggle() { open = !open; }

    boolean contains(double mx, double my) {
        return open && mx >= x - 2 && mx < x + W + 2 && my >= y - 2 && my < y + H + 2;
    }

    /** Opciones en orden: OFF = «Paso a paso» primero y después los escalones que permite el nivel. */
    private static List<KaiokenTier> choices(Player p) {
        int lvl = SkillEffects.level(p, "kaioken");
        List<KaiokenTier> out = new ArrayList<>();
        out.add(KaiokenTier.OFF);
        for (KaiokenTier t : KaiokenTier.values()) if (t.isOn() && t.allowedAt(lvl)) out.add(t);
        return out;
    }

    /** Escalón cuyas cifras se enseñan: el elegido, o el más alto del nivel en «Paso a paso». */
    private static KaiokenTier effectiveCap(Player p, KaiokenTier cap) {
        return cap.isOn() ? cap : SkillEffects.maxKaioken(p);
    }

    // ── Geometría (todo relativo a x/y, para que pintar y hacer clic usen los mismos rectángulos) ──

    private int capRowY()    { return y + 22; }
    /** Ancho del hueco del valor entre las flechas: cabe «Paso a paso» / «Step by step» con margen (fallo medido en la
     *  primera versión: con 44 px «x20 (máx.)» se montaba sobre las flechas). */
    private static final int VALUE_W = 72;
    private int leftArrowX() { return x + W - PAD - ARROW * 2 - VALUE_W; }
    private int rightArrowX(){ return x + W - PAD - ARROW; }
    private int checkRowY()  { return y + 62; }
    private int switchY()    { return y + H - PAD - ROW_H; }

    private static boolean in(double mx, double my, int rx, int ry, int rw, int rh) {
        return mx >= rx && mx < rx + rw && my >= ry && my < ry + rh;
    }

    void render(GuiGraphics g, Font font, Player p, int cx, int cy, int mx, int my) {
        if (!open) return;
        x = cx - W / 2;
        y = cy - H / 2;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        NineSlice.plateFrame(g, x, y, W, H);

        PlayerFormAttachment fm = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        PanelText.centeredOnDark(g, font, Component.translatable("screen.zenkai.kaioken_popup.title"),
                x + W / 2, y + 7, KAIOKEN_ARGB);

        // Tope: etiqueta a la izquierda, ◀ valor ▶ a la derecha.
        KaiokenTier cap = fm.getKaiokenCap();
        int rowTextY = capRowY() + (ARROW - 8) / 2;
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.kaioken_popup.cap"), x + PAD, rowTextY,
                ZenkaiPalette.TEXT_DIM);
        arrow(g, font, leftArrowX(), capRowY(), "◀", in(mx, my, leftArrowX(), capRowY(), ARROW, ARROW));
        arrow(g, font, rightArrowX(), capRowY(), "▶", in(mx, my, rightArrowX(), capRowY(), ARROW, ARROW));
        Component capText = cap.isOn() ? Component.literal(cap.label())
                : Component.translatable("screen.zenkai.kaioken_popup.step");
        capText = PanelText.fit(font, capText, VALUE_W - 6);
        int valueCx = (leftArrowX() + ARROW + rightArrowX()) / 2;
        PanelText.centeredOnDark(g, font, capText, valueCx, rowTextY, ZenkaiPalette.VALUE);

        // Lo que da y lo que cuesta el tope, en dos renglones (nunca una línea larga).
        KaiokenTier eff = effectiveCap(p, cap);
        double drain = eff.drainPctPerSecond() * SkillEffects.kaiokenDrainFactor(p);
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.kaioken_popup.power",
                ZenkaiNumbers.percent(com.hmc.zenkai.feature.mastery.MasteryEffects.kaiokenBonus(p, eff))), x + PAD, y + 38, ZenkaiPalette.OK);
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.kaioken_popup.drain",
                ZenkaiNumbers.screen(drain)), x + PAD, y + 49, ZenkaiPalette.TEXT_DIM);

        // Casilla «Mostrar en la rueda».
        boolean shown = !fm.isKaiokenHiddenInWheel();
        int bx = x + PAD, by = checkRowY();
        boolean hotBox = in(mx, my, bx, by, W - PAD * 2, 10);
        g.fill(bx, by, bx + 10, by + 10, 0xFF1A1A22);
        g.renderOutline(bx, by, 10, 10, hotBox ? 0xFFFFFFFF : ZenkaiPalette.TEXT_DIM);
        if (shown) PanelText.centeredOnDark(g, font, Component.literal("✔"), bx + 5, by + 1, ZenkaiPalette.OK);
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.kaioken_popup.in_wheel"), bx + 14, by + 1,
                hotBox ? 0xFFFFFFFF : ZenkaiPalette.TEXT_DIM);

        // Interruptor (el mismo de la rueda).
        boolean on = fm.isKaiokenSwitch();
        int sx = x + PAD, sy = switchY(), sw = W - PAD * 2;
        boolean hotSwitch = in(mx, my, sx, sy, sw, ROW_H);
        NineSlice.plateFrame(g, sx + 2, sy + 2, sw - 4, ROW_H - 4);
        if (hotSwitch) g.fill(sx + 2, sy + 2, sx + sw - 2, sy + ROW_H - 2, ZenkaiPalette.HOVER_VEIL);
        PanelText.centeredOnDark(g, font, Component.translatable(on ? "screen.zenkai.kaioken_popup.switch_on"
                        : "screen.zenkai.kaioken_popup.switch_off"),
                sx + sw / 2, sy + (ROW_H - 8) / 2, on ? KAIOKEN_ARGB : ZenkaiPalette.TEXT_DIM);
        g.pose().popPose();
    }

    private static void arrow(GuiGraphics g, Font font, int ax, int ay, String glyph, boolean hot) {
        NineSlice.plateFrame(g, ax + 1, ay + 1, ARROW - 2, ARROW - 2);
        if (hot) g.fill(ax + 1, ay + 1, ax + ARROW - 1, ay + ARROW - 1, ZenkaiPalette.HOVER_VEIL);
        PanelText.centeredOnDark(g, font, Component.literal(glyph), ax + ARROW / 2, ay + (ARROW - 8) / 2,
                hot ? 0xFFFFFFFF : ZenkaiPalette.TEXT_DIM);
    }

    /** @return true si el clic era del popup (dentro, o fuera para cerrarlo). */
    boolean mouseClicked(double mx, double my, Player p) {
        if (!open) return false;
        if (!contains(mx, my)) { open = false; return true; }
        PlayerFormAttachment fm = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        if (in(mx, my, leftArrowX(), capRowY(), ARROW, ARROW)) { stepCap(p, fm, -1); return true; }
        if (in(mx, my, rightArrowX(), capRowY(), ARROW, ARROW)) { stepCap(p, fm, +1); return true; }
        if (in(mx, my, x + PAD, checkRowY(), W - PAD * 2, 10)) {
            PacketDistributor.sendToServer(new WheelSelectPacket("KAIOKEN_WHEEL", ""));
            return true;
        }
        if (in(mx, my, x + PAD, switchY(), W - PAD * 2, ROW_H)) {
            PacketDistributor.sendToServer(new WheelSelectPacket("KAIOKEN", ""));
            return true;
        }
        return true;
    }

    /** Mueve la elección por la lista sin dar la vuelta (◀ en «Paso a paso» o ▶ en el último no hacen nada). */
    private static void stepCap(Player p, PlayerFormAttachment fm, int dir) {
        List<KaiokenTier> list = choices(p);
        int i = list.indexOf(fm.getKaiokenCap());
        if (i < 0) i = 0;
        int next = Math.max(0, Math.min(list.size() - 1, i + dir));
        if (next == i) return;
        PacketDistributor.sendToServer(new WheelSelectPacket("KAIOKEN_CAP", Integer.toString(list.get(next).ordinal())));
    }
}
