package com.hmc.zenkai.content.effect;

import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

/** Hervor de ki (guiso de hígado de pez de Namek): devuelve ki poco a poco mientras dura. */
public class KiSimmerEffect extends MobEffect {
    /** 20 segundos al {@link #PCT_PER_SECOND} %: un 40 % de la reserva en total. */
    public static final int DURATION_TICKS = 400;
    public static final double PCT_PER_SECOND = 2.0;

    public KiSimmerEffect() {
        super(MobEffectCategory.BENEFICIAL, 0x46C8B4);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }

    @Override
    public boolean applyEffectTick(@NotNull LivingEntity entity, int amplifier) {
        if (entity.level().isClientSide() || !(entity instanceof Player player)) return true;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(player);
        if (!att.isRaceChosen()) return true;
        att.addKi(Math.max(1.0, Math.max(1, att.getEnergyMax()) * PCT_PER_SECOND / 100.0));
        PlayerLifeCycle.syncIfServer(player);
        return true;
    }
}
