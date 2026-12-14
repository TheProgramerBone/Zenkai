package com.hmc.zenkai.feature.race.layer;

import com.hmc.zenkai.client.combat.MajinCastClient;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.model.GeoModel;

/**
 * Arquea la antena o la cola de la cabeza del Majin hacia delante, por encima de la cara, al lanzar el Rayo de caramelo.
 * Va DESPUÉS de la animación ({@code setCustomAnimations}) porque el vaivén de reposo pisa los mismos huesos.
 */
final class AppendagePose {
    private AppendagePose() {}

    private static final String[] ANTENNA = {"majin_antenna_stalk", "majin_antenna_2", "majin_antenna_3"};
    private static final float[] ANTENNA_DEG = {140F, 35F, 20F};
    private static final String[] TAIL = {"majin_tail_stalk", "majin_tail_2", "majin_tail_3", "majin_tail_4",
            "majin_tail_5", "majin_tail_6"};
    private static final float[] TAIL_DEG = {115F, 30F, 25F, 20F, 10F, 5F};

    static void apply(GeoModel<GeoLayerArmorItem> model, AnimationState<GeoLayerArmorItem> state) {
        float k = state.getData(DataTickets.ENTITY) instanceof Player p
                ? MajinCastClient.curl(p.getId(), state.getPartialTick()) : 0F;
        chain(model, ANTENNA, ANTENNA_DEG, k);
        chain(model, TAIL, TAIL_DEG, k);
    }

    private static void chain(GeoModel<GeoLayerArmorItem> model, String[] bones, float[] degrees, float k) {
        for (int i = 0; i < bones.length; i++) {
            // El tallo no tiene vaivén: se repone siempre. A los demás solo se les toca mientras hay gesto.
            boolean stalk = i == 0;
            if (k == 0F && !stalk) continue;
            var found = model.getBone(bones[i]);
            if (found.isEmpty()) continue;
            GeoBone bone = found.get();
            float base = bone.getInitialSnapshot().getRotX();
            float target = base - (float) Math.toRadians(degrees[i]);
            float from = stalk ? base : bone.getRotX();
            bone.setRotX(from + (target - from) * k);
        }
    }
}
