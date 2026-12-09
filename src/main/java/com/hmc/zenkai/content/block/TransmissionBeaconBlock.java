package com.hmc.zenkai.content.block;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity;
import com.hmc.zenkai.feature.beacon.TransmissionBeacons;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Baliza de Transmisión Instantánea (0.7.2): poste pequeño con un cristal arriba. Solo en el Overworld y como mucho
 * {@code beacons.max_per_player} por dueño; los dos rechazos se avisan arriba al centro y la baliza no se coloca. Clic
 * derecho = su pantalla (nombre y lente). Arte PROVISIONAL por modelo de bloque con texturas existentes.
 */
public class TransmissionBeaconBlock extends BaseEntityBlock {

    public static final MapCodec<TransmissionBeaconBlock> CODEC = simpleCodec(TransmissionBeaconBlock::new);
    private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 14, 14);   // zócalo 2..14 (modelo de 2026-12-08)

    public TransmissionBeaconBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(LensLook.PROPERTY, LensLook.NONE));
    }

    @Override
    protected void createBlockStateDefinition(@NotNull net.minecraft.world.level.block.state.StateDefinition.Builder<Block, BlockState> b) {
        b.add(LensLook.PROPERTY);
    }

    @Override protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
    @Override public @NotNull RenderShape getRenderShape(@NotNull BlockState state) { return RenderShape.MODEL; }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState s, @NotNull BlockGetter l, @NotNull BlockPos p, @NotNull CollisionContext c) {
        return SHAPE;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new TransmissionBeaconBlockEntity(pos, state);
    }

    /** Clave del rechazo al colocar, o null si se puede. Pública para los gametests. */
    @Nullable
    public static String placementDenial(ServerLevel level, ServerPlayer sp) {
        if (level.dimension() != Level.OVERWORLD) return "messages.zenkai.transmission_beacon.overworld_only";
        int max = ServerConfig.beaconsMaxPerPlayer();
        if (TransmissionBeacons.get(level.getServer()).countOf(sp.getUUID()) >= max) {
            return "messages.zenkai.transmission_beacon.limit";
        }
        return null;
    }

    @Override
    public @Nullable BlockState getStateForPlacement(@NotNull BlockPlaceContext ctx) {
        if (ctx.getLevel() instanceof ServerLevel sl && ctx.getPlayer() instanceof ServerPlayer sp) {
            String why = placementDenial(sl, sp);
            if (why != null) {
                NoticePacket.send(sp, Component.translatable(why, ServerConfig.beaconsMaxPerPlayer()));
                return null;
            }
        }
        return defaultBlockState();
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable LivingEntity placer, @NotNull ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof TransmissionBeaconBlockEntity be) {
            be.placedBy(sp, stack.get(DataComponents.CUSTOM_NAME));
        }
    }

    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                            @NotNull BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level instanceof ServerLevel sl) {
            if (level.getBlockEntity(pos) instanceof TransmissionBeaconBlockEntity be && !com.hmc.zenkai.feature.machinestate.MachineState.kept(be)) {
                Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                        be.lens().getStackInSlot(TransmissionBeaconBlockEntity.SLOT_LENS));
            }
            if (sl.dimension() == Level.OVERWORLD) TransmissionBeacons.get(sl.getServer()).removeAt(pos);
        }
        super.onRemove(state, level, pos, newState, moved);
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                                        @NotNull Player player, @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof TransmissionBeaconBlockEntity be && player instanceof ServerPlayer sp) {
            be.openMenuFor(sp);
        }
        return InteractionResult.CONSUME;
    }

    /** El ítem que se suelta lleva el estado de la máquina ({@code MachineState}). */
    @Override
    protected @org.jetbrains.annotations.NotNull java.util.List<net.minecraft.world.item.ItemStack> getDrops(
            @org.jetbrains.annotations.NotNull net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.level.storage.loot.LootParams.@org.jetbrains.annotations.NotNull Builder params) {
        return com.hmc.zenkai.feature.machinestate.MachineState.stamp(this, super.getDrops(state, params),
                params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY));
    }
}
