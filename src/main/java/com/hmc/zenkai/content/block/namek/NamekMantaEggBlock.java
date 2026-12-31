package com.hmc.zenkai.content.block.namek;

import com.hmc.zenkai.content.entity.namek.NamekMantaEntity;
import com.hmc.zenkai.content.entity.namek.NamekMantaVariant;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * Huevo de manta. La cría que sale es de quien esté más cerca; si no hay nadie, nace salvaje y se la queda el primero que le
 * dé de comer. La piel va en el estado del bloque.
 */
public class NamekMantaEggBlock extends Block {
    public static final EnumProperty<NamekMantaVariant> VARIANT = EnumProperty.create("variant", NamekMantaVariant.class);
    /** Ticks aproximados hasta eclosionar (la mitad y el doble por la holgura). */
    private static final int HATCH_TICKS = 9000;
    private static final double IMPRINT_RADIUS = 24.0;
    private static final VoxelShape SHAPE = Block.box(3, 0, 3, 13, 9, 13);

    public NamekMantaEggBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(VARIANT, NamekMantaVariant.LAGOON));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.@NotNull Builder<Block, BlockState> builder) {
        builder.add(VARIANT);
    }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos,
                                           @NotNull CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected void onPlace(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState old, boolean moving) {
        level.scheduleTick(pos, this, HATCH_TICKS / 2 + level.random.nextInt(HATCH_TICKS));
    }

    @Override
    protected void tick(@NotNull BlockState state, @NotNull ServerLevel level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        hatch(state, level, pos);
    }

    public void hatch(BlockState state, ServerLevel level, BlockPos pos) {
        NamekMantaEntity baby = ModEntities.NAMEK_MANTA.get().create(level);
        if (baby == null) return;
        level.removeBlock(pos, false);
        level.playSound(null, pos, SoundEvents.TURTLE_EGG_HATCH, SoundSource.BLOCKS, 0.9F, 0.8F);
        baby.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, level.random.nextFloat() * 360F, 0F);
        baby.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.BREEDING, null);
        baby.setVariant(state.getValue(VARIANT));
        baby.setAge(-24000);
        Player near = level.getNearestPlayer(baby.getX(), baby.getY(), baby.getZ(), IMPRINT_RADIUS, false);
        if (near != null) baby.setOwner(near.getUUID());
        level.addFreshEntity(baby);
    }
}
