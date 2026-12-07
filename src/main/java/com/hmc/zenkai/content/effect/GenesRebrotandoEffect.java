package com.hmc.zenkai.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * «Genes rebrotando»: el rebote del cuerpo tras vaciarse de ki en la cámara de contención (0.7.2).
 * Sin lógica propia en el tick: es un MARCADOR con icono y duración que otros sistemas leen.
 *  - {@code PlayerResourcePools#setRebound} (puesto por RegenSystem y por la cámara): ki máximo ×0,8 y
 *    stamina máxima ×0,9.
 *  - RegenSystem: regeneración pasiva de ki ×0,5.
 * El BLOQUEO de la cámara (el suelo de 60 s) no vive aquí sino en
 * {@code PlayerStateFlags#kiChamberCooldownUntil}: así ninguna cura (Senzu, leche, medicina) puede
 * acortarlo, que es lo que mantiene el anti-exploit (tools/ki_chamber_rebound_sim.py).
 * Dura SUELO + COLA; lo único curable es la cola.
 */
public class GenesRebrotandoEffect extends MobEffect {
    public GenesRebrotandoEffect() {
        super(MobEffectCategory.HARMFUL, 0x7A3FA0);
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return false;
    }
}
