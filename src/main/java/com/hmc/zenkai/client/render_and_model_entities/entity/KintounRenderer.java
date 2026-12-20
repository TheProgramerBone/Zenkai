package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.content.entity.misc.AbstractKintounEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import software.bernie.geckolib.model.GeoModel;

/** Las nubes: se ladean en los giros y se hunden al subirse alguien. */
public class KintounRenderer<T extends AbstractKintounEntity> extends GenericGeoRenderer<T> {

    public KintounRenderer(EntityRendererProvider.Context ctx, GeoModel<T> model) {
        super(ctx, model, 1f);
    }

    @Override
    protected void applyRotations(T cloud, PoseStack pose, float ageInTicks, float rotationYaw, float partialTick,
                                  float nativeScale) {
        super.applyRotations(cloud, pose, ageInTicks, rotationYaw, partialTick, nativeScale);

        // Ladeo sobre el centro de la nube. El frente del modelo es -Z.
        float roll = Mth.lerp(partialTick, cloud.rollO, cloud.roll);
        pose.translate(0, 0.35, 0);
        pose.mulPose(Axis.ZP.rotationDegrees(roll));
        pose.translate(0, -0.35, 0);

        if (cloud.squashTicks > 0) {
            float s = Mth.sin((cloud.squashTicks - partialTick) / 10f * Mth.PI);
            pose.translate(0, -0.1f * s, 0);
            pose.scale(1f + 0.12f * s, 1f - 0.2f * s, 1f + 0.12f * s);
        }
    }
}
