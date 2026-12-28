package com.hmc.zenkai.client.gui.wheel;

import com.hmc.zenkai.client.PoseClientState;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.overlay.RadialGauge;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.wheel.WheelSelectPacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * Menú radial (mantener X). Screen y no overlay: se queda abierto al soltar la tecla y se elige con clic, así que
 * hacen falta cursor real, clics y Esc. isPauseScreen() -> false: el mundo sigue corriendo, esto se usa en combate.
 * La rueda NO ejecuta transformaciones: SELECCIONA. Ver {@link WheelMenu}.
 *
 * <p>Un solo anillo cada vez: abrir una categoría SUSTITUYE el anillo (el centro o el clic derecho vuelven atrás).
 * Los gajos se reparten el círculo entero, así que nunca se afinan por estar más hondos. Cuando un anillo lleva más
 * de {@link #PAGE_SIZE} opciones se pagina (rueda del ratón o las flechas de debajo), sin partir grupos si caben.
 *
 * <p>Se apunta por ÁNGULO: cualquier distancia por fuera del centro cuenta, no hace falta acertar dentro del dibujo.
 */
public class WheelScreen extends Screen {

    /** Tope fijo de gajos por anillo: por encima los iconos se tocan. Constante, no config. */
    private static final int PAGE_SIZE = 18;
    /** Las posturas llevan nombres largos y son muchas: medio anillo por página. */
    private static final int POSE_PAGE_SIZE = 9;

    private static final float GROUP_GAP_DEG = 7f;
    private static final float HOVER_POP = 4f;

    private static final int VEIL = 0x7008080E;
    private static final int COL_OUTLINE = 0xF008080A;
    private static final int COL_SECTOR = 0xE616161C;
    private static final int COL_SECTOR_HOT = 0xF5343A54;
    private static final int COL_SECTOR_OFF = 0x9616161C;

    /** Anillos abiertos: el primero es la raíz, el último el que se ve. */
    private final List<WheelNode> stack = new ArrayList<>();
    private int page;

    public WheelScreen(WheelNode root) {
        super(Component.translatable("wheel.zenkai.title"));
        stack.add(root);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ── Geometría ────────────────────────────────────────────────────────────

    private float cx() { return this.width / 2f; }
    private float cy() { return this.height / 2f; }

    /** El elegido en la configuración de cliente, o el mayor que quepa en la ventana. */
    private WheelSize size() { return ClientConfig.wheelSize().fitting(Math.min(this.width, this.height)); }
    private float rIn() { return size().inner; }
    private float rOut() { return size().outer; }

    /** 32 px si el gajo tiene sitio; 16 en los anillos llenos de una ventana pequeña. */
    private int iconSize(float sliceDeg) {
        double chord = (rIn() + rOut()) * Math.sin(Math.toRadians(Math.min(sliceDeg, 120f) / 2f));
        return chord >= 34 ? 32 : 16;
    }

    private WheelNode current() { return stack.get(stack.size() - 1); }

    /** Parte las opciones del anillo en páginas; un grupo solo se corta si él solo no cabe en una. */
    private List<List<WheelNode>> pages() {
        List<WheelNode> all = current().children();
        List<List<WheelNode>> pages = new ArrayList<>();
        List<WheelNode> cur = new ArrayList<>();
        int size = !all.isEmpty() && all.get(0).kind() == WheelNode.Kind.POSE ? POSE_PAGE_SIZE : PAGE_SIZE;
        int i = 0;
        while (i < all.size()) {
            int j = i + 1;
            String g = all.get(i).group();
            while (g != null && j < all.size() && g.equals(all.get(j).group())) j++;
            if (!cur.isEmpty() && cur.size() + (j - i) > size) {
                pages.add(cur);
                cur = new ArrayList<>();
            }
            for (int k = i; k < j; k++) {
                if (cur.size() == size) {
                    pages.add(cur);
                    cur = new ArrayList<>();
                }
                cur.add(all.get(k));
            }
            i = j;
        }
        if (!cur.isEmpty()) pages.add(cur);
        return pages;
    }

    private List<WheelNode> shown() {
        List<List<WheelNode>> pages = pages();
        if (pages.isEmpty()) return List.of();
        page = Mth.clamp(page, 0, pages.size() - 1);
        return pages.get(page);
    }

    /** Gajo: ángulo inicial y tamaño en grados (0 = derecha, sentido horario). */
    private record Slice(WheelNode node, float start, float size) {
        float mid() { return start + size / 2f; }
    }

    private List<Slice> slices() {
        List<WheelNode> nodes = shown();
        int n = nodes.size();
        if (n == 0) return List.of();
        int breaks = 0;
        for (int i = 0; i < n; i++) {
            if (groupEnds(nodes, i)) breaks++;
        }
        float step = (360f - breaks * GROUP_GAP_DEG) / n;
        // Arriba queda centrado el primer gajo, o el primer grupo entero.
        int first = 1;
        String g0 = nodes.get(0).group();
        while (g0 != null && first < n && g0.equals(nodes.get(first).group())) first++;
        float a = -90f - first * step / 2f;
        List<Slice> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            out.add(new Slice(nodes.get(i), a, step));
            a += step;
            if (groupEnds(nodes, i)) a += GROUP_GAP_DEG;
        }
        return out;
    }

    private static boolean groupEnds(List<WheelNode> nodes, int i) {
        String a = nodes.get(i).group();
        return a != null && !a.equals(nodes.get((i + 1) % nodes.size()).group());
    }

    private boolean inCenter(double mx, double my) {
        float dx = (float) mx - cx(), dy = (float) my - cy();
        return dx * dx + dy * dy < rIn() * rIn();
    }

    private Slice sliceAt(double mx, double my) {
        if (inCenter(mx, my)) return null;
        float ang = (float) Math.toDegrees(Math.atan2(my - cy(), mx - cx()));
        for (Slice s : slices()) {
            float d = (ang - s.start()) % 360f;
            if (d < 0) d += 360f;
            if (d < s.size()) return s;
        }
        return null;
    }

    // ── Paginación ───────────────────────────────────────────────────────────

    private int pagerY() { return (int) Math.min(this.height - 12, cy() + rOut() + 8); }

    /** -1 flecha izquierda, +1 derecha, 0 fuera de las flechas. */
    private int pagerAt(double mx, double my) {
        if (pages().size() < 2 || my < pagerY() - 4 || my > pagerY() + 12) return 0;
        double dx = mx - cx();
        if (dx > -40 && dx < -16) return -1;
        if (dx > 16 && dx < 40) return 1;
        return 0;
    }

    private void turnPage(int delta) {
        int n = pages().size();
        if (n > 1) page = Math.floorMod(page + delta, n);
    }

    // ── Input ────────────────────────────────────────────────────────────────

    private void back() {
        page = 0;
        if (stack.size() > 1) stack.remove(stack.size() - 1);
        else onClose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int turn = pagerAt(mouseX, mouseY);
        if (turn != 0) { turnPage(turn); return true; }
        if (button == 1 || inCenter(mouseX, mouseY)) { back(); return true; }

        Slice s = sliceAt(mouseX, mouseY);
        if (s == null || !s.node().enabled()) return true;
        WheelNode node = s.node();
        if (node.isCategory()) {
            stack.add(node);
            page = 0;
            return true;
        }
        if (node.kind() == WheelNode.Kind.POSE) {
            PoseClientState.toggle(Integer.parseInt(node.value()));
        } else {
            PacketDistributor.sendToServer(new WheelSelectPacket(node.kind().name(), node.value()));
        }
        onClose();
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY != 0) turnPage(scrollY > 0 ? -1 : 1);
        return true;
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        g.fill(0, 0, this.width, this.height, VEIL);
        List<Slice> slices = slices();
        if (slices.isEmpty()) {
            g.drawCenteredString(this.font, Component.translatable("wheel.zenkai.empty"),
                    (int) cx(), (int) cy() - 4, ZenkaiPalette.TEXT_OFF);
            return;
        }
        Slice over = sliceAt(mouseX, mouseY);
        WheelNode hover = over == null || pagerAt(mouseX, mouseY) != 0 ? null : over.node();

        // Disco del centro: fondo propio para el texto, de día y de noche, y tapa la mira.
        arc(g, 0f, 360f, 0f, rIn() - 8f, COL_SECTOR);
        for (Slice s : slices) sector(g, s, hover == s.node());
        for (Slice s : slices) face(g, s);
        groups(g, slices);
        center(g, hover, inCenter(mouseX, mouseY));
        pager(g, mouseX, mouseY);
    }

    private void sector(GuiGraphics g, Slice s, boolean hot) {
        WheelNode n = s.node();
        float in = rIn(), out = rOut() + (hot && n.enabled() ? HOVER_POP : 0f);
        // Separación de ~2 px constantes en el borde exterior, sean muchos gajos o pocos.
        float gap = (float) Math.toDegrees(1.5f / out);
        arc(g, s.start() + gap * 0.3f, s.size() - gap * 0.6f, in - 1.5f, out + 1.5f, COL_OUTLINE);
        int fill = !n.enabled() ? COL_SECTOR_OFF : hot ? COL_SECTOR_HOT : COL_SECTOR;
        // Los grupos de formas tiñen el fondo con su color, para distinguir caminos de un vistazo.
        if (n.group() != null) {
            int tint = RadialGauge.mix(COL_SECTOR, groupColor(n.group()), hot ? 0.5f : 0.26f);
            fill = RadialGauge.withAlpha(tint, fill >>> 24);
        }
        arc(g, s.start() + gap, s.size() - gap * 2f, in, out, fill);
        // Dorado = lo que tienes puesto; blanco = lo que apuntas.
        if (n.active() || (hot && n.enabled())) {
            int rim = n.active() ? ZenkaiPalette.GOLD : ZenkaiPalette.TEXT;
            arc(g, s.start() + gap, s.size() - gap * 2f, out - 4f, out, rim);
        }
    }

    private void arc(GuiGraphics g, float start, float size, float in, float out, int argb) {
        RadialGauge.arc(g, cx(), cy(), in, out, start, size, argb, argb);
    }

    /** Icono y nombre de un gajo. Las formas van solo con icono: su nombre se lee en el centro. */
    private void face(GuiGraphics g, Slice s) {
        WheelNode n = s.node();
        float r = (rIn() + rOut()) / 2f;
        double rad = Math.toRadians(s.mid());
        int x = Math.round(cx() + (float) Math.cos(rad) * r);
        int y = Math.round(cy() + (float) Math.sin(rad) * r);
        int size = iconSize(s.size());
        boolean labeled = n.group() == null;
        int color = !n.enabled() ? 0xFF808088 : n.active() ? ZenkaiPalette.GOLD : ZenkaiPalette.TEXT;

        int chord = (int) Math.min(90, 2 * r * Math.sin(Math.toRadians(Math.min(s.size(), 120f) / 2f))) - 6;
        List<FormattedCharSequence> lines = labeled ? this.font.split(n.label(), Math.max(36, chord)) : List.of();
        int textH = lines.size() * this.font.lineHeight;

        int iconY = labeled ? y - (textH + 2) / 2 : y;
        if (n.icon() != null) n.icon().draw(g, x, iconY, size, n.enabled() ? 1f : 0.4f);
        int ty = n.icon() != null ? iconY + size / 2 + 2 : y - textH / 2;
        for (FormattedCharSequence line : lines) {
            g.drawCenteredString(this.font, line, x, ty, color);
            ty += this.font.lineHeight;
        }
        if (n.state() != null) badge(g, x + size / 2, iconY - size / 2, n.state());
    }

    /** Encendido = caja verde con palomita; apagado = caja hueca. Se distinguen por forma, no solo por color. */
    private void badge(GuiGraphics g, int x, int y, boolean on) {
        g.pose().pushPose();
        g.pose().translate(0, 0, 200);
        g.fill(x - 4, y - 4, x + 5, y + 5, 0xFF08080A);
        if (on) {
            g.fill(x - 3, y - 3, x + 4, y + 4, ZenkaiPalette.OK);
            int ink = 0xFF08080A;
            g.fill(x - 2, y, x - 1, y + 2, ink);
            g.fill(x - 1, y + 1, x, y + 3, ink);
            g.fill(x, y, x + 1, y + 2, ink);
            g.fill(x + 1, y - 1, x + 2, y + 1, ink);
            g.fill(x + 2, y - 2, x + 3, y, ink);
        } else {
            g.renderOutline(x - 3, y - 3, 7, 7, ZenkaiPalette.TEXT_DIM);
        }
        g.pose().popPose();
    }

    private static int groupColor(String key) {
        if (key.endsWith(".divine")) return ZenkaiPalette.MAXED;
        if (key.endsWith(".super")) return ZenkaiPalette.OK;
        if (key.endsWith(".mystic")) return 0xFFFF6E6E;
        if (key.endsWith(".ui")) return 0xFFDCE4F4;
        if (key.endsWith(".ue")) return 0xFFC45CFF;
        return ZenkaiPalette.GOLD;
    }

    /** Banda de color por dentro de cada grupo y su nombre por fuera (si cabe en la ventana). */
    private void groups(GuiGraphics g, List<Slice> slices) {
        int i = 0;
        while (i < slices.size()) {
            String key = slices.get(i).node().group();
            if (key == null) { i++; continue; }
            int j = i + 1;
            while (j < slices.size() && key.equals(slices.get(j).node().group())) j++;
            float from = slices.get(i).start() + 1f;
            float to = slices.get(j - 1).start() + slices.get(j - 1).size() - 1f;
            int color = groupColor(key);
            arc(g, from, to - from, rIn() - 6f, rIn() - 3f, color);

            Component name = Component.translatable(I18n.exists(key + ".short") ? key + ".short" : key);
            double rad = Math.toRadians((from + to) / 2f);
            float cos = (float) Math.cos(rad), sin = (float) Math.sin(rad);
            float r = rOut() + 6f;
            int w = this.font.width(name);
            // El ancla se corre según el lado del círculo para que el texto quede fuera del anillo.
            int x = Math.round(cx() + cos * r - w * (1f - cos) / 2f);
            int y = Math.round(cy() + sin * r - 4f + sin * 4f);
            // Con páginas, el pie del anillo es del paginador.
            if (y >= 2 && y <= this.height - 10 && (pages().size() < 2 || sin < 0.9f)) {
                g.drawString(this.font, name, x, y, color, true);
            }
            i = j;
        }
    }

    /** El centro dice qué es lo apuntado y qué hará el clic. */
    private void center(GuiGraphics g, WheelNode hover, boolean onCenter) {
        int wrap = (int) (rIn() * 1.6f);
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        WheelIcon big = null;

        if (hover != null) {
            if (hover.group() != null && size() == WheelSize.LARGE) big = hover.icon();
            add(lines, colors, hover.label(), ZenkaiPalette.GOLD, wrap);
            add(lines, colors, hover.detail(), ZenkaiPalette.TEXT, wrap);
            if (hover.enabled()) add(lines, colors, Component.translatable(hint(hover)), ZenkaiPalette.TEXT_DIM, wrap);
        } else {
            if (stack.size() > 1) add(lines, colors, current().label(), ZenkaiPalette.GOLD, wrap);
            String key = stack.size() > 1 ? "wheel.zenkai.hint.back" : "wheel.zenkai.hint.close";
            add(lines, colors, Component.translatable(key), onCenter ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_DIM, wrap);
        }

        int iconH = big == null ? 0 : 36;
        int total = iconH + lines.size() * this.font.lineHeight;
        int y = Math.round(cy()) - total / 2;
        if (big != null) big.draw(g, Math.round(cx()), y + 16, 32, 1f);
        y += iconH;
        for (int i = 0; i < lines.size(); i++) {
            g.drawCenteredString(this.font, lines.get(i), Math.round(cx()), y, colors.get(i));
            y += this.font.lineHeight;
        }
    }

    private void add(List<FormattedCharSequence> lines, List<Integer> colors, Component text, int color, int wrap) {
        if (text.getString().isEmpty()) return;
        for (FormattedCharSequence line : this.font.split(text, wrap)) {
            lines.add(line);
            colors.add(color);
        }
    }

    private static String hint(WheelNode n) {
        if (n.isCategory()) return "wheel.zenkai.hint.open";
        if (n.state() != null) return n.state() ? "wheel.zenkai.hint.turn_off" : "wheel.zenkai.hint.turn_on";
        return switch (n.kind()) {
            case TAIL_MODE -> "wheel.zenkai.hint.change";
            case DESCEND -> "wheel.zenkai.hint.descend";
            default -> "wheel.zenkai.hint.select";
        };
    }

    private void pager(GuiGraphics g, int mouseX, int mouseY) {
        int n = pages().size();
        if (n < 2) return;
        int y = pagerY(), x = Math.round(cx()), over = pagerAt(mouseX, mouseY);
        g.fill(x - 40, y - 3, x + 41, y + 11, COL_SECTOR);
        String text = ZenkaiNumbers.screen(page + 1L) + "/" + ZenkaiNumbers.screen((long) n);
        g.drawCenteredString(this.font, text, x, y, ZenkaiPalette.TEXT);
        g.drawCenteredString(this.font, "<", x - 28, y, over < 0 ? ZenkaiPalette.GOLD : ZenkaiPalette.TEXT_DIM);
        g.drawCenteredString(this.font, ">", x + 28, y, over > 0 ? ZenkaiPalette.GOLD : ZenkaiPalette.TEXT_DIM);
    }
}
