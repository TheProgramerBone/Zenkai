package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.content.block.AjisaRootBlock;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.GrowingPlantHeadBlock;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.IntBinaryOperator;
import java.util.function.Predicate;

/**
 * La cueva de raíces de ajisa: viste los huecos que ya hay, los naturales y las salas que talla {@link NamekRootHall}. En los
 * huecos altos, columnas de madera de raíz y raíces que cuelgan; en los túneles, arcos de raíz delgada pegados a la roca; y
 * por dentro vainas que alumbran, musgo, moho colgante y pozas. El paso central de un túnel ({@link #CLEAR_WIDTH} de ancho por
 * {@link #CLEAR_HEIGHT} de alto) queda libre.
 * <p>
 * El reparto va por CUEVA y no por chunk: en una columna de 110 bloques caben varias, y un cupo por chunk las dejaba peladas.
 * Cada chunk genera las piezas que nacen en él mirando el aire que de verdad tiene; las que se salen llegan como mucho al
 * chunk vecino, y solo ocupan aire.
 */
public final class NamekRootCave {
    private NamekRootCave() {}

    public static final int CLEAR_WIDTH = 3, CLEAR_HEIGHT = 3;
    /** Hueco desde el que hay sitio para una columna. */
    private static final int HALL = 10;
    /** Columnas de suelo que le tocan a cada pieza. */
    private static final double PER_ARCH = 26, PER_TENDRIL = 11, PER_POD = 105, PER_PILLAR = 75, PER_FRINGE = 26;
    /** Ruido desde el que hay musgo en el suelo, y en paredes y techo. Junto a una raíz se resta {@link #NEAR_ROOT}. */
    private static final double MOSS_FLOOR = 0.47, MOSS_WALL = 0.63, NEAR_ROOT = 0.14, CARPET_EDGE = 0.07;
    private static final int MIN_POOL = 6;

    /**
     * Un tramo vertical de aire: {@code floor} es la primera celda libre y {@code top} la última. {@code wet}: su suelo es agua.
     * {@code fringe}: fuera del bioma, donde solo asoma alguna raíz que anuncia la cueva.
     */
    private record Span(int x, int floor, int top, int z, boolean wet, boolean fringe) {
        int height() {
            return top - floor + 1;
        }
    }

    public static void apply(WorldGenLevel level, long seed, int minX, int minZ, IntBinaryOperator ground,
                             Predicate<BlockPos> inside) {
        apply(level, seed, minX, minZ, ground, inside, p -> false, p -> false, p -> false);
    }

    /**
     * @param fringe dónde pueden asomar raíces sueltas fuera del bioma
     * @param carved la planta de las salas talladas, que ya traen sus raíces gruesas
     * @param opens  celdas que el chunk vecino puede vaciar después: ahí no se apoya el agua
     */
    public static void apply(WorldGenLevel level, long seed, int minX, int minZ, IntBinaryOperator ground,
                             Predicate<BlockPos> inside, Predicate<BlockPos> fringe, Predicate<BlockPos> carved, Predicate<BlockPos> opens) {
        // Mezclada: con semillas parecidas, los primeros valores de Random salen casi iguales.
        Random random = new Random(mix(seed ^ (minX * 341873128712L + minZ * 132897987541L)));
        List<Span> spans = spans(level, minX, minZ, ground, inside, fringe);
        for (List<Span> cave : caves(spans, minX, minZ)) {
            List<Span> home = cave.stream().filter(s -> !s.fringe).toList();
            List<Span> edge = cave.stream().filter(Span::fringe).toList();
            for (int i = count(random, edge.size() / PER_FRINGE); i > 0; i--) tendril(level, random, pick(random, edge));
            if (home.isEmpty()) continue;

            List<Span> halls = home.stream().filter(s -> !s.wet && s.height() >= HALL && centered(s, minX, minZ)
                    && !carved.test(new BlockPos(s.x, s.floor, s.z))).toList();
            for (int i = Math.min(2, count(random, halls.size() * 2 / PER_PILLAR)); i > 0; i--) pillar(level, random, pick(random, halls));
            List<Span> roomy = home.stream().filter(s -> !s.wet && s.height() >= 5 && s.height() <= 16 && centered(s, minX, minZ)
                    && !carved.test(new BlockPos(s.x, s.floor, s.z))).toList();
            for (int i = count(random, roomy.size() * 2 / PER_ARCH); i > 0; i--) arch(level, random, pick(random, roomy));
            for (int i = count(random, home.size() / PER_TENDRIL); i > 0; i--) tendril(level, random, pick(random, home));
            List<Span> high = home.stream().filter(s -> s.height() >= CLEAR_HEIGHT + 2).toList();
            for (int i = high.isEmpty() ? 0 : count(random, home.size() / PER_POD); i > 0; i--) pods(level, random, pick(random, high));
        }
        pools(level, seed, spans, opens);
        for (Span s : spans) if (!s.fringe) dress(level, seed, s);
    }

    /** Parte entera, y la fracción como probabilidad: una cueva pequeña también puede tener su vaina. */
    private static int count(Random random, double expected) {
        return (int) expected + (random.nextDouble() < expected - (int) expected ? 1 : 0);
    }

    private static Span pick(Random random, List<Span> spans) {
        return spans.get(random.nextInt(spans.size()));
    }

    private static boolean centered(Span s, int minX, int minZ) {
        return s.x - minX >= 3 && s.x - minX <= 12 && s.z - minZ >= 3 && s.z - minZ <= 12;
    }

    /** Agrupa los tramos que se tocan de lado: cada grupo es una cueva dentro del chunk. */
    private static List<List<Span>> caves(List<Span> spans, int minX, int minZ) {
        Map<Integer, List<Span>> columns = new LinkedHashMap<>();
        for (Span s : spans) columns.computeIfAbsent((s.x - minX) << 4 | (s.z - minZ), k -> new ArrayList<>()).add(s);
        List<List<Span>> out = new ArrayList<>();
        Set<Span> seen = new HashSet<>();
        for (Span first : spans) {
            if (!seen.add(first)) continue;
            List<Span> cave = new ArrayList<>(List.of(first));
            for (int i = 0; i < cave.size(); i++) {
                Span s = cave.get(i);
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    int x = s.x - minX + d.getStepX(), z = s.z - minZ + d.getStepZ();
                    if (x < 0 || x > 15 || z < 0 || z > 15) continue;
                    for (Span o : columns.getOrDefault(x << 4 | z, List.of())) {
                        if (o.floor <= s.top && o.top >= s.floor && seen.add(o)) cave.add(o);
                    }
                }
            }
            out.add(cave);
        }
        return out;
    }

    private static List<Span> spans(WorldGenLevel level, int minX, int minZ, IntBinaryOperator ground, Predicate<BlockPos> inside,
                                    Predicate<BlockPos> fringe) {
        List<Span> out = new ArrayList<>();
        var pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x < minX + 16; x++) {
            for (int z = minZ; z < minZ + 16; z++) {
                int top = Math.min(ground.applyAsInt(x, z) - NamekCaveLife.COVER, level.getMaxBuildHeight() - 2);
                int start = Integer.MIN_VALUE;
                boolean based = false, wet = false;
                for (int y = level.getMinBuildHeight() + 4; y <= top; y++) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (state.isAir()) {
                        if (start == Integer.MIN_VALUE && based) start = y;
                        continue;
                    }
                    if (start != Integer.MIN_VALUE) {
                        BlockPos mid = new BlockPos(x, (start + y - 1) / 2, z);
                        boolean home = inside.test(mid);
                        if (home || fringe.test(mid)) out.add(new Span(x, start, y - 1, z, wet, !home));
                    }
                    start = Integer.MIN_VALUE;
                    // Sobre agua también es cueva: techo, moho y vainas. Sobre lava, no: las raíces arden.
                    wet = state.getFluidState().is(FluidTags.WATER);
                    based = wet || state.getFluidState().isEmpty();
                }
            }
        }
        return out;
    }

    // ── Columnas ─────────────────────────────────────────────────────────────

    private static void pillar(WorldGenLevel level, Random random, Span s) {
        double radius = Mth.clamp(s.height() / 6.0, 1.6, 3.6);
        Vec3 base = new Vec3(s.x + 0.5, s.floor - 0.5, s.z + 0.5);
        Vec3 head = new Vec3(s.x + 0.5 + random.nextInt(5) - 2, s.top + 1.5, s.z + 0.5 + random.nextInt(5) - 2);
        Vec3 bend = new Vec3(random.nextDouble() * 4 - 2, 0, random.nextDouble() * 4 - 2);
        // Gorda en los extremos, fina en la cintura.
        trunk(level, s, base, head, bend, radius, radius * 0.45, true);
        int legs = 3 + random.nextInt(3);
        double start = random.nextDouble() * Math.PI * 2;
        for (int i = 0; i < legs; i++) {
            double a = start + i * Math.PI * 2 / legs, reach = 4 + radius + random.nextInt(4);
            for (boolean up : new boolean[]{false, true}) {
                Vec3 from = new Vec3(s.x + 0.5, up ? s.top - 2 : s.floor + 2, s.z + 0.5);
                int y = anchor(level, (int) Math.floor(s.x + 0.5 + Math.cos(a) * reach), up ? s.top : s.floor,
                        (int) Math.floor(s.z + 0.5 + Math.sin(a) * reach), up);
                if (y == Integer.MIN_VALUE) continue;
                Vec3 to = new Vec3(s.x + 0.5 + Math.cos(a) * reach, y, s.z + 0.5 + Math.sin(a) * reach);
                trunk(level, s, from, to, new Vec3(0, up ? -1.5 : 1.2, 0), radius * 0.6, 0.6, false);
                if (!up) {
                    thin(level, List.of(to.add(0, 1, 0), to.add(Math.cos(a) * 2, 0.5, Math.sin(a) * 2),
                            to.add(Math.cos(a) * 3.5, -0.5, Math.sin(a) * 3.5)), null);
                }
            }
        }
    }

    /** La primera celda maciza cerca de {@code y} en la columna (el suelo, o el techo con {@code up}). */
    private static int anchor(WorldGenLevel level, int x, int y, int z, boolean up) {
        var pos = new BlockPos.MutableBlockPos();
        int step = up ? 1 : -1;
        for (int at = y - 4 * step; at != y + 6 * step; at += step) {
            if (!level.getBlockState(pos.set(x, at, z)).isAir()) return at;
        }
        return Integer.MIN_VALUE;
    }

    /**
     * Un tronco de bloques enteros por una curva; {@code waist} adelgaza el centro en vez de la punta. No se sale de la altura de
     * su hueco: a través de una pared fina asomaría en la cueva de arriba o de abajo.
     */
    private static void trunk(WorldGenLevel level, Span span, Vec3 from, Vec3 to, Vec3 bend, double r0, double r1, boolean waist) {
        int steps = (int) Math.ceil(from.distanceTo(to) * 2) + 2;
        for (int i = 0; i <= steps; i++) {
            double k = (double) i / steps, bulge = Math.sin(k * Math.PI);
            Vec3 p = from.lerp(to, k).add(bend.scale(bulge));
            double r = waist ? r0 + (r1 - r0) * Math.pow(bulge, 0.6) : r0 + (r1 - r0) * k;
            var axis = Math.abs(to.y - from.y) > Math.max(Math.abs(to.x - from.x), Math.abs(to.z - from.z)) ? Direction.Axis.Y
                    : Math.abs(to.x - from.x) > Math.abs(to.z - from.z) ? Direction.Axis.X : Direction.Axis.Z;
            BlockState wood = ModBlocks.AJISA_ROOTWOOD.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, axis);
            for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(p.x - r, p.y - r, p.z - r),
                    BlockPos.containing(p.x + r, p.y + r, p.z + r))) {
                if (pos.getY() < span.floor - 2 || pos.getY() > span.top + 2) continue;
                if (pos.distToCenterSqr(p.x, p.y, p.z) <= r * r && level.getBlockState(pos).isAir()) set(level, pos.immutable(), wood);
            }
        }
    }

    // ── Raíz delgada ─────────────────────────────────────────────────────────

    /** Lo que busca pared un arco. Con el origen a 3 del borde, no pasa del chunk vecino. */
    private static final int REACH = 11;

    /** Un arco pegado a la roca de un lado al otro del hueco, cruzando el techo. */
    private static void arch(WorldGenLevel level, Random random, Span s) {
        boolean alongX = random.nextBoolean();
        int mid = s.floor + s.height() / 2;
        int left = reach(level, new BlockPos(s.x, mid, s.z), alongX ? Direction.WEST : Direction.NORTH);
        int right = reach(level, new BlockPos(s.x, mid, s.z), alongX ? Direction.EAST : Direction.SOUTH);
        if (left > REACH || right > REACH || left + right + 1 < CLEAR_WIDTH + 2) return;
        if (left + right > 12) {
            // Hueco ancho: una raíz gruesa de pared a pared, por encima de la cabeza.
            if (s.height() < CLEAR_HEIGHT + 4) return;
            double y = s.top - 1.5;
            Vec3 a = alongX ? new Vec3(s.x - left - 1, y, s.z + 0.5) : new Vec3(s.x + 0.5, y, s.z - left - 1);
            Vec3 b = alongX ? new Vec3(s.x + right + 2, y, s.z + random.nextInt(7) - 2.5) : new Vec3(s.x + random.nextInt(7) - 2.5, y, s.z + right + 2);
            trunk(level, s, a, b, new Vec3(0, -Math.min(2, s.height() - CLEAR_HEIGHT - 4), 0), 1.5, 0.7, true);
            return;
        }
        double half = (left + right + 1) / 2.0, center = (alongX ? s.x : s.z) - left + half;
        double depth = (alongX ? s.z : s.x) + 0.5;
        List<Vec3> path = new ArrayList<>();
        for (int i = 0; i <= 24; i++) {
            double a = Math.PI * i / 24;
            double side = center + Math.cos(a) * (half - 0.4) + random.nextDouble() * 0.5 - 0.25;
            double y = s.floor + 0.2 + Math.sin(a) * (s.height() - 0.6);
            double off = depth + 2 * Math.cos(a) + random.nextDouble() * 0.5 - 0.25;
            path.add(alongX ? new Vec3(side, y, off) : new Vec3(off, y, side));
        }
        // El paso: nada dentro del hueco central a la altura de la cabeza.
        Predicate<BlockPos> blocked = p -> Math.abs((alongX ? p.getX() : p.getZ()) + 0.5 - center) < CLEAR_WIDTH / 2.0 + 0.1
                && p.getY() < s.floor + CLEAR_HEIGHT;
        thin(level, path, blocked.or(inTheWay(level)));
    }

    /** Una raíz baja solo vale arrimada a la roca: suelta a la altura del cuerpo cortaría el paso. */
    private static Predicate<BlockPos> inTheWay(WorldGenLevel level) {
        return p -> {
            boolean low = false;
            for (int i = 1; i <= CLEAR_HEIGHT && !low; i++) {
                BlockState below = level.getBlockState(p.below(i));
                low = below.blocksMotion() && !below.is(ModBlocks.AJISA_ROOT.get());
            }
            if (!low) return false;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockState wall = level.getBlockState(p.relative(side));
                if (wall.is(ModBlocks.NAMEKIAN_STONE.get()) || wall.is(ModBlocks.NAMEK_ROOT_MOSS.get())) return false;
            }
            return true;
        };
    }

    private static int reach(WorldGenLevel level, BlockPos from, Direction side) {
        int i = 0;
        while (i <= REACH && level.getBlockState(from.relative(side, i + 1)).isAir()) i++;
        return i;
    }

    /** Una raíz que sale del techo y se descuelga, más larga cuanto más alto es el hueco, sin bajar a la altura del paso. */
    private static void tendril(WorldGenLevel level, Random random, Span s) {
        int room = s.height() - CLEAR_HEIGHT - 1;
        if (room < 1) return;
        double drop = Math.min(Math.min(room, 16), 1 + s.height() * (0.25 + 0.4 * random.nextDouble()));
        List<Vec3> path = new ArrayList<>();
        Vec3 at = new Vec3(s.x + 0.5, s.top + 0.5, s.z + 0.5);
        path.add(at);
        // Serpentea un bloque cada pocos: recta parecía una cuerda.
        for (double down = 0; down < drop; ) {
            double step = Math.min(drop - down, 2 + random.nextInt(2));
            at = at.add(random.nextInt(3) - 1, -step, random.nextInt(3) - 1);
            down += step;
            path.add(at);
        }
        thin(level, path, inTheWay(level));
    }

    /**
     * Raíz delgada por esos puntos: celdas unidas cara con cara, solo sobre aire. Gruesa donde toca la roca, fina en una
     * punta suelta.
     */
    private static void thin(WorldGenLevel level, List<Vec3> points, Predicate<BlockPos> blocked) {
        List<BlockPos> cells = new ArrayList<>();
        cells.add(BlockPos.containing(points.getFirst()));
        for (Vec3 point : points) {
            BlockPos goal = BlockPos.containing(point);
            for (BlockPos last = cells.getLast(); !last.equals(goal); last = cells.getLast()) {
                int dx = goal.getX() - last.getX(), dy = goal.getY() - last.getY(), dz = goal.getZ() - last.getZ();
                if (Math.abs(dy) >= Math.abs(dx) && Math.abs(dy) >= Math.abs(dz)) cells.add(last.above(Integer.signum(dy)));
                else if (Math.abs(dx) >= Math.abs(dz)) cells.add(last.east(Integer.signum(dx)));
                else cells.add(last.south(Integer.signum(dz)));
            }
        }
        // Los trozos libres seguidos forman una raíz cada uno.
        List<BlockPos> run = new ArrayList<>();
        for (BlockPos cell : cells) {
            boolean free = (blocked == null || !blocked.test(cell)) && level.getBlockState(cell).isAir();
            if (free) run.add(cell);
            else {
                place(level, run);
                run.clear();
            }
        }
        place(level, run);
    }

    private static void place(WorldGenLevel level, List<BlockPos> run) {
        if (run.isEmpty()) return;
        boolean headHeld = held(level, run.getFirst()), tailHeld = held(level, run.getLast());
        if (!headHeld && !tailHeld) return;   // flotaría sin agarre
        Map<BlockPos, BlockState> states = new LinkedHashMap<>();
        for (int i = 0; i < run.size(); i++) {
            int tail = run.size() - 1 - i;
            int thickness = 1;
            if (headHeld && i < 2 || tailHeld && tail < 2) thickness = 2;
            else if (!headHeld && i < 2 || !tailHeld && tail < 2) thickness = 0;
            states.put(run.get(i), ModBlocks.AJISA_ROOT.get().defaultBlockState().setValue(AjisaRootBlock.THICKNESS, thickness));
        }
        for (int i = 1; i < run.size(); i++) join(states, run.get(i - 1), run.get(i));
        for (BlockPos end : List.of(run.getFirst(), run.getLast())) {
            for (Direction side : Direction.values()) {
                BlockPos next = end.relative(side);
                if (level.getBlockState(next).isFaceSturdy(level, next, side.getOpposite())) {
                    states.put(end, states.get(end).setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true));
                    break;
                }
            }
        }
        states.forEach((pos, state) -> set(level, pos, state));
    }

    private static void join(Map<BlockPos, BlockState> states, BlockPos a, BlockPos b) {
        Direction side = Direction.getNearest(b.getX() - a.getX(), b.getY() - a.getY(), b.getZ() - a.getZ());
        states.put(a, states.get(a).setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), true));
        states.put(b, states.get(b).setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite()), true));
    }

    private static boolean held(WorldGenLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos next = pos.relative(side);
            BlockState state = level.getBlockState(next);
            if (state.is(ModBlocks.AJISA_ROOT.get()) || state.isFaceSturdy(level, next, side.getOpposite())) return true;
        }
        return false;
    }

    // ── Vainas ───────────────────────────────────────────────────────────────

    /** Un racimo: una vaina en los túneles, tres en lo alto, cada una a su altura. Cuelgan hasta donde su luz llega al suelo. */
    private static void pods(WorldGenLevel level, Random random, Span s) {
        int count = s.height() >= HALL ? 3 : 1;
        for (int i = 0; i < count; i++) {
            int x = s.x + (i == 0 ? 0 : i == 1 ? 2 : -1), z = s.z + (i == 0 ? 0 : i == 1 ? 1 : 2);
            int ceiling = anchor(level, x, s.top, z, true);
            if (ceiling == Integer.MIN_VALUE) continue;
            int room = ceiling - 1 - (s.floor + CLEAR_HEIGHT);
            if (room < 0) continue;
            int want = s.height() >= HALL ? room - 1 - 2 * i - random.nextInt(3) : random.nextInt(2);
            int stem = Mth.clamp(want, 0, Math.min(room, 18));
            BlockPos pod = new BlockPos(x, ceiling - 1 - stem, z);
            if (!level.getBlockState(pod).isAir()) continue;
            if (stem > 0) {
                thin(level, List.of(new Vec3(x + 0.5, ceiling - 0.5, z + 0.5), new Vec3(x + 0.5, pod.getY() + 1.5, z + 0.5)), null);
            }
            BlockState state = ModBlocks.AJISA_POD.get().defaultBlockState();
            if (state.canSurvive(level, pod)) set(level, pod, state);
        }
    }

    // ── Musgo, moho, plantas y pozas ─────────────────────────────────────────

    /** Pozas de verdad: un grupo de celdas que aguanta el agua y suma al menos {@link #MIN_POOL}, no agujeros sueltos. */
    private static void pools(WorldGenLevel level, long seed, List<Span> spans, Predicate<BlockPos> opens) {
        Set<BlockPos> wanted = new HashSet<>();
        for (Span s : spans) {
            BlockPos rock = new BlockPos(s.x, s.floor - 1, s.z);
            if (!s.wet && !s.fringe && noise(seed + 5, s.x / 8.0, s.floor / 12.0, s.z / 8.0) > 0.64 && rock(level, rock)
                    && level.getBlockState(rock.above()).isAir()) wanted.add(rock);
        }
        for (boolean changed = true; changed; ) changed = wanted.removeIf(p -> !contained(level, wanted, p, opens));
        Set<BlockPos> seen = new HashSet<>();
        for (BlockPos first : List.copyOf(wanted)) {
            if (!seen.add(first)) continue;
            List<BlockPos> pool = new ArrayList<>(List.of(first));
            for (int i = 0; i < pool.size(); i++) {
                for (Direction d : Direction.Plane.HORIZONTAL) {
                    BlockPos next = pool.get(i).relative(d);
                    if (wanted.contains(next) && seen.add(next)) pool.add(next);
                }
            }
            if (pool.size() >= MIN_POOL) pool.forEach(p -> set(level, p, Blocks.WATER.defaultBlockState()));
        }
    }

    private static boolean contained(WorldGenLevel level, Set<BlockPos> pool, BlockPos pos, Predicate<BlockPos> opens) {
        for (Direction d : Direction.values()) {
            if (d == Direction.UP) continue;
            BlockPos side = pos.relative(d);
            if (d != Direction.DOWN && (pool.contains(side) || level.getBlockState(side).is(Blocks.WATER))) continue;
            if (!level.getBlockState(side).isCollisionShapeFullBlock(level, side)) return false;
            if ((side.getX() >> 4 != pos.getX() >> 4 || side.getZ() >> 4 != pos.getZ() >> 4) && opens.test(side)) return false;
        }
        return true;
    }

    /** Lo que el musgo puede cubrir. */
    private static boolean rock(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.is(ModBlocks.NAMEKIAN_STONE.get()) || state.is(ModBlocks.NAMEKIAN_DIRT.get());
    }

    private static boolean nearRoot(WorldGenLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            for (int i = 1; i <= 2; i++) {
                BlockState state = level.getBlockState(pos.relative(d, i));
                if (state.is(ModBlocks.AJISA_ROOTWOOD.get()) || state.is(ModBlocks.AJISA_ROOT.get())) return true;
            }
        }
        return false;
    }

    private static void dress(WorldGenLevel level, long seed, Span s) {
        var pos = new BlockPos.MutableBlockPos();
        for (int y = s.floor; y <= s.top; y++) {
            pos.set(s.x, y, s.z);
            if (!level.getBlockState(pos).isAir()) continue;
            boolean near = nearRoot(level, pos);
            for (Direction side : Direction.values()) {
                BlockPos at = pos.relative(side);
                double wild = noise(seed, at.getX() / 7.0, at.getY() / 5.0, at.getZ() / 7.0) + (near ? NEAR_ROOT : 0);
                if (side == Direction.DOWN) {
                    if (level.getBlockState(at).is(ModBlocks.AJISA_ROOTWOOD.get())) {
                        // Lomo de la raíz: alfombra de musgo.
                        if (wild > 0.68) carpet(level, pos);
                    } else if (rock(level, at)) {
                        if (wild >= MOSS_FLOOR) {
                            set(level, at, ModBlocks.NAMEK_ROOT_MOSS.get().defaultBlockState());
                            plant(level, seed, pos.immutable());
                        } else if (wild >= MOSS_FLOOR - CARPET_EDGE) carpet(level, pos);
                    }
                    continue;
                }
                if (!rock(level, at)) continue;
                if (wild >= MOSS_WALL) set(level, at, ModBlocks.NAMEK_ROOT_MOSS.get().defaultBlockState());
                if (side == Direction.UP && wild >= MOSS_WALL - 0.08) vine(level, seed, pos.immutable(), s);
            }
        }
    }

    private static void carpet(WorldGenLevel level, BlockPos pos) {
        if (level.getBlockState(pos).isAir()) set(level, pos.immutable(), ModBlocks.NAMEK_ROOT_MOSS_CARPET.get().defaultBlockState());
    }

    /** Cortina de moho: a jirones, más larga cuanto más alto el techo. La punta nace vieja para que no siga creciendo. */
    private static void vine(WorldGenLevel level, long seed, BlockPos top, Span s) {
        double roll = unit(mix(seed + 9 ^ top.asLong()));
        if (roll > 0.30 || !level.getBlockState(top).isAir()) return;
        int length = Math.min(1 + (int) (roll / 0.30 * Math.min(9, s.height() * 0.55)), top.getY() - s.floor - CLEAR_HEIGHT + 1);
        for (int i = 0; i < length; i++) {
            boolean tip = i == length - 1 || !level.getBlockState(top.below(i + 1)).isAir();
            set(level, top.below(i), tip ? ModBlocks.NAMEK_MOSS_VINES.get().defaultBlockState().setValue(GrowingPlantHeadBlock.AGE, 25)
                    : ModBlocks.NAMEK_MOSS_VINES_PLANT.get().defaultBlockState());
            if (tip) return;
        }
    }

    private static void plant(WorldGenLevel level, long seed, BlockPos pos) {
        if (!level.getBlockState(pos).isAir()) return;
        double roll = unit(mix(seed ^ pos.asLong()));
        Block plant = roll < 0.13 ? ModBlocks.NAMEK_SPIRAL_FERN.get() : roll < 0.24 ? ModBlocks.NAMEK_DEW_TUFT.get()
                : roll < 0.265 ? ModBlocks.NAMEK_LAMP_MUSHROOM.get() : null;
        if (plant != null) set(level, pos, plant.defaultBlockState());
    }

    private static void set(WorldGenLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    private static double noise(long seed, double x, double y, double z) {
        int ix = Mth.floor(x), iy = Mth.floor(y), iz = Mth.floor(z);
        double fx = Mth.smoothstep(x - ix), fy = Mth.smoothstep(y - iy), fz = Mth.smoothstep(z - iz);
        return Mth.lerp3(fx, fy, fz,
                corner(seed, ix, iy, iz), corner(seed, ix + 1, iy, iz), corner(seed, ix, iy + 1, iz), corner(seed, ix + 1, iy + 1, iz),
                corner(seed, ix, iy, iz + 1), corner(seed, ix + 1, iy, iz + 1), corner(seed, ix, iy + 1, iz + 1), corner(seed, ix + 1, iy + 1, iz + 1));
    }

    private static double corner(long seed, int x, int y, int z) {
        return unit(mix(seed ^ (x * 341873128712L + y * 42317861L + z * 132897987541L)));
    }

    private static double unit(long h) {
        return (h >>> 11) * 0x1.0p-53;
    }

    private static long mix(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
