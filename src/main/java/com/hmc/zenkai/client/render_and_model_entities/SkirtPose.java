package com.hmc.zenkai.client.render_and_model_entities;

import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.model.GeoModel;

/**
 * Movimiento del faldón de placas, común a la ropa del jugador ({@link ZenkaiArmorRenderer}) y a los NPC que lo llevan en su
 * modelo: la placa del frente la empuja la pierna más adelantada (nunca se mete hacia dentro) y las de los lados acompañan a
 * la suya. En huesos de GeckoLib el giro X positivo es hacia delante. Las placas cuelgan del torso, así que se descuenta el
 * giro de este (agachado se inclina él y no las piernas).
 */
public final class SkirtPose {
    private SkirtPose() {}

    public static final String FRONT = "faldonFrente";
    public static final String RIGHT = "faldonDerecho";
    public static final String LEFT = "faldonIzquierdo";
    /** Parte del giro de la pierna que sigue cada placa. El visor (tools/visor_armadura.py) usa los mismos valores. */
    private static final float FRONT_FOLLOW = 0.9f;
    private static final float SIDE_FOLLOW = 0.5f;

    /** @param right giro X de la pierna derecha y {@code left} de la izquierda, ya sin el del torso */
    public static void apply(GeoModel<?> model, float right, float left) {
        set(model, FRONT, Math.max(0f, Math.max(right, left)) * FRONT_FOLLOW);
        set(model, RIGHT, right * SIDE_FOLLOW);
        set(model, LEFT, left * SIDE_FOLLOW);
    }

    /** Giro X de un hueso que el modelo puede no llevar. */
    public static void set(GeoModel<?> model, String bone, float rotX) {
        model.getBone(bone).ifPresent((GeoBone b) -> b.setRotX(rotX));
    }
}
