package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Golpes de cámara cortos: el temblor de un impacto enorme cuando la onda llega, y el tirón de un agarre. No se suman (manda el
 * mayor), no mueven la puntería y siguen la opción de vanilla «Efectos de distorsión».
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CameraTremor {
    private CameraTremor() {}

    private static final float ATTACK = 0.04f, DECAY = 0.22f, MAX_SHAKE = 1f, MAX_TUG = 1.5f;

    private static double shakeAt = -10, tugAt = -10;
    private static float shake, tug;

    /** {@code delay} en segundos: lo que tarda la onda en llegar a la cámara. */
    public static void shake(float degrees, double delay) {
        double at = PostFx.clock() + delay;
        if (level(at, shakeAt) * shake > degrees) return;
        shake = Math.min(MAX_SHAKE, degrees);
        shakeAt = at;
    }

    /** Tirón hacia un lado (signo) y vuelta. */
    public static void tug(float degrees) {
        tug = Mth.clamp(degrees, -MAX_TUG, MAX_TUG);
        tugAt = PostFx.clock();
    }

    private static float level(double now, double from) {
        float t = (float) (now - from);
        if (t < 0f || t > ATTACK + DECAY) return 0f;
        return t < ATTACK ? t / ATTACK : 1f - (t - ATTACK) / DECAY;
    }

    @SubscribeEvent
    public static void onAngles(ViewportEvent.ComputeCameraAngles e) {
        double now = PostFx.clock();
        float s = level(now, shakeAt) * shake, g = level(now, tugAt) * tug;
        if (s == 0f && g == 0f) return;
        float k = Minecraft.getInstance().options.screenEffectScale().get().floatValue();
        float t = (float) (now * 60.0 % 1000.0);
        e.setPitch(e.getPitch() + k * (s * Mth.sin(t * 1.31f) + Math.abs(g) * 0.35f));
        e.setYaw(e.getYaw() + k * (s * 0.6f * Mth.sin(t * 0.97f + 1f) + g));
        e.setRoll(e.getRoll() + k * (s * 0.5f * Mth.sin(t * 1.13f + 2f) - g * 0.5f));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { shakeAt = tugAt = -10; }
}
