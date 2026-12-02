package com.hmc.zenkai.client.overlay;

import net.minecraft.client.gui.GuiGraphics;

/**
 * Barra de carga de ki (P2 «Combate legible», 2026-12-01), en el MISMO lenguaje que las barras del
 * HUD moderno ({@code tools/gen_hud_modern.py}): contorno casi negro, bisel de dos tonos, interior
 * oscuro y relleno en rampa corta (fila clara arriba, base, fila oscura abajo). Es la variante
 * SIMÉTRICA —punta a los dos lados— para que quede centrada exactamente bajo la mira; maqueta en
 * {@code tools/mock_charge_bar.py}.
 *
 * Se pinta con {@code fill} y no con un atlas: son 72x9 px enteros de GUI, así que es pixel art exacto
 * a cualquier GUI Scale sin otra textura que mantener. La geometría se calcula UNA vez (mismo
 * algoritmo de «anillos» que {@code distance_field} del generador): si cambia {@link #W}/{@link #H}
 * en un lado, revisar la maqueta.
 *
 * Es un solo arte: nada de segunda barra para la sobrecarga; el tramo por encima del 100 % repinta el
 * relleno en dorado desde la izquierda, y la marca blanca del 25 % (ratio mínimo para soltar) no se mueve.
 */
final class ChargeBar {
    private ChargeBar() {}

    /** Ancho y alto totales, contorno incluido. Interior: 68 x 5. */
    static final int W = 72, H = 9;
    private static final int TIP = (H - 1) / 2;

    private static final int OUTLINE = 0xFF1A1A1A;
    private static final int HI = 0xFFFFFFFF, HI2 = 0xFFE2E2E2, LO = 0xFF8A8A8A;
    private static final int EMPTY = 0xFF1E1E22, EMPTY_LOW = 0xFF16161A;
    static final int GOLD = 0xFFFFD24A;

    /** 0 = fuera, 1 = contorno, 2 = bisel, 3 = interior. */
    private static final int[][] RING = new int[H][W];
    private static final int[][] BEVEL = new int[H][W];
    private static final int X0, X1, TOP, BOT;

    private static boolean inside(int x, int y) {
        if (y < 0 || y >= H || x < 0 || x >= W) return false;
        int m = Math.min(y, H - 1 - y);
        return x >= TIP - m && x <= W - 1 - TIP + m;
    }

    private static boolean outer(int x, int y, int ring) {
        return !inside(x, y) || (RING[y][x] != 0 && RING[y][x] < ring);
    }

    static {
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++)
                if (inside(x, y) && (!inside(x + 1, y) || !inside(x - 1, y) || !inside(x, y + 1) || !inside(x, y - 1)))
                    RING[y][x] = 1;
        // Anillo 2 = vecino 4 de un píxel de anillo 1 (con una pasada basta: el bisel es de 1 px).
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++)
                if (inside(x, y) && RING[y][x] == 0 && (RING[y][x + 1 < W ? x + 1 : x] == 1 || (x > 0 && RING[y][x - 1] == 1)
                        || (y + 1 < H && RING[y + 1][x] == 1) || (y > 0 && RING[y - 1][x] == 1)))
                    RING[y][x] = 2;
        int x0 = W, x1 = 0, top = H, bot = 0;
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++) {
                if (inside(x, y) && RING[y][x] == 0) {
                    RING[y][x] = 3;
                    x0 = Math.min(x0, x); x1 = Math.max(x1, x);
                    top = Math.min(top, y); bot = Math.max(bot, y);
                }
            }
        X0 = x0; X1 = x1; TOP = top; BOT = bot;
        for (int y = 0; y < H; y++)
            for (int x = 0; x < W; x++)
                if (RING[y][x] == 2)
                    BEVEL[y][x] = outer(x, y - 1, 2) ? HI : outer(x - 1, y, 2) ? HI2
                            : (outer(x + 1, y, 2) && y < H / 2) ? HI2 : LO;
    }

    /** Rampa corta del relleno: arriba +40 % de blanco, última fila −35 % de negro, el resto la base. */
    private static int ramp(int rgb, int row, int rows) {
        if (row == 0) return mix(rgb, 0xFFFFFF, 0.40);
        if (row == rows - 1) return mix(rgb, 0x000000, 0.35);
        return 0xFF000000 | rgb;
    }

    private static int mix(int rgb, int other, double t) {
        int r = (int) Math.round(((rgb >> 16) & 255) + (((other >> 16) & 255) - ((rgb >> 16) & 255)) * t);
        int gg = (int) Math.round(((rgb >> 8) & 255) + (((other >> 8) & 255) - ((rgb >> 8) & 255)) * t);
        int b = (int) Math.round((rgb & 255) + ((other & 255) - (rgb & 255)) * t);
        return 0xFF000000 | (r << 16) | (gg << 8) | b;
    }

    /**
     * @param left izquierda de la barra (suelta en píxeles de GUI)
     * @param top  arriba de la barra
     * @param ratio 0..2 (>1 = sobrecarga)
     * @param minRatio ratio mínimo para soltar (marca blanca)
     * @param rgb color de la técnica (0xRRGGBB)
     */
    static void render(GuiGraphics g, int left, int top, double ratio, double minRatio, int rgb) {
        int span = X1 - X0 + 1;
        int f1 = (int) Math.round(span * Math.min(ratio, 1.0));
        int f2 = (int) Math.round(span * Math.max(0.0, ratio - 1.0));
        int mark = X0 + (int) (span * minRatio);
        int rows = BOT - TOP + 1;
        for (int y = 0; y < H; y++) {
            int runStart = -1, runColor = 0;
            for (int x = 0; x <= W; x++) {
                int c = 0;
                if (x < W && RING[y][x] != 0) {
                    int k = RING[y][x];
                    if (k == 1) c = OUTLINE;
                    else if (k == 2) c = BEVEL[y][x];
                    else {
                        c = y < BOT ? EMPTY : EMPTY_LOW;
                        if (x - X0 < f1) c = ramp(rgb, y - TOP, rows);
                        if (x - X0 < f2) c = ramp(GOLD & 0xFFFFFF, y - TOP, rows);
                        if (x == mark) c = ratio >= minRatio ? 0xFFFFFFFF : 0xFFBEBEBE;
                    }
                }
                if (c != runColor || x == W) {
                    if (runStart >= 0 && runColor != 0)
                        g.fill(left + runStart, top + y, left + x, top + y + 1, runColor);
                    runStart = x; runColor = c;
                }
            }
        }
    }
}
