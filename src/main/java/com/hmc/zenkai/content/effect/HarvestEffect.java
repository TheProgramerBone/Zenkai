package com.hmc.zenkai.content.effect;

import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * Bendición de la cosecha: los cultivos cercanos al portador reciben ticks aleatorios de más, así que crecen antes (con
 * sus condiciones de luz y agua). Nivel I (baya de Namek) es un empujón; el nivel V solo lo da Gurú.
 */
public class HarvestEffect extends MobEffect {

    public HarvestEffect() {
        super(MobEffectCategory.BENEFICIAL, 0x6FD36F);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }

    @Override
    public boolean applyEffectTick(@NotNull LivingEntity entity, int amplifier) {
        if (!(entity instanceof Player) || !(entity.level() instanceof ServerLevel level)) return true;
        int radius = 4 + amplifier;
        BlockPos center = entity.blockPosition();
        int hits = 1 + amplifier * 2;   // cultivos que reciben un tick de más cada segundo
        var crops = new java.util.ArrayList<BlockPos>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -2, -radius), center.offset(radius, 2, radius))) {
            if (grows(level.getBlockState(p))) crops.add(p.immutable());
        }
        for (int i = 0; i < hits && !crops.isEmpty(); i++) {
            BlockPos p = crops.remove(level.random.nextInt(crops.size()));
            level.getBlockState(p).randomTick(level, p, level.random);
        }
        return true;
    }

    private static boolean grows(BlockState s) {
        if (!s.isRandomlyTicking()) return false;
        var b = s.getBlock();
        return b instanceof CropBlock || b instanceof StemBlock || b instanceof SaplingBlock || b instanceof SweetBerryBushBlock
                || s.is(BlockTags.CROPS) || s.is(ModBlocks.NAMEK_BERRY_BUSH.get()) || s.is(ModBlocks.NAMEKIAN_HERB_CROP.get());
    }
}
