package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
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

/**
 * Tanque de recuperación («Medical Machine», 0.7.2, tanda de base y supervivencia; diseño en §3.8 de pendientes-0.7.0).
 * Dos alturas con puerta de cristal ({@link TwoTallMachineBlock}): entra UN jugador de pie y el tanque le cura body y
 * stamina con FE y agua o agua curativa (cristal de Namek opcional como turbo). No toca el derribo: un derribado no entra.
 *
 * Mismos gestos que la cámara de contención: clic derecho = puerta (abre, cierra o saca a quien esté dentro); agachado +
 * clic = pantalla. Arte PROVISIONAL por modelos de bloque (tools/gen_recovery_tank_textures.py).
 */
public class RecoveryTankBlock extends TwoTallMachineBlock {

    public static final MapCodec<RecoveryTankBlock> CODEC = simpleCodec(RecoveryTankBlock::new);

    public RecoveryTankBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) { return RenderShape.MODEL; }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return isLower(state) ? new RecoveryTankBlockEntity(pos, state) : null;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide || !isLower(state)) return null;
        return createTickerHelper(type, ModBlockEntities.RECOVERY_TANK.get(), RecoveryTankBlockEntity::serverTick);
    }

    /** Al quitar el bloque se suelta al paciente y caen las mejoras y el cristal. */
    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                            @NotNull BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof RecoveryTankBlockEntity be) {
            be.endSession();
            if (!com.hmc.zenkai.feature.machinestate.MachineState.kept(be)) be.dropContents(level, pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level,
                                                        @NotNull BlockPos pos, @NotNull Player player,
                                                        @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(lowerPos(state, pos)) instanceof RecoveryTankBlockEntity be && player instanceof ServerPlayer sp) {
            // El paciente está sujeto y no puede agacharse: su clic siempre es «abrir la puerta» (sale).
            if (sp.isShiftKeyDown()) be.openMenuFor(sp);
            else be.toggleDoor();
        }
        return InteractionResult.CONSUME;
    }
}
