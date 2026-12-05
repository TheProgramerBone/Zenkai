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
    private static final ModelProperty<int[]> CONNECTIONS = new ModelProperty<>();

    private final ResourceLocation base;
    /** h, v, corner, full y, opcional, none (marco completo con el interior redibujado; ver {@link #sprites}). */
    private final ResourceLocation[] variants;
    /** ¿El estado vecino {@code other} forma grupo con {@code self}? */
    private final BiPredicate<BlockState, BlockState> connects;
    /** ¿Puede unirse en esta dirección? (los slabs no se unen en vertical: entre dos hay medio bloque de hueco). */
    private final BiPredicate<BlockState, Direction> allowsDirection;
    /**
     * Laterales de media altura con marco arriba Y abajo (slabs, petición del usuario 2026-12-03). El lateral de
     * un slab vanilla recorta la mitad de la textura y el marco solo sale por un lado; con esto la mitad
     * superior del lateral enseña el cuarto superior de la textura y la inferior el cuarto inferior, como el
     * lateral del slab de piedra lisa: mismo tamaño de píxel, sin estirar, y el marco cierra por los dos lados.
     */
    private final boolean framedHalfSides;

    /**
     * base, h, v, corner, full, none. «none» es la pieza de los cuadrantes sueltos de una cara que SÍ se une
     * por otro lado: las texturas con brillo diagonal redibujan su interior para que siga de un bloque a otro,
     * y sin esta pieza el brillo cambiaría a mitad de bloque; sin ella, es la base. Se resuelven en el primer dibujo (al hornear aún no hay atlas); el
     * envoltorio se vuelve a crear en cada recarga de recursos, así que la caché nunca queda vieja.
     */
    private TextureAtlasSprite[] sprites;

    public ConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants,
                                 BiPredicate<BlockState, BlockState> connects,
                                 BiPredicate<BlockState, Direction> allowsDirection, boolean framedHalfSides) {
        super(original);
        this.framedHalfSides = framedHalfSides;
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
        return connects.test(self, other)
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
        List<BakedQuad> out = new ArrayList<>(quads.size() * 4);
        for (BakedQuad q : quads) {
            if (q.getSprite() != s[0]) { out.add(q); continue; }
            int mask = masks[q.getDirection().get3DDataValue()];
            boolean halfSide = framedHalfSides && isHalfHeight(q, s[0]);
            // Cara sin ningún vecino unido: el quad original tal cual (un bloque solo se ve como siempre),
            // salvo el lateral de un slab, que siempre se rehace para llevar el marco por arriba y por abajo.
            if (mask == 0 && !halfSide) { out.add(q); continue; }
            split(q, mask, s, mask == 0 ? s[0] : s[5], halfSide, out);
        }
        return out;
    }

    private TextureAtlasSprite[] sprites() {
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

    /** ¿El quad cubre solo media textura en vertical (lateral de un slab: v de 0 a 0,5 o de 0,5 a 1)? */
    private static boolean isHalfHeight(BakedQuad q, TextureAtlasSprite base) {
        int[] v = q.getVertices();
        float min = 1, max = 0;
        for (int i = 0; i < 4; i++) {
            float w = base.getVOffset(Float.intBitsToFloat(v[i * IQuadTransformer.STRIDE + IQuadTransformer.UV0 + 1]));
            min = Math.min(min, w);
            max = Math.max(max, w);
        }
        return Math.abs(max - min - 0.5f) < 1e-3f;
    }

    /**
     * Parte el quad por los cuadrantes de textura que cubre y remapea cada trozo a su pieza. {@code alone} es la
     * pieza de los cuadrantes sin vecinos unidos. Con {@code halfSide} la mitad superior del quad toma la v de
     * 0 a 0,25 y la inferior de 0,75 a 1 (ver {@link #framedHalfSides}).
     */
    private static void split(BakedQuad q, int mask, TextureAtlasSprite[] s, TextureAtlasSprite alone,
                              boolean halfSide, List<BakedQuad> out) {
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
        for (int qu = 0; qu < 2; qu++) {
            float su0 = Math.max(uMin, qu * 0.5f), su1 = Math.min(uMax, qu * 0.5f + 0.5f);
            if (su1 - su0 < eps) continue;
            Direction a = qu == 0 ? uDir.getOpposite() : uDir;
            for (int qv = 0; qv < 2; qv++) {
                // sv = tramo de la geometría (en v del quad); tv = tramo de textura que se pinta en él.
                float sv0, sv1, tv0, tv1;
                if (halfSide) {
                    float mid = (vMin + vMax) * 0.5f;
                    sv0 = qv == 0 ? vMin : mid;
                    sv1 = qv == 0 ? mid : vMax;
                    tv0 = qv == 0 ? 0f : 0.75f;
                    tv1 = qv == 0 ? 0.25f : 1f;
                } else {
                    sv0 = Math.max(vMin, qv * 0.5f);
                    sv1 = Math.min(vMax, qv * 0.5f + 0.5f);
                    tv0 = sv0;
                    tv1 = sv1;
                }
                if (sv1 - sv0 < eps) continue;
                Direction b = qv == 0 ? vDir.getOpposite() : vDir;
                boolean ha = (mask & (1 << bit(a.getStepX(), a.getStepY(), a.getStepZ()))) != 0;
                boolean hb = (mask & (1 << bit(b.getStepX(), b.getStepY(), b.getStepZ()))) != 0;
                boolean hd = (mask & (1 << bit(a.getStepX() + b.getStepX(), a.getStepY() + b.getStepY(),
                        a.getStepZ() + b.getStepZ()))) != 0;
                TextureAtlasSprite target = !ha && !hb ? alone : ha && !hb ? s[1] : !ha ? s[2] : hd ? s[4] : s[3];

                int[] nv = v.clone();
                for (int i = 0; i < 4; i++) {
                    float nu = u[i] <= uMin + eps ? su0 : su1;
                    boolean lowV = w[i] <= vMin + eps;
                    float nw = lowV ? sv0 : sv1;
                    int o = i * stride;
                    for (int k = 0; k < 3; k++) {
                        float val = p[0][k] + dPdu[k] * (nu - u[0]) + dPdv[k] * (nw - w[0]);
                        nv[o + IQuadTransformer.POSITION + k] = Float.floatToRawIntBits(val);
                    }
                    nv[o + IQuadTransformer.UV0] = Float.floatToRawIntBits(target.getU(nu));
                    nv[o + IQuadTransformer.UV0 + 1] = Float.floatToRawIntBits(target.getV(lowV ? tv0 : tv1));
                }
                out.add(new BakedQuad(nv, q.getTintIndex(), q.getDirection(), target, q.isShade(), q.hasAmbientOcclusion()));
            }
        }
    }
}
