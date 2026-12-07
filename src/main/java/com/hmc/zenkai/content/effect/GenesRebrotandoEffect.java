package com.hmc.zenkai.content.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/**
 * «Genes rebrotando»: el rebote del cuerpo tras dar ki en la cámara de contención (0.7.2). Un solo estado, sin bloqueo:
 *  - {@code PlayerResourcePools#setRebound} (puesto por RegenSystem y por la cámara): ki máximo ×0,8 y stamina máxima ×0,9;
 *  - RegenSystem: regeneración pasiva de ki ×0,25. Es lo que frena el abuso (tools/ki_chamber_rebound_sim.py);
 *  - en un MOB, mientras dura no cría ni da ki, y recupera la vida poco a poco (abajo).
 * Lo quitan el antibiótico y, en el jugador, completar el sueño (KiChamberRest). La leche y el tótem no.
 */
public class GenesRebrotandoEffect extends MobEffect {
    public GenesRebrotandoEffect() {
        super(MobEffectCategory.HARMFUL, 0x7A3FA0);
    }

    /**
     * Sin curas genéricas. Por defecto NeoForge deja que la leche y el tótem quiten CUALQUIER efecto, y un cubo de
     * leche hacía de antibiótico gratis (visto en juego el 2026-12-07).
     */
    @Override
    public void fillEffectCures(java.util.Set<net.neoforged.neoforge.common.EffectCure> cures,
                                net.minecraft.world.effect.MobEffectInstance instance) {
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return duration % 20 == 0;
    }

    /**
     * Solo mobs: cada segundo recupera la parte que le toca de la vida que falta, para llegar entera al final. Sin esto un
     * animal vaciado se quedaba a 1 de vida para siempre (vacas, cerdos, ovejas y gallinas no se curan solos).
     */
    @Override
    public boolean applyEffectTick(net.minecraft.world.entity.LivingEntity entity, int amplifier) {
        if (entity instanceof net.minecraft.world.entity.Mob mob && !mob.level().isClientSide) {
            var fx = mob.getEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
            float missing = mob.getMaxHealth() - mob.getHealth();
            if (fx != null && missing > 0f) mob.heal(missing / Math.max(1, fx.getDuration() / 20));
        }
        return true;   // false quitaría el efecto
    }
}
