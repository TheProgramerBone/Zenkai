package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Cebo de la cámara de contención (0.7.2): el ítem tumbado en la placa del suelo, como en un marco de ítems
 * (mismo ItemDisplayContext.FIXED, a media escala) pero plano. En una capa de GeckoLib la matriz ya está en el
 * centro de la base del bloque y girada según FACING; la placa del suelo mide 1 px, de ahí los 0,07 de altura.
 * Se dibuja UNA unidad aunque haya hasta 64: el número exacto se ve en el tooltip del ítem al soltarlo y no se repite aquí.
 */
public class KiChamberBaitLayer extends GeoRenderLayer<KiContainmentChamberBlockEntity> {

    public KiChamberBaitLayer(GeoRenderer<KiContainmentChamberBlockEntity> renderer) {
        super(renderer);
    }

    @Override
    public void render(PoseStack poseStack, KiContainmentChamberBlockEntity be, BakedGeoModel bakedModel,
                       RenderType renderType, MultiBufferSource bufferSource, VertexConsumer buffer,
                       float partialTick, int packedLight, int packedOverlay) {
        ItemStack bait = be.bait();
        // Una sola vez por cámara: en la primera celda (la de abajo de la esquina guía).
        if (bait.isEmpty() || be.getLevel() == null || KiChamberRenderer.CELL.index != 0) return;
        poseStack.pushPose();
        poseStack.translate(0.0, 0.07, 0.0);
        poseStack.mulPose(Axis.XP.rotationDegrees(-90f));   // de «mirando al frente» a «tumbado mirando arriba»
        poseStack.scale(0.5f, 0.5f, 0.5f);
        Minecraft.getInstance().getItemRenderer().renderStatic(bait, ItemDisplayContext.FIXED, packedLight,
                OverlayTexture.NO_OVERLAY, poseStack, bufferSource, be.getLevel(), (int) be.getBlockPos().asLong());
        poseStack.popPose();
    }
}
