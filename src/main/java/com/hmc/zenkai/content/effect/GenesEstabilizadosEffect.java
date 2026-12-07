package com.hmc.zenkai.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * «Genes estabilizados»: lo deja la vacuna (en un jugador o en un mob). MARCADOR sin tick: la cámara de contención de ki
 * lo consume al aplicar el siguiente «Genes rebrotando» y divide entre 2 el tiempo que ese suma. Si no se usa, caduca.
 */
public class GenesEstabilizadosEffect extends MobEffect {
    public GenesEstabilizadosEffect() {
        super(MobEffectCategory.BENEFICIAL, 0x5FD3C8);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return false;
    }
}
