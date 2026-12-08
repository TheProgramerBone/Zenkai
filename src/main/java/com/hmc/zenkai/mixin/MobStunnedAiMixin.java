package com.hmc.zenkai.mixin;

import com.hmc.zenkai.feature.combat.StunState;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Un mob aturdido o sujeto no piensa. Solo los goals propios de Zenkai miraban {@link StunState}: un zombi (o cualquier mob
 * de goals o de brain ajeno) seguía pegando mientras lo tenías agarrado (usuario, 2026-12-07). {@code serverAiStep} es el
 * paso de IA entero (sensores, goals, brain, navegación y controles); la física sigue, así que un lanzado vuela igual.
 */
@Mixin(Mob.class)
public abstract class MobStunnedAiMixin {

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
    private void zenkai$stunnedMobsDoNotThink(CallbackInfo ci) {
        Mob self = (Mob) (Object) this;
        if (!StunState.isStunned(self)) return;
        // Sin esto conserva el último avance que ordenó la IA.
        self.setXxa(0f);
        self.setZza(0f);
        self.setJumping(false);
        ci.cancel();
    }
}
