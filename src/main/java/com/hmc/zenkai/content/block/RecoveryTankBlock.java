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
 * Pieza de cámara MULTIBLOQUE ({@link ChamberBlock}): entra un jugador de pie y el tanque le cura body y stamina con FE y
 * agua o agua curativa (cristal de Namek opcional como turbo). No toca el derribo: un derribado no entra.
 *
 * Mismos gestos que la cámara de contención: clic derecho = puerta (abre, cierra o saca a quien esté dentro); agachado +
 * clic = pantalla; en una pieza suelta, aviso de cámara incompleta. Arte por modelos de bloque y blockstate multipart
 * (tools/gen_recovery_tank_models.py): cada pieza pinta solo sus paredes exteriores, con marco solo en el contorno.
 */
public class RecoveryTankBlock extends ChamberBlock {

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
        return new RecoveryTankBlockEntity(pos, state);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlockEntities.RECOVERY_TANK.get(), RecoveryTankBlockEntity::serverTick);
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level,
                                                        @NotNull BlockPos pos, @NotNull Player player,
                                                        @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.CONSUME;
        if (!(level.getBlockEntity(pos) instanceof RecoveryTankBlockEntity piece)
                || !(piece.chamberLeader() instanceof RecoveryTankBlockEntity be)) {
            tryAssemble(sp, level, pos);
            return InteractionResult.CONSUME;
        }
        // Puerta abierta: el clic la cierra y empieza el ciclo; cerrada: abre y corta (un paciente, sujeto y sin poder
        // agacharse, se va solo él). Reglas en ChamberDoor.
        if (sp.isShiftKeyDown()) be.openMenuFor(sp);
        else if (be.captureLeashed(sp)) { /* correa: metió a un mob atado */ }
        else be.toggleDoor(sp);
        return InteractionResult.CONSUME;
    }
}
