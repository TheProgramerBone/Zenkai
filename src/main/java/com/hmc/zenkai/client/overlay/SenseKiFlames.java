package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * La llama de ki con la que el Sentir Ki dibuja una presencia. El TAMAÑO es la fuerza relativa, el COLOR la intención.
 *
 * El dibujo base es pequeño y simple; lo que lo hace parecer fuego es el movimiento: bucle de fotogramas del atlas
 * (tools/gen_ki_flames.py), un resplandor que respira detrás y brasas que suben. Nada aleatorio por fotograma: cada
 * cosa sale del tiempo de juego y de la semilla de la entidad.
 */
public final class SenseKiFlames {
    private SenseKiFlames() {}

    public static final int HOSTILE = 0, NEUTRAL = 1, ALLY = 2, DIVINE = 3;

    private static final ResourceLocation ATLAS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/ki_sense/flames_atlas.png");
    private static final ResourceLocation HALO =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/ki_sense/aura_halo.png");

    // Gemelas de tools/gen_ki_flames.py.
    private static final int FRAMES = 16, CELL_W = 48, CELL_H = 64;
    private static final int[] SIZES = {17, 20, 24, 30, 38, 48, 62};
    private static final int ATLAS_W = CELL_W * FRAMES, ATLAS_H = CELL_H * SIZES.length * 4;
    private static final int HALO_TEX = 64;

    /** Ticks que dura cada fotograma: el bucle entero ronda el segundo. */
    private static final float TICKS_PER_FRAME = 1.2f;
    private static final int EMBER_PERIOD = 26;
    private static final int[] GLOW = {0xE85C46, 0x63C8D6, 0x4CBE6E, 0xD8CCFF};

    /** Alto en píxeles de GUI de la llama de esa categoría. */
    public static int height(int strength) {
        return SIZES[Mth.clamp(strength, 0, SIZES.length - 1)];
    }

    /**
     * @param cx     centro horizontal
     * @param bottom borde inferior de la llama
     * @param pace   velocidad de la animación (1 = normal; más cuando carga o está furioso)
     * @param faint  oculta o lejana: sin resplandor ni brasas
     */
    public static void draw(GuiGraphics g, int cx, int bottom, int strength, int kind, float time, int seed,
                            float pace, float alpha, boolean faint) {
        if (alpha <= 0.02f) return;
        int s = Mth.clamp(strength, 0, SIZES.length - 1);
        int h = SIZES[s];
        float phase = (Mth.murmurHash3Mixer(seed) & 0xFF) / 16f;
        float clock = time * pace;

        // Lo colosal no está quieto: tiembla.
        if (s >= SenseKiDataPacket.STRENGTH_COLOSSAL) {
            cx += Math.round(Mth.sin(time * 2.7f + phase));
            bottom += Math.round(Mth.sin(time * 3.9f + phase) * 0.6f);
        }

        if (!faint) {
            float breathe = 0.8f + 0.2f * Mth.sin(clock * 0.22f + phase);
            int gs = Math.round(h * 1.7f * (0.92f + 0.08f * breathe));
            tint(g, GLOW[kind], alpha * 0.34f * breathe);
            g.blit(HALO, cx - gs / 2, bottom - h / 2 - gs / 2, gs, gs, 0, 0, HALO_TEX, HALO_TEX, HALO_TEX, HALO_TEX);
        }

        int frame = Math.floorMod((int) (clock / TICKS_PER_FRAME + phase), FRAMES);
        int row = kind * SIZES.length + s;
        g.setColor(1f, 1f, 1f, Mth.clamp(alpha, 0f, 1f));
        g.blit(ATLAS, cx - CELL_W / 2, bottom - CELL_H, frame * CELL_W, row * CELL_H, CELL_W, CELL_H, ATLAS_W, ATLAS_H);
        g.setColor(1f, 1f, 1f, 1f);

        // Brasas que siguen subiendo desde las puntas, donde las lenguas se desprenden.
        if (!faint && s >= SenseKiDataPacket.STRENGTH_COMPARABLE) {
            int embers = 1 + (s - 1) / 2 * 2;
            for (int i = 0; i < embers; i++) {
                int hash = Mth.murmurHash3Mixer(seed * 31 + i * 977);
                float life = ((clock + (hash & 0x3F) + i * (float) EMBER_PERIOD / embers) % EMBER_PERIOD) / EMBER_PERIOD;
                float side = ((hash >>> 8 & 0xFF) / 255f - 0.5f) * h * 0.45f;
                int x = Math.round(cx + side + Mth.sin(life * 7f + i) * 2f);
                int y = Math.round(bottom - h * 0.7f - life * h * 0.6f);
                int size = life < 0.5f ? 2 : 1;
                int a = (int) (Mth.clamp(alpha * (1f - life), 0f, 1f) * 255f);
                if (a > 8) g.fill(x, y, x + size, y + size, a << 24 | GLOW[kind]);
            }
        }
        RenderSystem.enableBlend();
    }

    private static void tint(GuiGraphics g, int rgb, float alpha) {
        g.setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f,
                Mth.clamp(alpha, 0f, 1f));
    }
}
