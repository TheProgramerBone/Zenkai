package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.SpacePodEntity;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ReceivingLevelScreen;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * El viaje de la SpacePod se ve en 3.ª persona: el cuerpo se tumba con la nave y en 1.ª la cámara se quedaba de pie dentro.
 * Al posarse vuelve la vista que tenía el piloto. F5 sigue siendo suyo: si la cambia a mitad de viaje, no se le toca más.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SpacePodCamera {
    private SpacePodCamera() {}

    /** Distancia de la cámara durante el viaje (vainilla: 4, que deja la nave ocupando la pantalla). */
    private static final float DISTANCE = 9f;
    private static final float ZOOM_STEP = 0.08f;
    /** Tras posarse, un momento para ver la toma de tierra antes de volver a 1.ª persona. */
    private static final int LANDED_TICKS = 20;
    /** Al cruzar de dimensión el piloto va un momento sin nave: hasta este tiempo sigue contando como viaje. */
    private static final int CROSSING_TICKS = 240;

    private static boolean active;
    /** La vista que hay que devolver, o null si no se cambió (o el piloto la cambió después). */
    private static CameraType previous;
    private static int idleTicks;
    private static float zoom, zoomO;

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        SpacePodEntity pod = mc.player.getVehicle() instanceof SpacePodEntity p ? p : null;
        boolean travelling = pod != null && pod.isTravelling();

        if (travelling && !active) {
            active = true;
            if (mc.options.getCameraType().isFirstPerson()) {
                previous = mc.options.getCameraType();
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            }
        }
        if (active) {
            if (previous != null && mc.options.getCameraType() != CameraType.THIRD_PERSON_BACK) previous = null;
            if (travelling) idleTicks = 0;
            else if (!(mc.screen instanceof ReceivingLevelScreen)) idleTicks++;
            if (idleTicks >= (pod != null ? LANDED_TICKS : CROSSING_TICKS) || !mc.player.isAlive()) finish(mc);
        }
        zoomO = zoom;
        zoom = Mth.clamp(zoom + (active ? ZOOM_STEP : -ZOOM_STEP), 0f, 1f);
    }

    private static void finish(Minecraft mc) {
        if (previous != null) mc.options.setCameraType(previous);
        previous = null;
        active = false;
        idleTicks = 0;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        if (active) finish(Minecraft.getInstance());
        zoom = zoomO = 0f;
    }

    @SubscribeEvent
    public static void onDistance(CalculateDetachedCameraDistanceEvent e) {
        if (zoom <= 0f && zoomO <= 0f) return;
        float partial = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        float t = Mth.lerp(partial, zoomO, zoom);
        e.setDistance(Mth.lerp(t * t * (3f - 2f * t), e.getDistance(), Math.max(DISTANCE, e.getDistance())));
    }
}
