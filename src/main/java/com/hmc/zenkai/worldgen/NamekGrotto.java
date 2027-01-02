package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatches;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * La cueva inundada de Namek. Cada mancha inundada tiene una red de grutas: una central, un anillo cercano y otro lejano,
 * con el agua a UN nivel, orillas de arena pegadas a las paredes, algún islote y galerías que las unen (algunas enteras bajo
 * el agua). De tres grutas lejanas sale una entrada: una rampa que sube dando un rodeo hasta tierra firme o, si ahí arriba es
 * mar, una sima de agua que baja desde el lecho hasta una galería sumergida. Las cuevas de ruido que la cortan por encima del
 * agua son entradas de más.
 * <p>
 * Como el nido ({@link NamekNest}), la geometría depende solo de {@link Layout} y de la posición: cada chunk pinta su parte
 * sin mirar a los vecinos. Lo que rodea a lo excavado se sella en piedra para que el agua no se derrame a otra cueva.
 */
public final class NamekGrotto {
    private NamekGrotto() {}

    /** Gruta elipsoidal: radio en planta, semialtura y hondura del agua en el centro. */
    public record Room(int x, int z, double radius, double height, double depth) {}

    /** Galería recta entre dos grutas; {@code sunk} va entera bajo el agua. */
    public record Link(Room from, Room to, boolean sunk) {}

    /** Tramo de una entrada; {@code y} es la del suelo en la rampa y la del eje en la galería sumergida. */
    public record Tube(double x1, double y1, double z1, double x2, double y2, double z2, boolean sunk) {}

    /** Sima de agua: de la galería sumergida al lecho del mar. */
    public record Shaft(int x, int z, int bottom, int top) {}

    /** {@code water} es la Y del último bloque de agua. */
    public record Layout(int water, long seed, List<Room> rooms, List<Link> links, List<Tube> tubes, List<Shaft> shafts) {}

    private static final int INNER = 5, OUTER = 6;
    /** Roca que queda entre la bóveda más alta y el punto más bajo de la superficie que tiene encima. */
    private static final int COVER = 12;
    /** Cuánto sube el centro de la gruta sobre el agua, y grosor de la cáscara que se sella. */
    private static final int LIFT = 2, SEAL = 2;
    private static final double SHORE = 0.68, TUNNEL = 3.4, SUNK_TUNNEL = 2.6;
    private static final int SUNK_DEPTH = 5, MAX_HEIGHT = 13, MAX_DEPTH = 8;
    /** Radio del rodeo de la rampa (dentro de la mancha, la menor tiene ~172 útiles), lo que sube por bloque y su largo máximo. */
    private static final double RAMP_RING = 150, RAMP_SLOPE = 0.45, RAMP_LENGTH = 270, RAMP_STEP = 4;
    /** Medio ancho y alto de la rampa, roca bajo el mar sobre ella, y radio de la sima. */
    private static final double RAMP_WIDTH = 2.8, RAMP_HEIGHT = 5, UNDERSEA = 7, SHAFT = 3.2;

    private static final Map<NamekCavePatches, Map<Long, Layout>> LAYOUTS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** La red de la mancha inundada que contiene la columna, o null. */
    public static Layout layoutAt(ServerLevel level, int x, int z) {
        NamekCavePatches patches = NamekNest.patches(level);
        NamekCavePatches.Center c = patches.centerAt(x, z);
        if (c == null || c.type() != NamekCavePatches.Type.FLOODED) return null;
        return LAYOUTS.computeIfAbsent(patches, p -> new ConcurrentHashMap<>())
                .computeIfAbsent((long) c.x() << 32 ^ (c.z() & 0xFFFFFFFFL), k -> {
                    var source = level.getChunkSource();
                    return plan(source.getGenerator(), source.randomState(), level, level.getSeed(), c.x(), c.z());
                });
    }

    /** Coloca las grutas y decide el nivel del agua. Solo mira el generador, nunca bloques ya puestos. */
    public static Layout plan(ChunkGenerator generator, RandomState random, LevelHeightAccessor heights, long worldSeed, int x, int z) {
        long seed = mix(((long) x << 32 ^ (z & 0xFFFFFFFFL)) ^ worldSeed);
        Layout flat = layout(seed, x, z, 0);
        int lowest = Integer.MAX_VALUE;
        for (Room r : flat.rooms) {
            lowest = Math.min(lowest, generator.getBaseHeight(r.x, r.z, Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
        }
        int water = Mth.clamp(lowest - COVER - LIFT - MAX_HEIGHT, heights.getMinBuildHeight() + MAX_DEPTH + 6, 34);
        return withEntrances(layout(seed, x, z, water), x, z, generator.getSeaLevel(),
                (px, pz) -> generator.getBaseHeight(px, pz, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) - 1);
    }

    /**
     * Añade las entradas. {@code ground} da la Y del último bloque sólido de una columna (el lecho, si hay mar) y por debajo
     * de {@code sea} se considera sumergido.
     */
    public static Layout withEntrances(Layout base, int x, int z, int sea, java.util.function.IntBinaryOperator ground) {
        List<Tube> tubes = new ArrayList<>();
        List<Shaft> shafts = new ArrayList<>();
        for (int i = 0; i < OUTER; i += 2) {
            Room room = base.rooms.get(1 + INNER + i);
            List<Tube> ramp = ramp(base.water, room, x, z, sea, ground);
            if (ramp != null) tubes.addAll(ramp);
            else sinkhole(base.water, room, x, z, ground, tubes, shafts);
        }
        return new Layout(base.water, base.seed, base.rooms, base.links, List.copyOf(tubes), List.copyOf(shafts));
    }

    /** Sale de la gruta hacia fuera y da un rodeo subiendo hasta asomar en seco; null si por ahí solo hay mar. */
    private static List<Tube> ramp(int water, Room room, int x, int z, int sea, java.util.function.IntBinaryOperator ground) {
        double angle = Math.atan2(room.z - z, room.x - x), from = Math.hypot(room.x - x, room.z - z);
        double lead = RAMP_RING - from;
        List<Tube> out = new ArrayList<>();
        double px = room.x, pz = room.z, floor = water;
        for (double s = RAMP_STEP; s <= RAMP_LENGTH; s += RAMP_STEP) {
            // El rodeo serpentea: recta y de radio fijo parecía un tubo.
            double d = s < lead ? from + s : RAMP_RING + 7 * Math.sin((s - lead) / 17);
            double a = angle + Math.max(0, s - lead) / RAMP_RING;
            double nx = x + Math.cos(a) * d, nz = z + Math.sin(a) * d;
            int surface = ground.applyAsInt(Mth.floor(nx), Mth.floor(nz));
            boolean wet = surface < sea;
            double next = floor + RAMP_STEP * RAMP_SLOPE;
            if (wet) {
                // Bajo el mar espera enterrada; si ni así queda roca encima, por aquí no se puede.
                next = Math.min(next, Math.max(floor, surface - UNDERSEA));
                if (next + UNDERSEA > surface) return null;
            }
            out.add(new Tube(px, floor, pz, nx, next, nz, false));
            if (!wet && next >= surface) return out;
            px = nx;
            pz = nz;
            floor = next;
        }
        return null;
    }

    private static void sinkhole(int water, Room room, int x, int z, java.util.function.IntBinaryOperator ground,
                                 List<Tube> tubes, List<Shaft> shafts) {
        double angle = Math.atan2(room.z - z, room.x - x);
        double d = Math.min(RAMP_RING, Math.hypot(room.x - x, room.z - z) + room.radius * 1.2 + SHAFT + SEAL + 2);
        int sx = x + (int) Math.round(Math.cos(angle) * d), sz = z + (int) Math.round(Math.sin(angle) * d);
        int axis = water - SUNK_DEPTH + 1;
        tubes.add(new Tube(room.x, axis, room.z, sx, axis, sz, true));
        shafts.add(new Shaft(sx, sz, axis - 2, ground.applyAsInt(sx, sz)));
    }

    /** La red de una semilla a un nivel de agua dado. */
    public static Layout layout(long seed, int x, int z, int water) {
        List<Room> rooms = new ArrayList<>();
        rooms.add(new Room(x, z, 22, MAX_HEIGHT, MAX_DEPTH));
        double turn = unit(mix(seed + 1)) * 2 * Math.PI;
        List<Room> inner = ring(seed + 100, x, z, turn, INNER, 46, 60);
        List<Room> outer = ring(seed + 200, x, z, turn + 0.5, OUTER, 94, 122);
        rooms.addAll(inner);
        rooms.addAll(outer);
        List<Link> links = new ArrayList<>();
        for (int i = 0; i < INNER; i++) {
            links.add(new Link(rooms.getFirst(), inner.get(i), false));
            links.add(new Link(inner.get(i), inner.get((i + 1) % INNER), i % 2 == 0));
        }
        for (int i = 0; i < OUTER; i++) {
            Room far = outer.get(i);
            Room near = inner.stream().min(java.util.Comparator.comparingDouble(r -> sq(r.x - far.x) + sq(r.z - far.z))).orElseThrow();
            links.add(new Link(near, far, i % 3 == 2));
        }
        return new Layout(water, seed, List.copyOf(rooms), List.copyOf(links), List.of(), List.of());
    }

    private static List<Room> ring(long seed, int x, int z, double turn, int count, double from, double to) {
        List<Room> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            long h = mix(seed + i);
            double a = turn + (i + 0.5 * unit(h)) * 2 * Math.PI / count;
            double d = from + (to - from) * unit(mix(h + 1));
            out.add(new Room(x + (int) Math.round(Math.cos(a) * d), z + (int) Math.round(Math.sin(a) * d),
                    12 + 7 * unit(mix(h + 2)), 8 + 4 * unit(mix(h + 3)), 4 + 3 * unit(mix(h + 4))));
        }
        return out;
    }

    /** {@code WALL} solo tapa huecos de aire: es la pared de una sima, que puede subir hasta el mar. */
    private enum Cell { OUT, SHELL, WALL, AIR, WATER, GROUND, ROCK }

    /** Talla en la caja dada (normalmente, un chunk) lo que le toca de la red. */
    public static void apply(WorldGenLevel level, Layout layout, int minX, int minZ, int maxX, int maxZ) {
        List<Room> rooms = layout.rooms.stream().filter(r -> {
            double reach = r.radius * 1.2 + SEAL + 3;
            return r.x + reach >= minX && r.x - reach <= maxX && r.z + reach >= minZ && r.z - reach <= maxZ;
        }).toList();
        List<Link> links = layout.links.stream().filter(l -> {
            double reach = TUNNEL * 1.5 + SEAL + 4;
            return Math.max(l.from.x, l.to.x) + reach >= minX && Math.min(l.from.x, l.to.x) - reach <= maxX
                    && Math.max(l.from.z, l.to.z) + reach >= minZ && Math.min(l.from.z, l.to.z) - reach <= maxZ;
        }).toList();
        List<Tube> tubes = layout.tubes.stream().filter(t -> {
            double reach = RAMP_WIDTH + SEAL + 3;
            return Math.max(t.x1, t.x2) + reach >= minX && Math.min(t.x1, t.x2) - reach <= maxX
                    && Math.max(t.z1, t.z2) + reach >= minZ && Math.min(t.z1, t.z2) - reach <= maxZ;
        }).toList();
        List<Shaft> shafts = layout.shafts.stream().filter(s -> {
            double reach = SHAFT + SEAL + 1;
            return s.x + reach >= minX && s.x - reach <= maxX && s.z + reach >= minZ && s.z - reach <= maxZ;
        }).toList();
        if (rooms.isEmpty() && links.isEmpty() && tubes.isEmpty() && shafts.isEmpty()) return;
        int water = layout.water;
        int lowY = Math.max(level.getMinBuildHeight() + 2, water - MAX_DEPTH - SEAL - 1);
        double top = water + LIFT + MAX_HEIGHT + SEAL;
        for (Tube t : tubes) top = Math.max(top, Math.max(t.y1, t.y2) + RAMP_HEIGHT + 3 + SEAL);
        for (Shaft s : shafts) top = Math.max(top, s.top);
        int highY = (int) Math.min(level.getMaxBuildHeight() - 2, top);
        var pos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = lowY; y <= highY; y++) {
                    Cell cell = network(layout, rooms, links, tubes, shafts, x, y, z);
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (cell == Cell.OUT) {
                        // La bóveda rota asoma a veces fuera de la cáscara: por ahí caía en cascada el acuífero de al lado.
                        if (y > water && !state.getFluidState().isEmpty() && touchesAir(layout, rooms, links, tubes, shafts, x, y, z)) {
                            set(level, pos, ModBlocks.NAMEKIAN_STONE.get());
                        }
                        continue;
                    }
                    if (state.is(Blocks.BEDROCK)) continue;
                    switch (cell) {
                        case AIR -> {
                            if (!state.isAir()) set(level, pos, Blocks.CAVE_AIR);
                        }
                        case WATER -> set(level, pos, Blocks.WATER);
                        case GROUND -> set(level, pos, y >= water - 2 && y <= water ? ModBlocks.NAMEKIAN_SAND.get() : ModBlocks.NAMEKIAN_STONE.get());
                        case ROCK -> set(level, pos, ModBlocks.NAMEKIAN_STONE.get());
                        case WALL -> {
                            if (state.isAir()) set(level, pos, ModBlocks.NAMEKIAN_STONE.get());
                        }
                        // Sobre el agua, el aire de una cueva que corte la cáscara se respeta: es una entrada.
                        default -> {
                            if (!state.getFluidState().isEmpty() || y <= water && state.isAir()) set(level, pos, ModBlocks.NAMEKIAN_STONE.get());
                        }
                    }
                }
            }
        }
        decorate(level, layout, rooms, tubes, minX, minZ, maxX, maxZ);
    }

    /** Qué es un bloque contando también las entradas. */
    private static Cell network(Layout layout, List<Room> rooms, List<Link> links, List<Tube> tubes, List<Shaft> shafts, int x, int y, int z) {
        Cell cell = cell(layout, rooms, links, x, y, z);
        return cell == Cell.AIR || cell == Cell.WATER ? cell : entrance(layout.seed, tubes, shafts, cell, x, y, z);
    }

    private static boolean touchesAir(Layout layout, List<Room> rooms, List<Link> links, List<Tube> tubes, List<Shaft> shafts, int x, int y, int z) {
        for (Direction d : Direction.values()) {
            if (network(layout, rooms, links, tubes, shafts, x + d.getStepX(), y + d.getStepY(), z + d.getStepZ()) == Cell.AIR) return true;
        }
        return false;
    }

    /** Qué es un bloque dentro de la red. Lo excavado manda sobre la cáscara de la gruta de al lado. */
    private static Cell cell(Layout layout, List<Room> rooms, List<Link> links, int x, int y, int z) {
        int water = layout.water;
        boolean ground = false, shell = false;
        for (Room r : rooms) {
            double dx = x + 0.5 - r.x, dz = z + 0.5 - r.z, flat = Math.sqrt(dx * dx + dz * dz);
            // El borde ondula con el rumbo: ninguna gruta es un círculo.
            double a = Math.atan2(dz, dx);
            double radius = r.radius * (1 + 0.13 * Math.sin(3 * a + r.x) + 0.07 * Math.sin(5 * a + r.z))
                    + 4.5 * (noise(layout.seed + 11, x / 6.0, 0, z / 6.0) - 0.5);
            double dy = y - (water + LIFT);
            double inside = sq(flat / radius) + sq(dy / r.height);
            // Bóveda rota: bultos grandes y picos pequeños, nunca una cúpula lisa.
            double rough = 0.9 * (noise(layout.seed + 23, x / 7.0, y / 5.0, z / 7.0) - 0.5)
                    + 0.45 * (noise(layout.seed + 37, x / 3.0, y / 3.0, z / 3.0) - 0.5);
            if (dy >= 0 && inside + rough < 1) return pillar(r, x, y, z) ? Cell.ROCK : Cell.AIR;
            if (dy < 0 && flat < radius) {
                int floor = floor(layout.seed, r, water, flat / radius, x, z);
                if (y > water) return Cell.AIR;
                if (pillar(r, x, y, z)) return Cell.ROCK;
                if (y > floor) return Cell.WATER;
                if (y > floor - SEAL) ground = true;
                continue;
            }
            if (sq(flat / (radius + SEAL)) + sq(dy / (dy < 0 ? MAX_DEPTH + LIFT + SEAL : r.height + SEAL)) < 1) shell = true;
        }
        for (Link l : links) {
            double vx = l.to.x - l.from.x, vz = l.to.z - l.from.z;
            double t = Mth.clamp(((x + 0.5 - l.from.x) * vx + (z + 0.5 - l.from.z) * vz) / Math.max(1, vx * vx + vz * vz), 0, 1);
            double sway = 3.5 * Math.sin(t * Math.PI) * Math.sin(t * 9 + l.from.x);
            double len = Math.max(1, Math.sqrt(vx * vx + vz * vz));
            double px = l.from.x + vx * t - vz / len * sway, pz = l.from.z + vz * t + vx / len * sway;
            double flat = Math.sqrt(sq(x + 0.5 - px) + sq(z + 0.5 - pz));
            double width = (l.sunk ? SUNK_TUNNEL : TUNNEL)
                    * (0.75 + 0.7 * noise(layout.seed + 51, (x + l.from.x) / 9.0, y / 9.0, z / 9.0));
            double mid = l.sunk ? water - SUNK_DEPTH + 1 : water + 1;
            double tall = l.sunk ? SUNK_TUNNEL : 4.0;
            double d = sq(flat / width) + sq((y - mid) / tall);
            if (d < 1) return y <= water ? Cell.WATER : Cell.AIR;
            if (sq(flat / (width + SEAL)) + sq((y - mid) / (tall + SEAL)) < 1) shell = true;
        }
        return ground ? Cell.GROUND : shell ? Cell.SHELL : Cell.OUT;
    }

    /** ¿Pertenece este punto a las grutas o a sus galerías? Es donde manda el bioma de la cueva inundada. */
    public static boolean inside(Layout layout, int x, int y, int z) {
        return cell(layout, layout.rooms, layout.links, x, y, z) != Cell.OUT;
    }

    /** Columnas de roca que van del fondo a la bóveda: tres en las grutas grandes, ninguna en el centro. */
    private static boolean pillar(Room r, int x, int y, int z) {
        if (r.radius < 15) return false;
        for (int i = 0; i < 3; i++) {
            double a = r.x * 0.7 + i * 2.1, d = r.radius * 0.45;
            double px = r.x + Math.cos(a) * d, pz = r.z + Math.sin(a) * d;
            // Más gordas abajo y arriba que en la cintura.
            double thick = 1.1 + 0.02 * sq(y - r.z % 7 - 8);
            if (sq(x + 0.5 - px) + sq(z + 0.5 - pz) < sq(Math.min(2.6, thick))) return true;
        }
        return false;
    }

    /** Ruido de valores suave en [0,1]. */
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

    /**
     * Viste lo recién tallado: estalactitas, enredaderas y cristales en la bóveda, hongos lámpara y estalagmitas en la
     * orilla, alga en el fondo. La luz sale de los cristales y los hongos.
     */
    private static void decorate(WorldGenLevel level, Layout layout, List<Room> rooms, List<Tube> tubes,
                                 int minX, int minZ, int maxX, int maxZ) {
        int water = layout.water;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                int fx = x, fz = z;
                if (rooms.stream().anyMatch(r -> sq(fx - r.x) + sq(fz - r.z) < sq(r.radius * 1.2 + 3))) {
                    column(level, layout, x, z, water - MAX_DEPTH - 1, water + LIFT + MAX_HEIGHT + 2);
                    continue;
                }
                for (Tube t : tubes) {
                    if (t.sunk) continue;
                    double vx = t.x2 - t.x1, vz = t.z2 - t.z1;
                    double k = Mth.clamp(((x + 0.5 - t.x1) * vx + (z + 0.5 - t.z1) * vz) / Math.max(1, vx * vx + vz * vz), 0, 1);
                    if (sq(x + 0.5 - t.x1 - vx * k) + sq(z + 0.5 - t.z1 - vz * k) >= sq(RAMP_WIDTH + 1)) continue;
                    int floor = (int) Math.floor(t.y1 + (t.y2 - t.y1) * k);
                    column(level, layout, x, z, floor, floor + (int) RAMP_HEIGHT + 3);
                    break;
                }
            }
        }
    }

    private static void column(WorldGenLevel level, Layout layout, int x, int z, int fromY, int toY) {
        var pos = new BlockPos.MutableBlockPos();
        for (int y = fromY; y <= toY; y++) {
            pos.set(x, y, z);
            BlockState state = level.getBlockState(pos);
            double roll = corner(layout.seed + 77, x, y, z);
            if (state.isAir() && level.getBlockState(pos.above()).is(ModBlocks.NAMEKIAN_STONE.get())) {
                hang(level, pos.immutable(), roll, layout.water);
            } else if (state.isAir() && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                if (roll < 0.045) set(level, pos, ModBlocks.NAMEK_LAMP_MUSHROOM.get());
                else if (roll < 0.07) set(level, pos, wall());
            } else if (state.is(Blocks.WATER) && roll < 0.09 && level.getBlockState(pos.above()).is(Blocks.WATER)
                    && level.getBlockState(pos.below()).is(ModBlocks.NAMEKIAN_SAND.get())) {
                BlockState algae = ModBlocks.NAMEK_ALGAE.get().defaultBlockState();
                level.setBlock(pos, algae, Block.UPDATE_CLIENTS);
                level.setBlock(pos.above(), algae.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
            }
        }
    }

    /** El muro de piedra namek hace de estalactita y estalagmita; las familias no tienen campo propio. */
    private static Block wall() {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "namekian_stone_wall"));
    }

    /** Lo que cuelga de un punto de la bóveda. */
    private static void hang(WorldGenLevel level, BlockPos top, double roll, int water) {
        if (roll < 0.035) {
            level.setBlock(top, ModBlocks.NAMEK_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(AmethystClusterBlock.FACING, Direction.DOWN), Block.UPDATE_CLIENTS);
            return;
        }
        if (roll > 0.14) return;
        boolean stone = roll < 0.075;
        int length = 1 + (int) (roll * 1000) % (stone ? 2 : 4);
        var at = top.mutable();
        for (int i = 0; i < length && at.getY() > water + 2 && level.getBlockState(at).isAir(); i++, at.move(Direction.DOWN)) {
            if (stone) {
                set(level, at, wall());
                continue;
            }
            boolean tip = i == length - 1 || at.getY() == water + 3 || !level.getBlockState(at.below()).isAir();
            set(level, at, tip ? ModBlocks.NAMEK_MOSS_VINES.get() : ModBlocks.NAMEK_MOSS_VINES_PLANT.get());
            if (tip) break;
        }
    }

    /** Lo que las entradas cambian sobre lo que ya dice la red. */
    private static Cell entrance(long seed, List<Tube> tubes, List<Shaft> shafts, Cell cell, int x, int y, int z) {
        for (Shaft s : shafts) {
            if (y < s.bottom || y > s.top) continue;
            double flat = Math.sqrt(sq(x + 0.5 - s.x) + sq(z + 0.5 - s.z));
            if (flat < SHAFT) return Cell.WATER;
            if (flat < SHAFT + SEAL && cell == Cell.OUT && y < s.top) cell = Cell.WALL;
        }
        for (Tube t : tubes) {
            double vx = t.x2 - t.x1, vz = t.z2 - t.z1;
            double k = Mth.clamp(((x + 0.5 - t.x1) * vx + (z + 0.5 - t.z1) * vz) / Math.max(1, vx * vx + vz * vz), 0, 1);
            double flat = Math.sqrt(sq(x + 0.5 - t.x1 - vx * k) + sq(z + 0.5 - t.z1 - vz * k));
            if (flat >= RAMP_WIDTH + 1.3 + SEAL) continue;
            double axis = t.y1 + (t.y2 - t.y1) * k;
            if (t.sunk) {
                double d = sq(flat / SUNK_TUNNEL) + sq((y - axis) / SUNK_TUNNEL);
                if (d < 1) return Cell.WATER;
                if (cell == Cell.OUT && sq(flat / (SUNK_TUNNEL + SEAL)) + sq((y - axis) / (SUNK_TUNNEL + SEAL)) < 1) cell = Cell.SHELL;
                continue;
            }
            int floor = (int) Math.floor(axis);
            double width = RAMP_WIDTH + 2.6 * (noise(seed + 61, x / 6.0, y / 6.0, z / 6.0) - 0.5);
            double tall = RAMP_HEIGHT + 4.5 * (noise(seed + 67, x / 5.0, 0, z / 5.0) - 0.35);
            if (flat < width) {
                if (y > floor && y <= floor + tall) return Cell.AIR;
                if (y > floor - SEAL && y <= floor) cell = Cell.GROUND;
            } else if (cell == Cell.OUT && y > floor - SEAL && y <= floor + RAMP_HEIGHT + SEAL) {
                cell = Cell.SHELL;
            }
        }
        return cell;
    }

    /** Y del bloque de fondo más alto en una columna de la gruta: orilla junto a la pared, hondo en el centro, algún islote. */
    private static int floor(long seed, Room r, int water, double rim, int x, int z) {
        if (rim > SHORE) return water;
        if (rim > 0.2 && islet(seed, x, z)) return water;
        return water - 2 - (int) Math.round((r.depth - 2) * (1 - sq(rim / SHORE)));
    }

    /** Islotes: discos sueltos en una rejilla, pocos. */
    private static boolean islet(long seed, int x, int z) {
        int cx = Math.floorDiv(x, 11), cz = Math.floorDiv(z, 11);
        long h = mix(seed ^ (cx * 341873128712L + cz * 132897987541L));
        if (unit(h) > 0.22) return false;
        double ox = cx * 11 + 4 + 3 * unit(mix(h + 1)), oz = cz * 11 + 4 + 3 * unit(mix(h + 2));
        return sq(x + 0.5 - ox) + sq(z + 0.5 - oz) < 8;
    }

    private static void set(WorldGenLevel level, BlockPos pos, Block block) {
        level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    private static double sq(double v) {
        return v * v;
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
