package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * Torreta de ki (0.7.2). Comportamiento de bloque común en {@link KiMachineBlock}; forma de base + cabezal. El modelo
 * de bloque es solo la base: el cabezal lo pinta y lo gira {@code KiTurretRenderer} (modelos {@code ki_turret_head_<lente>}).
 */
public class KiTurretBlock extends KiMachineBlock<KiTurretBlockEntity> {

    public static final MapCodec<KiTurretBlock> CODEC = simpleCodec(KiTurretBlock::new);
    /**
     * Pedestal (y 0..6), anillo (4..12, y 6..8) y el hueco que barre el cabezal al girar (2..14, y 8..14). Antes el
     * pedestal llegaba a y 8 en todo el ancho y el cabezal se tomaba fijo en 4..12, y el contorno no casaba con el modelo
     * (queja del usuario, 2026-12-08). El cabezal gira alrededor del centro: su cuerpo de 8x8 barre un radio de 5,7.
     */
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 6, 15), Block.box(4, 6, 4, 12, 8, 12),
            Block.box(2, 8, 2, 14, 14, 14));

    public KiTurretBlock(Properties props) {
        super(props, KiTurretBlockEntity.class, ModBlockEntities.KI_TURRET);
    }

    @Override protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected KiTurretBlockEntity create(BlockPos pos, BlockState state) { return new KiTurretBlockEntity(pos, state); }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState s, @NotNull BlockGetter l, @NotNull BlockPos p, @NotNull CollisionContext c) {
        return SHAPE;
    }

    @Override protected boolean hasLens() { return true; }

    /** Comparador: el fluido del tanque. */
    @Override protected boolean hasAnalogOutputSignal(@NotNull BlockState state) { return true; }

    @Override
    protected int getAnalogOutputSignal(@NotNull BlockState state, net.minecraft.world.level.@NotNull Level level, @NotNull BlockPos pos) {
        return level.getBlockEntity(pos) instanceof KiTurretBlockEntity be ? be.comparatorSignal() : 0;
    }

    @Override
    protected BlockEntityTicker<KiTurretBlockEntity> serverTicker() { return KiTurretBlockEntity::serverTick; }
}
