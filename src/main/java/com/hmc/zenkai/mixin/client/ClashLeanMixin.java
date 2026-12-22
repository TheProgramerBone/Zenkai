package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.clash.ClashBodyFx;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Inclina a quien está en un choque de haces. En el despachador, como CandyTurnRenderMixin, para que valga también con GeckoLib. */
@Mixin(EntityRenderDispatcher.class)
public class ClashLeanMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private <E extends Entity> void zenkai$leanStart(E entity, double x, double y, double z, float yaw, float partialTick,
                                                     PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci,
                                                     @Share("leaned") LocalBooleanRef leaned) {
        leaned.set(ClashBodyFx.push(entity, pose, x, y, z, partialTick));
    }

    @Inject(method = "render", at = @At("RETURN"))
    private <E extends Entity> void zenkai$leanEnd(E entity, double x, double y, double z, float yaw, float partialTick,
                                                   PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci,
                                                   @Share("leaned") LocalBooleanRef leaned) {
        if (leaned.get()) pose.popPose();
    }
}
