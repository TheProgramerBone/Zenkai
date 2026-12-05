package com.hmc.zenkai.client.model;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.util.RandomSource;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Textura conectada de los paneles de cristal vanilla (petición del usuario 2026-12-03, tras confirmar la de los
 * bloques de cristal). Usa las MISMAS piezas que el bloque de cristal de su color: el panel pinta su cara con la
 * textura del bloque ({@code #pane}); el canto ({@code #edge}, {@code *_pane_top}) no se toca.
 *
 * <p>El panel no es un cubo: sus caras grandes están en mitad del bloque, salen de varias piezas del modelo
 * multiparte (brazo, centro) y nunca las tapa un vecino, así que la regla de unión es otra:
 * <ul>
 *   <li>en horizontal, se une hacia donde el panel tiene brazo y el vecino es el mismo panel (la línea sigue);</li>
 *   <li>en vertical, solo con un panel igual que tenga los MISMOS brazos: encima de una línea recta, un poste
 *       suelto o una esquina no llenan el mismo hueco y quitar el marco dejaría el borde de arriba abierto;</li>
 *   <li>en diagonal, el panel de la esquina tiene los mismos brazos que el vecino horizontal (es su vecino de
 *       arriba/abajo con la regla anterior).</li>
 * </ul>
 * La partición por cuadrantes de {@link ConnectedTextureModel} ya sirve para caras parciales: el brazo cubre u
 * 0–7 o 9–16 y el centro 7–9, cada trozo toma su cuadrante.
 *
 * <p><b>Cantos entre paneles apilados.</b> Las caras de arriba y de abajo del modelo vanilla (textura del canto) no
 * llevan {@code cullface}, así que entre dos paneles apilados se dibujan las dos. En vanilla se pierden entre el
 * marco de cada bloque, pero con la textura conectada el vidrio es una sola placa y, visto desde arriba, cada
 * fila enseñaba una raya de canto por dentro (lo vio el usuario el 2026-12-03). Aquí se quita cada trozo de
 * canto (poste o brazo) que el panel de encima o de debajo tapa con el mismo trozo.
 */
public class PaneConnectedTextureModel extends ConnectedTextureModel {

    public PaneConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants) {
        super(original, base, variants, (self, other) -> other.is(self.getBlock()), (s, d) -> true, false);
    }

    /** Brazos del panel de encima (bits 0-3 por {@code get2DDataValue}, bit 4 = hay panel) y, desplazados 5, de debajo. */
    private static final ModelProperty<Integer> STACK = new ModelProperty<>();

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        ModelData d = super.getModelData(level, pos, state, data);
        int stack = stackBits(level.getBlockState(pos.above()), state) | stackBits(level.getBlockState(pos.below()), state) << 5;
        return d.derive().with(STACK, stack).build();
    }

    private static int stackBits(BlockState other, BlockState self) {
        if (!other.is(self.getBlock())) return 0;
        int bits = 1 << 4;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (arm(other, d)) bits |= 1 << d.get2DDataValue();
        }
        return bits;
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                             @NotNull RandomSource rand, @NotNull ModelData data,
                                             @Nullable RenderType renderType) {
        List<BakedQuad> quads = super.getQuads(state, side, rand, data, renderType);
        Integer stack = data.get(STACK);
        if (stack == null || stack == 0) return quads;
        List<BakedQuad> out = new ArrayList<>(quads.size());
        for (BakedQuad q : quads) {
            Direction dir = q.getDirection();
            if (dir.getAxis().isVertical() && covered(q, dir == Direction.UP ? stack & 31 : stack >> 5 & 31)) continue;
            out.add(q);
        }
        return out;
    }

    /** ¿El panel vecino ({@code bits} de {@link #stackBits}) tiene el mismo trozo (poste o brazo) que este canto? */
    private static boolean covered(BakedQuad q, int bits) {
        if ((bits & 1 << 4) == 0) return false;
        int[] v = q.getVertices();
        float cx = 0, cz = 0;
        for (int i = 0; i < 4; i++) {
            cx += Float.intBitsToFloat(v[i * IQuadTransformer.STRIDE + IQuadTransformer.POSITION]) / 4f;
            cz += Float.intBitsToFloat(v[i * IQuadTransformer.STRIDE + IQuadTransformer.POSITION + 2]) / 4f;
        }
        float dx = cx - 0.5f, dz = cz - 0.5f;
        if (Math.abs(dx) < 0.1f && Math.abs(dz) < 0.1f) return true; // poste: lo tiene cualquier panel
        Direction arm = Math.abs(dx) > Math.abs(dz) ? (dx > 0 ? Direction.EAST : Direction.WEST)
                : (dz > 0 ? Direction.SOUTH : Direction.NORTH);
        return (bits & 1 << arm.get2DDataValue()) != 0;
    }

    @Override
    protected boolean joins(BlockAndTintGetter level, BlockState self, BlockPos pos, Direction face,
                            Direction a, @Nullable Direction b) {
        Direction h = a.getAxis().isHorizontal() ? a : b;
        Direction v = a.getAxis().isVertical() ? a : b;
        if (b == null) {
            BlockState other = level.getBlockState(pos.relative(a));
            if (!other.is(self.getBlock())) return false;
            if (h != null) return arm(self, h) && arm(other, h.getOpposite());
            return sameArms(self, other);
        }
        if (h == null || v == null) return false; // en una cara horizontal no hay pares horizontal + vertical
        BlockPos hpos = pos.relative(h);
        BlockState side = level.getBlockState(hpos);
        BlockState diag = level.getBlockState(hpos.relative(v));
        return side.is(self.getBlock()) && diag.is(self.getBlock()) && sameArms(side, diag);
    }

    private static boolean arm(BlockState s, Direction d) {
        return s.getValue(net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.get(d));
    }

    private static boolean sameArms(BlockState x, BlockState y) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (arm(x, d) != arm(y, d)) return false;
        }
        return true;
    }
}
