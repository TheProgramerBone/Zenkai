package com.hmc.zenkai.client;

import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity;
import com.hmc.zenkai.feature.race.NamekFusion;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;

/**
 * La Fusión namekiana se hace con Mayús + clic derecho, y agacharse bajaba la cámara en mitad del gesto. Mientras un Namekiano
 * que sabe fundirse MANTIENE el clic con la mano vacía sobre un posible donante, la cámara se queda a la altura de estar de pie. Solo
 * visual. Mirar a alguien agachado no basta: con eso, junto a otros jugadores o namekianos Mayús nunca bajaba la cámara.
 */
public final class FusionCamera {
    private FusionCamera() {}

    private static float blend;
    private static long last;

    /** Cuánto subir la cámara este fotograma; {@code eye} es la altura de ojos que la cámara está usando. */
    public static double lift(Entity camera, float eye) {
        Minecraft mc = Minecraft.getInstance();
        boolean on = camera == mc.player && camera instanceof Player p && p.isCrouching()
                && mc.options.keyUse.isDown() && p.getMainHandItem().isEmpty()
                && donor(mc.crosshairPickEntity) && NamekFusion.grade(p) > 0;
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1.0e9f);
        last = now;
        blend = Mth.clamp(blend + (on ? dt : -dt) * 8f, 0f, 1f);
        if (blend <= 0f || !(camera instanceof Player p)) return 0;
        return Math.max(0f, p.getEyeHeight(Pose.STANDING) - eye) * blend;
    }

    private static boolean donor(Entity e) {
        return e instanceof NamekianEntity || e instanceof NamekianWarriorEntity || e instanceof Player;
    }
}
