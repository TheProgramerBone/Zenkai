package com.hmc.zenkai.feature.namekweather;

import com.hmc.zenkai.Zenkai;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Manda el clima de Namek a quien llega a la dimensión por cualquier vía (conexión, viaje o reaparición). */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekWeatherEvents {
    private NamekWeatherEvents() {}

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) { send(e.getEntity()); }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent e) { send(e.getEntity()); }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) { send(e.getEntity()); }

    private static void send(Player player) {
        if (player instanceof ServerPlayer sp && NamekWeather.owns(sp.serverLevel())) {
            PacketDistributor.sendToPlayer(sp, new NamekWeatherPacket(NamekWeather.get(sp.serverLevel()).state()));
        }
    }
}
