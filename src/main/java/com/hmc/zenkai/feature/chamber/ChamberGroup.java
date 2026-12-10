package com.hmc.zenkai.feature.chamber;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Una cámara formada: prisma de {@code width}×{@code width} de base y {@code height} de alto con esquina mínima en
 * {@code origin}, frente hacia {@code facing}. Vive en memoria (servidor) y la comparten todas sus piezas; no se guarda:
 * al cargar se vuelve a formar (ver {@link ChamberFormation}). {@code members.get(0)} es el guía.
 */
public final class ChamberGroup {

    private final List<ChamberPiece> members;
    private final BlockPos origin;
    private final int width, height;
    private final Direction facing;
    private boolean valid = true;

    ChamberGroup(List<ChamberPiece> members, BlockPos origin, int width, int height, Direction facing) {
        this.members = List.copyOf(members);
        this.origin = origin.immutable();
        this.width = width;
        this.height = height;
        this.facing = facing;
    }

    public ChamberPiece leader() { return members.get(0); }
    public List<ChamberPiece> members() { return members; }
    public int size() { return members.size(); }
    public BlockPos origin() { return origin; }
    public int width() { return width; }
    public int height() { return height; }
    public Direction facing() { return facing; }
    public boolean valid() { return valid; }
    void invalidate() { valid = false; }

    public int indexOf(ChamberPiece p) { return members.indexOf(p); }

    /** ¿La posición es una pieza de esta cámara? */
    public boolean contains(BlockPos p) {
        int dx = p.getX() - origin.getX(), dy = p.getY() - origin.getY(), dz = p.getZ() - origin.getZ();
        return dx >= 0 && dx < width && dz >= 0 && dz < width && dy >= 0 && dy < height;
    }

    /** Volumen entero de la cámara. */
    public AABB box() {
        return new AABB(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + width, origin.getY() + height, origin.getZ() + width);
    }

    /** ¿El centro de los pies de la entidad está dentro del volumen de la cámara? (0,1 de margen bajo el suelo). */
    public boolean isInside(Entity e) {
        AABB b = box();
        return e.getX() >= b.minX && e.getX() <= b.maxX && e.getZ() >= b.minZ && e.getZ() <= b.maxZ
                && e.getY() >= b.minY - 0.1 && e.getY() < b.maxY;
    }

    /**
     * Columna de la fila delantera más centrada (la puerta es el frente entero): adonde el cebo llama a los animales.
     * Los ocupantes se sientan cada uno en la suya ({@link #columnsRearFirst}).
     */
    public BlockPos frontColumn() {
        int mid = (width - 1) / 2;
        return switch (facing) {
            case NORTH -> origin.offset(mid, 0, 0);
            case SOUTH -> origin.offset(mid, 0, width - 1);
            case WEST -> origin.offset(0, 0, mid);
            default -> origin.offset(width - 1, 0, mid);   // EAST
        };
    }

    /**
     * Columnas de la base (posición del suelo) de la del FONDO a la de la puerta: los ocupantes avanzan hasta la columna
     * libre más al fondo (decisión del usuario 2026-12-09). Dentro de una misma fila, la más centrada primero y después
     * de izquierda a derecha, para que el orden sea siempre el mismo.
     */
    public List<BlockPos> columnsRearFirst() {
        List<BlockPos> out = new java.util.ArrayList<>();
        for (int x = 0; x < width; x++) for (int z = 0; z < width; z++) out.add(origin.offset(x, 0, z));
        double mid = (width - 1) / 2.0;
        out.sort(java.util.Comparator
                .comparingInt((BlockPos p) -> depth(p))
                .reversed()
                .thenComparingDouble(p -> Math.abs(lateral(p) - mid))
                .thenComparingInt(this::lateral));
        return out;
    }

    /**
     * Casilla del plano de esta columna, como la ve quien está en la puerta mirando hacia dentro: fila 0 = la de la puerta,
     * y dentro de la fila de izquierda a derecha. Índice = fila * ancho + columna.
     */
    public int planCell(BlockPos column) {
        int row = depth(column), col = lateral(column);
        // Mirando hacia dentro desde la puerta, el lado «derecho» cae del lado +lateral solo con frente SUR u OESTE.
        if (facing == Direction.NORTH || facing == Direction.EAST) col = width - 1 - col;
        return row * width + col;
    }

    /** 0 = fila de la puerta, width-1 = fila del fondo. */
    private int depth(BlockPos p) {
        int dx = p.getX() - origin.getX(), dz = p.getZ() - origin.getZ();
        return switch (facing) {
            case NORTH -> dz;
            case SOUTH -> width - 1 - dz;
            case WEST -> dx;
            default -> width - 1 - dx;   // EAST
        };
    }

    /** Posición a lo ancho de la fila, de 0 a width-1. */
    private int lateral(BlockPos p) {
        return facing.getAxis() == Direction.Axis.Z ? p.getX() - origin.getX() : p.getZ() - origin.getZ();
    }

    /** Columna de la base que pisa la entidad (por el centro de sus pies), o null si está fuera. */
    @org.jetbrains.annotations.Nullable
    public BlockPos columnOf(Entity e) {
        if (!isInside(e)) return null;
        int x = Math.min(origin.getX() + width - 1, (int) Math.floor(e.getX()));
        int z = Math.min(origin.getZ() + width - 1, (int) Math.floor(e.getZ()));
        return new BlockPos(x, origin.getY(), z);
    }

    /** Asiento (centro del suelo) de una columna de la cámara. */
    public static Vec3 seatOf(BlockPos column) {
        return new Vec3(column.getX() + 0.5, column.getY(), column.getZ() + 0.5);
    }

    // ── Ocupantes grandes (pieza 4 del plan de cámaras multibloque) ──────────
    // Decisión del usuario (2026-12-09, pendientes-0.7.0.md §3.8): una forma o mob grande ocupa las columnas que pisa si
    // su caja cabe en un hueco libre; un 3x3x4 = un Oozaru o 9 personas, o mezcla. El ritmo de carga/curación sigue
    // siendo por ocupante (no por columna): uno grande no carga más que uno pequeño.

    /** Tolerancia del ancho: una caja de 1,05 sigue siendo de una columna (el ocupante no choca con las paredes). */
    private static final double FOOTPRINT_SLACK = 0.1;

    /** Lado del cuadrado de columnas que ocupa la entidad: su ancho redondeado hacia arriba (jugador, vaca: 1; caballo: 2). */
    public static int footprint(Entity e) {
        return Math.max(1, (int) Math.ceil(e.getBbWidth() - FOOTPRINT_SLACK));
    }

    /**
     * ¿Cabe la entidad en esta cámara, vacía? Ancho en columnas y alto en bloques (el alto entero de la cámara: un zombi
     * de 1,95 cabe en la de 2, como siempre; un enderman de 2,9 pide 3).
     */
    public boolean fits(Entity e) {
        return footprint(e) <= width && e.getBbHeight() <= height + 0.01;
    }

    /**
     * El cuadrado libre de {@code n}x{@code n} columnas más al FONDO, o null si no hay ninguno. Mismo orden que
     * {@link #columnsRearFirst} (con n = 1 da exactamente esa lista): primero el más al fondo, después el más centrado y
     * por último de izquierda a derecha, para que el reparto sea siempre el mismo.
     */
    @org.jetbrains.annotations.Nullable
    public List<BlockPos> freeSquare(int n, java.util.function.Predicate<BlockPos> taken) {
        if (n < 1 || n > width) return null;
        double mid = (width - 1) / 2.0;
        List<BlockPos> best = null;
        double bestDepth = 0, bestCenter = 0;
        int bestLateral = 0;
        for (int x0 = 0; x0 + n <= width; x0++) for (int z0 = 0; z0 + n <= width; z0++) {
            List<BlockPos> sq = new java.util.ArrayList<>(n * n);
            boolean free = true;
            double depth = 0, lat = 0;
            int minLat = Integer.MAX_VALUE;
            for (int dx = 0; dx < n && free; dx++) for (int dz = 0; dz < n; dz++) {
                BlockPos c = origin.offset(x0 + dx, 0, z0 + dz);
                if (taken.test(c)) { free = false; break; }
                sq.add(c);
                depth += depth(c);
                lat += lateral(c);
                minLat = Math.min(minLat, lateral(c));
            }
            if (!free) continue;
            depth /= sq.size();
            double center = Math.abs(lat / sq.size() - mid);
            boolean better = best == null || depth > bestDepth + 1e-9
                    || (Math.abs(depth - bestDepth) < 1e-9 && (center < bestCenter - 1e-9
                    || (Math.abs(center - bestCenter) < 1e-9 && minLat < bestLateral)));
            if (better) { best = sq; bestDepth = depth; bestCenter = center; bestLateral = minLat; }
        }
        return best;
    }

    /** Asiento (centro del suelo) de un grupo de columnas: el centro del cuadrado que ocupa. */
    public static Vec3 seatOf(List<BlockPos> columns) {
        double x = 0, z = 0;
        for (BlockPos c : columns) { x += c.getX() + 0.5; z += c.getZ() + 0.5; }
        BlockPos any = columns.get(0);
        return new Vec3(x / columns.size(), any.getY(), z / columns.size());
    }

    /** Centro del techo, para humo y avisos. */
    public Vec3 topCenter() {
        return new Vec3(origin.getX() + width / 2.0, origin.getY() + height, origin.getZ() + width / 2.0);
    }

    /** Centro del volumen. */
    public Vec3 center() {
        return new Vec3(origin.getX() + width / 2.0, origin.getY() + height / 2.0, origin.getZ() + width / 2.0);
    }

    /**
     * Parte {@code index} de {@code count} de una cantidad: el reparto entero y determinista de la regla de las partes.
     * Las primeras {@code total % count} piezas se llevan una unidad más, así la suma de las partes es siempre el total.
     */
    public static int share(int total, int count, int index) {
        if (count <= 0 || total <= 0) return 0;
        int base = total / count, rest = total % count;
        return base + (index < rest ? 1 : 0);
    }
}
