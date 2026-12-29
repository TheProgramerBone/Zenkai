package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.longtransform.AwakeningTempo;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Baja el entorno durante un despertar propio sin tocar las opciones de volumen. Lo que ya suena se reajusta aquí y no con
 * {@code updateCategoryVolume}: esa función PARA cualquier sonido que esté a 0, también un bucle que aún no ha subido.
 */
@Mixin(SoundEngine.class)
public abstract class SoundDuckMixin {

    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Shadow private float calculateVolume(SoundInstance sound) { throw new AssertionError(); }

    @Inject(method = "calculateVolume(FLnet/minecraft/sounds/SoundSource;)F", at = @At("RETURN"), cancellable = true)
    private void zenkai$duck(float volume, SoundSource source, CallbackInfoReturnable<Float> cir) {
        float k = AwakeningTempo.volume(source);
        if (k < 1f) cir.setReturnValue(cir.getReturnValueF() * k);
    }

    @Inject(method = "tickNonPaused", at = @At("TAIL"))
    private void zenkai$refresh(CallbackInfo ci) {
        if (!AwakeningTempo.consumeSoundDirty()) return;
        instanceToChannel.forEach((sound, handle) -> {
            float f = calculateVolume(sound);
            handle.execute(channel -> channel.setVolume(f));
        });
    }
}
