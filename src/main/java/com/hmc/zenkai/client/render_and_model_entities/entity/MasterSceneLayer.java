package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/**
 * Los objetos de una escena de maestro. El modelo trae dos huesos vacíos, {@code scene_item} y {@code scene_prop}, que el clip
 * lleva a donde toque (la mano, el aire, el suelo) y encoge a 0 para esconderlos: los pone {@code tools/gen_master_scenes.py}.
 */
public class MasterSceneLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {

    /** Tamaño del objeto con el hueso a escala 1. */
    private static final float SIZE = 0.55f;

    public MasterSceneLayer(GeoRenderer<T> renderer) { super(renderer); }

    /** El mismo renderer, con la capa puesta. */
    public static <T extends Entity & GeoAnimatable> GenericGeoRenderer<T> on(GenericGeoRenderer<T> renderer) {
        renderer.addRenderLayer(new MasterSceneLayer<>(renderer));
        return renderer;
    }

    @Override
    public void renderForBone(PoseStack ps, T animatable, GeoBone bone, RenderType renderType, MultiBufferSource buffers,
                              VertexConsumer buffer, float partialTick, int light, int overlay) {
        boolean item = "scene_item".equals(bone.getName());
        if (!item && !"scene_prop".equals(bone.getName())) return;
        if (!(animatable instanceof ZenkaiMasterEntity master) || !master.isActing() || bone.getScaleX() < 0.02f) return;
        ItemStack stack = item ? master.sceneItem() : master.sceneProp();
        if (stack.isEmpty()) return;
        ps.pushPose();
        ps.mulPose(Axis.YP.rotationDegrees(180f));   // el dibujo, hacia el frente del modelo (-Z)
        ps.scale(SIZE, SIZE, SIZE);
        Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, ps, buffers,
                animatable.level(), animatable.getId());
        ps.popPose();
        buffers.getBuffer(renderType);   // se devuelve el buffer del modelo a los huesos que faltan
    }
}
