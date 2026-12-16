package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity;
import com.hmc.zenkai.feature.nest.NamekNestSystem;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * Huevo-perla del nido de cangrejos (Z ep. 59-60): coral y de casi dos bloques, sobre cualquier suelo firme. Es la única luz del nido,
 * así que romper el montón lo deja a oscuras. La colisión se queda en 1,5: por encima, el juego deja de verla desde el bloque de arriba.
 */
public class NamekPearlEggsBlock extends BushBlock {
    public static final MapCodec<NamekPearlEggsBlock> CODEC = simpleCodec(NamekPearlEggsBlock::new);
    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 24.0, 14.0);

    public NamekPearlEggsBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<NamekPearlEggsBlock> codec() {
        return CODEC;
    }

    @Override
    protected @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** La madre se levanta y anda entre sus huevos: para ella no son un obstáculo. */
    @Override
    protected @NotNull VoxelShape getCollisionShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos, @NotNull CollisionContext context) {
        if (context instanceof EntityCollisionContext ctx && ctx.getEntity() instanceof NamekCrabMotherEntity) return Shapes.empty();
        return super.getCollisionShape(state, level, pos, context);
    }

    /** Aquí y no en el evento de romper: el ki y las explosiones también cuentan. */
    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState newState, boolean movedByPiston) {
        if (level instanceof ServerLevel server && !state.is(newState.getBlock())) NamekNestSystem.onEggRemoved(server, pos);
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected boolean mayPlaceOn(BlockState state, BlockGetter level, BlockPos pos) {
        return state.isFaceSturdy(level, pos, Direction.UP);
    }
}
