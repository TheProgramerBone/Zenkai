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
 * La piel depende de la dimensión (con manto en Namek, moteada fuera) y de los párpados: dormido va cerrando los ojos. Las seis
 * texturas salen de {@code tools/gen_trex.py}.
 */
public class TRexModel extends GenericGeoModel<TRexEntity> {
    private static final float MAX_YAW = 45F, MAX_PITCH = 22F;

    /** Por piel (0 Namek, 1 fuera) y párpados ({@link TRexEntity#eyelids()}). */
    private static final ResourceLocation[][] SKINS = {skin("trex"), skin("trex_overworld")};

    private static ResourceLocation[] skin(String base) {
        return new ResourceLocation[]{texture(base), texture(base + "_half"), texture(base + "_sleep")};
    }

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/" + name + ".png");
    }

    public TRexModel() {
        super("trex");
    }

    @Override
    public ResourceLocation getTextureResource(TRexEntity animatable) {
        return SKINS[animatable.level().dimension() == ModDimensions.NAMEK_LEVEL ? 0 : 1][animatable.eyelids()];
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
