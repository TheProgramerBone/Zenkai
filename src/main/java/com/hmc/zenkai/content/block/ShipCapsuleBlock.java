package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.ShipCapsuleBlockEntity;
import com.hmc.zenkai.content.item.CapsuleShipItem;
import com.hmc.zenkai.registry.ModItems;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Cápsula de la nave comunitaria puesta de pie: enseña el holograma de la nave a su tamaño y un clic la despliega. No guarda
 * nada, así que no tiene pantalla; Shift + clic derecho la gira 45° (CapsuleRotateEvents). La coloca {@link CapsuleShipItem}.
 */
public class ShipCapsuleBlock extends BaseEntityBlock {

    public static final MapCodec<ShipCapsuleBlock> CODEC = simpleCodec(ShipCapsuleBlock::new);
    /** Hacia dónde mirará la puerta, en pasos de 45° de yaw. */
    public static final IntegerProperty TURN = IntegerProperty.create("turn", 0, 7);
    private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 12.5, 10);

    public ShipCapsuleBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(TURN, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(TURN); }

    @Override
    protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) { return RenderShape.MODEL; }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState s, @NotNull BlockGetter l, @NotNull BlockPos p,
                                           @NotNull CollisionContext c) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(@NotNull BlockState state, @NotNull LevelReader level, @NotNull BlockPos pos) {
        return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    @Override
    protected @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction dir, @NotNull BlockState other,
                                              @NotNull LevelAccessor level, @NotNull BlockPos pos, @NotNull BlockPos otherPos) {
        if (dir == Direction.DOWN && !state.canSurvive(level, pos)) return Blocks.AIR.defaultBlockState();
        return super.updateShape(state, dir, other, level, pos, otherPos);
    }

    @Override
    protected @NotNull BlockState rotate(@NotNull BlockState state, @NotNull Rotation rot) {
        return state.setValue(TURN, (state.getValue(TURN) + rot.ordinal() * 2) % 8);
    }

    @Override
    protected @NotNull BlockState mirror(@NotNull BlockState state, @NotNull Mirror mirror) {
        int t = state.getValue(TURN);
        return switch (mirror) {
            case NONE -> state;
            case LEFT_RIGHT -> state.setValue(TURN, (12 - t) % 8);
            case FRONT_BACK -> state.setValue(TURN, (8 - t) % 8);
        };
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new ShipCapsuleBlockEntity(pos, state);
    }

    public static float yaw(BlockState state) { return state.getValue(TURN) * 45f; }

    public static void turn(Level level, BlockPos pos, BlockState state, Player player) {
        BlockState next = state.cycle(TURN);
        level.setBlock(pos, next, Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.ITEM_FRAME_ROTATE_ITEM, SoundSource.BLOCKS, 0.8F, 1.2F);
        player.displayClientMessage(Component.translatable("message.zenkai.capsule.rotation",
                com.hmc.zenkai.util.ZenkaiNumbers.screen((long) next.getValue(TURN) * 45)), true);
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level,
                                                        @NotNull BlockPos pos, @NotNull Player player,
                                                        @NotNull BlockHitResult hit) {
        if (level instanceof ServerLevel sl
                && CapsuleShipItem.deploy(sl, CapsuleShipItem.shipSpot(pos, yaw(state)), yaw(state), player)) {
            sl.removeBlock(pos, false);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public @NotNull ItemStack getCloneItemStack(@NotNull BlockState state, @NotNull HitResult target, @NotNull LevelReader level,
                                                @NotNull BlockPos pos, @NotNull Player player) {
        return new ItemStack(ModItems.CAPSULE_SHIP.get());
    }
}
