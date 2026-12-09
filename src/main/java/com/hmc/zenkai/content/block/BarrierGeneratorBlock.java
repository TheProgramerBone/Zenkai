package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/** Generador de barrera (0.7.2). Comportamiento de bloque común en {@link KiMachineBlock}. */
public class BarrierGeneratorBlock extends KiMachineBlock<BarrierGeneratorBlockEntity> {

    public static final MapCodec<BarrierGeneratorBlock> CODEC = simpleCodec(BarrierGeneratorBlock::new);

    public BarrierGeneratorBlock(Properties props) {
        super(props, BarrierGeneratorBlockEntity.class, ModBlockEntities.BARRIER_GENERATOR);
    }

    @Override protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected BarrierGeneratorBlockEntity create(BlockPos pos, BlockState state) { return new BarrierGeneratorBlockEntity(pos, state); }

    @Override protected boolean hasLens() { return true; }

    /** Señal completa mientras la cúpula está caída (una alarma de «me han tirado la barrera»). */
    @Override protected boolean isSignalSource(@NotNull BlockState state) { return true; }

    @Override
    protected int getSignal(@NotNull BlockState state, net.minecraft.world.level.@NotNull BlockGetter level, @NotNull BlockPos pos,
                            net.minecraft.core.@NotNull Direction side) {
        return level.getBlockEntity(pos) instanceof BarrierGeneratorBlockEntity be && be.isDown() ? 15 : 0;
    }

    /** Comparador: la integridad. */
    @Override protected boolean hasAnalogOutputSignal(@NotNull BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(@NotNull BlockState state, net.minecraft.world.level.@NotNull Level level, @NotNull BlockPos pos) {
        return level.getBlockEntity(pos) instanceof BarrierGeneratorBlockEntity be ? be.comparatorSignal() : 0;
    }

    @Override
    protected BlockEntityTicker<BarrierGeneratorBlockEntity> serverTicker() { return BarrierGeneratorBlockEntity::serverTick; }
}
