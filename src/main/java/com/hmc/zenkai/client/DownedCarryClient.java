package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.DownedCarry;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.joml.Quaternionf;

/**
 * Cómo se VE un derribado en brazos: tumbado boca arriba, atravesado a la altura de las manos del que lo lleva. Es el
 * pasajero (por encima de su cabeza para el juego), así que solo se mueve el dibujo; conserva su raza, pelo y ropa.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class DownedCarryClient {
    private DownedCarryClient() {}

    private static boolean pushed;

    @SubscribeEvent
    public static void onPre(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        if (!DownedCarry.isCarried(p) || !(p.getVehicle() instanceof Player carrier)) return;
        float pt = e.getPartialTick();
        float yaw = Mth.rotLerp(pt, carrier.yBodyRotO, carrier.yBodyRot);
        // El cuerpo cargado mira de lado respecto al que lo lleva; al volcarlo sobre su eje frontal queda boca arriba.
        p.yBodyRot = p.yBodyRotO = yaw + 90f;
        p.yHeadRot = p.yHeadRotO = yaw + 90f;
        float fx = -Mth.sin(yaw * Mth.DEG_TO_RAD), fz = Mth.cos(yaw * Mth.DEG_TO_RAD);
        var from = p.getPosition(pt);
        var to = carrier.getPosition(pt);
        var ps = e.getPoseStack();
        ps.pushPose();
        pushed = true;
        ps.translate(to.x - from.x + fx * 0.55, to.y - from.y + 1.0, to.z - from.z + fz * 0.55);
        ps.mulPose(new Quaternionf().rotationAxis(-Mth.HALF_PI, fx, 0f, fz));
        ps.translate(0.0, -0.9, 0.0);   // girar y centrar sobre la mitad del cuerpo
    }

    @SubscribeEvent
    public static void onPost(RenderPlayerEvent.Post e) {
        if (!pushed) return;
        pushed = false;
        e.getPoseStack().popPose();
    }
}
