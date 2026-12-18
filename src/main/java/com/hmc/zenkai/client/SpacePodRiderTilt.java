package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * El piloto de la SpacePod se inclina con ella durante el despegue: el modelo entero (con sus capas) gira sobre el mismo
 * pivote y el mismo eje que el hueso raíz de la animación {@code launch}. La cámara no se toca.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SpacePodRiderTilt {
    private SpacePodRiderTilt() {}

    private static final Set<UUID> PUSHED = new HashSet<>();

    /** LOWEST: si otro cancela el render, este no llega a apilar nada que luego nadie desapile. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onRenderPre(RenderPlayerEvent.Pre e) {
        Player p = e.getEntity();
        if (!(p.getVehicle() instanceof SpacePodEntity pod)) return;
        float partial = e.getPartialTick();
        float tilt = pod.launchTilt(partial);
        if (tilt <= 0f) return;

        Vec3 pivot = pod.getPosition(partial).add(0, SpacePodEntity.LAUNCH_PIVOT_Y, 0).subtract(p.getPosition(partial));
        float facing = 180f - Mth.rotLerp(partial, pod.yBodyRotO, pod.yBodyRot); // como GeoEntityRenderer orienta la nave

        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.translate(pivot.x, pivot.y, pivot.z);
        pose.mulPose(Axis.YP.rotationDegrees(facing));
        pose.mulPose(Axis.XP.rotationDegrees(tilt)); // GeckoLib invierte la X del JSON (-90 → +90)
        pose.mulPose(Axis.YP.rotationDegrees(-facing));
        pose.translate(-pivot.x, -pivot.y, -pivot.z);
        PUSHED.add(p.getUUID());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRenderPost(RenderPlayerEvent.Post e) {
        if (PUSHED.remove(e.getEntity().getUUID())) e.getPoseStack().popPose();
    }
}
