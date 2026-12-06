package com.hmc.zenkai.client.model;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.CopycatSheetBlock;
import com.hmc.zenkai.content.blockentity.CopycatSheetBlockEntity;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Modelo de la lámina imitadora ({@link CopycatSheetBlock}). Sin bloque copiado es la plantilla (el JSON multipart
 * envuelto). Con él, cada lámina del bloque (una por lado con cara, {@code CopycatSheetBlock#FACES}) se arma aparte con
 * los quads del modelo del bloque copiado:
 * <ul>
 *   <li>cara vista ({@code FACING}): la cara del bloque copiado del mismo lado, llevada al plano de la lámina (a 1 px
 *       del soporte). Va sin cullface: el bloque de enfrente no la tapa;</li>
 *   <li>cara de atrás (contra el soporte): la del bloque copiado, ya está en el borde del bloque;</li>
 *   <li>cantos: las caras laterales del bloque copiado recortadas a la franja de 1 px, con la UV recortada en la
 *       misma proporción (sale el borde de la textura del lado del soporte, como el canto de una alfombra).</li>
 * </ul>
 * Así en el piso se ve la cara de ARRIBA del bloque copiado, en el techo la de abajo y en la pared la lateral
 * (decisión del usuario 2026-12-05: un tronco en el piso enseña sus anillos).
 *
 * <p><b>Textura conectada:</b> si el bloque copiado lleva {@link ConnectedTextureModel}, sus uniones no sirven (miran
 * vecinos de su propio bloque); se calculan aquí con las láminas vecinas del mismo plano —misma cara y misma copia— y
 * se le pasan en su {@code CONNECTIONS}, así su propio {@code split} pinta el marco alrededor del grupo. Un dato POR
 * LÁMINA: la del piso y la del techo de un mismo bloque usan las mismas direcciones de quad (arriba/abajo) con uniones
 * distintas. En una esquina cada pared lleva su marco (no se une a la vuelta).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public class CopycatSheetModel extends BakedModelWrapper<BakedModel> {

    /** Bloque copiado y el dato de su modelo por lámina (lado al que va pegada → dato, con las uniones si es CTM). */
    private record Copy(BlockState state, Map<Direction, ModelData> data) {}

    private static final ModelProperty<Copy> COPY = new ModelProperty<>();

    public CopycatSheetModel(BakedModel template) {
        super(template);
    }

    // ── Registro ─────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        for (BlockState state : ModBlocks.COPYCAT_SHEET.get().getStateDefinition().getPossibleStates()) {
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = event.getModels().get(key);
            if (baked != null && !(baked instanceof CopycatSheetModel)) {
                event.getModels().put(key, new CopycatSheetModel(baked));
            }
        }
    }

    /** Tinte del bloque copiado (hierba, hojas…): el índice de tinte viaja en sus propios quads. */
    @SubscribeEvent
    public static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, tint) -> {
            if (level == null || pos == null) return -1;
            if (!(level.getBlockEntity(pos) instanceof CopycatSheetBlockEntity be) || be.copied() == null) return -1;
            return Minecraft.getInstance().getBlockColors().getColor(be.copied(), level, pos, tint);
        }, ModBlocks.COPYCAT_SHEET.get());
    }

    private static BakedModel modelOf(BlockState copied) {
        return Minecraft.getInstance().getBlockRenderer().getBlockModel(copied);
    }

    // ── Dato del modelo ──────────────────────────────────────────────────────

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        BlockState copied = data.get(CopycatSheetBlockEntity.COPIED);
        if (copied == null || !(state.getBlock() instanceof CopycatSheetBlock)) return data;
        BakedModel model = modelOf(copied);
        ModelData base = model.getModelData(level, pos, copied, ModelData.EMPTY);
        Map<Direction, ModelData> perFace = new EnumMap<>(Direction.class);
        for (Direction side : Direction.values()) {
            if (!CopycatSheetBlock.hasFace(state, side)) continue;
            perFace.put(side, model instanceof ConnectedTextureModel
                    ? base.derive().with(ConnectedTextureModel.CONNECTIONS, connections(level, pos, side, copied)).build()
                    : base);
        }
        return data.derive().with(COPY, new Copy(copied, perFace)).build();
    }

    /**
     * Máscaras de unión de la lámina pegada a {@code side}, al estilo de {@link ConnectedTextureModel}: solo su cara vista
     * y su espalda, y solo con láminas vecinas del mismo plano (con lámina en ese mismo lado) que copian el mismo bloque.
     */
    private static int[] connections(BlockAndTintGetter level, BlockPos pos, Direction side, BlockState copied) {
        Direction facing = side.getOpposite();
        int mask = 0;
        for (Direction a : Direction.values()) {
            if (a.getAxis() == facing.getAxis()) continue;
            if (!sameSheet(level, pos.relative(a), facing, copied)) continue;
            mask |= 1 << bit(a.getStepX(), a.getStepY(), a.getStepZ());
            for (Direction b : Direction.values()) {
                if (b.getAxis() == facing.getAxis() || b.getAxis() == a.getAxis() || b.ordinal() < a.ordinal()) continue;
                if (sameSheet(level, pos.relative(b), facing, copied) && sameSheet(level, pos.relative(a).relative(b), facing, copied)) {
                    mask |= 1 << bit(a.getStepX() + b.getStepX(), a.getStepY() + b.getStepY(), a.getStepZ() + b.getStepZ());
                }
            }
        }
        int[] masks = new int[6];
        masks[facing.get3DDataValue()] = mask;
        masks[facing.getOpposite().get3DDataValue()] = mask;
        return masks;
    }

    /** Mismo índice de bit que {@link ConnectedTextureModel}. */
    private static int bit(int dx, int dy, int dz) {
        return (dx + 1) * 9 + (dy + 1) * 3 + (dz + 1);
    }

    private static boolean sameSheet(BlockAndTintGetter level, BlockPos npos, Direction facing, BlockState copied) {
        BlockState other = level.getBlockState(npos);
        if (!(other.getBlock() instanceof CopycatSheetBlock) || !CopycatSheetBlock.hasFace(other, facing.getOpposite())) return false;
        return level.getBlockEntity(npos) instanceof CopycatSheetBlockEntity be && be.copied() == copied;
    }

    // ── Quads ────────────────────────────────────────────────────────────────

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                             @NotNull RandomSource rand, @NotNull ModelData data,
                                             @Nullable RenderType renderType) {
        Copy copy = data.get(COPY);
        if (copy == null || state == null || !(state.getBlock() instanceof CopycatSheetBlock)) {
            return super.getQuads(state, side, rand, data, renderType);
        }
        BakedModel model = modelOf(copy.state());
        List<BakedQuad> out = new ArrayList<>();
        for (Map.Entry<Direction, ModelData> e : copy.data().entrySet()) {
            sheetQuads(model, copy.state(), e.getKey().getOpposite(), side, rand, e.getValue(), renderType, out);
        }
        return out;
    }

    /** Quads de UNA lámina (la que mira hacia {@code facing}) para la lista {@code side} (null = sin cullface). */
    private static void sheetQuads(BakedModel model, BlockState copied, Direction facing, @Nullable Direction side,
                                   RandomSource rand, ModelData data, @Nullable RenderType renderType, List<BakedQuad> out) {
        float t = (float) CopycatSheetBlock.THICKNESS;
        boolean positive = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        int axis = facing.getAxis().ordinal();
        if (side == null) {
            // Cara vista: la del bloque copiado de ese lado, llevada al plano de la lámina y sin cullface.
            float plane = positive ? t : 1f - t;
            for (BakedQuad q : model.getQuads(copied, facing, rand, data, renderType)) out.add(moveToPlane(q, axis, plane));
            return;
        }
        if (side == facing) return;
        List<BakedQuad> quads = model.getQuads(copied, side, rand, data, renderType);
        if (side == facing.getOpposite()) { out.addAll(quads); return; }
        // Canto: recortar a la franja de 1 px pegada al soporte.
        float lo = positive ? 0f : 1f - t, hi = positive ? t : 1f;
        for (BakedQuad q : quads) {
            BakedQuad clipped = clip(q, axis, lo, hi);
            if (clipped != null) out.add(clipped);
        }
    }

    /** Dato del modelo copiado para render types y partícula: el de cualquier lámina (comparten copia). */
    private static ModelData anyData(Copy copy) {
        return copy.data().isEmpty() ? ModelData.EMPTY : copy.data().values().iterator().next();
    }

    @Override
    public @NotNull ChunkRenderTypeSet getRenderTypes(@NotNull BlockState state, @NotNull RandomSource rand,
                                                      @NotNull ModelData data) {
        Copy copy = data.get(COPY);
        return copy == null ? super.getRenderTypes(state, rand, data)
                : modelOf(copy.state()).getRenderTypes(copy.state(), rand, anyData(copy));
    }

    @Override
    public @NotNull TextureAtlasSprite getParticleIcon(@NotNull ModelData data) {
        Copy copy = data.get(COPY);
        return copy == null ? super.getParticleIcon(data) : modelOf(copy.state()).getParticleIcon(anyData(copy));
    }

    private static BakedQuad moveToPlane(BakedQuad q, int axis, float plane) {
        int[] v = q.getVertices().clone();
        for (int i = 0; i < 4; i++) {
            v[i * IQuadTransformer.STRIDE + IQuadTransformer.POSITION + axis] = Float.floatToRawIntBits(plane);
        }
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }

    /**
     * Recorta el quad al tramo [{@code lo}, {@code hi}] del eje {@code axis} (uno de los dos del plano del quad) y mueve
     * su UV en la misma proporción. La UV se trata como función lineal de la posición en el plano (vale con cualquier
     * rotación de la cara). null si no queda nada.
     */
    private static @Nullable BakedQuad clip(BakedQuad q, int axis, float lo, float hi) {
        int stride = IQuadTransformer.STRIDE;
        int[] v = q.getVertices().clone();
        float[][] p = new float[4][3];
        float[] u = new float[4], w = new float[4];
        for (int i = 0; i < 4; i++) {
            int o = i * stride;
            for (int k = 0; k < 3; k++) p[i][k] = Float.intBitsToFloat(v[o + IQuadTransformer.POSITION + k]);
            u[i] = Float.intBitsToFloat(v[o + IQuadTransformer.UV0]);
            w[i] = Float.intBitsToFloat(v[o + IQuadTransformer.UV0 + 1]);
        }
        int normal = q.getDirection().getAxis().ordinal();
        int other = 3 - normal - axis;   // el otro eje del plano
        // Derivadas de u y v respecto al eje recortado, con las aristas 0→1 y 0→3 (sistema 2x2 en el plano).
        float e1a = p[1][axis] - p[0][axis], e1b = p[1][other] - p[0][other];
        float e2a = p[3][axis] - p[0][axis], e2b = p[3][other] - p[0][other];
        float det = e1a * e2b - e2a * e1b;
        if (Math.abs(det) < 1e-7f) return null;
        float alpha = e2b / det, beta = -e1b / det;   // desplazamiento unidad en «axis» = alpha·e1 + beta·e2
        float dUdA = alpha * (u[1] - u[0]) + beta * (u[3] - u[0]);
        float dVdA = alpha * (w[1] - w[0]) + beta * (w[3] - w[0]);
        float min = Float.MAX_VALUE, max = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            float c = p[i][axis];
            float nc = Math.max(lo, Math.min(hi, c));
            min = Math.min(min, nc);
            max = Math.max(max, nc);
            float d = nc - c;
            int o = i * stride;
            v[o + IQuadTransformer.POSITION + axis] = Float.floatToRawIntBits(nc);
            v[o + IQuadTransformer.UV0] = Float.floatToRawIntBits(u[i] + d * dUdA);
            v[o + IQuadTransformer.UV0 + 1] = Float.floatToRawIntBits(w[i] + d * dVdA);
        }
        if (max - min < 1e-5f) return null;
        return new BakedQuad(v, q.getTintIndex(), q.getDirection(), q.getSprite(), q.isShade(), q.hasAmbientOcclusion());
    }
}
