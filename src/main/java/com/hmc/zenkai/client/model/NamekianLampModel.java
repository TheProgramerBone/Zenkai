package com.hmc.zenkai.client.model;

import com.hmc.zenkai.content.block.NamekianLampStyle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * La lámpara de Namek copia la piedra sagrada que tenga al lado (petición del usuario, 2026-12-20): suelta se ve
 * como siempre; junto a ladrillo, con hiladas; junto a pulida, con su marco conectado. Ver {@link NamekianLampStyle}.
 */
public class NamekianLampModel extends BakedModelWrapper<BakedModel> {

    private static final ModelProperty<NamekianLampStyle> STYLE = new ModelProperty<>();

    private final BakedModel bricks;
    private final BakedModel polished;

    public NamekianLampModel(BakedModel plain, BakedModel bricks, BakedModel polished) {
        super(plain);
        this.bricks = bricks;
        this.polished = polished;
    }

    @Override
    public @NotNull ModelData getModelData(@NotNull BlockAndTintGetter level, @NotNull BlockPos pos,
                                           @NotNull BlockState state, @NotNull ModelData data) {
        NamekianLampStyle style = NamekianLampStyle.at(level, pos);
        ModelData base = style == NamekianLampStyle.POLISHED ? polished.getModelData(level, pos, state, data) : data;
        return base.derive().with(STYLE, style).build();
    }

    @Override
    public @NotNull List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
                                             @NotNull RandomSource rand, @NotNull ModelData data,
                                             @Nullable RenderType renderType) {
        NamekianLampStyle style = data.get(STYLE);
        BakedModel model = style == NamekianLampStyle.BRICKS ? bricks
                : style == NamekianLampStyle.POLISHED ? polished : originalModel;
        return model.getQuads(state, side, rand, data, renderType);
    }
}
