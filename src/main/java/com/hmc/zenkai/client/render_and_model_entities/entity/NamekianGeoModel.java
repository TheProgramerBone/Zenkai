package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianJob;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;

/**
 * Modelo del aldeano namekiano: el traje es el original para todos y cada oficio añade un emblema en la espalda
 * (textura {@code namekian_<oficio>.png}, generada por {@code tools/maqueta_namek_oficios.py}). Sin oficio, la textura base.
 */
public class NamekianGeoModel extends GenericGeoModel<NamekianEntity> {
    public NamekianGeoModel() {
        super("namekian", "namekian", "zenkai_animations", true, false);
    }

    @Override
    public ResourceLocation getTextureResource(NamekianEntity animatable) {
        NamekianJob job = animatable.getSyncedJob();
        String name = job == NamekianJob.NONE ? "namekian" : "namekian_" + job.id();
        return withBlink(animatable,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/" + name + ".png"));
    }

    /** Sin oficio niega con la cabeza: un vaivén de izquierda a derecha que se apaga sobre el giro normal de la cabeza. */
    @Override
    public void setCustomAnimations(NamekianEntity animatable, long instanceId, AnimationState<NamekianEntity> state) {
        super.setCustomAnimations(animatable, instanceId, state);
        int t = animatable.headShakeTicks();
        if (t <= 0) return;
        var head = getAnimationProcessor().getBone("head");
        if (head == null) return;
        float partial = net.minecraft.client.Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float age = 40 - (t - partial);
        head.setRotY(head.getRotY() + Mth.sin(age * 0.9f) * 0.5f * (t / 40f));
    }
}
