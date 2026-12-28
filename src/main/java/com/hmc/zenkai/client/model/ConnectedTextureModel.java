package com.hmc.zenkai.client.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;

/**
 * Textura conectada (CTM) de bloques decorativos SIN block entity, al estilo de Continuity/OptiFine:
 * el marco de la textura rodea el grupo de bloques iguales en vez de cada bloque.
 *
 * <p>Cómo: en {@link #getModelData} (hilo de compilación de chunks, con la región del mundo) se mira,
 * para cada cara, cuáles de los 8 vecinos del plano de esa cara "se unen": mismo grupo
 * ({@code connects}) y con su cara del mismo lado visible ({@link Block#shouldRenderFace}; así el marco
 * sigue el contorno de lo que se VE y no se esconde tras un bloque tapado). En {@link #getQuads} cada
 * quad con la textura base se parte en sus cuadrantes de textura y cada cuadrante toma su trozo de una de
 * cinco piezas (suelto, unido en horizontal, en vertical, esquina interior, unido por completo;
 * generadas por {@code tools/gen_connected_textures.py}; las de brillo diagonal llevan una sexta, «none»).
 *
 * <p>La partición se hace en espacio de UV, no de posición: la dirección del mundo que corresponde a
 * "izquierda/arriba de la textura" se deduce del propio quad (derivada de la posición respecto a u y v),
 * así funciona con cualquier rotación o espejo del JSON y con caras parciales (el lateral de un slab solo
 * cubre la mitad inferior de la textura y sale con dos cuadrantes en lugar de cuatro).
 *
 * <p>Sin dato (ítem en la mano o en el inventario, primer fotograma) devuelve el modelo original.
 */
public class ConnectedTextureModel extends BakedModelWrapper<BakedModel> {

    /** Por cara (índice {@code Direction.get3DDataValue()}): bits de vecinos unidos, índice = {@link #bit}. */
    protected static final ModelProperty<int[]> CONNECTIONS = new ModelProperty<>();

    private final ResourceLocation base;
    /** h, v, corner, full y, opcional, none (marco completo con el interior redibujado; ver {@link #sprites}). */
    private final ResourceLocation[] variants;
    /** ¿El estado vecino {@code other} forma grupo con {@code self}? */
    private final BiPredicate<BlockState, BlockState> connects;
    /** ¿Puede unirse en esta dirección? (los slabs no se unen en vertical: entre dos hay medio bloque de hueco). */
    private final BiPredicate<BlockState, Direction> allowsDirection;
    /**
     * Caras parciales con su marco por los dos lados (slabs, petición del usuario 2026-12-03; escaleras y muros,
     * 2026-12-05). El lateral de un slab vanilla recorta la mitad de la textura y el marco solo sale por un lado;
     * con esto, en cada eje en que el quad cubre solo un tramo de la textura (ancho {@code s} menor que el
     * bloque), su primera mitad enseña los {@code s/2} primeros de la textura y la segunda los {@code s/2}
     * últimos: mismo tamaño de píxel, sin estirar, y el marco cierra por los dos lados. Para el lateral de un
     * slab sale lo de siempre (v 0–0,25 arriba y 0,75–1 abajo); el poste de un muro (8 px) enseña 0–4 y 12–16.
     */
    private final boolean framedParts;
    /**
     * Uniones por GEOMETRÍA en vez de por vecinos (muros): el borde horizontal de un quad que cae en el límite
     * del bloque o en su centro se trata como unido (sin marco). Así el brazo del muro es una banda continua
     * con marco solo arriba y abajo —sigue en el brazo del bloque de al lado y por detrás del poste, que nace
     * en el centro— y el poste (4–12) y la cabeza del brazo (5–11) llevan su marco entero. En vertical nunca
     * se une: un muro encima de otro conserva su marco, como dos bloques apilados.
     */
    private final boolean geometricJoins;

    /**
     * base, h, v, corner, full, none. «none» es la pieza de los cuadrantes sueltos de una cara que SÍ se une
     * por otro lado: las texturas con brillo diagonal redibujan su interior para que siga de un bloque a otro,
     * y sin esta pieza el brillo cambiaría a mitad de bloque; sin ella, es la base. Se resuelven en el primer dibujo (al hornear aún no hay atlas); el
     * envoltorio se vuelve a crear en cada recarga de recursos, así que la caché nunca queda vieja.
     */
    private TextureAtlasSprite[] sprites;

    public ConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants,
                                 BiPredicate<BlockState, BlockState> connects,
                                 BiPredicate<BlockState, Direction> allowsDirection, boolean framedParts) {
        this(original, base, variants, connects, allowsDirection, framedParts, false);
    }

    public ConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants,
                                 BiPredicate<BlockState, BlockState> connects,
                                 BiPredicate<BlockState, Direction> allowsDirection, boolean framedParts,
                                 boolean geometricJoins) {
        super(original);
        this.framedParts = framedParts;
        this.geometricJoins = geometricJoins;
        this.base = base;
        this.variants = variants;
        this.connects = connects;
        this.allowsDirection = allowsDirection;
    }

    private static int bit(int dx, int dy, int dz) {
        return (dx + 1) * 9 + (dy + 1) * 3 + (dz + 1);
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        int[] masks = new int[6];
        for (Direction face : Direction.values()) {
            int mask = 0;
            for (Direction a : Direction.values()) {
                if (a.getAxis() == face.getAxis()) continue;
                if (!joins(level, state, pos, face, a, null)) continue;
                mask |= 1 << bit(a.getStepX(), a.getStepY(), a.getStepZ());
                for (Direction b : Direction.values()) {
                    // Diagonales: cada par de ejes del plano una sola vez (a antes que b en el orden de Direction).
                    if (b.getAxis() == face.getAxis() || b.getAxis() == a.getAxis() || b.ordinal() < a.ordinal()) continue;
                    if (joins(level, state, pos, face, a, b)) {
                        mask |= 1 << bit(a.getStepX() + b.getStepX(), a.getStepY() + b.getStepY(), a.getStepZ() + b.getStepZ());
                    }
                }
            }
            masks[face.get3DDataValue()] = mask;
        }
        return data.derive().with(CONNECTIONS, masks).build();
    }

    /**
     * ¿La cara {@code face} de este bloque se une con el vecino del plano en {@code a} (o, con {@code b}, el diagonal
     * {@code a + b})? Por defecto: mismo grupo ({@code connects}), dirección permitida y la cara del mismo lado del
     * vecino visible. Los paneles de cristal lo cambian ({@link PaneConnectedTextureModel}).
     */
    protected boolean joins(BlockAndTintGetter level, BlockState self, BlockPos pos, Direction face,
                            Direction a, @Nullable Direction b) {
        if (!allowsDirection.test(self, a) || (b != null && !allowsDirection.test(self, b))) return false;
        BlockPos npos = b == null ? pos.relative(a) : pos.relative(a).relative(b);
        BlockState other = level.getBlockState(npos);
        return (connects.test(self, other) || com.hmc.zenkai.content.block.NamekianLampStyle.bridges(level, self, other, npos))
                && Block.shouldRenderFace(other, level, npos, face, npos.relative(face));
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                             @NotNull RandomSource rand, @NotNull ModelData data,
                                             @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        int[] masks = data.get(CONNECTIONS);
        if (masks == null || state == null) return quads;
        TextureAtlasSprite[] s = sprites();
        HalfBlockGrid grid = halfBlockGrid(data);
        List<BakedQuad> out = new ArrayList<>(quads.size() * 4);
        for (BakedQuad q : quads) {
            if (q.getSprite() != s[0]) { out.add(q); continue; }
            int mask = masks[q.getDirection().get3DDataValue()];
            // Cara sin ningún vecino unido: el quad original tal cual (un bloque solo se ve como siempre), salvo
            // en los modelos con caras parciales enmarcadas o uniones por geometría, que lo decide split().
            if (mask == 0 && !framedParts && !geometricJoins && grid == null) { out.add(q); continue; }
            split(q, mask, s, grid, out);
        }
        return out;
    }

    protected TextureAtlasSprite[] sprites() {
        TextureAtlasSprite[] s = sprites;
        if (s == null) {
            var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
            s = new TextureAtlasSprite[6];
            s[0] = atlas.apply(base);
            for (int i = 0; i < 4; i++) s[i + 1] = atlas.apply(variants[i]);
            s[5] = variants.length > 4 ? atlas.apply(variants[4]) : s[0];
            sprites = s;
        }
        return s;
    }

    /**
     * Parte el quad por los cuadrantes de textura que cubre y remapea cada trozo a su pieza según {@code mask}
     * (vecinos unidos de su cara). Con {@link #framedParts}, cada eje en que el quad cubre solo un tramo de la
     * textura se parte por su mitad geométrica y cada mitad enseña el extremo de la textura de su lado; con
     * {@link #geometricJoins} se añaden a {@code mask} los bordes horizontales que caen en el límite o el centro
     * del bloque. Si al final no hay nada que cambiar, va el quad original.
     */
    /**
     * Rejilla de medios bloques alrededor del bloque, si el modelo une por la forma real ({@link ShapeConnectedTextureModel});
     * con ella cada trozo decide sus uniones mirando la celda de al lado en vez de la máscara por cara.
     */
    protected @Nullable HalfBlockGrid halfBlockGrid(ModelData data) {
        return null;
    }

    /**
     * Ancho en píxeles (de 16) del marco de la textura: {arriba, derecha, abajo, izquierda}. Solo lo da el modelo que
     * une por la forma, para cerrar los huecos de esquina interior que caen en mitad de una cara ({@link #innerCorners}).
     */
    protected @Nullable int[] frame() {
        return null;
    }

    private void split(BakedQuad q, int mask, TextureAtlasSprite[] s, @Nullable HalfBlockGrid grid, List<BakedQuad> out) {
        int[] v = q.getVertices();
        int stride = IQuadTransformer.STRIDE;
        float[][] p = new float[4][3];
        float[] u = new float[4], w = new float[4];
        TextureAtlasSprite baseSprite = s[0];
        for (int i = 0; i < 4; i++) {
            int o = i * stride;
            p[i][0] = Float.intBitsToFloat(v[o + IQuadTransformer.POSITION]);
            p[i][1] = Float.intBitsToFloat(v[o + IQuadTransformer.POSITION + 1]);
            p[i][2] = Float.intBitsToFloat(v[o + IQuadTransformer.POSITION + 2]);
            u[i] = baseSprite.getUOffset(Float.intBitsToFloat(v[o + IQuadTransformer.UV0]));
            w[i] = baseSprite.getVOffset(Float.intBitsToFloat(v[o + IQuadTransformer.UV0 + 1]));
        }
        // dP/du y dP/dv a partir de dos aristas (resolver el sistema 2x2).
        float du1 = u[1] - u[0], dv1 = w[1] - w[0], du2 = u[3] - u[0], dv2 = w[3] - w[0];
        float det = du1 * dv2 - du2 * dv1;
        if (Math.abs(det) < 1e-6f) { out.add(q); return; }
        float[] dPdu = new float[3], dPdv = new float[3];
        for (int k = 0; k < 3; k++) {
            float e1 = p[1][k] - p[0][k], e2 = p[3][k] - p[0][k];
            dPdu[k] = (e1 * dv2 - e2 * dv1) / det;
            dPdv[k] = (e2 * du1 - e1 * du2) / det;
        }
        Direction uDir = Direction.getNearest(dPdu[0], dPdu[1], dPdu[2]); // hacia la derecha de la textura
        Direction vDir = Direction.getNearest(dPdv[0], dPdv[1], dPdv[2]); // hacia abajo de la textura

        float uMin = Math.min(Math.min(u[0], u[1]), Math.min(u[2], u[3]));
        float uMax = Math.max(Math.max(u[0], u[1]), Math.max(u[2], u[3]));
        float vMin = Math.min(Math.min(w[0], w[1]), Math.min(w[2], w[3]));
        float vMax = Math.max(Math.max(w[0], w[1]), Math.max(w[2], w[3]));
        final float eps = 1e-4f;

        boolean joinedU = false, joinedV = false;
        if (geometricJoins) {
            int before = mask;
            mask |= edgeJoin(uDir.getOpposite(), p, u, uMin, eps) | edgeJoin(uDir, p, u, uMax, eps);
            joinedU = mask != before;
            before = mask;
            mask |= edgeJoin(vDir.getOpposite(), p, w, vMin, eps) | edgeJoin(vDir, p, w, vMax, eps);
            joinedV = mask != before;
        }
        boolean remapU = framedParts && !joinedU && uMax - uMin < 1 - eps;
        boolean remapV = framedParts && !joinedV && vMax - vMin < 1 - eps;
        if (mask == 0 && !remapU && !remapV && grid == null) { out.add(q); return; }
        Direction face = q.getDirection();
        // Uniones de cada trozo (qu, qv): {ha, hb, hd}. Se calculan antes de pintar para saber si la cara se une por
        // algún lado y elegir la pieza de los trozos sueltos.
        boolean[][][] joins = new boolean[2][2][];
        boolean any = mask != 0;
        for (int qu = 0; qu < 2; qu++) {
            float[] gu = range(qu, uMin, uMax, remapU);
            Direction a = qu == 0 ? uDir.getOpposite() : uDir;
            for (int qv = 0; qv < 2; qv++) {
                float[] gv = range(qv, vMin, vMax, remapV);
                Direction b = qv == 0 ? vDir.getOpposite() : vDir;
                boolean ha, hb, hd;
                if (grid != null) {
                    // Celda de medio bloque de este trozo (en un eje remapeado, el quad entero en ese eje): se une hacia
                    // a/b si la superficie sigue al otro lado del borde ({@link HalfBlockGrid#continues}).
                    float cu = remapU ? (uMin + uMax) * 0.5f : (gu[0] + gu[1]) * 0.5f;
                    float cv = remapV ? (vMin + vMax) * 0.5f : (gv[0] + gv[1]) * 0.5f;
                    float[] c = new float[3];
                    for (int k = 0; k < 3; k++) c[k] = p[0][k] + dPdu[k] * (cu - u[0]) + dPdv[k] * (cv - w[0]);
                    ha = grid.continues(c, face, a, null);
                    hb = grid.continues(c, face, b, null);
                    hd = ha && hb && grid.continues(c, face, a, b);
                } else {
                    ha = (mask & (1 << bit(a.getStepX(), a.getStepY(), a.getStepZ()))) != 0;
                    hb = (mask & (1 << bit(b.getStepX(), b.getStepY(), b.getStepZ()))) != 0;
                    hd = (mask & (1 << bit(a.getStepX() + b.getStepX(), a.getStepY() + b.getStepY(),
                            a.getStepZ() + b.getStepZ()))) != 0;
                }
                joins[qu][qv] = new boolean[]{ha, hb, hd};
                any |= ha || hb;
            }
        }
        // Pieza de los trozos sueltos: la base en una cara sin uniones; «none» si la cara sí se une por otro lado
        // (en las texturas de brillo diagonal, para que el brillo no cambie a mitad de cara).
        TextureAtlasSprite alone = any ? s[5] : s[0];

        for (int qu = 0; qu < 2; qu++) {
            // g = tramo de la geometría (en u del quad); t = tramo de textura que se pinta en él.
            float[] gu = range(qu, uMin, uMax, remapU);
            if (gu[1] - gu[0] < eps) continue;
            for (int qv = 0; qv < 2; qv++) {
                float[] gv = range(qv, vMin, vMax, remapV);
                if (gv[1] - gv[0] < eps) continue;
                boolean ha = joins[qu][qv][0], hb = joins[qu][qv][1], hd = joins[qu][qv][2];
                TextureAtlasSprite target = !ha && !hb ? alone : ha && !hb ? s[1] : !ha ? s[2] : hd ? s[4] : s[3];

                // {u0, u1, v0, v1} en geometría de cada hueco de esquina que tapa este trozo (ninguno casi siempre).
                List<float[]> patches = grid == null ? List.of()
                        : innerCorners(grid, face, uDir, vDir, gu, gv, uMin, uMax, vMin, vMax, p[0], u[0], w[0], dPdu, dPdv);
                if (patches.isEmpty()) {
                    out.add(piece(q, p[0], u, w, uMin, vMin, dPdu, dPdv, gu, gv, target));
                    continue;
                }
                // Se trocea por los bordes de los huecos: dentro de uno va la esquina interior, fuera la pieza.
                float[] cutU = cuts(gu, patches, 0), cutV = cuts(gv, patches, 2);
                for (int i = 0; i + 1 < cutU.length; i++) {
                    if (cutU[i + 1] - cutU[i] < eps) continue;
                    for (int j = 0; j + 1 < cutV.length; j++) {
                        if (cutV[j + 1] - cutV[j] < eps) continue;
                        float mu = (cutU[i] + cutU[i + 1]) * 0.5f, mv = (cutV[j] + cutV[j + 1]) * 0.5f;
                        float[] hole = null;
                        for (float[] r : patches) {
                            if (mu > r[0] && mu < r[1] && mv > r[2] && mv < r[3]) { hole = r; break; }
                        }
                        float[] su = sub(gu, cutU[i], cutU[i + 1]), sv = sub(gv, cutV[j], cutV[j + 1]);
                        if (hole != null) {
                            // La misma esquina de la pieza «corner»: textura desplazada desde su borde.
                            su = new float[]{cutU[i], cutU[i + 1], hole[4] + cutU[i] - hole[0], hole[4] + cutU[i + 1] - hole[0]};
                            sv = new float[]{cutV[j], cutV[j + 1], hole[5] + cutV[j] - hole[2], hole[5] + cutV[j + 1] - hole[2]};
                        }
                        out.add(piece(q, p[0], u, w, uMin, vMin, dPdu, dPdv, su, sv, hole != null ? s[3] : target));
                    }
                }
            }
        }
    }

    /**
     * Copia del quad reducida al tramo de geometría {@code gu}/{@code gv} ({desde, hasta, textura desde, textura
     * hasta} en coordenadas de textura del quad original) y pintada con {@code target}.
     */
    private static BakedQuad piece(BakedQuad q, float[] origin, float[] u, float[] w, float uMin, float vMin,
                                   float[] dPdu, float[] dPdv, float[] gu, float[] gv, TextureAtlasSprite target) {
        int[] nv = q.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            boolean lowU = u[i] <= uMin + 1e-4f;
            boolean lowV = w[i] <= vMin + 1e-4f;
            float nu = lowU ? gu[0] : gu[1];
            float nw = lowV ? gv[0] : gv[1];
            int o = i * IQuadTransformer.STRIDE;
            for (int k = 0; k < 3; k++) {
                float val = origin[k] + dPdu[k] * (nu - u[0]) + dPdv[k] * (nw - w[0]);
                nv[o + IQuadTransformer.POSITION + k] = Float.floatToRawIntBits(val);
            }
            nv[o + IQuadTransformer.UV0] = Float.floatToRawIntBits(target.getU(lowU ? gu[2] : gu[3]));
            nv[o + IQuadTransformer.UV0 + 1] = Float.floatToRawIntBits(target.getV(lowV ? gv[2] : gv[3]));
        }
        return new BakedQuad(nv, q.getTintIndex(), q.getDirection(), target, q.isShade(), q.hasAmbientOcclusion());
    }

    /**
     * Huecos de esquina interior dentro de un trozo. Pasa cuando dos marcos se encuentran en mitad de una cara (el
     * lateral en L de una escalera: baja el del escalón alto y sigue el de la huella) y queda sin pintar el cuadrito
     * donde se cruzan: ninguna pieza lo lleva, porque las esquinas de las piezas caen en las esquinas de la textura.
     * Para cada esquina del trozo que sea un vértice de la rejilla de medios bloques y esté en un borde del quad, se
     * mira la celda del trozo: si la superficie sigue hacia los dos lados pero no en diagonal, ese cuadrito toma la
     * esquina de la pieza «corner». Devuelve {u0, u1, v0, v1, textura u en u0, textura v en v0} por hueco.
     */
    private List<float[]> innerCorners(HalfBlockGrid grid, Direction face, Direction uDir, Direction vDir,
                                       float[] gu, float[] gv, float uMin, float uMax, float vMin, float vMax,
                                       float[] origin, float u0, float v0, float[] dPdu, float[] dPdv) {
        int[] frame = frame();
        if (frame == null) return List.of();
        final float eps = 1e-4f;
        List<float[]> out = new ArrayList<>(1);
        for (int cu = 0; cu < 2; cu++) {
            for (int cv = 0; cv < 2; cv++) {
                float u = gu[cu], v = gv[cv];
                if (Math.abs(u - (cu == 0 ? uMin : uMax)) > eps && Math.abs(v - (cv == 0 ? vMin : vMax)) > eps) continue;
                // Si la esquina ya es esquina de la textura, la pieza «corner» del trozo la pinta sola.
                float tu = gu[2 + cu], tv = gv[2 + cv];
                if ((tu < eps || tu > 1 - eps) && (tv < eps || tv > 1 - eps)) continue;
                Direction a = cu == 0 ? uDir.getOpposite() : uDir;
                Direction b = cv == 0 ? vDir.getOpposite() : vDir;
                float[] c = new float[3];
                for (int k = 0; k < 3; k++) c[k] = origin[k] + dPdu[k] * (u - u0) + dPdv[k] * (v - v0);
                if (!onHalfGrid(c, a) || !onHalfGrid(c, b)) continue;
                // Del vértice al centro de la celda de medio bloque del trozo.
                c[0] -= 0.25f * (a.getStepX() + b.getStepX());
                c[1] -= 0.25f * (a.getStepY() + b.getStepY());
                c[2] -= 0.25f * (a.getStepZ() + b.getStepZ());
                if (!grid.continues(c, face, a, null) || !grid.continues(c, face, b, null)
                        || grid.continues(c, face, a, b)) continue;
                float w = Math.min(frame[cu == 0 ? 3 : 1] / 16f, gu[1] - gu[0]);
                float h = Math.min(frame[cv == 0 ? 0 : 2] / 16f, gv[1] - gv[0]);
                out.add(new float[]{cu == 0 ? u : u - w, cu == 0 ? u + w : u, cv == 0 ? v : v - h, cv == 0 ? v + h : v,
                        cu == 0 ? 0f : 1f - w, cv == 0 ? 0f : 1f - h});
            }
        }
        return out;
    }

    private static boolean onHalfGrid(float[] c, Direction d) {
        float x = c[d.getAxis().ordinal()] * 2f;
        return Math.abs(x - Math.round(x)) < 1e-3f;
    }

    /** Bordes del trozo {@code g} y de los huecos en un eje ({@code at} = 0 para u, 2 para v), ordenados. */
    private static float[] cuts(float[] g, List<float[]> patches, int at) {
        float[] out = new float[2 + patches.size() * 2];
        out[0] = g[0];
        out[1] = g[1];
        for (int i = 0; i < patches.size(); i++) {
            out[2 + i * 2] = patches.get(i)[at];
            out[3 + i * 2] = patches.get(i)[at + 1];
        }
        java.util.Arrays.sort(out);
        return out;
    }

    /** Subtramo {@code from}–{@code to} de {@code g}, con su textura interpolada. */
    private static float[] sub(float[] g, float from, float to) {
        float k = (g[3] - g[2]) / (g[1] - g[0]);
        return new float[]{from, to, g[2] + (from - g[0]) * k, g[2] + (to - g[0]) * k};
    }

    /**
     * Tramo {@code half} (0 = primera mitad) de un eje del quad que cubre la textura de {@code min} a {@code max}:
     * {geometría desde, hasta, textura desde, hasta}. Sin {@code remap}, los cuadrantes de textura (corte en 0,5)
     * y la textura igual a la geometría; con él, la mitad geométrica y el extremo de la textura de su lado.
     */
    private static float[] range(int half, float min, float max, boolean remap) {
        if (!remap) {
            float g0 = Math.max(min, half * 0.5f), g1 = Math.min(max, half * 0.5f + 0.5f);
            return new float[]{g0, g1, g0, g1};
        }
        float mid = (min + max) * 0.5f, len = (max - min) * 0.5f;
        return half == 0 ? new float[]{min, mid, 0f, len} : new float[]{mid, max, 1f - len, 1f};
    }

    /**
     * Bit de unión del borde del quad en {@code dir} (donde la coordenada de textura vale {@code edge}) si es
     * horizontal y cae en el límite del bloque o en su centro; 0 si no ({@link #geometricJoins}).
     */
    private static int edgeJoin(Direction dir, float[][] p, float[] tex, float edge, float eps) {
        if (dir.getAxis().isVertical()) return 0;
        for (int i = 0; i < 4; i++) {
            if (Math.abs(tex[i] - edge) > eps) continue;
            float c = p[i][dir.getAxis().ordinal()];
            if (Math.abs(c) < 1e-3f || Math.abs(c - 0.5f) < 1e-3f || Math.abs(c - 1f) < 1e-3f) {
                return 1 << bit(dir.getStepX(), dir.getStepY(), dir.getStepZ());
            }
            return 0;
        }
        return 0;
    }
}
