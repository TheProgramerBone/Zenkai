package com.hmc.zenkai.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * «Genes estabilizados»: lo deja la vacuna (GenesVaccineItem). MARCADOR sin tick: la cámara de contención de ki lo
 * consume al aplicar el siguiente «Genes rebrotando» y divide su COLA entre 2 (el suelo de bloqueo no se toca, ver
 * KiContainmentChamberBlockEntity#applyRebound y tools/ki_chamber_rebound_sim.py). Si no se usa, caduca solo.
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
