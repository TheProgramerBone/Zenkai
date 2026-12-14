package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.content.entity.technique.AbsorbMassEntity;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * La presa que va dentro de una masa del Majin no se dibuja. Va aquí y no en los eventos de render porque vale para
 * cualquier entidad: las de GeckoLib (nuestras y de otros mods) no pasan por el de criaturas vivas, y así tampoco
 * asoman su sombra, su fuego ni su nombre.
 */
@Mixin(EntityRenderDispatcher.class)
public class AbsorbHiddenMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private <E extends Entity> void zenkai$hideAbsorbed(E entity, Frustum frustum, double x, double y, double z,
                                                        CallbackInfoReturnable<Boolean> cir) {
        if (AbsorbMassEntity.isHiddenInside(entity)) cir.setReturnValue(false);
    }
}
