package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.SaibamanNestBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Nido de Saibaman: bloque sin GUI que hace brotar Saibamen cada cierto tiempo (ver su block entity). */
public class SaibamanNestBlock extends BaseEntityBlock {

    public static final MapCodec<SaibamanNestBlock> CODEC = simpleCodec(SaibamanNestBlock::new);

    /** Cuánto le falta: 0 dormido, 1 y 2 brotes creciendo, 3 a punto de brotar (textura que late y esporas). */
    public static final IntegerProperty CHARGE = IntegerProperty.create("charge", 0, 3);

    public SaibamanNestBlock(BlockBehaviour.Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(CHARGE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGE);
    }

    @Override
    public void animateTick(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        int charge = state.getValue(CHARGE);
        if (charge < 2) return;
        // Pocas esporas a media carga; muchas y con crujidos cuando está a punto.
        int count = charge == 3 ? 6 : 1;
        for (int i = 0; i < count; i++) {
            level.addParticle(ParticleTypes.HAPPY_VILLAGER, pos.getX() + random.nextDouble(),
                    pos.getY() + 1.05 + random.nextDouble() * (charge == 3 ? 0.6 : 0.2), pos.getZ() + random.nextDouble(), 0, 0.02, 0);
        }
        if (charge == 3 && random.nextInt(12) == 0) {
            level.playLocalSound(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, SoundEvents.ROOTED_DIRT_HIT,
                    SoundSource.BLOCKS, 0.8f, 0.6f, false);
        }
    }

    @Override
    protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected @NotNull RenderShape getRenderShape(@NotNull BlockState state) { return RenderShape.MODEL; }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new SaibamanNestBlockEntity(pos, state);
    }

    @Override
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide()) return null;
        return createTickerHelper(type, ModBlockEntities.SAIBAMAN_NEST.get(),
                (lvl, pos, st, be) -> be.serverTick());
    }
}
