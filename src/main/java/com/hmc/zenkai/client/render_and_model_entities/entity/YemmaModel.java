package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.content.entity.otherworld.YemmaEntity;
import net.minecraft.util.Mth;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;

/**
 * Yemma: la barba llega al pecho, así que se levanta sola cuanto más agacha o gira la cabeza (clip y mirada sumados). Sin esto se
 * hundía en la camisa al escribir. El visor tools/ver_yemma.py repite estas dos cuentas.
 */
public class YemmaModel extends GenericGeoModel<YemmaEntity> {

    private static final float LIFT_PITCH = 1.1f;
    private static final float LIFT_YAW = 0.55f;
    /** Tope: la mirada más forzada (30° de giro y 18° abajo) más lo que agacha el clip. */
    private static final float MAX_LIFT = 50f * Mth.DEG_TO_RAD;

    public YemmaModel() {
        super("yemma", true);
        this.blinks = true;
    }

    @Override
    public void setCustomAnimations(YemmaEntity yemma, long instanceId, AnimationState<YemmaEntity> state) {
        super.setCustomAnimations(yemma, instanceId, state);
        GeoBone beard = getAnimationProcessor().getBone("beard");
        GeoBone head = getAnimationProcessor().getBone("head");
        GeoBone neck = getAnimationProcessor().getBone("neck");
        if (beard == null || head == null || neck == null) return;
        // En los huesos de GeckoLib agachar es negativo en X.
        float down = Math.max(0f, -turn(head.getRotX() + neck.getRotX()));
        float side = Math.abs(turn(head.getRotY() + neck.getRotY()));
        beard.setRotX(Math.min(MAX_LIFT, down * LIFT_PITCH + side * LIFT_YAW));
    }

    /**
     * El giro en su vuelta corta. En el retrato del diálogo la cabeza puede llegar con 360° de más (el interpolado parte del ángulo
     * anterior): a ella no se le nota, pero la barba se levantaba casi media vuelta y tapaba la boca.
     */
    private static float turn(float radians) {
        return Mth.wrapDegrees(radians * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD;
    }
}
