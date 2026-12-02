package com.hmc.zenkai.client.gui.widgets;

import com.hmc.zenkai.Zenkai;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.function.IntConsumer;

/**
 * Barra de scroll común de las pantallas de Zenkai (2026-12-02). Antes había nueve copias de
 * drawScrollbar (cuatro px de fill plano, cada una con sus colores) y ninguna se podía arrastrar
 * ni pulsar: solo la rueda movía la lista. Esta clase es el modelo y el dibujo; la pantalla le
 * pasa sus eventos de ratón y lee value().
 *
 * ═══ UNIDADES ═══
 * value/content/viewport van en la unidad que use la pantalla: filas (la lista salta de fila en
 * fila) o píxeles (scroll fino, como Client Settings). La barra no lo sabe ni le importa.
 *
 * ═══ TEXTURAS ═══
 * Cada aspecto es un Skin: una hoja con el formato de textures/gui/scrollbars.png
 * (tools/gen_scrollbars.py) y la fila de 32 px de su estilo. PANEL para el beige de
 * common_screen, DARK para los diálogos oscuros (Maestros, Transmisión Instantánea), TECH para las
 * máquinas. Otra familia = otra banda en la hoja (o su propia hoja) y un Skin más, sin tocar esto.
 *
 * ═══ RATÓN ═══
 * Rueda: step unidades por muesca. Clic en el pulgar: arrastra conservando el punto agarrado.
 * Clic en el canal: el pulgar salta a centrarse en el ratón y queda agarrado (se puede seguir
 * arrastrando sin soltar), como el deslizador de tamaño de PartyScreen.
 */
public final class ScrollBar {

    /** Ancho del canal y del pulgar. Las pantallas reservan su canalón con esta constante. */
    public static final int W = 6;
    /** Tapas fijas arriba/abajo de cada pieza; el tramo central se repite en vertical. */
    private static final int CAP = 3;
    private static final int PIECE_H = 32;
    private static final int GRIP_H = 5;
    /** Tapas + agarre + 1 px de aire a cada lado del agarre. */
    private static final int MIN_THUMB = CAP * 2 + GRIP_H + 2;

    /**
     * Aspecto de la barra: hoja y fila (v) dentro de ella. En la hoja: canal en u=0, pulgar en
     * u=8, pulgar con hover en u=16 (6x32 cada uno) y agarre 6x5 en u=24 (v normal, v+8 hover).
     */
    public record Skin(ResourceLocation texture, int v, int texW, int texH) {
        private static final ResourceLocation SHEET =
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/scrollbars.png");
        public static final Skin PANEL = new Skin(SHEET, 0, 32, 96);
        public static final Skin DARK = new Skin(SHEET, 32, 32, 96);
        public static final Skin TECH = new Skin(SHEET, 64, 32, 96);
    }

    private final Skin skin;
    @Nullable private IntConsumer onChange;

    private int x, y, h;
    private int content, viewport;
    private int value;

    private boolean dragging;
    /** Distancia entre el punto agarrado y la parte de arriba del pulgar. */
    private double grabOffset;

    public ScrollBar(Skin skin) {
        this.skin = skin;
    }

    /** Aviso cuando cambia value() por el ratón (p. ej. para rehacer los widgets de las filas). */
    public ScrollBar onChange(IntConsumer listener) {
        this.onChange = listener;
        return this;
    }

    public void setBounds(int x, int y, int h) {
        this.x = x;
        this.y = y;
        this.h = h;
    }

    /** Tamaño total del contenido y de la ventana visible; recorta value() al nuevo máximo. */
    public void setRange(int content, int viewport) {
        this.content = Math.max(0, content);
        this.viewport = Math.max(1, viewport);
        this.value = Mth.clamp(value, 0, max());
    }

    public int value() { return value; }
    public int max() { return Math.max(0, content - viewport); }
    /** Sin nada que desplazar no se dibuja ni atiende al ratón. */
    public boolean active() { return max() > 0; }
    public boolean dragging() { return dragging; }
    public int x() { return x; }

    /** Cambia el valor sin avisar al listener (la pantalla ya sabe que lo ha cambiado ella). */
    public void setValue(int v) {
        this.value = Mth.clamp(v, 0, max());
    }

    private void change(int v) {
        int c = Mth.clamp(v, 0, max());
        if (c == value) return;
        value = c;
        if (onChange != null) onChange.accept(value);
    }

    private int thumbH() {
        if (content <= 0) return h;
        return Mth.clamp((int) ((long) h * viewport / content), MIN_THUMB, h);
    }

    private int thumbY() {
        int max = max();
        return max <= 0 ? y : y + (int) Math.round((double) (h - thumbH()) * value / max);
    }

    public boolean isOver(double mx, double my) {
        return mx >= x && mx < x + W && my >= y && my < y + h;
    }

    private boolean overThumb(double mx, double my) {
        int ty = thumbY();
        return mx >= x && mx < x + W && my >= ty && my < ty + thumbH();
    }

    // ── Ratón ────────────────────────────────────────────────────────────────

    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0 || !active() || !isOver(mx, my)) return false;
        int th = thumbH();
        grabOffset = overThumb(mx, my) ? my - thumbY() : th / 2.0;
        dragging = true;
        dragTo(my);
        return true;
    }

    public boolean mouseDragged(double mx, double my, int button) {
        if (!dragging) return false;
        dragTo(my);
        return true;
    }

    public boolean mouseReleased(int button) {
        boolean was = dragging;
        dragging = false;
        return was;
    }

    /** Rueda: step unidades por muesca. Devuelve true si la barra está activa (consume el evento). */
    public boolean mouseScrolled(double scrollY, int step) {
        if (!active() || scrollY == 0) return false;
        change(value - (int) Math.signum(scrollY) * Math.max(1, step));
        return true;
    }

    private void dragTo(double my) {
        int travel = h - thumbH();
        if (travel <= 0) return;
        double t = (my - grabOffset - y) / travel;
        change((int) Math.round(Mth.clamp(t, 0, 1) * max()));
    }

    // ── Dibujo ───────────────────────────────────────────────────────────────

    public void render(GuiGraphics g, int mx, int my) {
        if (!active()) return;
        piece(g, 0, y, h);
        int th = thumbH(), ty = thumbY();
        boolean hot = dragging || overThumb(mx, my);
        piece(g, hot ? 16 : 8, ty, th);
        int gv = skin.v() + (hot ? 8 : 0);
        g.blit(skin.texture(), x, ty + (th - GRIP_H) / 2, 24, gv, W, GRIP_H, skin.texW(), skin.texH());
    }

    /** Pieza de 6x32 estirada a alto: tapas fijas y tramo central repetido (no escalado, para que
     *  las líneas de barrido de TECH no se deformen). */
    private void piece(GuiGraphics g, int u, int top, int height) {
        ResourceLocation tex = skin.texture();
        int v = skin.v(), tw = skin.texW(), tH = skin.texH();
        if (height < CAP * 2) {
            g.blit(tex, x, top, u, v, W, height, tw, tH);
            return;
        }
        g.blit(tex, x, top, u, v, W, CAP, tw, tH);
        int mid = PIECE_H - CAP * 2;
        for (int yy = top + CAP; yy < top + height - CAP; yy += mid) {
            int chunk = Math.min(mid, top + height - CAP - yy);
            g.blit(tex, x, yy, u, v + CAP, W, chunk, tw, tH);
        }
        g.blit(tex, x, top + height - CAP, u, v + PIECE_H - CAP, W, CAP, tw, tH);
    }
}
