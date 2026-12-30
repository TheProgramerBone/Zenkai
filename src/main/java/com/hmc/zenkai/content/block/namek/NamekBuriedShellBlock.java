package com.hmc.zenkai.content.block.namek;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.BrushableBlock;
import net.minecraft.world.level.block.entity.BrushableBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * Concha enterrada del nido: el sistema arqueológico de vainilla (pincel, {@code dusted}, block entity) sobre roca, así que
 * a diferencia de la arena sospechosa no cae. Su block entity se admite en {@code ModEvents} (BlockEntityTypeAddBlocksEvent).
 */
public class NamekBuriedShellBlock extends BrushableBlock {
    public NamekBuriedShellBlock(Block turnsInto, Properties properties) {
        super(turnsInto, SoundEvents.BRUSH_GRAVEL, SoundEvents.BRUSH_GRAVEL_COMPLETED, properties);
    }

    @Override
    public void tick(@NotNull BlockState state, ServerLevel level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        if (level.getBlockEntity(pos) instanceof BrushableBlockEntity brushable) brushable.checkReset();
    }
}
