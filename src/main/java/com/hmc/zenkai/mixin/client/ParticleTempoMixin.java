package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.longtransform.AwakeningTempo;
import net.minecraft.client.particle.ParticleEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Respiro antes del estallido de un despertar: las partículas casi se paran en el aire. Fuera de él no cambia nada. */
@Mixin(ParticleEngine.class)
public abstract class ParticleTempoMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void zenkai$slowTick(CallbackInfo ci) {
        if (!AwakeningTempo.particleStep()) ci.cancel();
    }

    @ModifyVariable(method = "render(Lnet/minecraft/client/renderer/LightTexture;Lnet/minecraft/client/Camera;FLnet/minecraft/client/renderer/culling/Frustum;Ljava/util/function/Predicate;)V",
            at = @At("HEAD"), argsOnly = true)
    private float zenkai$slowPartial(float partialTick) {
        return AwakeningTempo.particlePartial(partialTick);
    }
}
