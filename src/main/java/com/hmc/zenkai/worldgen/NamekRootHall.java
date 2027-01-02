package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Las salas de la cueva de raíces: lo único que se excava bajo los bosques de ajisa. Una rejilla propone como mucho una sala por
 * celda; vale si cabe entera en el bioma y si desde ella se llega a una cueva que ya existía. Las salas vecinas se unen con
 * galerías. Una de cada seis es un «corazón»: el doble de grande, con un tronco trenzado enorme y una laguna.
 * <p>
 * Como {@link NamekGrotto} y {@link NamekNest}, la forma depende solo de la semilla y la posición: cada chunk pinta lo suyo
 * sin mirar lo que hayan puesto los vecinos. La vegetación la pone después {@link NamekRootCave}.
 */
public final class NamekRootHall {
    private NamekRootHall() {}

    /** Lado de la celda de la rejilla y celdas vecinas cuyas galerías pueden llegar a un chunk. */
    private static final int CELL = 104, NEAR = 2;
    private static final double HEART = 1.0 / 6;
    /** Roca entre la bóveda y el punto más bajo del terreno de encima: dentro siempre del bioma de cueva. */
    private static final int COVER = 31;
    private static final double MAX_SLOPE = 0.4;

    /** Laguna: centro, radio y hondura; radio 0 si la sala es seca. */
    public record Lagoon(double x, double z, double radius, double depth) {}

    /** {@code floor} es la Y del suelo más bajo y también la del agua. */
    public record Hall(int x, int floor, int z, double radius, double height, boolean heart, long seed, Lagoon lagoon) {}

    /** Tramo de galería; las Y son del último bloque de suelo. */
    public record Tube(double x1, double y1, double z1, double x2, double y2, double z2, long seed) {}

    /** Tramo de raíz gruesa. */
    public record Segment(Vec3 from, Vec3 to, double r0, double r1) {}

    /** Una sala con las galerías que nacen en ella y sus raíces. */
    public record Site(Hall hall, List<Tube> tubes, List<Segment> roots) {}

    private static final class Cache {
        final Map<Long, Optional<Hall>> halls = new ConcurrentHashMap<>();
        final Map<Long, Optional<Site>> sites = new ConcurrentHashMap<>();
        /** Salidas a cuevas naturales, calculadas al validar la sala. */
        final Map<Long, List<Tube>> exits = new ConcurrentHashMap<>();
    }

    private static final Map<RandomState, Cache> CACHES = Collections.synchronizedMap(new WeakHashMap<>());

    /** Las salas que pueden tocar el chunk de esa columna. */
    public static List<Site> near(ServerLevel level, int x, int z) {
        var source = level.getChunkSource();
        Cache cache = CACHES.computeIfAbsent(source.randomState(), k -> new Cache());
        int cx = Math.floorDiv(x, CELL), cz = Math.floorDiv(z, CELL);
        List<Site> out = new ArrayList<>();
        for (int dx = -NEAR; dx <= NEAR; dx++) {
            for (int dz = -NEAR; dz <= NEAR; dz++) {
                site(cache, source.getGenerator(), source.randomState(), level, level.getSeed(), cx + dx, cz + dz).ifPresent(out::add);
            }
        }
        return out;
    }

    private static Optional<Site> site(Cache cache, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights, long seed,
                                       int cx, int cz) {
        return cache.sites.computeIfAbsent(key(cx, cz), k -> hall(cache, gen, random, heights, seed, cx, cz).map(h -> {
            List<Tube> tubes = new ArrayList<>(cache.exits.getOrDefault(k, List.of()));
            for (int[] d : new int[][]{{1, 0}, {0, 1}}) {
                hall(cache, gen, random, heights, seed, cx + d[0], cz + d[1]).ifPresent(o -> link(gen, random, h, o, tubes));
            }
            return new Site(h, List.copyOf(tubes), roots(h));
        }));
    }

    private static Optional<Hall> hall(Cache cache, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights, long seed,
                                       int cx, int cz) {
        return cache.halls.computeIfAbsent(key(cx, cz), k -> {
            long s = mix(k ^ mix(seed + 0x5A17L));
            int x = cx * CELL + 26 + (int) (unit(mix(s + 1)) * 52), z = cz * CELL + 26 + (int) (unit(mix(s + 2)) * 52);
            // Lo barato primero: la mayor parte de Namek no es bosque.
            if (!rootBiome(gen, random, x, -20, z)) return Optional.empty();
            boolean heart = unit(mix(s + 3)) < HEART;
            double radius = heart ? 26 + 4 * unit(mix(s + 4)) : 15 + 6 * unit(mix(s + 4));
            double height = heart ? 28 + 5 * unit(mix(s + 5)) : 15 + 6 * unit(mix(s + 5));
            int lowest = Integer.MAX_VALUE;
            for (int i = 0; i < 9; i++) {
                double a = i * Math.PI / 4, d = i == 8 ? 0 : radius + 6;
                lowest = Math.min(lowest, gen.getBaseHeight(x + (int) (Math.cos(a) * d), z + (int) (Math.sin(a) * d),
                        Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
            }
            int highest = lowest - COVER - (int) Math.ceil(height), deepest = heights.getMinBuildHeight() + 18;
            if (highest < deepest) return Optional.empty();
            int floor = highest - (int) (unit(mix(s + 6)) * Math.min(34, highest - deepest));
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4, d = radius * 1.25 + 4;
                int px = x + (int) (Math.cos(a) * d), pz = z + (int) (Math.sin(a) * d);
                if (!rootBiome(gen, random, px, floor, pz) || !rootBiome(gen, random, px, floor + (int) height, pz)) return Optional.empty();
            }
            Lagoon lagoon = new Lagoon(0, 0, 0, 0);
            if (heart || unit(mix(s + 7)) < 0.55) {
                double a = unit(mix(s + 8)) * 2 * Math.PI, d = radius * (heart ? 0.22 : 0.38);
                lagoon = new Lagoon(x + Math.cos(a) * d, z + Math.sin(a) * d, radius * (heart ? 0.52 : 0.40), heart ? 5 : 3);
            }
            Hall h = new Hall(x, floor, z, radius, height, heart, s, lagoon);
            List<Tube> exits = exits(gen, random, heights, h);
            if (exits.isEmpty()) return Optional.empty();
            cache.exits.put(k, exits);
            return Optional.of(h);
        });
    }

    private static boolean rootBiome(ChunkGenerator gen, RandomState random, int x, int y, int z) {
        return gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler())
                .is(ModBiomes.NAMEK_ROOT_CAVE);
    }

    // ── Galerías ─────────────────────────────────────────────────────────────

    /** Hasta dos salidas a cuevas naturales, en rumbos distintos. */
    private static List<Tube> exits(ChunkGenerator gen, RandomState random, LevelHeightAccessor heights, Hall h) {
        List<Tube> out = new ArrayList<>();
        double start = unit(mix(h.seed + 20)) * 2 * Math.PI, first = Double.NaN;
        for (int i = 0; i < 10; i++) {
            // Saltos de tres décimos de vuelta: los rumbos seguidos quedan separados.
            double angle = start + i * 0.3 * 2 * Math.PI;
            if (!Double.isNaN(first) && Math.cos(angle - first) > 0.3) continue;
            NamekNest.Gallery g = NamekNest.probe(gen, random, heights, h.x, h.floor + 1, h.z, angle,
                    (int) h.radius + 8, (int) h.radius + 62, 9, MAX_SLOPE, h.radius);
            if (g == null || !reaches(gen, random, h, angle, g)) continue;
            path(h.x, h.z, h.radius, h.floor + 1, h.x + Math.cos(angle) * (g.length() + 3), h.z + Math.sin(angle) * (g.length() + 3), 3,
                    h.floor + 1 + g.rise(), mix(h.seed + 21 + i), out);
            if (!Double.isNaN(first)) break;
            first = angle;
        }
        return out;
    }

    /**
     * La salida no pisa la cueva inundada ni el nido (su roca sella el agua) y acaba pegada al bioma de raíces: más allá la feature
     * no corre y la galería quedaría cortada.
     */
    private static boolean reaches(ChunkGenerator gen, RandomState random, Hall h, double angle, NamekNest.Gallery g) {
        double lastRoot = 0;
        for (double s = h.radius; s <= g.length() + 16; s += 4) {
            int x = h.x + (int) (Math.cos(angle) * s), z = h.z + (int) (Math.sin(angle) * s);
            int y = h.floor + (int) (g.rise() * Math.min(1, s / g.length())) + 3;
            var biome = gen.getBiomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(y), QuartPos.fromBlock(z), random.sampler());
            if (biome.is(ModBiomes.NAMEK_FLOODED_CAVE) || biome.is(ModBiomes.NAMEK_NEST_CAVE)) return false;
            if (biome.is(ModBiomes.NAMEK_ROOT_CAVE)) lastRoot = s;
        }
        return g.length() - lastRoot <= 12;
    }

    private static void link(ChunkGenerator gen, RandomState random, Hall a, Hall b, List<Tube> out) {
        double dist = Math.hypot(b.x - a.x, b.z - a.z), free = dist - a.radius - b.radius;
        if (free < 8 || Math.abs(b.floor - a.floor) > MAX_SLOPE * free) return;
        for (double s = 0; s < dist; s += 8) {
            double k = s / dist;
            if (!rootBiome(gen, random, (int) Mth.lerp(k, a.x, b.x), (int) Mth.lerp(k, a.floor, b.floor) + 6, (int) Mth.lerp(k, a.z, b.z))) return;
        }
        path(a.x, a.z, a.radius, a.floor + 1, b.x, b.z, b.radius, b.floor + 1, mix(a.seed + 31 * b.seed), out);
    }

    /** Camino que serpentea; llano dentro de las dos salas y en rampa entre ellas. */
    private static void path(double x1, double z1, double r1, double y1, double x2, double z2, double r2, double y2, long seed, List<Tube> out) {
        double length = Math.hypot(x2 - x1, z2 - z1), nx = -(z2 - z1) / length, nz = (x2 - x1) / length, phase = unit(seed) * 6.28;
        int steps = Math.max(2, (int) Math.ceil(length / 6));
        double px = x1, py = y1, pz = z1;
        for (int i = 1; i <= steps; i++) {
            double k = (double) i / steps, s = k * length;
            double off = Math.sin(k * Math.PI) * 7 * Math.sin(s / 12 + phase);
            double y = Mth.lerp(Mth.clamp((s - r1) / Math.max(1, length - r1 - r2), 0, 1), y1, y2);
            double x = Mth.lerp(k, x1, x2) + nx * off, z = Mth.lerp(k, z1, z2) + nz * off;
            out.add(new Tube(px, py, pz, x, y, z, seed));
            px = x;
            py = y;
            pz = z;
        }
    }

    // ── Forma de la sala ─────────────────────────────────────────────────────

    /** Distancia al centro en fracción del borde, que ondula: ninguna sala es un círculo. */
    private static double rim(Hall h, double x, double z) {
        double dx = x - h.x, dz = z - h.z, a = Math.atan2(dz, dx);
        double edge = h.radius * (1 + 0.15 * Math.sin(3 * a + h.x) + 0.08 * Math.sin(5 * a + h.z))
                + 5 * (noise(h.seed + 11, x / 6, z / 6) - 0.5) + 2 * (noise(h.seed + 12, x / 2.5, z / 2.5) - 0.5);
        return Math.hypot(dx, dz) / edge;
    }

    /** Cuánto de laguna hay en la columna: menos de 1 es agua. */
    private static double shore(Hall h, double x, double z) {
        if (h.lagoon.radius <= 0) return 2;
        return Math.hypot(x - h.lagoon.x, z - h.lagoon.z) / (h.lagoon.radius + 5 * (noise(h.seed + 17, x / 5, z / 5) - 0.5));
    }

    /** Último bloque de suelo de la columna (el fondo, en la laguna). */
    private static int floorAt(Hall h, double x, double z, double rim) {
        double shore = shore(h, x, z);
        if (shore < 1) return h.floor - 1 - (int) Math.round((h.lagoon.depth - 1) * (1 - shore * shore));
        double rise = 3.2 * noise(h.seed + 19, x / 9, z / 9) * Mth.clamp((shore - 1) * 4, 0, 1) + 5 * Math.pow(Math.min(1, rim), 6);
        return h.floor + (int) Math.round(rise);
    }

    private static int ceilAt(Hall h, double x, double z, double rim) {
        double r = Math.min(1, rim), dome = 0.7 * Math.sqrt(1 - r * r) + 0.3 * (1 - Math.pow(r, 6));
        return h.floor + (int) Math.round(h.height * dome + 7 * (noise(h.seed + 23, x / 7, z / 7) - 0.5) + 3 * (noise(h.seed + 29, x / 2.5, z / 2.5) - 0.5));
    }

    /** ¿Está la columna dentro de la planta de alguna sala? Allí las raíces gruesas ya están puestas. */
    public static boolean covers(List<Site> sites, BlockPos pos) {
        for (Site s : sites) {
            Hall h = s.hall;
            if (pos.getY() >= h.floor - 2 && pos.getY() <= h.floor + h.height + 6 && rim(h, pos.getX() + 0.5, pos.getZ() + 0.5) < 1) return true;
        }
        return false;
    }

    /** ¿Queda hueca esa celda al tallar salas y galerías? Sirve para el chunk vecino, que puede no estar tallado aún. */
    public static boolean opens(List<Site> sites, BlockPos pos) {
        List<Hall> halls = new ArrayList<>();
        List<Tube> tubes = new ArrayList<>();
        for (Site s : sites) {
            halls.add(s.hall);
            tubes.addAll(s.tubes);
        }
        return column(halls, tubes, pos.getX(), pos.getZ(), pos.getY(), pos.getY())[0] >= AIR;
    }

    private static final byte OUT = 0, GROUND = 1, AIR = 2, WATER = 3;

    /** Talla en un chunk lo que le toca de las salas y galerías, y pone las raíces gruesas. */
    public static void apply(WorldGenLevel level, List<Site> sites, int minX, int minZ) {
        int maxX = minX + 15, maxZ = minZ + 15;
        List<Hall> halls = new ArrayList<>();
        List<Tube> tubes = new ArrayList<>();
        int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE;
        for (Site s : sites) {
            Hall h = s.hall;
            double reach = h.radius * 1.25 + 6;
            if (touches(h.x - reach, h.z - reach, h.x + reach, h.z + reach, minX, minZ, maxX, maxZ)) {
                halls.add(h);
                low = Math.min(low, h.floor - 9);
                high = Math.max(high, h.floor + (int) h.height + 8);
            }
            for (Tube t : s.tubes) {
                if (!touches(Math.min(t.x1, t.x2) - 6, Math.min(t.z1, t.z2) - 6, Math.max(t.x1, t.x2) + 6, Math.max(t.z1, t.z2) + 6,
                        minX, minZ, maxX, maxZ)) continue;
                tubes.add(t);
                low = Math.min(low, (int) Math.min(t.y1, t.y2) - 3);
                high = Math.max(high, (int) Math.max(t.y1, t.y2) + 11);
            }
        }
        if (halls.isEmpty() && tubes.isEmpty()) return;
        low = Math.max(low, level.getMinBuildHeight() + 5);
        // Un bloque de margen por lado: el sellado mira a los vecinos sin leer el chunk de al lado.
        byte[][][] cells = new byte[18][18][];
        for (int i = 0; i < 18; i++) {
            for (int j = 0; j < 18; j++) cells[i][j] = column(halls, tubes, minX - 1 + i, minZ - 1 + j, low, high);
        }
        BlockState stone = ModBlocks.NAMEKIAN_STONE.get().defaultBlockState();
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 1; i <= 16; i++) {
            for (int j = 1; j <= 16; j++) {
                for (int y = low; y <= high; y++) {
                    BlockState state = level.getBlockState(pos.set(minX - 1 + i, y, minZ - 1 + j));
                    if (state.is(Blocks.BEDROCK)) continue;
                    boolean fluid = !state.getFluidState().isEmpty(), open = state.isAir() || fluid;
                    switch (cells[i][j][y - low]) {
                        case AIR -> {
                            if (!state.isAir()) set(level, pos, Blocks.CAVE_AIR.defaultBlockState());
                        }
                        case WATER -> set(level, pos, Blocks.WATER.defaultBlockState());
                        case GROUND -> {
                            if (open) set(level, pos, stone);
                        }
                        // Fuera: se tapa el agua que se derramaría dentro y el aire por el que se vaciaría la laguna.
                        default -> {
                            if (fluid && borders(cells, i, j, y - low, AIR) || open && borders(cells, i, j, y - low, WATER)) set(level, pos, stone);
                        }
                    }
                }
            }
        }
        for (Site s : sites) {
            if (!halls.contains(s.hall)) continue;
            for (Segment r : s.roots) paint(level, r, minX, minZ, maxX, maxZ);
        }
    }

    private static boolean touches(double x0, double z0, double x1, double z1, int minX, int minZ, int maxX, int maxZ) {
        return x1 >= minX - 1 && x0 <= maxX + 1 && z1 >= minZ - 1 && z0 <= maxZ + 1;
    }

    private static boolean borders(byte[][][] cells, int i, int j, int y, byte kind) {
        return cells[i - 1][j][y] == kind || cells[i + 1][j][y] == kind || cells[i][j - 1][y] == kind || cells[i][j + 1][y] == kind
                || y > 0 && cells[i][j][y - 1] == kind || y + 1 < cells[i][j].length && cells[i][j][y + 1] == kind;
    }

    private static byte[] column(List<Hall> halls, List<Tube> tubes, int bx, int bz, int low, int high) {
        byte[] out = new byte[high - low + 1];
        double x = bx + 0.5, z = bz + 0.5;
        for (Hall h : halls) {
            double rim = rim(h, x, z);
            if (rim >= 1) continue;
            int floor = floorAt(h, x, z, rim), ceil = ceilAt(h, x, z, rim);
            for (int y = Math.max(low, floor - 1); y <= Math.min(high, ceil); y++) {
                byte kind = y <= floor ? GROUND : y <= h.floor && floor < h.floor ? WATER : AIR;
                if (kind > out[y - low]) out[y - low] = kind;
            }
        }
        for (Tube t : tubes) {
            double vx = t.x2 - t.x1, vz = t.z2 - t.z1;
            double k = Mth.clamp(((x - t.x1) * vx + (z - t.z1) * vz) / Math.max(1, vx * vx + vz * vz), 0, 1);
            double flat = Math.hypot(x - t.x1 - vx * k, z - t.z1 - vz * k);
            double width = 2.3 + 2.6 * noise(t.seed + 1, x / 7, z / 7);
            if (flat >= width) continue;
            int floor = (int) Math.floor(t.y1 + (t.y2 - t.y1) * k);
            // Sección de arco: alta en el centro y baja junto a la pared.
            double tall = 3.2 + (2 + 4 * noise(t.seed + 2, x / 8, z / 8)) * Math.sqrt(1 - flat * flat / (width * width));
            if (out[Math.clamp(floor - low, 0, out.length - 1)] == OUT) out[Math.clamp(floor - low, 0, out.length - 1)] = GROUND;
            for (int y = Math.max(low, floor + 1); y <= Math.min(high, floor + (int) tall); y++) {
                if (out[y - low] != WATER) out[y - low] = AIR;
            }
        }
        return out;
    }

    // ── Raíces gruesas ───────────────────────────────────────────────────────

    /** La sala sola, sin galerías ni terreno: para probarla sin la dimensión. */
    public static Site alone(Hall h) {
        return new Site(h, List.of(), roots(h));
    }

    private static List<Segment> roots(Hall h) {
        List<Segment> out = new ArrayList<>();
        // Pocas y delgadas: con el doble, la sala era un muro de corteza y no se veía la otra pared.
        int trunks = h.heart ? 3 : h.radius > 18 ? 2 : 1;
        double turn = unit(mix(h.seed + 40)) * 2 * Math.PI;
        for (int i = 0; i < trunks; i++) {
            boolean main = h.heart && i == 0;
            double a = turn + i * 2 * Math.PI / (h.heart ? 2 : trunks), d = main ? 0 : h.radius * (h.heart ? 0.68 : trunks == 1 ? 0.25 : 0.50);
            braid(h, h.x + Math.cos(a) * d, h.z + Math.sin(a) * d, main, mix(h.seed + 50 + i), out);
        }
        // De pared a pared bajo la bóveda: algunas se pueden caminar.
        int beams = h.heart ? 4 : 2;
        for (int i = 0; i < beams; i++) {
            long s = mix(h.seed + 70 + i);
            double a = turn + i * Math.PI / beams + 0.4, b = a + Math.PI + 1.4 * (unit(s) - 0.5);
            double y = h.floor + h.height * (0.42 + 0.3 * unit(mix(s + 1)));
            Vec3 from = new Vec3(h.x + Math.cos(a) * h.radius * 1.2, y, h.z + Math.sin(a) * h.radius * 1.2);
            Vec3 to = new Vec3(h.x + Math.cos(b) * h.radius * 1.2, y + 8 * (unit(mix(s + 2)) - 0.5), h.z + Math.sin(b) * h.radius * 1.2);
            curve(out, from, to, new Vec3(0, -2 - 4 * unit(mix(s + 3)), 0), h.heart ? 1.6 : 1.2, 0.7);
        }
        // A ras de suelo, medio enterradas, desde la pared hacia dentro.
        int ground = h.heart ? 6 : 4;
        for (int i = 0; i < ground; i++) {
            long s = mix(h.seed + 90 + i);
            double a = turn + i * 2 * Math.PI / ground + 0.5 * unit(s), b = a + 0.9 * (unit(mix(s + 1)) - 0.5);
            Vec3 last = null;
            for (int k = 0; k <= 8; k++) {
                double d = h.radius * (1.0 - 0.075 * k), c = Mth.lerp(k / 8.0, a, b) + 0.06 * Math.sin(k * 1.7 + i);
                double x = h.x + Math.cos(c) * d, z = h.z + Math.sin(c) * d;
                Vec3 at = new Vec3(x, floorAt(h, x, z, rim(h, x, z)) + 0.55, z);
                if (last != null) out.add(new Segment(last, at, 1.25 - 0.08 * k, 1.17 - 0.08 * k));
                last = at;
            }
        }
        return List.copyOf(out);
    }

    /**
     * Un tronco de varias raíces trenzadas. Cada hebra es pata, tronco y rama a la vez: se abre al llegar al suelo y a la bóveda
     * y gira alrededor de las demás en la cintura. Un cilindro liso se leía como un pilar, no como una raíz.
     */
    private static void braid(Hall h, double cx, double cz, boolean main, long seed, List<Segment> out) {
        int strands = main ? 8 : 4 + (int) (unit(seed) * 2);
        double waist = main ? 3.0 : 1.2, low = main ? 9 : 5, up = main ? 11 : 6.5, girth = main ? 1.1 : 0.75;
        double turns = (unit(mix(seed + 1)) < 0.5 ? -1 : 1) * (1.3 + 0.9 * unit(mix(seed + 2)));
        double leanX = 5 * (unit(mix(seed + 3)) - 0.5), leanZ = 5 * (unit(mix(seed + 4)) - 0.5);
        for (int i = 0; i < strands; i++) {
            long s = mix(seed + 10 + i);
            double a0 = i * 2 * Math.PI / strands + 0.4 * unit(s), spreadLow = low * (0.65 + 0.7 * unit(mix(s + 1))), spreadUp = up * (0.65 + 0.7 * unit(mix(s + 2)));
            int steps = 18;
            double[] xs = new double[steps + 1], zs = new double[steps + 1];
            for (int k = 0; k <= steps; k++) {
                double t = (double) k / steps, side = Math.abs(2 * t - 1);
                double off = waist * (1 + 0.15 * Math.sin(t * 9 + i)) + (t < 0.5 ? spreadLow : spreadUp) * Math.pow(side, 4);
                double a = a0 + turns * t;
                xs[k] = cx + leanX * t + Math.cos(a) * off;
                zs[k] = cz + leanZ * t + Math.sin(a) * off;
            }
            double bottom = floorAt(h, xs[0], zs[0], rim(h, xs[0], zs[0])) - 0.5;
            double top = ceilAt(h, xs[steps], zs[steps], rim(h, xs[steps], zs[steps])) + 1.5;
            if (top < bottom + 6) top = h.floor + h.height;
            Vec3 last = null;
            double lastR = 0;
            for (int k = 0; k <= steps; k++) {
                double t = (double) k / steps, side = Math.abs(2 * t - 1);
                Vec3 at = new Vec3(xs[k], Mth.lerp(t, bottom, top), zs[k]);
                double r = girth * (0.85 + 0.55 * side * side);
                if (last != null) out.add(new Segment(last, at, lastR, r));
                last = at;
                lastR = r;
            }
        }
    }

    private static void curve(List<Segment> out, Vec3 from, Vec3 to, Vec3 bend, double r0, double r1) {
        int steps = (int) Math.ceil(from.distanceTo(to) / 4);
        Vec3 last = from;
        for (int i = 1; i <= steps; i++) {
            double k = (double) i / steps, wave = Math.sin(k * Math.PI);
            Vec3 at = from.lerp(to, k).add(bend.scale(wave)).add(1.6 * Math.sin(k * 11 + from.x) * wave, 0, 1.6 * Math.cos(k * 9 + from.z) * wave);
            // Gorda en las paredes y fina en el centro.
            out.add(new Segment(last, at, Mth.lerp(Math.sin((k - 1.0 / steps) * Math.PI), r0, r1), Mth.lerp(wave, r0, r1)));
            last = at;
        }
    }

    private static void paint(WorldGenLevel level, Segment s, int minX, int minZ, int maxX, int maxZ) {
        double r = Math.max(s.r0, s.r1);
        int x0 = Math.max(minX, Mth.floor(Math.min(s.from.x, s.to.x) - r)), x1 = Math.min(maxX, Mth.floor(Math.max(s.from.x, s.to.x) + r));
        int z0 = Math.max(minZ, Mth.floor(Math.min(s.from.z, s.to.z) - r)), z1 = Math.min(maxZ, Mth.floor(Math.max(s.from.z, s.to.z) + r));
        if (x0 > x1 || z0 > z1) return;
        Vec3 v = s.to.subtract(s.from);
        double ax = Math.abs(v.x), ay = Math.abs(v.y), az = Math.abs(v.z), len = Math.max(1.0E-4, v.lengthSqr());
        BlockState wood = ModBlocks.AJISA_ROOTWOOD.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS,
                ay >= ax && ay >= az ? Direction.Axis.Y : ax >= az ? Direction.Axis.X : Direction.Axis.Z);
        var pos = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = Mth.floor(Math.min(s.from.y, s.to.y) - r); y <= Mth.floor(Math.max(s.from.y, s.to.y) + r); y++) {
                    Vec3 p = new Vec3(x + 0.5 - s.from.x, y + 0.5 - s.from.y, z + 0.5 - s.from.z);
                    double k = Mth.clamp(p.dot(v) / len, 0, 1), girth = Mth.lerp(k, s.r0, s.r1);
                    if (p.distanceToSqr(v.scale(k)) > girth * girth) continue;
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (state.isAir() || state.is(Blocks.WATER)) set(level, pos, wood);
                }
            }
        }
    }

    private static void set(WorldGenLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_CLIENTS);
    }

    /** Ruido de valores suave en [0,1]. */
    private static double noise(long seed, double x, double z) {
        int ix = Mth.floor(x), iz = Mth.floor(z);
        double fx = Mth.smoothstep(x - ix), fz = Mth.smoothstep(z - iz);
        return Mth.lerp2(fx, fz, corner(seed, ix, iz), corner(seed, ix + 1, iz), corner(seed, ix, iz + 1), corner(seed, ix + 1, iz + 1));
    }

    private static double corner(long seed, int x, int z) {
        return unit(mix(seed ^ (x * 341873128712L + z * 132897987541L)));
    }

    private static long key(int x, int z) {
        return (long) x << 32 ^ (z & 0xFFFFFFFFL);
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
