package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Arbusto de baya namek: la baya dulce de vainilla (cuatro etapas, crece con ticks aleatorios, abono y rebrota a la etapa 1
 * al cosecharlo) con otra fruta y SIN espinas. Sin espinas porque es el pasto de los herbívoros de la 1d: un arbusto que
 * hiere a quien pasa por encima no tiene sentido en un sitio donde pace fauna. Tampoco frena al entrar (vanilla lo hace en
 * la misma función que hiere).
 */
public class NamekBerryBushBlock extends SweetBerryBushBlock {
    public NamekBerryBushBlock(Properties properties) {
        super(properties);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return new ItemStack(ModItems.NAMEK_BERRY.get());
    }

    @Override
    protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        // Sin espinas ni ralentización.
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        int age = state.getValue(AGE);
        if (age <= 1) return super.useWithoutItem(state, level, pos, player, hit);
        int count = 1 + level.random.nextInt(2) + (age == MAX_AGE ? 1 : 0);
        popResource(level, pos, new ItemStack(ModItems.NAMEK_BERRY.get(), count));
        level.playSound(null, pos, SoundEvents.SWEET_BERRY_BUSH_PICK_BERRIES, SoundSource.BLOCKS, 1.0F,
                0.8F + level.random.nextFloat() * 0.4F);
        BlockState next = state.setValue(AGE, 1);
        level.setBlock(pos, next, 2);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, next));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
