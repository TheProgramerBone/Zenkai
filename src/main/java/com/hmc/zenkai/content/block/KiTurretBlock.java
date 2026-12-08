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
 * Torreta de ki (0.7.2). Comportamiento de bloque común en {@link KiMachineBlock}; forma de base + cabezal (modelo
 * provisional, sin cabeza giratoria por ahora).
 */
public class KiTurretBlock extends KiMachineBlock<KiTurretBlockEntity> {

    public static final MapCodec<KiTurretBlock> CODEC = simpleCodec(KiTurretBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 8, 15), Block.box(4, 8, 4, 12, 14, 12));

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

    @Override
    protected BlockEntityTicker<KiTurretBlockEntity> serverTicker() { return KiTurretBlockEntity::serverTick; }
}
