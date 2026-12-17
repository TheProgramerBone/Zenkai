package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.TRexEntity;
import com.hmc.zenkai.registry.ModDimensions;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.data.EntityModelData;

/**
 * T-Rex: gira hacia donde mira por el hueso {@code look}, que ningún clip toca. El giro de cabeza de serie de GeckoLib
 * SUSTITUYE la rotación de {@code head}, así que borraría su pose de reposo y los clips de morder y rugir.
 * <p>
 * La piel depende de la dimensión: con manto en Namek, moteada fuera. Las dos salen de {@code tools/gen_trex.py}.
 */
public class TRexModel extends GenericGeoModel<TRexEntity> {
    private static final float MAX_YAW = 45F, MAX_PITCH = 22F;

    private static final ResourceLocation OUTSIDE_NAMEK =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/trex_overworld.png");

    public TRexModel() {
        super("trex");
    }

    @Override
    public ResourceLocation getTextureResource(TRexEntity animatable) {
        return animatable.level().dimension() == ModDimensions.NAMEK_LEVEL ? super.getTextureResource(animatable) : OUTSIDE_NAMEK;
    }

    @Override
    public void setCustomAnimations(TRexEntity animatable, long instanceId, AnimationState<TRexEntity> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        GeoBone look = getAnimationProcessor().getBone("look");
        EntityModelData data = state.getData(DataTickets.ENTITY_MODEL_DATA);
        if (look == null || data == null) return;
        look.setRotX(Mth.clamp(data.headPitch(), -MAX_PITCH, MAX_PITCH) * Mth.DEG_TO_RAD);
        look.setRotY(Mth.clamp(data.netHeadYaw(), -MAX_YAW, MAX_YAW) * Mth.DEG_TO_RAD);
    }
}
