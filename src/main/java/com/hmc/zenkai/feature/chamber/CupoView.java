package com.hmc.zenkai.feature.chamber;

import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * El cupo de una cámara multibloque tal como lo ve la pantalla (0.7.2): una foto en enteros que viaja en los ContainerData
 * del menú (el cliente no tiene el grupo). Orden de los datos: [0] ancho de la cámara, [1] cuántos hay de pie sin sentar y,
 * desde [2], tres por casilla del plano (estado, id de entidad lo, id de entidad hi) hasta nueve casillas (3x3 máximo).
 * El plano se ve como lo ve quien está en la puerta mirando hacia dentro: fila 0 = la de la puerta (abajo en la pantalla).
 */
public final class CupoView {
    private CupoView() {}

    public static final int FREE = 0, WAITING = 1, WORKING = 2;
    public static final int CELLS = ChamberFormation.MAX_WIDTH * ChamberFormation.MAX_WIDTH;
    public static final int SLOTS = 2 + 3 * CELLS;

    /** Quién ocupa unas columnas: esperando a que se cierre la puerta o ya trabajando, y su id de entidad. */
    public record Occupant(List<BlockPos> columns, boolean waiting, int entityId) {}

    /** La foto lista para los ContainerData. Sin grupo (pieza suelta) es una casilla de 1x1. */
    public static int[] snapshot(ChamberGroup g, BlockPos loose, int standing, List<Occupant> occupants) {
        int[] out = new int[SLOTS];
        out[0] = g == null ? 1 : g.width();
        out[1] = standing;
        for (int i = 0; i < CELLS; i++) out[2 + 3 * i + 1] = out[2 + 3 * i + 2] = 0xFFFF;   // id -1 = nadie
        for (Occupant o : occupants) {
            for (BlockPos c : o.columns()) {
                int cell = g == null ? 0 : g.planCell(c);
                if (cell < 0 || cell >= CELLS) continue;
                out[2 + 3 * cell] = o.waiting() ? WAITING : WORKING;
                out[2 + 3 * cell + 1] = o.entityId() & 0xFFFF;
                out[2 + 3 * cell + 2] = (o.entityId() >>> 16) & 0xFFFF;
            }
        }
        return out;
    }

    // ── Lado del cliente ─────────────────────────────────────────────────────

    public static int width(IntUnaryOperator get) { return Math.max(1, Math.min(ChamberFormation.MAX_WIDTH, get.applyAsInt(0))); }
    public static int standing(IntUnaryOperator get) { return get.applyAsInt(1); }
    public static int state(IntUnaryOperator get, int cell) { return get.applyAsInt(2 + 3 * cell); }
    /** Id de la entidad de esa casilla, o -1. */
    public static int entityId(IntUnaryOperator get, int cell) {
        int lo = get.applyAsInt(2 + 3 * cell + 1) & 0xFFFF, hi = get.applyAsInt(2 + 3 * cell + 2) & 0xFFFF;
        int id = lo | (hi << 16);
        return id == 0xFFFFFFFF ? -1 : id;
    }
}
