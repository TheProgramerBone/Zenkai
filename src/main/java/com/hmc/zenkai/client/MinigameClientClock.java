package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.util.MinigameClock;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Lado cliente de {@link MinigameClock}: tiempo real en unidades de 50 ms, parado mientras el juego está en pausa. Guarda
 * además el instante de la última pulsación: los clics se atienden al empezar el tick siguiente, hasta 50 ms después, y en
 * la velocidad rápida eso son 200 puntos de barra que el jugador no había visto pasar.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MinigameClientClock {
    private MinigameClientClock() {}

    private static double elapsed;
    private static long last = System.nanoTime();
    private static double lastInput = -100;

    public static double now() {
        long n = System.nanoTime();
        if (!Minecraft.getInstance().isPaused()) elapsed += Math.max(0.0, (n - last) / MinigameClock.NANOS);
        last = n;
        return elapsed;
    }

    /** Cuándo se apretó de verdad el botón que este tick está atendiendo. */
    public static double pressInstant() {
        double t = now();
        return t - lastInput <= 2.0 ? lastInput : t;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onTick(ClientTickEvent.Pre e) { now(); }   // que la pausa no se cuente de golpe al volver

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onMouse(InputEvent.MouseButton.Pre e) { if (e.getAction() == 1) lastInput = now(); }

    @SubscribeEvent
    public static void onKey(InputEvent.Key e) { if (e.getAction() == 1) lastInput = now(); }
}
