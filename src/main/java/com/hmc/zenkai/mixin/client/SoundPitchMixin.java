package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.sound.UnclampedPitch;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.util.Mth;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Deja pasar del tono 2,0 a los sonidos marcados con {@link UnclampedPitch} (zumbido de carga de ki y pitido de la carga
 * del Heavy Blow, que suben con el nivel). Vanilla recorta CUALQUIER tono a 0,5–2,0 aquí, tanto al empezar a sonar como
 * en cada tick de un sonido que cambia de tono. Solo toca nuestras instancias.
 */
@Mixin(SoundEngine.class)
public abstract class SoundPitchMixin {

    @Inject(method = "calculatePitch", at = @At("HEAD"), cancellable = true)
    private void zenkai$unclampedPitch(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
        if (sound instanceof UnclampedPitch) {
            cir.setReturnValue(Mth.clamp(sound.getPitch(), UnclampedPitch.MIN, UnclampedPitch.MAX));
        }
    }
}
