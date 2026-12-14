package com.hmc.zenkai.client.model;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Textura conectada por la FORMA real y no por caras enteras: el marco sigue el contorno de cada superficie. La usan
 * las escaleras de las piedras pulidas y del katchin cortado (2026-12-05), que se unen solo entre escaleras del mismo
 * bloque, y el concreto estructural (2026-12-13), donde bloque, slab y escaleras de un mismo color forman un grupo.
 *
 * <p>La primera versión de las escaleras unía solo las que tenían el mismo estado y enmarcaba cada quad por separado;
 * el usuario vio dos fallos: el lateral en L salía como dos rectángulos con doble marco en la costura, y en una
 * pirámide la escalera de esquina no se unía con la recta de al lado aunque sus contrahuellas están en el mismo plano.
 * Con {@link HalfBlockGrid} cada trozo de medio bloque mira si la superficie sigue al otro lado de su borde (dentro del
 * propio bloque o en un vecino del grupo, con cualquier forma u orientación).
 */
public class ShapeConnectedTextureModel extends ConnectedTextureModel {

    private static final ModelProperty<HalfBlockGrid> GRID = new ModelProperty<>();
    private final Predicate<BlockState> inGroup;
    private final int[] frame;

    public ShapeConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants,
                                      Predicate<BlockState> inGroup, boolean framedParts, int[] frame) {
        super(original, base, variants, (self, other) -> false, (s, d) -> false, framedParts);
        this.inGroup = inGroup;
        this.frame = frame;
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        // La lámina imitadora pide este dato para el bloque que copia, en SU posición: sin rejilla, así
        // manda la máscara de uniones que calcula ella (CopycatSheetModel).
        if (!inGroup.test(level.getBlockState(pos))) return data;
        return data.derive().with(CONNECTIONS, new int[6])
                .with(GRID, new HalfBlockGrid(level, pos, inGroup)).build();
    }

    @Override
    protected int[] frame() {
        return frame;
    }

    @Override
    protected @Nullable HalfBlockGrid halfBlockGrid(ModelData data) {
        return data.get(GRID);
    }
}
