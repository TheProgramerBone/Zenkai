package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.widgets.TrainingWidgets;
import com.hmc.zenkai.feature.notice.TpGainPacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Aviso de error arriba al centro (P6.1 del plan de auditorías, 2026-11-29): «eso no salió, y por esto». Sustituye a la action
 * bar para los RECHAZOS (máquinas, compras de skills, técnicas en recarga o sin recurso), porque la action bar queda tapada por
 * cualquier pantalla abierta y un rechazo de máquina se produce justo con su pantalla delante. La action bar se queda para lo
 * continuo (combo, crucero, sobrecarga de la cámara).
 *
 * <p>Reglas (decisión del usuario sobre maqueta):
 * <ul>
 *   <li>Placa oscura del skill tree ({@link NineSlice#plateBorder}) con franja roja y triángulo propio
 *       ({@code tools/gen_notice_icon.py}); texto blanco y contador en dorado.</li>
 *   <li>El MISMO aviso repetido no se apila: suma «×N» y reinicia su tiempo. La identidad es la clave de traducción, así que
 *       «en recarga: 3 s» y «en recarga: 2 s» cuentan como el mismo (el texto se actualiza).</li>
 *   <li>Como mucho DOS distintos: el nuevo entra arriba y el anterior baja una fila; un tercero echa al más viejo.</li>
 *   <li>Con pantalla abierta se pinta DESPUÉS de ella ({@link ScreenEvent.Render.Post}); sin pantalla, como capa de GUI encima
 *       de cualquier otra. Si taparía el título de la pantalla ({@link ScreenTitle#titleY}), baja al pie de la ventana.</li>
 * </ul>
 * TP ganado ({@link #gain}, 2026-12-26): misma placa con franja y pesa doradas. Las muertes seguidas suman en UNA línea; una
 * sesión entera (minijuego, sombra, jefe…) lleva su nombre. No echa a los errores ni ellos a él.
 *
 * <p>Desde el servidor: {@code NoticePacket.send} y {@code TpGainPacket}. En el cliente: {@link #show(Component)}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ZenkaiNotice {
    private ZenkaiNotice() {}

    private static final ResourceLocation LAYER_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "notice");
    private static final ResourceLocation ICON =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/hud/notice_warning.png");

    private static final int MAX = 2;
    private static final long SHOW_MS = 2600, FADE_MS = 300, SLIDE_MS = 120;
    /** Medidas de la maqueta aprobada: borde 2, texto a 4 del borde superior, triángulo a 6 y texto a 18 del izquierdo. */
    private static final int PAD_L = 18, PAD_R = 7, TOP = 4, LINE = 9, GAP = 2, MARGIN = 4;
    private static final int INNER = 0xFF1C1824, STRIPE = 0xFFC83232, TEXT = 0xFFFFFF, COUNT = 0xFFC840;

    private static final long SHOW_SESSION_MS = 5000;
    private static final int STRIPE_GAIN = 0xFFFFC840;
    private static final String KILL_KEY = "tp_kill";
    /** Pesa dorada de hud.png: la misma que marca el TP en el resto del mod. */
    private static final int GLYPH = 16, HUD_W = 256, HUD_H = 128;

    private static final class Entry {
        final String key;
        final boolean gain;
        /** Algo conseguido (dorado con estrella), no un rechazo. */
        boolean good;
        long showMs = SHOW_MS;
        /** TP acumulado de las muertes seguidas. */
        long tp;
        Component msg;
        int count = 1;
        long shownAt;
        final long bornAt;

        Entry(String key, Component msg, long now, boolean gain) {
            this.gain = gain;
            this.key = key;
            this.msg = msg;
            this.shownAt = now;
            this.bornAt = now;
        }
    }

    /** El primero es el más nuevo (fila de arriba). */
    private static final List<Entry> ENTRIES = new ArrayList<>();

    public static void show(Component msg) {
        show(keyOf(msg), msg);
    }

    /** {@code key} decide qué cuenta como «el mismo aviso». */
    public static void show(String key, Component msg) {
        long now = Util.getMillis();
        for (Entry e : ENTRIES) {
            if (e.key.equals(key)) {
                e.msg = msg;
                e.count++;
                e.shownAt = now;
                return;
            }
        }
        add(new Entry(key, msg, now, false));
    }

    /** Algo desbloqueado: misma placa, en dorado y algo más de tiempo. */
    public static void unlock(Component msg) {
        Entry e = new Entry(msg.getString(), msg, Util.getMillis(), false);   // cada desbloqueo es el suyo: no se suman
        e.good = true;
        e.showMs = SHOW_SESSION_MS;
        add(e);
    }

    /** Entra arriba; con más de {@link #MAX} de su clase se va el más viejo. */
    private static void add(Entry fresh) {
        ENTRIES.add(0, fresh);
        if (ENTRIES.stream().filter(e -> e.gain == fresh.gain).count() <= MAX) return;
        for (int i = ENTRIES.size() - 1; i >= 0; i--) {
            if (ENTRIES.get(i).gain == fresh.gain) {
                ENTRIES.remove(i);
                return;
            }
        }
    }

    /** TP recién ganado. */
    public static void gain(TpGainPacket pkt) {
        long now = Util.getMillis();
        if (pkt.source().isEmpty()) {
            for (Entry e : ENTRIES) {
                if (!e.key.equals(KILL_KEY)) continue;
                e.tp += pkt.tp();
                e.msg = tpText(e.tp);
                e.shownAt = now;
                return;
            }
            Entry e = new Entry(KILL_KEY, tpText(pkt.tp()), now, true);
            e.tp = pkt.tp();
            add(e);
            return;
        }
        MutableComponent msg = Component.translatable("messages.zenkai.tp_gain.source", pkt.source().get(), tpText(pkt.tp()));
        if (pkt.record()) msg.append("\n").append(Component.translatable("messages.zenkai.tp_gain.record"));
        if (pkt.mind() > 0) msg.append("\n").append(Component.translatable("messages.zenkai.tp_gain.mind", ZenkaiNumbers.screen(pkt.mind())));
        Entry e = new Entry("tp_session", msg, now, true);
        e.showMs = SHOW_SESSION_MS;
        add(e);
    }

    private static Component tpText(long tp) {
        return Component.translatable("messages.zenkai.tp_gain", ZenkaiNumbers.screen(tp)).withStyle(ChatFormatting.GOLD);
    }

    private static String keyOf(Component c) {
        return c.getContents() instanceof TranslatableContents t ? t.getKey() : c.getString();
    }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerAboveAll(LAYER_ID, ZenkaiNotice::renderLayer);
    }

    private static void renderLayer(GuiGraphics g, DeltaTracker dt) {
        if (Minecraft.getInstance().screen == null) render(g);
    }

    @SubscribeEvent
    public static void onScreenRender(ScreenEvent.Render.Post e) {
        GuiGraphics g = e.getGuiGraphics();
        g.pose().pushPose();
        g.pose().translate(0, 0, 500); // encima de ítems y tooltips de la pantalla
        render(g);
        g.pose().popPose();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        ENTRIES.clear();
    }

    private static void render(GuiGraphics g) {
        long now = Util.getMillis();
        ENTRIES.removeIf(en -> now - en.shownAt > en.showMs + FADE_MS);
        if (ENTRIES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int sw = g.guiWidth(), sh = g.guiHeight();
        int maxText = Math.max(60, sw - 2 * MARGIN - PAD_L - PAD_R);

        // Medir primero: hace falta la altura total para saber si cabe sobre el título.
        List<List<FormattedCharSequence>> lines = new ArrayList<>();
        List<String> counts = new ArrayList<>();
        int total = 0;
        for (Entry en : ENTRIES) {
            String cnt = en.count > 1 ? " ×" + ZenkaiNumbers.screen(en.count) : "";
            List<FormattedCharSequence> ls = font.split(en.msg, maxText - font.width(cnt));
            lines.add(ls);
            counts.add(cnt);
            total += height(ls.size()) + GAP;
        }
        // Con el panel de una prueba en marcha, debajo de él.
        int y = mc.screen == null ? Math.max(MARGIN, TrainingHud.bottom() + GAP) : MARGIN;
        int titleY = ScreenTitle.titleY(mc.screen);
        if (titleY >= 0 && y + total > titleY - 1) y = sh - MARGIN - total + GAP;

        for (int i = 0; i < ENTRIES.size(); i++) {
            Entry en = ENTRIES.get(i);
            List<FormattedCharSequence> ls = lines.get(i);
            String cnt = counts.get(i);
            int h = height(ls.size());
            float a = 1f;
            long age = now - en.shownAt;
            if (age > en.showMs) a = 1f - (age - en.showMs) / (float) FADE_MS;
            float slide = Mth.clamp((now - en.bornAt) / (float) SLIDE_MS, 0f, 1f);
            a *= slide;
            if (a > 0.03f) {
                int dy = y - Math.round((1f - slide) * 6f);
                draw(g, font, ls, cnt, sw / 2, dy, h, a, en.gain, en.good);
            }
            y += h + GAP;
        }
    }

    private static int height(int lineCount) {
        return 2 * TOP + LINE * lineCount - 1;
    }

    private static void draw(GuiGraphics g, Font font, List<FormattedCharSequence> ls, String cnt, int cx, int y, int h,
                             float a, boolean gain, boolean good) {
        int textW = 0;
        for (FormattedCharSequence l : ls) textW = Math.max(textW, font.width(l));
        int lastW = ls.isEmpty() ? 0 : font.width(ls.get(ls.size() - 1));
        textW = Math.max(textW, lastW + font.width(cnt));
        int w = PAD_L + textW + PAD_R;
        int x = cx - w / 2;
        int alpha = Mth.clamp(Math.round(a * 255f), 5, 255) << 24;

        RenderSystem.enableBlend();
        g.fill(x + 2, y + 2, x + w - 2, y + h - 2, (INNER & 0xFFFFFF) | alpha);
        g.setColor(1f, 1f, 1f, a);
        NineSlice.plateBorder(g, x, y, w, h);
        if (gain) g.blit(NineSlice.PLATE_TEX, x + 7, y + TOP, 8, 8, (float) TrainingWidgets.GLYPH_TP_U, (float) TrainingWidgets.GLYPH_TP_V,
                GLYPH, GLYPH, HUD_W, HUD_H);
        else if (!good) g.blit(ICON, x + 6, y + TOP, 0, 0, 9, 8, 9, 8);
        g.setColor(1f, 1f, 1f, 1f);
        g.fill(x + 2, y + 2, x + 3, y + h - 2, ((gain || good ? STRIPE_GAIN : STRIPE) & 0xFFFFFF) | alpha);
        if (good) g.drawString(font, "★", x + 7, y + TOP, COUNT | alpha, true);
        int ty = y + TOP;
        for (FormattedCharSequence l : ls) {
            g.drawString(font, l, x + PAD_L, ty, TEXT | alpha, true);
            ty += LINE;
        }
        if (!cnt.isEmpty()) g.drawString(font, cnt, x + PAD_L + lastW, ty - LINE, COUNT | alpha, true);
        RenderSystem.disableBlend();
    }
}
