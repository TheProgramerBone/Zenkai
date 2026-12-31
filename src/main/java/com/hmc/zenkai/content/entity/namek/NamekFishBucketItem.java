package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Cubeta con pez namek. Como la del renacuajo, no es un MobBucketItem porque los ítems se registran antes que las entidades. */
public class NamekFishBucketItem extends BucketItem {
    public NamekFishBucketItem(Properties properties) {
        super(Fluids.WATER, properties);
    }

    @Override
    public void checkExtraContent(@Nullable Player player, @NotNull Level level, @NotNull ItemStack stack, @NotNull BlockPos pos) {
        if (!(level instanceof ServerLevel server)) return;
        NamekFishEntity fish = ModEntities.NAMEK_FISH.get().spawn(server, stack, null, pos, MobSpawnType.BUCKET, true, false);
        if (fish != null) {
            fish.loadFromBucketTag(stack.getOrDefault(DataComponents.BUCKET_ENTITY_DATA, CustomData.EMPTY).copyTag());
        }
        level.gameEvent(player, GameEvent.ENTITY_PLACE, pos);
    }

    @Override
    protected void playEmptySound(@Nullable Player player, @NotNull LevelAccessor level, @NotNull BlockPos pos) {
        level.playSound(player, pos, SoundEvents.BUCKET_EMPTY_FISH, SoundSource.NEUTRAL, 1.0F, 1.0F);
    }
}
