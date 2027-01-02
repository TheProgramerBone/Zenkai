package com.hmc.zenkai.content.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.Block;

/**
 * Hongo lámpara de Namek: seta pequeña que da luz suave (nivel 7, lo fija {@code ModBlocks}). A diferencia de las setas
 * de vainilla NO se apaga con la luz del día (Namek no tiene noche, así que «necesita oscuridad» la dejaría sin crecer
 * en ningún sitio) y vive sobre cualquier suelo firme: tierra, piedra o tronco caído. No se extiende ni crece a hongo
 * gigante (ver la nota en {@code pendientes-0.8.0.md}).
 */
public class NamekLampMushroomBlock extends BushBlock {
    public static final MapCodec<NamekLampMushroomBlock> CODEC = simpleCodec(NamekLampMushroomBlock::new);
    private static final VoxelShape SHAPE = Block.box(1.0, 0.0, 1.0, 15.0, 14.0, 15.0);

    public NamekLampMushroomBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected MapCodec<NamekLampMushroomBlock> codec() {
        return CODEC;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.isFaceSturdy(level, pos, Direction.UP);
    }

    @Override
    public void animateTick(net.minecraft.world.level.block.state.BlockState state, net.minecraft.world.level.Level level,
                            net.minecraft.core.BlockPos pos, net.minecraft.util.RandomSource random) {
        CaveAmbience.spores(level, pos, random);
    }
}
