package com.hmc.zenkai.feature.capsule;

import com.hmc.zenkai.config.ServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Cápsula que se materializa por capas (P6.6): calendario del escaneo de luz que sube mientras aparece la estructura.
 * SOLO presentación: el pegado del servidor ({@link CapsuleRelease}) no cambia en nada; esta clase calcula, con los mismos
 * datos que va a pegar, cuándo puede revelar el cliente cada capa sin adelantarse a los bloques reales.
 *
 * POR QUÉ ESTE CÁLCULO: {@code CapsuleScan} recorre Y por fuera, así que {@link CapsuleData#pos} va de abajo arriba (girar
 * no cambia Y ni el orden) y el pegado coloca {@code capsules.paste_blocks_per_tick} por tick en ese orden. La capa
 * relativa y termina de llegar en el tick {@code último índice de y / porTick}. Sus bloques aparecen mientras el plano la
 * cruza, del centro hacia fuera por anillos ({@link Plan#blockTick}, de {@link Plan#layerStart} a {@link Plan#revealTick}):
 * la duración se estira lo justo para que ni el primero de una capa aparezca antes de que llegue entera (más
 * {@link #ARRIVAL_MARGIN} ticks de red: el bloque se envía en el tick siguiente al pegado). Así una casa de cobre (un tick
 * de pegado) dura lo mismo que siempre y una netherita llena (24 ticks de pegado) no se adelanta.
 *
 * El cliente que no llegue a tiempo (lag del servidor o de red) no se rompe: lo que llega tarde aparece en cuanto llega,
 * porque su capa ya está revelada (ver {@code CapsuleRevealClient}).
 */
public final class CapsuleReveal {
    private CapsuleReveal() {}

    /** Ticks con el plano en la capa de abajo antes de revelar la primera (el «¡puf!» de la nube va a la vez). */
    public static final int LEAD_TICKS = 4;
    /** Ritmo de lectura cuando el pegado no obliga a ir más despacio (2026-11-29: el usuario lo vio lento y trabado con 3). */
    public static final int TICKS_PER_LAYER = 2;
    /** Duración mínima y máxima «de diseño» (antes de estirar por la llegada de los bloques). */
    public static final int MIN_TICKS = 16, MAX_TICKS = 40;
    /** Tope absoluto: con un {@code paste_blocks_per_tick} diminuto, mejor que lo último aparezca al llegar que 10 s de escaneo. */
    public static final int HARD_MAX_TICKS = 200;
    /** Ticks de margen entre que el servidor coloca un bloque y el cliente lo recibe. */
    public static final int ARRIVAL_MARGIN = 2;

    /**
     * @param yFrom    primera capa relativa (0..lado−1) con algún bloque
     * @param yTo      última capa relativa con algún bloque
     * @param delay    ticks hasta que empieza a subir
     * @param duration ticks que tarda en recorrer de yFrom a yTo + 1
     */
    public record Plan(int yFrom, int yTo, int delay, int duration) {
        public int layers() { return yTo - yFrom + 1; }

        /** Tick (contado desde el arranque) en que el plano deja atrás la capa relativa {@code y}: queda revelada entera. */
        public double revealTick(int y) {
            return delay + duration * (double) (y + 1 - yFrom) / layers();
        }

        /** Tick en que el plano llega a la capa {@code y} y empiezan a aparecer sus bloques (del centro hacia fuera). */
        public double layerStart(int y) {
            return delay + duration * (double) (y - yFrom) / layers();
        }

        /**
         * Tick en que aparece un bloque de la capa {@code y}: dentro del paso del plano por esa capa, según su anillo
         * ({@link #ring}: 0 en el centro de la zona, 1 en el borde). Así la capa crece en vez de surgir de golpe.
         */
        public double blockTick(int y, double ring) {
            double a = layerStart(y), b = revealTick(y);
            return a + (b - a) * Math.max(0.0, Math.min(1.0, ring));
        }

        /** Altura del plano en capas relativas (yFrom..yTo + 1) en el tick {@code t} desde el arranque. */
        public double planeAt(double t) {
            double k = Math.max(0.0, Math.min(1.0, (t - delay) / duration));
            return yFrom + k * layers();
        }

        public int totalTicks() { return delay + duration; }
    }

    /**
     * Calendario para unas posiciones en el ORDEN DE PEGADO ({@link CapsuleData#pos}). null si no hay bloques (una cápsula
     * con solo mobs: no hay nada que escanear).
     */
    @Nullable
    public static Plan plan(int[] pos, int perTick) {
        if (pos.length == 0) return null;
        perTick = Math.max(1, perTick);
        int[] last = new int[64];
        java.util.Arrays.fill(last, -1);
        int yFrom = 63, yTo = 0;
        for (int i = 0; i < pos.length; i++) {
            int y = CapsuleZone.unpackY(pos[i]);
            last[y] = i;
            yFrom = Math.min(yFrom, y);
            yTo = Math.max(yTo, y);
        }
        int layers = yTo - yFrom + 1;
        int duration = Math.max(MIN_TICKS, Math.min(MAX_TICKS, layers * TICKS_PER_LAYER));
        // Un bloque puede aparecer desde que el plano llega a su capa (layerStart), así que es ESE instante el que no puede
        // adelantarse a la llegada de la capa entera. La primera capa empieza en el retraso: se alarga si hace falta.
        int delay = Math.max(LEAD_TICKS, last[yFrom] / perTick + ARRIVAL_MARGIN);
        for (int y = yFrom + 1; y <= yTo; y++) {
            if (last[y] < 0) continue;
            int arrival = last[y] / perTick + ARRIVAL_MARGIN;
            // layerStart(y) = delay + duration · (y − yFrom) / layers ≥ arrival
            int need = (int) Math.ceil((arrival - delay) * (double) layers / (y - yFrom));
            duration = Math.max(duration, need);
        }
        return new Plan(yFrom, yTo, delay, Math.min(HARD_MAX_TICKS, duration));
    }

    /**
     * Anillo de una celda (x, z relativas a la zona de lado {@code side}): distancia de Chebyshev al centro normalizada,
     * 0 en el centro y 1 en el borde. Anillos CUADRADOS: encajan con la rejilla de bloques y el pixel art.
     */
    public static double ring(int x, int z, int side) {
        double c = (side - 1) / 2.0;
        return c <= 0 ? 0.0 : Math.max(Math.abs(x - c), Math.abs(z - c)) / c;
    }

    /** Rango de la cápsula por su radio (el packet lleva el color del metal); el primero si la config tiene radios repetidos. */
    static CapsuleTier tierFor(int radius) {
        for (CapsuleTier t : CapsuleTier.values()) if (t.radius() == radius) return t;
        CapsuleTier best = CapsuleTier.COPPER;
        for (CapsuleTier t : CapsuleTier.values()) {
            if (Math.abs(t.radius() - radius) < Math.abs(best.radius() - radius)) best = t;
        }
        return best;
    }

    /**
     * Arranca el escaneo en cada jugador que sigue el chunk del centro de la zona (decisión del usuario 2026-11-29: lo ve
     * igual cualquiera que esté cerca). Se manda ANTES del primer lote del pegado (este corre en el ServerTickEvent.Post
     * y sus bloques salen en el tick siguiente), y por la misma conexión, así que el cliente ya sabe que debe retenerlos.
     * Quien empiece a seguir el chunk después recibe el chunk entero con la casa ya puesta.
     */
    static void send(ServerLevel level, BlockPos min, CapsuleData data) {
        Plan plan = plan(data.pos, ServerConfig.capsulePasteBlocksPerTick());
        if (plan == null) return;
        int side = CapsuleZone.side(data.radius);
        BlockPos center = min.offset(side / 2, 0, side / 2);
        PacketDistributor.sendToPlayersTrackingChunk(level, new ChunkPos(center),
                new CapsuleRevealPayload(min, side, plan.yFrom(), plan.yTo(), plan.delay(), plan.duration(),
                        tierFor(data.radius).ordinal()));
    }
}
