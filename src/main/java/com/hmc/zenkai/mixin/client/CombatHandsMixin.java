package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.CombatModeClientState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * En modo combate se ven los DOS brazos en 1ª persona (pedido del usuario, 2026-12-25): es la señal más clara de que está
 * encendido. Vanilla solo dibuja el brazo de la mano principal vacía. Se llama a su propio renderPlayerArm, así que el brazo de
 * la raza, las armas de ki y otros mods entran por RenderArmEvent como siempre.
 */
@Mixin(ItemInHandRenderer.class)
public abstract class CombatHandsMixin {

    @Shadow
    private void renderPlayerArm(PoseStack pose, MultiBufferSource buffer, int light, float equip, float swing, HumanoidArm side) {}

    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void zenkai$offArm(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float swing,
                               ItemStack stack, float equip, PoseStack pose, MultiBufferSource buffer, int light, CallbackInfo ci) {
        if (hand != InteractionHand.OFF_HAND || !stack.isEmpty() || !CombatModeClientState.isActive()) return;
        // El mapa a dos manos ya dibuja los dos brazos.
        if (player.isInvisible() || player.isScoping() || player.getMainHandItem().getItem() instanceof MapItem) return;
        pose.pushPose();
        renderPlayerArm(pose, buffer, light, equip, swing, player.getMainArm().getOpposite());
        pose.popPose();
    }
}
