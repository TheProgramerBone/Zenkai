package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Los animales que van dentro de la nave comunitaria no se dibujan. Aquí y no en un evento de render porque los modelos
 * GeckoLib y los de otros mods no pasan por el mismo. Los jugadores los sigue ocultando {@code CapsuleShipClient}.
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class ShipCargoHideMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void zenkai$hideCargo(E entity, Frustum frustum, double camX, double camY, double camZ,
                                                     CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof Player) && CapsuleShipEntity.aboard(entity)) cir.setReturnValue(false);
    }
}
