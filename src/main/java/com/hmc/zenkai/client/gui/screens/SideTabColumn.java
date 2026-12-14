package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

import static com.hmc.zenkai.client.gui.screens.TechPanelScreen.HEAD_H;
import static com.hmc.zenkai.client.gui.screens.TechPanelScreen.HEAD_W;
import static com.hmc.zenkai.client.gui.screens.TechPanelScreen.TAB_PAD;
import static com.hmc.zenkai.client.gui.screens.TechPanelScreen.TAB_TOP;

/**
 * Una columna de la «tira» de pestañas pegada a un LADO del panel: la derecha (mejoras, cupo) o la izquierda (puertos),
 * que es su espejo. Cada columna lleva su propia pestaña abierta: como mucho una por lado.
 *
 * Forma de «L invertida»: la CABEZA (34x26, placa oscura con borde cian) sobresale por arriba y por fuera y al pulsarla
 * despliega, hacia abajo, el CUERPO (bandeja gris con margen de 4 px, luz arriba, sombra abajo y remaches). El cuerpo no
 * tiene borde en el lado que toca el panel. Una cabeza empuja a las de debajo mientras su cuerpo está desplegado.
 *
 * Las medidas verticales son absolutas de pantalla; {@code edge} es el borde del panel al que está pegada.
 */
final class SideTabColumn {

    private static final int ANIM_MS = 150;
    private static final int TRAY = 0xFFC4C2BB, EDGE_DARK = 0xFF1E2021, CHASSIS_HI = 0xFFF0EFEA,
            CHASSIS_SHADE = 0xFFB9B7B0, STEEL = 0xFF6E788C;
    private static final ResourceLocation ICONS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");

    private final boolean left;
    private int openTab = -1;
    private float[] progress = new float[0];
    private boolean[] notified = new boolean[0];
    private long lastMs;

    SideTabColumn(boolean left) { this.left = left; }

    void open(int i) { openTab = i; }

    private static float ease(float t) { return 1f - (1f - t) * (1f - t); }

    /** Alto exterior del cuerpo de una pestaña. */
    private static int bodyOuterH(TechPanelScreen.SideTab t) { return t.bodyH() + 2 * TAB_PAD + 4; }

    private int headX(int edge) { return left ? edge - HEAD_W : edge; }

    private int bodyX(int edge, TechPanelScreen.SideTab t) { return left ? edge - t.bodyW() : edge; }

    /** Esquina del área de contenido de un cuerpo que empieza en {@code x}: el borde de 2 px va en el lado de fuera. */
    private int contentX(int x) { return left ? x + 2 + TAB_PAD : x + TAB_PAD; }

    /** Esquina superior de la cabeza de la pestaña i (se empuja por los cuerpos desplegados de las de arriba). */
    private int headY(int i, List<TechPanelScreen.SideTab> tabs, int top) {
        int y = top + TAB_TOP;
        for (int j = 0; j < i; j++) y += HEAD_H + Math.round((bodyOuterH(tabs.get(j)) - 2) * ease(progress[j]));
        return y;
    }

    private boolean ready(List<TechPanelScreen.SideTab> tabs) {
        return !tabs.isEmpty() && progress.length == tabs.size();
    }

    private void tick(List<TechPanelScreen.SideTab> tabs) {
        if (progress.length != tabs.size()) {
            progress = new float[tabs.size()];
            notified = new boolean[tabs.size()];
        }
        long now = net.minecraft.Util.getMillis();
        float dt = lastMs == 0 ? 0 : (now - lastMs) / (float) ANIM_MS;
        lastMs = now;
        for (int i = 0; i < tabs.size(); i++) {
            progress[i] = i == openTab ? Math.min(1f, progress[i] + dt) : Math.max(0f, progress[i] - dt);
            boolean fully = progress[i] >= 1f;
            if (fully != notified[i]) {
                notified[i] = fully;
                tabs.get(i).openChanged(fully);
            }
        }
    }

    void draw(GuiGraphics g, List<TechPanelScreen.SideTab> tabs, int edge, int top, int mouseX, int mouseY) {
        if (tabs.isEmpty()) return;
        tick(tabs);
        for (int i = 0; i < tabs.size(); i++) {
            TechPanelScreen.SideTab t = tabs.get(i);
            int y = headY(i, tabs, top);
            int vis = Math.round((bodyOuterH(t) - 2) * ease(progress[i]));
            if (vis > 0) drawBody(g, t, bodyX(edge, t), y + HEAD_H - 2, vis, mouseX, mouseY);
            drawHead(g, t, headX(edge), y, mouseX, mouseY);
        }
    }

    private void drawBody(GuiGraphics g, TechPanelScreen.SideTab t, int x, int by, int vis, int mouseX, int mouseY) {
        int bw = t.bodyW(), full = bodyOuterH(t);
        int x0 = left ? x + 2 : x, x1 = left ? x + bw : x + bw - 2;           // bandeja: sin borde del lado del panel
        g.enableScissor(x, by, x + bw, by + vis + 2);
        g.fill(x, by, x + bw, by + full, EDGE_DARK);                          // borde (arriba, fuera y abajo)
        g.fill(x0, by + 2, x1, by + full - 2, TRAY);
        g.fill(x0, by + 2, x1, by + 3, CHASSIS_HI);                           // luz de arriba
        g.fill(x0, by + full - 3, x1, by + full - 2, CHASSIS_SHADE);          // sombra de abajo
        for (int[] r : new int[][]{{x + 3, by + 4}, {x + bw - 5, by + 4}, {x + 3, by + full - 6}, {x + bw - 5, by + full - 6}}) {
            g.fill(r[0], r[1], r[0] + 2, r[1] + 2, STEEL);
        }
        t.drawBody(g, contentX(x), by + 2 + TAB_PAD, mouseX, mouseY);
        g.disableScissor();
    }

    private static void drawHead(GuiGraphics g, TechPanelScreen.SideTab t, int x, int y, int mouseX, int mouseY) {
        // Borde oscuro de 2, 1 px de pantalla, línea cian oscura de 1 y el fondo de pantalla.
        boolean hover = overHead(x, y, mouseX, mouseY);
        g.fill(x, y, x + HEAD_W, y + HEAD_H, EDGE_DARK);
        g.fill(x + 2, y + 2, x + HEAD_W - 2, y + HEAD_H - 2, ZenkaiTechPalette.SCREEN_BG);
        g.fill(x + 3, y + 3, x + HEAD_W - 3, y + HEAD_H - 3, ZenkaiTechPalette.CYAN_DARK);
        g.fill(x + 4, y + 4, x + HEAD_W - 4, y + HEAD_H - 4, ZenkaiTechPalette.SCREEN_BG);
        if (hover) g.fill(x + 4, y + 4, x + HEAD_W - 4, y + HEAD_H - 4, 0x20FFFFFF);
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        t.drawIcon(g, x + (HEAD_W - 20) / 2, y + (HEAD_H - 20) / 2);
        if (t.alert()) g.fill(x + HEAD_W - 8, y + 5, x + HEAD_W - 5, y + 8, 0xFFE6B428);
    }

    private static boolean overHead(int x, int y, double mx, double my) {
        return mx >= x && mx < x + HEAD_W && my >= y && my < y + HEAD_H;
    }

    /** Tooltip bajo el ratón: el título de una cabeza cerrada o lo que diga el cuerpo abierto. Vacío si nada. */
    List<net.minecraft.network.chat.Component> tooltip(List<TechPanelScreen.SideTab> tabs, int edge, int top,
                                                        int mouseX, int mouseY) {
        if (!ready(tabs)) return List.of();
        for (int i = 0; i < tabs.size(); i++) {
            TechPanelScreen.SideTab t = tabs.get(i);
            int y = headY(i, tabs, top);
            if (i != openTab && overHead(headX(edge), y, mouseX, mouseY)) {
                return List.of(t.title().copy().withStyle(net.minecraft.ChatFormatting.BOLD));
            }
            if (i == openTab && progress[i] >= 1f) {
                return t.tooltip(contentX(bodyX(edge, t)), y + HEAD_H + TAB_PAD, mouseX, mouseY);
            }
        }
        return List.of();
    }

    /** ¿El punto cae en alguna cabeza o cuerpo? (para que un clic ahí no cuente como «fuera»). */
    boolean over(List<TechPanelScreen.SideTab> tabs, int edge, int top, double mx, double my) {
        if (!ready(tabs)) return false;
        for (int i = 0; i < tabs.size(); i++) {
            TechPanelScreen.SideTab t = tabs.get(i);
            int y = headY(i, tabs, top);
            if (overHead(headX(edge), y, mx, my)) return true;
            int vis = Math.round((bodyOuterH(t) - 2) * ease(progress[i]));
            int x = bodyX(edge, t);
            if (vis > 0 && mx >= x && mx < x + t.bodyW() && my >= y + HEAD_H - 2 && my < y + HEAD_H + vis) return true;
        }
        return false;
    }

    boolean click(List<TechPanelScreen.SideTab> tabs, int edge, int top, double mx, double my) {
        if (!ready(tabs)) return false;
        for (int i = 0; i < tabs.size(); i++) {
            TechPanelScreen.SideTab t = tabs.get(i);
            int y = headY(i, tabs, top);
            if (overHead(headX(edge), y, mx, my)) {
                openTab = openTab == i ? -1 : i;
                return true;
            }
            int x = bodyX(edge, t);
            if (i == openTab && progress[i] >= 1f && mx >= x && mx < x + t.bodyW()
                    && my >= y + HEAD_H - 2 && my < y + HEAD_H + bodyOuterH(t) - 2) {
                return t.click(contentX(x), y + HEAD_H + TAB_PAD, (int) mx, (int) my);
            }
        }
        return false;
    }

    /**
     * Rectángulo que ocupa la columna (para que JEI se aparte): la columna entera con el ancho del cuerpo más ancho, y el
     * cuerpo abierto ya desplegado, así JEI no recoloca su rejilla a cada fotograma de la animación. Null sin pestañas.
     */
    net.minecraft.client.renderer.Rect2i area(List<TechPanelScreen.SideTab> tabs, int edge, int top) {
        if (tabs.isEmpty()) return null;
        int maxW = HEAD_W, bottom = top + TAB_TOP;
        for (int i = 0; i < tabs.size(); i++) {
            TechPanelScreen.SideTab t = tabs.get(i);
            maxW = Math.max(maxW, t.bodyW());
            bottom += HEAD_H;
            if (i == openTab) bottom += bodyOuterH(t) - 2;
        }
        return new net.minecraft.client.renderer.Rect2i(left ? edge - maxW : edge, top + TAB_TOP, maxW, bottom - (top + TAB_TOP));
    }

    static ResourceLocation icons() { return ICONS; }
}
