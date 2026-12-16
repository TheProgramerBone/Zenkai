package com.hmc.zenkai.client.world.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.namekweather.NamekWeather;
import com.hmc.zenkai.registry.ModDimensions;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Lo que el cliente sabe del clima de Namek. La lluvia y el trueno están en el nivel (avisos de vanilla); aquí vive la
 * intensidad de la gran tormenta, que entra y sale en {@link #BLEND_TICKS} para que el cielo no cambie de golpe.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class NamekWeatherClient {
    private NamekWeatherClient() {}

    private static final int BLEND_TICKS = 100;

    private static NamekWeather.State state = NamekWeather.State.CLEAR;
    private static float great;
    private static float oGreat;

    public static void accept(NamekWeather.State s) { state = s; }

    public static boolean inNamek() {
        var level = Minecraft.getInstance().level;
        return level != null && level.dimension() == ModDimensions.NAMEK_LEVEL;
    }

    /** 0 = sin gran tormenta, 1 = en plena. Siempre 0 fuera de Namek. */
    public static float great(float partialTick) {
        return inNamek() ? Mth.lerp(partialTick, oGreat, great) : 0F;
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        if (Minecraft.getInstance().isPaused()) return;
        oGreat = great;
        float target = state == NamekWeather.State.GREAT_STORM ? 1F : 0F;
        float step = 1F / BLEND_TICKS;
        great = great < target ? Math.min(target, great + step) : Math.max(target, great - step);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) {
        state = NamekWeather.State.CLEAR;
        great = oGreat = 0F;
    }

    /** La niebla (y con ella el horizonte) se oscurece hacia el verde en la gran tormenta. */
    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor e) {
        float g = great((float) e.getPartialTick());
        if (g <= 0F) return;
        e.setRed(e.getRed() * Mth.lerp(g, 1F, 0.42F));
        e.setGreen(e.getGreen() * Mth.lerp(g, 1F, 0.58F));
        e.setBlue(e.getBlue() * Mth.lerp(g, 1F, 0.48F));
    }
}
