package com.hmc.zenkai.content.block;

import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Hierba baja propia de Namek (mata de rocío, helecho espiral). Es una {@link TallGrassBlock} de vainilla, así que hereda
 * la forma, el desplazamiento, las tijeras y el reemplazo al construir; solo cambia el abono: la de vainilla crece SIEMPRE
 * a {@code tall_grass}/{@code large_fern}, y aquí crece a la planta alta propia (o a nada si no la tiene: el helecho).
 * Se tiñe con la hierba del bioma (ver {@code NamekTintColors}).
 */
public class NamekGrassBlock extends TallGrassBlock {
    private final Supplier<? extends DoublePlantBlock> tall;

    /** @param tall planta alta a la que crece con abono, o {@code null} si no crece. */
    public NamekGrassBlock(Properties properties, Supplier<? extends DoublePlantBlock> tall) {
        super(properties);
        this.tall = tall;
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return tall != null && level.isEmptyBlock(pos.above());
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        if (tall == null) return;
        BlockState up = tall.get().defaultBlockState();
        if (up.canSurvive(level, pos) && level.isEmptyBlock(pos.above())) {
            DoublePlantBlock.placeAt(level, up, pos, 2);
        }
    }

    @Override
    public void animateTick(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.Level level,
                            net.minecraft.core.BlockPos pos, net.minecraft.util.RandomSource random) {
        CaveAmbience.spores(level, pos, random);
    }
}
