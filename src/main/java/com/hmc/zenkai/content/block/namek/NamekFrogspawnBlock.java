package com.hmc.zenkai.content.block.namek;

import com.hmc.zenkai.content.entity.namek.NamekFrogVariant;
import com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * Huevos de rana namek: lámina sobre el agua, como la freza de vainilla. Guarda la piel de los dos padres y cada renacuajo
 * que sale se queda con la de uno de ellos al azar.
 */
public class NamekFrogspawnBlock extends Block {
    public static final EnumProperty<NamekFrogVariant> PARENT_A = EnumProperty.create("parent_a", NamekFrogVariant.class);
    public static final EnumProperty<NamekFrogVariant> PARENT_B = EnumProperty.create("parent_b", NamekFrogVariant.class);
    private static final int MIN_HATCH = 3600, MAX_HATCH = 12000;
    private static final VoxelShape SHAPE = Block.box(0, 0, 0, 16, 1.5, 16);

    public NamekFrogspawnBlock(BlockBehaviour.Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PARENT_A, NamekFrogVariant.POND).setValue(PARENT_B, NamekFrogVariant.POND));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PARENT_A, PARENT_B);
    }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected boolean canSurvive(@NotNull BlockState state, @NotNull LevelReader level, @NotNull BlockPos pos) {
        var below = level.getFluidState(pos.below());
        return below.is(FluidTags.WATER) && below.isSource() && level.getFluidState(pos).isEmpty();
    }

    @Override
    protected void onPlace(@NotNull BlockState state, Level level, @NotNull BlockPos pos, @NotNull BlockState oldState, boolean movedByPiston) {
        level.scheduleTick(pos, this, level.getRandom().nextInt(MIN_HATCH, MAX_HATCH));
    }

    @Override
    protected @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction direction, @NotNull BlockState neighbor,
                                              @NotNull LevelAccessor level, @NotNull BlockPos pos, @NotNull BlockPos neighborPos) {
        return !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(state, direction, neighbor, level, pos, neighborPos);
    }

    @Override
    protected void tick(@NotNull BlockState state, @NotNull ServerLevel level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        if (!canSurvive(state, level, pos)) {
            level.destroyBlock(pos, false);
        } else {
            hatch(state, level, pos, random);
        }
    }

    public void hatch(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        level.destroyBlock(pos, false);
        level.playSound(null, pos, SoundEvents.FROGSPAWN_HATCH, SoundSource.BLOCKS, 1.0F, 1.0F);
        int count = random.nextInt(2, 6);
        for (int i = 0; i < count; i++) {
            NamekTadpoleEntity tadpole = ModEntities.NAMEK_TADPOLE.get().create(level);
            if (tadpole == null) continue;
            tadpole.moveTo(pos.getX() + 0.2 + random.nextDouble() * 0.6, pos.getY() - 0.5, pos.getZ() + 0.2 + random.nextDouble() * 0.6,
                    random.nextInt(360), 0);
            tadpole.setVariant(state.getValue(random.nextBoolean() ? PARENT_A : PARENT_B));
            tadpole.setPersistenceRequired();
            level.addFreshEntity(tadpole);
        }
    }
}
