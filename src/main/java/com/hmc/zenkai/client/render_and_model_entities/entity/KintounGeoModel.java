package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.content.entity.misc.AbstractKintounEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;

/** Las dos nubes comparten geo y animación; la cola se estira hacia atrás con la velocidad. */
public class KintounGeoModel<T extends AbstractKintounEntity> extends GenericGeoModel<T> {

    public KintounGeoModel(String textureName) {
        super("kintoun", textureName, "kintoun", false, false);
    }

    @Override
    public void setCustomAnimations(T cloud, long instanceId, AnimationState<T> state) {
        super.setCustomAnimations(cloud, instanceId, state);
        var tail = getAnimationProcessor().getBone("cola");
        if (tail == null) return;
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        // El doble que la nube en conjunto: solo crece la cola, desde su base.
        tail.setScaleZ(1f + (Mth.lerp(partial, cloud.stretchO, cloud.stretch) - 1f) * 4f);
    }
}
