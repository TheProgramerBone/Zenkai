package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Tanque de energía infinita: solo creativo. Sin receta ni botín, para que no llegue a supervivencia. */
public class CreativeEnergyTankBlock extends BaseEntityBlock {
    public static final MapCodec<CreativeEnergyTankBlock> CODEC = simpleCodec(CreativeEnergyTankBlock::new);

    public CreativeEnergyTankBlock(Properties props) { super(props); }

    @Override protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override protected @NotNull RenderShape getRenderShape(@NotNull BlockState state) { return RenderShape.MODEL; }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new CreativeEnergyTankBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlockEntities.CREATIVE_ENERGY_TANK.get(), CreativeEnergyTankBlockEntity::serverTick);
    }
}
