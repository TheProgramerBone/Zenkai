package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.fx.CandyTurnFx;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * La presa del Rayo de caramelo se tiñe y se encoge sobre sus pies. Va en el despachador (no en los eventos de criaturas
 * vivas) para que valga también con las entidades de GeckoLib, nuestras y de otros mods.
 */
@Mixin(EntityRenderDispatcher.class)
public class CandyTurnRenderMixin {

    @Inject(method = "render", at = @At("HEAD"))
    private <E extends Entity> void zenkai$shrinkStart(E entity, double x, double y, double z, float yaw, float partialTick,
                                                       PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
        float progress = CandyTurnFx.progress(entity, partialTick);
        if (progress < 0) return;
        float scale = CandyTurnFx.scale(progress);
        pose.pushPose();
        pose.translate(x, y, z);
        pose.scale(scale, scale, scale);
        pose.translate(-x, -y, -z);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private <E extends Entity> void zenkai$shrinkEnd(E entity, double x, double y, double z, float yaw, float partialTick,
                                                     PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
        if (CandyTurnFx.progress(entity, partialTick) >= 0) pose.popPose();
    }

    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true)
    private MultiBufferSource zenkai$tint(MultiBufferSource buffer, Entity entity, double x, double y, double z,
                                          float yaw, float partialTick) {
        float progress = CandyTurnFx.progress(entity, partialTick);
        return progress < 0 ? buffer : CandyTurnFx.tint(buffer, progress);
    }
}
