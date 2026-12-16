package com.hmc.zenkai.mixin;

import com.hmc.zenkai.feature.namekweather.NamekWeather;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Clima independiente de Namek. Vanilla lee la lluvia de cualquier dimensión derivada del Overworld y no hay evento para
 * cambiarlo: aquí se sustituye el ciclo entero en Namek y se le quitan sus rayos (los pone {@link NamekWeather}, solo
 * visuales). El resto de dimensiones no se toca.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelWeatherMixin {

    @Inject(method = "advanceWeatherCycle", at = @At("HEAD"), cancellable = true)
    private void zenkai$namekWeather(CallbackInfo ci) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (!NamekWeather.owns(self)) return;
        NamekWeather.tick(self);
        ci.cancel();
    }

    @ModifyExpressionValue(method = "tickChunk",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private boolean zenkai$noVanillaLightning(boolean thundering) {
        return thundering && !NamekWeather.owns((ServerLevel) (Object) this);
    }
}
