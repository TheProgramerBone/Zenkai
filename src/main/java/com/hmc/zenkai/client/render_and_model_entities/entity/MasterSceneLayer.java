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
    private static final float[] BEAM_RADII = {0.6f, 0.85f, 1.15f};
    private static final int BEAM_HEIGHT = 48, BEAM_COLOR = 0xFFCDEBFF;

    public MasterSceneLayer(GeoRenderer<T> renderer) { super(renderer); }

    /** El mismo renderer, con la capa puesta. */
    public static <T extends Entity & GeoAnimatable> GenericGeoRenderer<T> on(GenericGeoRenderer<T> renderer) {
        renderer.addRenderLayer(new MasterSceneLayer<>(renderer));
        return renderer;
    }

    /** La columna de luz de quien llega o se va: el haz del faro, solo la parte translúcida para que se le vea dentro. */
    @Override
    public void render(PoseStack ps, T animatable, software.bernie.geckolib.cache.object.BakedGeoModel model, RenderType renderType, MultiBufferSource buffers,
                       VertexConsumer buffer, float partialTick, int light, int overlay) {
        if (!(animatable instanceof ZenkaiMasterEntity master) || !master.isTravelling()) return;
        float width = com.hmc.zenkai.feature.master.MasterLife.beamWidth(master.lifeClip(), master.sceneAge() + partialTick);
        if (width <= 0.01f) return;
        ps.pushPose();
        ps.translate(-0.5, 0, -0.5);
        for (float r : BEAM_RADII) {
            net.minecraft.client.renderer.blockentity.BeaconRenderer.renderBeaconBeam(ps, buffers, net.minecraft.client.renderer.blockentity.BeaconRenderer.BEAM_LOCATION,
                    partialTick, 1f, animatable.level().getGameTime(), 0, BEAM_HEIGHT, BEAM_COLOR, 0f, r * width);
        }
        ps.popPose();
        if (renderType != null) buffers.getBuffer(renderType);
    }

    @Override
    public void renderForBone(PoseStack ps, T animatable, GeoBone bone, RenderType renderType, MultiBufferSource buffers,
                              VertexConsumer buffer, float partialTick, int light, int overlay) {
        boolean item = "scene_item".equals(bone.getName());
        if (!item && !"scene_prop".equals(bone.getName())) return;
        if (!(animatable instanceof ZenkaiMasterEntity master) || master.shownClip().isEmpty() || bone.getScaleX() < 0.02f) return;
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
