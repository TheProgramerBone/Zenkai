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

    @Override
    protected BlockEntityTicker<BarrierGeneratorBlockEntity> serverTicker() { return BarrierGeneratorBlockEntity::serverTick; }
}
