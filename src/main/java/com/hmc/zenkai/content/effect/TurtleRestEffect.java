package com.hmc.zenkai.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** Descanso de la Tortuga (la leche de Roshi): mientras dura, entrenar no acumula fatiga (ver TrainingHooks.grant). */
public class TurtleRestEffect extends MobEffect {
    /** 10 minutos. */
    public static final int DURATION_TICKS = 12000;

    public TurtleRestEffect() {
        super(MobEffectCategory.BENEFICIAL, 0xF2EAD3);
    }
}
