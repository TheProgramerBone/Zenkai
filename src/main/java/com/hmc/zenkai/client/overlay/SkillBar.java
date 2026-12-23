package com.hmc.zenkai.client.overlay;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * Piezas comunes de los minijuegos de barra y aguja (choque de haces y zafarse de un agarre): marco, zona dorada, aguja,
 * destello y rótulo. Son rectángulos de un píxel, sin textura. Maqueta aprobada el 2026-12-22 en
 * {@code .claude/banco/cerrado/2026-12-choque-ki/maqueta-hud-choque/maqueta.py}: las medidas salen de ahí.
 */
public final class SkillBar {
    private SkillBar() {}

    public static final int VOID = 0xFF0C0C10, INNER = 0xFF18181E, LINE = 0xFF8A8A96, OFFWHITE = 0xFFD9D9DE,
            MUTED = 0xFF74747F, GOLD = 0xFFFFD84A, CREAM = 0xFFFFF4BE, RED = 0xFFE05A5A, WHITE = 0xFFFFFFFF,
            PLATE = 0x960C0C10;

    /**
     * Escala fija ×2 sea cual sea el GUI Scale, como las pantallas del mod, pero con una transformación del PoseStack: es
     * un overlay sin clics. A escala real 1 se respeta (a ×2 no cabría).
     */
    public static float scale(Minecraft mc) {
        double real = mc.getWindow().getGuiScale();
        return (float) (Math.min(2.0, real) / real);
    }

    /** Altura de la barra: {@code normal} px sobre el borde inferior, o más arriba si los corazones (que sí siguen el GUI
     *  Scale del jugador) llegan hasta {@code below} px por debajo de ella. */
    public static int barY(int h, float k, int normal, int below) {
        return h - Math.max(normal, Math.round(52f / k) + below);
    }

    public static void box(GuiGraphics g, int x, int y, int w, int h, int color) {
        if (w > 0 && h > 0) g.fill(x, y, x + w, y + h, color);
    }

    public static void frame(GuiGraphics g, int x, int y, int w, int h) {
        box(g, x - 3, y - 3, w + 6, h + 6, VOID);
        box(g, x - 2, y - 2, w + 4, h + 4, LINE);
        box(g, x - 1, y - 1, w + 2, h + 2, VOID);
        box(g, x, y, w, h, INNER);
    }

    /** Zona de acierto: lo más luminoso de la barra. */
    public static void zone(GuiGraphics g, int x, int y, int w, int h) {
        box(g, x, y, w, h, GOLD);
        box(g, x + 1, y + 2, w - 2, h - 4, CREAM);
    }

    public static void needle(GuiGraphics g, int x, int y, int h, int color) {
        box(g, x - 2, y - 4, 5, h + 8, VOID);
        box(g, x - 1, y - 3, 3, h + 6, color);
        box(g, x - 3, y - 4, 7, 2, VOID);
        box(g, x - 2, y - 3, 5, 1, color);
        box(g, x - 3, y + h + 2, 7, 2, VOID);
        box(g, x - 2, y + h + 2, 5, 1, color);
    }

    /** Ocho chispas alrededor de un punto, que se abren con {@code k} (0..1). */
    public static void spark(GuiGraphics g, int x, int y, float k) {
        int r = 5 + Math.round(4 * k), d = Math.round(r * 0.67f);
        int[][] at = {{0, -r}, {0, r}, {-r, 0}, {r, 0}, {-d, -d}, {d, -d}, {-d, d}, {d, d}};
        for (int[] p : at) box(g, x + p[0] - 1, y + p[1] - 1, 2, 2, WHITE);
    }

    /** Texto centrado en {@code cx} sobre una placa translúcida: detrás puede haber una esfera casi blanca. */
    public static void label(GuiGraphics g, Font font, Component text, int cx, int y, int color) {
        int w = font.width(text), x = cx - w / 2;
        box(g, x - 2, y - 1, w + 4, 10, PLATE);
        g.drawString(font, text, x, y, color);
    }

    public static float clamp01(double v) { return v < 0 ? 0f : v > 1 ? 1f : (float) v; }

    public static float easeOut(float k) { return 1f - (1f - k) * (1f - k); }
}
