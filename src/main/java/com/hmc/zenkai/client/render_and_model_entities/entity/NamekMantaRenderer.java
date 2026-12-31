package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekMantaEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;

/** Manta de Namek: piel por variante, alforjas solo si las lleva, cría encogida y cuerpo inclinado al subir y bajar. */
public class NamekMantaRenderer extends GenericGeoRenderer<NamekMantaEntity> {

    public NamekMantaRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new GenericGeoModel<NamekMantaEntity>("namek_manta") {
            @Override
            public ResourceLocation getTextureResource(NamekMantaEntity e) {
                return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                        "textures/entity/namek_manta_" + e.getVariant().getSerializedName() + ".png");
            }

            @Override
            public void setCustomAnimations(NamekMantaEntity e, long instanceId, AnimationState<NamekMantaEntity> state) {
                super.setCustomAnimations(e, instanceId, state);
                GeoBone bags = getAnimationProcessor().getBone("bags");
                if (bags != null) bags.setHidden(!e.hasBags());
            }
        }, 1.2f);
    }

    @Override
    public void scaleModelForRender(float widthScale, float heightScale, PoseStack pose, NamekMantaEntity e, BakedGeoModel model,
                                    boolean isReRender, float partialTick, int packedLight, int packedOverlay) {
        float age = e.getAgeScale();
        super.scaleModelForRender(widthScale * age, heightScale * age, pose, e, model, isReRender, partialTick, packedLight, packedOverlay);
    }

    @Override
    protected void applyRotations(NamekMantaEntity e, PoseStack pose, float ageInTicks, float rotationYaw, float partialTick, float nativeScale) {
        super.applyRotations(e, pose, ageInTicks, rotationYaw, partialTick, nativeScale);
        if (e.isAlive()) pose.mulPose(Axis.XP.rotationDegrees(Mth.lerp(partialTick, e.bodyPitchO, e.bodyPitch)));
    }
}
