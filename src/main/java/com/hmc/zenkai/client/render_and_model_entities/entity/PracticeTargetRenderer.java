package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.PracticeTargetEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Diana voladora: mismo modelo para la normal y la aliada. */
public class PracticeTargetRenderer extends GenericGeoRenderer<PracticeTargetEntity> {

    private static final ResourceLocation ALLY =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/practice_target_ally.png");

    public PracticeTargetRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new GenericGeoModel<PracticeTargetEntity>("practice_target") {
            @Override
            public ResourceLocation getTextureResource(PracticeTargetEntity e) {
                return e.isAlly() ? ALLY : super.getTextureResource(e);
            }
        });
    }

    /** GeckoLib solo gira a los seres vivos, y la diana no lo es: mira a su dueño con su propio yaw. */
    @Override
    protected void applyRotations(PracticeTargetEntity e, PoseStack pose, float ageInTicks, float rotationYaw, float partialTick, float nativeScale) {
        pose.mulPose(Axis.YP.rotationDegrees(180f - Mth.rotLerp(partialTick, e.yRotO, e.getYRot())));
    }
}
