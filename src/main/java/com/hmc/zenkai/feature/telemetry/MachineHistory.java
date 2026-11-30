package com.hmc.zenkai.feature.telemetry;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Historia de producción o consumo de una máquina para la gráfica de su pantalla (P6.4): un anillo de {@link #SAMPLES}
 * muestras de un segundo por canal (el generador y la gravedad usan uno; la cámara de contención dos: mB de Ki y FE).
 *
 * VIVE EN EL BLOCK ENTITY DEL SERVIDOR, no en la pantalla: así reabrirla enseña la misma gráfica (el fallo del plan era
 * «la gráfica salta al reabrir»). NO va a NBT a propósito: tras recargar el chunk la máquina no estuvo trabajando, y una
 * gráfica vacía es la verdad; guardar la vieja enseñaría como «últimos 100 s» algo de hace horas.
 *
 * Coste: una suma por tick y canal, y un hueco del anillo por segundo. Cada canal mide lo REAL de ese tick (lo que el
 * generador metió en el búfer, lo que la consola gastó, los mB que entraron al tanque), no la cifra nominal: con el búfer
 * lleno o sin energía la gráfica cae aunque la máquina «quiera» trabajar.
 */
public final class MachineHistory {

    /** Muestras por canal: 1 px por muestra en una gráfica de 100 px de ancho (100 s de ventana). */
    public static final int SAMPLES = 100;
    /** Ticks por muestra. */
    public static final int PERIOD = 20;

    /** Cómo se resume un segundo: media por tick (FE/t) o suma del segundo (mB/s). */
    public enum Mode { PER_TICK, PER_SECOND }

    private final Mode[] modes;
    private final int[][] ring;
    private final long[] acc;
    /** Hueco donde va la PRÓXIMA muestra (o sea, la más vieja). */
    private int head;
    private int ticks;
    /** Sube con cada muestra: el menú solo manda la gráfica cuando cambia. */
    private int version;

    public MachineHistory(Mode... modes) {
        if (modes.length == 0) throw new IllegalArgumentException("al menos un canal");
        this.modes = modes.clone();
        this.ring = new int[modes.length][SAMPLES];
        this.acc = new long[modes.length];
    }

    public int channels() { return modes.length; }
    public int version() { return version; }

    /** Suma lo de este tick a un canal. Lo negativo no cuenta (una gráfica de producción no baja de 0). */
    public void add(int channel, long amount) {
        if (amount > 0) acc[channel] += amount;
    }

    /** Un tick de servidor: cada {@link #PERIOD} cierra la muestra. Llamarlo SIEMPRE, también parada (cuenta los ceros). */
    public void tick() {
        if (++ticks < PERIOD) return;
        for (int c = 0; c < modes.length; c++) {
            long v = modes[c] == Mode.PER_TICK ? Math.round(acc[c] / (double) ticks) : acc[c] * PERIOD / ticks;
            ring[c][head] = (int) Math.min(Integer.MAX_VALUE, v);
            acc[c] = 0;
        }
        ticks = 0;
        head = (head + 1) % SAMPLES;
        version++;
    }

    /** Copia del canal de la más vieja a la más nueva (la última es el segundo que acaba de cerrarse). */
    public int[] snapshot(int channel) {
        int[] out = new int[SAMPLES];
        for (int i = 0; i < SAMPLES; i++) out[i] = ring[channel][(head + i) % SAMPLES];
        return out;
    }

    /** La última muestra cerrada de un canal. */
    public int latest(int channel) {
        return ring[channel][(head + SAMPLES - 1) % SAMPLES];
    }

    /**
     * Tope del eje: el máximo redondeado hacia arriba a 1, 2 o 5 × 10^n, nunca por debajo de {@code floor} (una máquina
     * parada no enseña una escala de «1 FE/t»). Común para que el cliente y los gametests usen la misma regla.
     */
    public static int niceScale(int max, int floor) {
        long v = Math.max(1, Math.max(max, floor));
        long e = 1;
        while (e * 10 <= v) e *= 10;
        for (long m : new long[]{1, 2, 5, 10}) {
            if (m * e >= v) return (int) Math.min(Integer.MAX_VALUE, m * e);
        }
        return Integer.MAX_VALUE;
    }

    /** Altura en píxeles de una muestra en una gráfica de {@code h} px con tope {@code scale}: un valor > 0 se ve (1 px mínimo). */
    public static int barHeight(int value, int scale, int h) {
        if (value <= 0 || scale <= 0) return 0;
        return (int) Math.max(1, Math.min(h, Math.round(value / (double) scale * h)));
    }

    // ── Envío al jugador que tiene la pantalla abierta ───────────────────────

    /**
     * Lo lleva cada menú del SERVIDOR (null en el cliente). En {@code broadcastChanges} manda la gráfica entera a su
     * jugador al abrir y cada vez que se cierra una muestra: 100 enteros por canal y segundo, solo mientras la pantalla
     * está abierta. Mandarla entera y no la muestra nueva hace imposible que el cliente se desfase.
     */
    public static final class Sender {
        private final MachineHistory history;
        private final ServerPlayer player;
        private int sent = Integer.MIN_VALUE;

        public Sender(MachineHistory history, ServerPlayer player) {
            this.history = history;
            this.player = player;
        }

        public void broadcast(int containerId) {
            if (history.version == sent) return;
            sent = history.version;
            int[][] series = new int[history.channels()][];
            for (int c = 0; c < series.length; c++) series[c] = history.snapshot(c);
            PacketDistributor.sendToPlayer(player, new MachineHistoryPacket(containerId, series));
        }
    }

    /** Lo implementa cada menú con gráfica: el packet le entrega las series en el cliente. */
    public interface Viewer {
        void acceptHistory(int[][] series);
    }
}
