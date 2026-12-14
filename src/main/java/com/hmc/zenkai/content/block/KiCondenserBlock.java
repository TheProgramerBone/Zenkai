package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/** Condensador de Ki (0.7.2 §3.8). Comportamiento de bloque común en {@link KiMachineBlock}. */
public class KiCondenserBlock extends KiMachineBlock<KiCondenserBlockEntity> {

    public static final MapCodec<KiCondenserBlock> CODEC = simpleCodec(KiCondenserBlock::new);

    public KiCondenserBlock(Properties props) {
        super(props, KiCondenserBlockEntity.class, ModBlockEntities.KI_CONDENSER);
    }

    @Override protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected KiCondenserBlockEntity create(BlockPos pos, BlockState state) { return new KiCondenserBlockEntity(pos, state); }

    @Override
    public com.hmc.zenkai.feature.machinesound.MachineSounds soundKind() { return com.hmc.zenkai.feature.machinesound.MachineSounds.CONDENSER; }

    @Override
    protected BlockEntityTicker<KiCondenserBlockEntity> serverTicker() { return KiCondenserBlockEntity::serverTick; }
}
