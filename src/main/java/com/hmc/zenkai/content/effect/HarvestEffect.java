package com.hmc.zenkai.content.effect;

import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.NotNull;

/**
 * Bendición de la cosecha: los cultivos cercanos al portador (cualquier ser vivo) reciben ticks aleatorios de más, así que crecen antes (con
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
        if (entity.level() instanceof ServerLevel level) grow(level, entity.blockPosition(), amplifier, hitsPerSecond(amplifier));
        return true;
    }

    /** Cultivos que reciben un tick de más cada segundo. */
    public static int hitsPerSecond(int amplifier) {
        return 1 + amplifier * 2;
    }

    /** Da {@code hits} ticks de crecimiento a cultivos distintos alrededor de {@code center}; el radio crece con el nivel. */
    public static void grow(ServerLevel level, BlockPos center, int amplifier, int hits) {
        int radius = 4 + amplifier;
        var crops = new java.util.ArrayList<BlockPos>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -2, -radius), center.offset(radius, 2, radius))) {
            if (grows(level.getBlockState(p))) crops.add(p.immutable());
        }
        for (int i = 0; i < hits && !crops.isEmpty(); i++) {
            BlockPos p = crops.remove(level.random.nextInt(crops.size()));
            level.getBlockState(p).randomTick(level, p, level.random);
            sparkle(level, p);
        }
    }

    /** Señal suave de que el efecto alcanza ese cultivo: unos brillos pequeños a ras de planta, solo donde hubo tick extra. */
    private static void sparkle(ServerLevel level, BlockPos p) {
        level.sendParticles(ParticleTypes.COMPOSTER, p.getX() + 0.5, p.getY() + 0.4, p.getZ() + 0.5, 3, 0.25, 0.15, 0.25, 0.0);
    }

    private static boolean grows(BlockState s) {
        if (!s.isRandomlyTicking()) return false;
        var b = s.getBlock();
        return b instanceof CropBlock || b instanceof StemBlock || b instanceof SaplingBlock || b instanceof SweetBerryBushBlock
                || s.is(BlockTags.CROPS) || s.is(ModBlocks.NAMEK_BERRY_BUSH.get()) || s.is(ModBlocks.NAMEKIAN_HERB_CROP.get());
    }
}
