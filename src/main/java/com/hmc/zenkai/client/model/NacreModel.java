package com.hmc.zenkai.client.model;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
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

/**
 * Nácar de Namek: un dibujo de {@value #SPAN}x{@value #SPAN} bloques ({@code <base>_big}) que cada cara toma por
 * trozos según su posición, para que una pared no repita el mismo cuadro. Con {@code edged} (la costilla del nido)
 * añade encima un filo ({@code <base>_edge_*}) solo donde el nervio termina: el vecino del plano no es el mismo
 * bloque, o falta el diagonal (esquina interior). Sin posición (ítem) se ve el modelo de 16x16 tal cual.
 */
public class NacreModel extends BakedModelWrapper<BakedModel> {
    private static final int SPAN = 4;
    private static final ModelProperty<Info> INFO = new ModelProperty<>();
    private static final String[] EDGES = {"up", "down", "left", "right", "up_left", "up_right", "down_left", "down_right"};

    /** Posición y, por cara, los 3x3 vecinos del plano que son el mismo bloque (bit = {@link #bit}). */
    private record Info(BlockPos pos, int[] same) {}

    private final Block self;
    private final ResourceLocation base;
    private final boolean edged;
    /** base, big y los ocho filos; se resuelven en el primer dibujo (al hornear aún no hay atlas). */
    private TextureAtlasSprite[] sprites;

    public NacreModel(BakedModel original, Block self, ResourceLocation base, boolean edged) {
        super(original);
        this.self = self;
        this.base = base;
        this.edged = edged;
    }

    private static int bit(int dx, int dy, int dz) {
        return (dx + 1) * 9 + (dy + 1) * 3 + (dz + 1);
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        int[] same = new int[6];
        if (edged) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (Direction face : Direction.values()) {
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dy = -1; dy <= 1; dy++) {
                        for (int dz = -1; dz <= 1; dz++) {
                            if (face.getStepX() * dx + face.getStepY() * dy + face.getStepZ() * dz != 0) continue;
                            if (level.getBlockState(at.setWithOffset(pos, dx, dy, dz)).is(self)) {
                                same[face.get3DDataValue()] |= 1 << bit(dx, dy, dz);
                            }
                        }
                    }
                }
            }
        }
        return data.derive().with(INFO, new Info(pos.immutable(), same)).build();
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                             @NotNull RandomSource rand, @NotNull ModelData data,
                                             @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        Info info = data.get(INFO);
        if (info == null || state == null) return quads;
        TextureAtlasSprite[] s = sprites();
        List<BakedQuad> out = new ArrayList<>(quads.size() * 3);
        for (BakedQuad q : quads) {
            if (q.getSprite() != s[0]) {
                out.add(q);
                continue;
            }
            int[] v = q.getVertices();
            float[] u = new float[4], w = new float[4];
            float[][] p = new float[4][3];
            for (int i = 0; i < 4; i++) {
                int o = i * IQuadTransformer.STRIDE;
                for (int k = 0; k < 3; k++) p[i][k] = Float.intBitsToFloat(v[o + IQuadTransformer.POSITION + k]);
                u[i] = s[0].getUOffset(Float.intBitsToFloat(v[o + IQuadTransformer.UV0]));
                w[i] = s[0].getVOffset(Float.intBitsToFloat(v[o + IQuadTransformer.UV0 + 1]));
            }
            // Hacia dónde crece la textura en el mundo (misma cuenta que ConnectedTextureModel).
            float du1 = u[1] - u[0], dv1 = w[1] - w[0], du2 = u[3] - u[0], dv2 = w[3] - w[0];
            float det = du1 * dv2 - du2 * dv1;
            if (Math.abs(det) < 1e-6f) {
                out.add(q);
                continue;
            }
            float[] dPdu = new float[3], dPdv = new float[3];
            for (int k = 0; k < 3; k++) {
                float e1 = p[1][k] - p[0][k], e2 = p[3][k] - p[0][k];
                dPdu[k] = (e1 * dv2 - e2 * dv1) / det;
                dPdv[k] = (e2 * du1 - e1 * du2) / det;
            }
            Direction right = Direction.getNearest(dPdu[0], dPdu[1], dPdu[2]);
            Direction down = Direction.getNearest(dPdv[0], dPdv[1], dPdv[2]);
            out.add(repaint(q, s[1], u, w, along(info.pos, right), along(info.pos, down), SPAN));
            if (!edged) continue;
            int mask = info.same[q.getDirection().get3DDataValue()];
            boolean up = has(mask, down.getOpposite(), null), low = has(mask, down, null);
            boolean left = has(mask, right.getOpposite(), null), rig = has(mask, right, null);
            boolean[] draw = {!up, !low, !left, !rig,
                    up && left && !has(mask, down.getOpposite(), right.getOpposite()),
                    up && rig && !has(mask, down.getOpposite(), right),
                    low && left && !has(mask, down, right.getOpposite()),
                    low && rig && !has(mask, down, right)};
            for (int i = 0; i < draw.length; i++) {
                if (draw[i]) out.add(repaint(q, s[2 + i], u, w, 0, 0, 1));
            }
        }
        return out;
    }

    private static int along(BlockPos pos, Direction dir) {
        return Mth.positiveModulo(pos.getX() * dir.getStepX() + pos.getY() * dir.getStepY() + pos.getZ() * dir.getStepZ(), SPAN);
    }

    private static boolean has(int mask, Direction a, @Nullable Direction b) {
        int x = a.getStepX() + (b == null ? 0 : b.getStepX());
        int y = a.getStepY() + (b == null ? 0 : b.getStepY());
        int z = a.getStepZ() + (b == null ? 0 : b.getStepZ());
        return (mask & (1 << bit(x, y, z))) != 0;
    }

    /** La misma cara pintada con la casilla ({@code col}, {@code row}) de {@code target}, dividido en {@code span}. */
    private static BakedQuad repaint(BakedQuad q, TextureAtlasSprite target, float[] u, float[] w,
                                     int col, int row, int span) {
        int[] nv = q.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            int o = i * IQuadTransformer.STRIDE;
            nv[o + IQuadTransformer.UV0] = Float.floatToRawIntBits(target.getU((col + u[i]) / span));
            nv[o + IQuadTransformer.UV0 + 1] = Float.floatToRawIntBits(target.getV((row + w[i]) / span));
        }
        return new BakedQuad(nv, q.getTintIndex(), q.getDirection(), target, q.isShade(), q.hasAmbientOcclusion());
    }

    private TextureAtlasSprite[] sprites() {
        TextureAtlasSprite[] s = sprites;
        if (s == null) {
            var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
            s = new TextureAtlasSprite[2 + EDGES.length];
            s[0] = atlas.apply(base);
            s[1] = atlas.apply(base.withSuffix("_big"));
            if (edged) {
                for (int i = 0; i < EDGES.length; i++) s[2 + i] = atlas.apply(base.withSuffix("_edge_" + EDGES[i]));
            }
            sprites = s;
        }
        return s;
    }
}
