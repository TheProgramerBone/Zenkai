package com.hmc.zenkai.client.model;

import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Textura conectada de escaleras (piedra sagrada pulida, katchin cortado y pulidas del HFIL; 2026-12-05) por su FORMA real y no por caras enteras: el
 * marco sigue el contorno de cada superficie. La primera versión unía solo escaleras con el mismo estado y enmarcaba
 * cada quad por separado; el usuario vio dos fallos: el lateral en L salía como dos rectángulos con doble marco en la
 * costura, y en una pirámide la escalera de esquina no se unía con la recta de al lado aunque sus contrahuellas están
 * en el mismo plano. Con {@link HalfBlockGrid} cada trozo de medio bloque mira si la superficie sigue al otro lado de
 * su borde (dentro de la propia escalera o en una vecina del mismo bloque, con cualquier forma u orientación).
 */
public class StairsConnectedTextureModel extends ConnectedTextureModel {

    private static final ModelProperty<HalfBlockGrid> GRID = new ModelProperty<>();
    private final Block block;

    public StairsConnectedTextureModel(BakedModel original, ResourceLocation base, ResourceLocation[] variants, Block block) {
        super(original, base, variants, (self, other) -> false, (s, d) -> false, true);
        this.block = block;
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        return data.derive().with(CONNECTIONS, new int[6])
                .with(GRID, new HalfBlockGrid(level, pos, st -> st.is(block))).build();
    }

    @Override
    protected @Nullable HalfBlockGrid halfBlockGrid(ModelData data) {
        return data.get(GRID);
    }
}
