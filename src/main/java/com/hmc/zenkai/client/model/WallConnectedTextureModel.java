package com.hmc.zenkai.client.model;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Muro con marco. Los laterales van como en {@link ConnectedTextureModel}; la tapa y la base NO pueden ir quad a quad:
 * el poste y los brazos vanilla se pisan en el mismo plano (la base siempre; la tapa con brazos altos o en el cruce sin
 * poste) y, con un marco distinto en cada uno, parpadeaban y dejaban líneas por dentro. Aquí cada altura se pinta una
 * sola vez, como UNA silueta, con el marco solo por su contorno. Donde la silueta llega al borde del bloque se da por
 * continuada en el vecino.
 */
public class WallConnectedTextureModel extends ConnectedTextureModel {

    private final int[] widths;

    /** {@code widths}: píxeles de marco {arriba, derecha, abajo, izquierda}. */
    public WallConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants,
                                     int[] widths) {
        super(original, base, variants, (self, other) -> false, (s, d) -> false, true, true);
        this.widths = widths;
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                             @NotNull RandomSource rand, @NotNull ModelData data,
                                             @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        if (data.get(CONNECTIONS) == null || state == null
                || (side != null && side.getAxis() != Direction.Axis.Y)) return quads;
        TextureAtlasSprite[] s = sprites();
        List<BakedQuad> out = new ArrayList<>();
        for (BakedQuad q : quads) {
            if (q.getDirection().getAxis() != Direction.Axis.Y) out.add(q);
        }
        // Las caras horizontales salen del modelo original entero: la silueta de una altura necesita las de arriba,
        // que llegan en otra lista de caras.
        List<BakedQuad> flat = new ArrayList<>();
        for (Direction d : new Direction[]{Direction.UP, Direction.DOWN, null}) {
            for (BakedQuad q : originalModel.getQuads(state, d, rand, data, renderType)) {
                if (q.getDirection().getAxis() == Direction.Axis.Y && q.getSprite() == s[0]) flat.add(q);
            }
        }
        List<BakedQuad> mine = new ArrayList<>();
        for (BakedQuad q : originalModel.getQuads(state, side, rand, data, renderType)) {
            if (q.getDirection().getAxis() != Direction.Axis.Y) continue;
            (q.getSprite() == s[0] ? mine : out).add(q);
        }
        List<String> done = new ArrayList<>(2);
        for (BakedQuad q : mine) {
            Direction face = q.getDirection();
            int y = bounds(q)[4];
            if (done.contains(face.getName() + y)) continue;
            done.add(face.getName() + y);
            paint(q, face == Direction.UP, y, flat, s, out);
        }
        return out;
    }

    /** {x0, x1, z0, z1, y} del quad en píxeles. */
    private static int[] bounds(BakedQuad q) {
        int[] v = q.getVertices();
        int[] b = {16, 0, 16, 0, 0};
        for (int i = 0; i < 4; i++) {
            int o = i * IQuadTransformer.STRIDE + IQuadTransformer.POSITION;
            int x = Math.round(Float.intBitsToFloat(v[o]) * 16f);
            int z = Math.round(Float.intBitsToFloat(v[o + 2]) * 16f);
            b[0] = Math.min(b[0], x);
            b[1] = Math.max(b[1], x);
            b[2] = Math.min(b[2], z);
            b[3] = Math.max(b[3], z);
            b[4] = Math.round(Float.intBitsToFloat(v[o + 1]) * 16f);
        }
        return b;
    }

    /**
     * Pinta la silueta de la altura {@code y}. Se trabaja en coordenadas de textura (columna x, fila t): en la tapa la
     * fila es z y en la base 16 - z, como en vainilla.
     */
    private void paint(BakedQuad template, boolean up, int y, List<BakedQuad> flat, TextureAtlasSprite[] s,
                       List<BakedQuad> out) {
        boolean[][] covered = new boolean[16][16]; // esta altura o más arriba: ahí no hay contorno
        boolean[][] draw = new boolean[16][16];    // lo que de verdad se ve a esta altura
        boolean[][] higher = new boolean[16][16];
        for (BakedQuad q : flat) {
            if (q.getDirection() != template.getDirection()) continue;
            int[] b = bounds(q);
            if (up ? b[4] < y : b[4] != y) continue;
            for (int x = b[0]; x < b[1]; x++) {
                for (int z = b[2]; z < b[3]; z++) {
                    int t = up ? z : 15 - z;
                    covered[x][t] = true;
                    if (b[4] == y) draw[x][t] = true;
                    else higher[x][t] = true;
                }
            }
        }
        // Cada píxel: de qué píxel de la textura sale (desplazamiento du, dt) y de qué pieza.
        int[][] key = new int[16][16];
        for (int x = 0; x < 16; x++) {
            for (int t = 0; t < 16; t++) {
                if (!draw[x][t] || higher[x][t]) {
                    key[x][t] = Integer.MIN_VALUE;
                    continue;
                }
                int u = edge(covered, x, t, -1, 0, widths[3]);
                if (u < 0) u = flip(edge(covered, x, t, 1, 0, widths[1]));
                int v = edge(covered, x, t, 0, -1, widths[0]);
                if (v < 0) v = flip(edge(covered, x, t, 0, 1, widths[2]));
                boolean inner = false;
                if (u < 0 && v < 0) {
                    // Esquina interior: los dos lados siguen pero la diagonal no.
                    for (int dx = -1; dx <= 1 && !inner; dx += 2) {
                        for (int dt = -1; dt <= 1 && !inner; dt += 2) {
                            int wx = widths[dx < 0 ? 3 : 1], wt = widths[dt < 0 ? 0 : 2];
                            for (int i = 1; i <= wx && !inner; i++) {
                                for (int j = 1; j <= wt && !inner; j++) {
                                    if (!at(covered, x + dx * i, t + dt * j)) {
                                        u = dx < 0 ? i - 1 : 16 - i;
                                        v = dt < 0 ? j - 1 : 16 - j;
                                        inner = true;
                                    }
                                }
                            }
                        }
                    }
                }
                if (u < 0) u = Math.max(widths[3], Math.min(15 - widths[1], x));
                if (v < 0) v = Math.max(widths[0], Math.min(15 - widths[2], t));
                key[x][t] = (u - x + 16) * 128 + (v - t + 16) * 2 + (inner ? 1 : 0);
            }
        }
        // Rectángulos de píxeles con la misma clave.
        boolean[][] used = new boolean[16][16];
        for (int t = 0; t < 16; t++) {
            for (int x = 0; x < 16; x++) {
                int k = key[x][t];
                if (used[x][t] || k == Integer.MIN_VALUE) continue;
                int x1 = x + 1;
                while (x1 < 16 && !used[x1][t] && key[x1][t] == k) x1++;
                int t1 = t + 1;
                rows:
                while (t1 < 16) {
                    for (int i = x; i < x1; i++) if (used[i][t1] || key[i][t1] != k) break rows;
                    t1++;
                }
                for (int i = x; i < x1; i++) for (int j = t; j < t1; j++) used[i][j] = true;
                int du = k / 128 - 16, dt = (k % 128) / 2 - 16;
                out.add(rect(template, up, x, x1, t, t1, du, dt, (k & 1) == 1 ? s[3] : s[0]));
            }
        }
    }

    /** Fuera del bloque se mira el píxel del borde: la silueta sigue en el vecino. */
    private static boolean at(boolean[][] covered, int x, int t) {
        return covered[Math.max(0, Math.min(15, x))][Math.max(0, Math.min(15, t))];
    }

    /** Distancia en píxeles (0 = en el borde) al contorno hacia (dx, dt), o -1 si no cae dentro del marco. */
    private static int edge(boolean[][] covered, int x, int t, int dx, int dt, int width) {
        for (int i = 1; i <= width; i++) {
            if (!at(covered, x + dx * i, t + dt * i)) return i - 1;
        }
        return -1;
    }

    private static int flip(int distance) {
        return distance < 0 ? -1 : 15 - distance;
    }

    private static BakedQuad rect(BakedQuad q, boolean up, int x0, int x1, int t0, int t1, int du, int dt,
                                  TextureAtlasSprite sprite) {
        int[] nv = q.getVertices().clone();
        int[] b = bounds(q);
        for (int i = 0; i < 4; i++) {
            int o = i * IQuadTransformer.STRIDE;
            boolean lowX = Math.round(Float.intBitsToFloat(nv[o + IQuadTransformer.POSITION]) * 16f) == b[0];
            boolean lowZ = Math.round(Float.intBitsToFloat(nv[o + IQuadTransformer.POSITION + 2]) * 16f) == b[2];
            int x = lowX ? x0 : x1;
            // La fila de textura de este vértice: en la base, el z bajo es el final de la textura.
            int t = lowZ == up ? t0 : t1;
            int z = up ? t : 16 - t;
            nv[o + IQuadTransformer.POSITION] = Float.floatToRawIntBits(x / 16f);
            nv[o + IQuadTransformer.POSITION + 2] = Float.floatToRawIntBits(z / 16f);
            nv[o + IQuadTransformer.UV0] = Float.floatToRawIntBits(sprite.getU((x + du) / 16f));
            nv[o + IQuadTransformer.UV0 + 1] = Float.floatToRawIntBits(sprite.getV((t + dt) / 16f));
        }
        return new BakedQuad(nv, q.getTintIndex(), q.getDirection(), sprite, q.isShade(), q.hasAmbientOcclusion());
    }
}
