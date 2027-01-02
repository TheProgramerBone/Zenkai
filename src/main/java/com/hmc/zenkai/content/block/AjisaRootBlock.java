package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * Raíz delgada de ajisa: una pieza que se une por las seis caras, como una valla en 3D. El grosor (4, 8 o 12 px) lo pone la
 * generación (gruesa donde nace de la roca, afilada en la punta suelta); puesta a mano sale mediana. No necesita apoyo.
 */
public class AjisaRootBlock extends Block {
    public static final MapCodec<AjisaRootBlock> CODEC = simpleCodec(AjisaRootBlock::new);
    public static final IntegerProperty THICKNESS = IntegerProperty.create("thickness", 0, 2);

    public AjisaRootBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(THICKNESS, 1);
        for (BooleanProperty side : PipeBlock.PROPERTY_BY_DIRECTION.values()) state = state.setValue(side, false);
        registerDefaultState(state);
    }

    @Override
    protected @NotNull MapCodec<AjisaRootBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(THICKNESS);
        PipeBlock.PROPERTY_BY_DIRECTION.values().forEach(builder::add);
    }

    /** Lo que es de la propia planta: otra raíz, su madera o una vaina colgada debajo. */
    private static boolean kin(BlockState other, Direction side) {
        return other.is(ModBlocks.AJISA_ROOT.get()) || other.is(ModBlocks.AJISA_ROOTWOOD.get())
                || side == Direction.DOWN && other.is(ModBlocks.AJISA_POD.get());
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = defaultBlockState();
        Direction support = context.getClickedFace().getOpposite();
        for (Direction side : Direction.values()) {
            BlockPos next = context.getClickedPos().relative(side);
            BlockState other = context.getLevel().getBlockState(next);
            boolean held = side == support && other.isFaceSturdy(context.getLevel(), next, side.getOpposite());
            state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), held || kin(other, side));
        }
        return state;
    }

    /** Se une sola a lo suyo; a la roca solo si ya lo estaba (si no, cada arco se pegaría a todo lo que roza). */
    @Override
    protected @NotNull BlockState updateShape(BlockState state, @NotNull Direction side, @NotNull BlockState other,
                                              @NotNull LevelAccessor level, @NotNull BlockPos pos, @NotNull BlockPos next) {
        BooleanProperty property = PipeBlock.PROPERTY_BY_DIRECTION.get(side);
        boolean joined = kin(other, side) || state.getValue(property) && other.isFaceSturdy(level, next, side.getOpposite());
        return state.setValue(property, joined);
    }

    @Override
    protected @NotNull VoxelShape getShape(BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos,
                                           @NotNull CollisionContext context) {
        double half = 2 + 2 * state.getValue(THICKNESS), lo = 8 - half, hi = 8 + half;
        VoxelShape shape = Block.box(lo, lo, lo, hi, hi, hi);
        for (Direction side : Direction.values()) {
            if (!state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side))) continue;
            boolean positive = side.getAxisDirection() == Direction.AxisDirection.POSITIVE;
            double from = positive ? hi : 0, to = positive ? 16 : lo;
            shape = Shapes.or(shape, switch (side.getAxis()) {
                case X -> Block.box(from, lo, lo, to, hi, hi);
                case Y -> Block.box(lo, from, lo, hi, to, hi);
                case Z -> Block.box(lo, lo, from, hi, hi, to);
            });
        }
        return shape;
    }
}
