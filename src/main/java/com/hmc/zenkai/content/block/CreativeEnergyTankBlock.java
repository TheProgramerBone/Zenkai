package com.hmc.zenkai.content.block;

import com.hmc.zenkai.client.gui.menu.TankMenu;
import com.hmc.zenkai.content.blockentity.CreativeEnergyTankBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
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
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                                        @NotNull Player player, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(level.getBlockEntity(pos) instanceof CreativeEnergyTankBlockEntity be) || !(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        sp.openMenu(new SimpleMenuProvider((id, inv, p) -> new TankMenu(id, inv, be), getName()),
                buf -> { buf.writeBlockPos(pos); buf.writeEnum(TankMenu.Kind.INFINITE); });
        return InteractionResult.CONSUME;
    }

    /** Lo que se estaba cargando cae al suelo. */
    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide && level.getBlockEntity(pos) instanceof CreativeEnergyTankBlockEntity be) {
            for (int i = 0; i < be.items().getSlots(); i++) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, be.items().getStackInSlot(i));
            }
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlockEntities.CREATIVE_ENERGY_TANK.get(), CreativeEnergyTankBlockEntity::serverTick);
    }
}
