package com.hmc.zenkai.util;

import com.hmc.zenkai.Zenkai;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Reloj del SERVIDOR para los minijuegos de precisión (choque de haces y zafarse de un agarre), en unidades de 50 ms: a
 * 20 TPS coincide con los ticks de juego, y con el servidor lento sigue corriendo a tiempo real.
 *
 * Por qué no {@code getGameTime()}: el cliente lo adelanta a 20 por segundo y el servidor se lo pisa cada 20 ticks SUYOS.
 * A 15 TPS eso son saltos atrás de casi 7 ticks: la aguja retrocedía hasta 740 puntos y se puntuaba otra cosa que la vista.
 * Con tiempo real en los dos lados (el cliente usa MinigameClientClock) no hay nada que corregir: solo viajan duraciones
 * («empieza dentro de X», «llevaba Y»), nunca instantes absolutos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MinigameClock {
    private MinigameClock() {}

    /** Nanosegundos por unidad (50 ms, un tick a 20 TPS). */
    public static final double NANOS = 50_000_000.0;
    /** Un mundo de un jugador se PAUSA y su servidor deja de dar ticks: un hueco mayor que esto no cuenta. En un servidor
     *  dedicado no hay pausa y un hueco es un tirón de verdad, que el cliente sí ha vivido. */
    private static final double PAUSE_GAP = 10.0;

    private static double elapsed;
    private static long last = System.nanoTime();
    private static boolean canPause = true;

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Pre e) {
        canPause = !e.getServer().isDedicatedServer();
        long n = System.nanoTime();
        elapsed += gap(n);
        last = n;
    }

    /** Instante actual. Solo sirve para restar dos lecturas del servidor. */
    public static double now() { return elapsed + gap(System.nanoTime()); }

    /** SOLO GAMETESTS: adelanta el reloj (allí los ticks corren mucho más deprisa que el tiempo real). */
    public static void skip(double units) { elapsed += units; }

    private static double gap(long n) {
        double d = Math.max(0.0, (n - last) / NANOS);
        return canPause ? Math.min(PAUSE_GAP, d) : d;
    }

    /**
     * Cuánto por detrás del servidor puede ir la barra que ve este jugador: su ping real (con tope) más lo que su pulsación
     * espera hasta que el servidor la atiende, que con el servidor lento es un tick más largo.
     */
    public static double grace(ServerPlayer sp, double cap) {
        double tick = Math.max(1.0, sp.server.getCurrentSmoothedTickTime() / 50.0);
        return Math.min(cap, sp.connection.latency() / 50.0 + 1.0) + tick;
    }

    /** El tiempo de barra que reporta el cliente, recortado a lo que su conexión justifica: nunca del futuro. */
    public static double accept(double reported, double serverElapsed, double grace) {
        if (!Double.isFinite(reported)) return serverElapsed;
        return Math.max(0.0, Math.max(serverElapsed - grace, Math.min(serverElapsed, reported)));
    }
}
