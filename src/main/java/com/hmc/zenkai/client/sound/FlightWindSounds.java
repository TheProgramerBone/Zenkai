package com.hmc.zenkai.client.sound;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.ClientFlyAnimState;
import com.hmc.zenkai.client.fly.FlightMotor;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Viento del vuelo (P2.5 del plan de auditorías, 2026-11-26): un bucle por jugador que vuela con el acelerador abierto,
 * con VOLUMEN y TONO según el acelerador (se oye acelerar y frenar). El propio usa el de FlightMotor; los demás, el que
 * sincroniza el servidor en tramos de 0,1 (ClientFlyAnimState). Mismo patrón de mapa por jugador que ZenkaiPlayerSounds
 * (sin él se apilarían bucles). Al aterrizar, cortar el acelerador o morir, PlayerLoopSound lo funde y lo para.
 * El evento flight_wind apunta de relleno al bucle del élitro de vanilla (sounds.json), como los demás sonidos de vuelo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class FlightWindSounds {
    private FlightWindSounds() {}

    private static final double MIN_THROTTLE = 0.05;
    private static final Map<Integer, PlayerLoopSound> LOOPS = new HashMap<>();

    /** Acelerador de un jugador visto desde este cliente (0 si no vuela). */
    public static double throttleOf(AbstractClientPlayer p) {
        Minecraft mc = Minecraft.getInstance();
        if (p == mc.player) return p.getAbilities().flying ? FlightMotor.throttle() : 0.0;
        var rs = ClientFlyAnimState.get(p.getId());
        return rs != null && rs.flying() ? rs.throttle() : 0.0;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            for (PlayerLoopSound s : LOOPS.values()) mc.getSoundManager().stop(s);
            LOOPS.clear();
            return;
        }
        LOOPS.values().removeIf(PlayerLoopSound::isStopped);
        for (AbstractClientPlayer p : mc.level.players()) {
            double t = throttleOf(p);
            PlayerLoopSound loop = LOOPS.get(p.getId());
            if (loop == null) {
                if (t < MIN_THROTTLE) continue;
                loop = new PlayerLoopSound(ModSounds.FLIGHT_WIND.get(), p, q -> throttleOf(q) >= MIN_THROTTLE, 0.1f);
                LOOPS.put(p.getId(), loop);
                mc.getSoundManager().play(loop);
            }
            loop.setTarget((float) (0.15 + 0.6 * t), (float) (0.6 + 0.9 * t));
        }
    }
}
