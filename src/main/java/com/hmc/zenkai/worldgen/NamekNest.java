package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatches;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * El nido de cangrejos (Z ep. 59-60). Cada mancha de nido tiene UNA cámara en su centro: una caracola de nácar con
 * costillas en espiral, pocos huevos coral en medio, tres madrigueras anchas y bajas sin salida y hasta tres galerías que
 * salen hacia fuera para poder llegar andando. Alrededor, la piedra se reviste en gradiente según la distancia a la
 * cámara (nácar, conchas, arena, nada), distinguiendo suelo, pared y techo.
 * <p>
 * No volver a costillas radiales, a una corona de agujeros redondos ni a un racimo de huevos blancos: juntos se leen
 * como un nido de araña (lo señaló el usuario en juego, 2026-12-16).
 * <p>
 * Geometría y revestimiento dependen solo de {@link Chamber} y de la posición: cada chunk pinta su parte sin mirar qué
 * hicieron los vecinos, así que el orden de generación no importa.
 */
public final class NamekNest {
    private NamekNest() {}

    /** Centro de la cámara; {@code floor} es la Y del bloque de suelo. */
    public record Chamber(int x, int floor, int z, long seed, List<Gallery> galleries) {
        /** Con las galerías de reserva: rectas, a nivel y sin destino. */
        public Chamber(int x, int floor, int z, long seed) {
            this(x, floor, z, seed, blindGalleries(seed));
        }
    }

    /**
     * Una salida de la cámara. {@code length} es la distancia en planta desde el centro hasta donde acaba y {@code rise} lo que
     * sube o baja hasta allí; {@code connected} dice si acaba dentro de una cueva que el terreno ya trae.
     */
    public record Gallery(double angle, double length, int rise, double phase, boolean connected) {}

    private static final double RADIUS = 20.0, HEIGHT = 16.0, SHELL = 2.0;
    private static final int BURROWS = 3, GALLERIES = 3, GALLERY_END = 95;
    /** Búsqueda de la cueva a la que apunta cada galería: rumbos, alcance en planta y pendiente media máxima. */
    private static final int BEARINGS = 24, SEARCH_FROM = 40, SEARCH_TO = 140, SEARCH_STEP = 6;
    private static final double MAX_SLOPE = 0.38;
    private static final int EGGS = 11;
    /** Más allá no se toca nada: la mancha más pequeña tiene ~172 bloques de radio útil. */
    public static final int REACH = 165;
    /** Roca que queda entre la cima de la cámara y el punto más bajo de la superficie que tiene encima. */
    private static final int DEPTH_UNDER_SURFACE = 44;

    private static final Map<RandomState, NamekCavePatches> PATCHES = Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<NamekCavePatches, Map<Long, Chamber>> CHAMBERS = Collections.synchronizedMap(new WeakHashMap<>());

    public static NamekCavePatches patches(ServerLevel level) {
        return PATCHES.computeIfAbsent(level.getChunkSource().randomState(), random -> new NamekCavePatches(NamekCavePatches.CONFIG,
                random.getOrCreateNoise(ResourceKey.create(Registries.NOISE, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek/caves"))),
                random.router().continents(), random.router().erosion(), random.router().temperature(), random.router().vegetation()));
    }

    /** La cámara de la mancha de nido que contiene la columna, o null. */
    public static Chamber chamberAt(ServerLevel level, int x, int z) {
        NamekCavePatches patches = patches(level);
        NamekCavePatches.Center c = patches.centerAt(x, z);
        if (c == null || c.type() != NamekCavePatches.Type.NEST) return null;
        return CHAMBERS.computeIfAbsent(patches, p -> Collections.synchronizedMap(new java.util.HashMap<>()))
                .computeIfAbsent((long) c.x() << 32 ^ (c.z() & 0xFFFFFFFFL), k -> {
                    var source = level.getChunkSource();
                    return plan(source.getGenerator(), source.randomState(), level, level.getSeed(), c.x(), c.z());
                });
    }

    /** Decide altura y salidas de la cámara de una mancha. Solo mira el generador, nunca bloques ya puestos. */
    public static Chamber plan(ChunkGenerator generator, RandomState random, LevelHeightAccessor heights, long worldSeed, int x, int z) {
        int lowest = Integer.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                lowest = Math.min(lowest, generator.getBaseHeight(x + dx * 18, z + dz * 18, Heightmap.Types.OCEAN_FLOOR_WG, heights, random));
            }
        }
        int floor = Mth.clamp(lowest - DEPTH_UNDER_SURFACE, heights.getMinBuildHeight() + 12, 40);
        long seed = mix(((long) x << 32 ^ (z & 0xFFFFFFFFL)) ^ worldSeed);
        List<Gallery> found = new ArrayList<>();
        double start = unit(mix(seed + 7)) * 2 * Math.PI;
        for (int i = 0; i < BEARINGS; i++) {
            double angle = start + i * 2 * Math.PI / BEARINGS;
            Gallery g = probe(generator, random, heights, x, floor, z, angle, SEARCH_FROM, SEARCH_TO, SEARCH_STEP, MAX_SLOPE, 22);
            if (g != null) found.add(g);
        }
        // Las más cortas primero, y separadas entre sí: tres salidas al mismo túnel serían una.
        found.sort(Comparator.comparingDouble(g -> g.length + 2 * Math.abs(g.rise)));
        List<Gallery> chosen = new ArrayList<>();
        for (Gallery g : found) {
            if (chosen.size() == GALLERIES) break;
            if (chosen.stream().allMatch(o -> Math.cos(o.angle - g.angle) < 0.6)) chosen.add(g);
        }
        return new Chamber(x, floor, z, seed, chosen.isEmpty() ? blindGalleries(seed) : List.copyOf(chosen));
    }

    /**
     * La cueva más cercana en ese rumbo, entre {@code from} y {@code to} bloques, a la que se llega con pendiente caminable, o
     * null. La rampa empieza a {@code flat} bloques del centro. También la usa {@link NamekRootHall}.
     */
    static Gallery probe(ChunkGenerator generator, RandomState random, LevelHeightAccessor heights, int x, int floor, int z, double angle,
                         int from, int to, int stride, double slope, double flat) {
        for (int dist = from; dist <= to; dist += stride) {
            int px = x + (int) Math.round(Math.cos(angle) * dist), pz = z + (int) Math.round(Math.sin(angle) * dist);
            NoiseColumn column = generator.getBaseColumn(px, pz, heights, random);
            int reach = (int) (slope * (dist - flat));
            for (int step = 0; step <= 2 * reach; step++) {
                int rise = (step & 1) == 0 ? step / 2 : -(step + 1) / 2;
                int y = floor + rise;
                if (y < heights.getMinBuildHeight() + 6 || !standable(column, y)) continue;
                // Una burbuja suelta no es una cueva: tiene que seguir habiendo aire a los lados.
                int open = 0;
                for (int[] o : new int[][]{{4, 0}, {-4, 0}, {0, 4}, {0, -4}}) {
                    if (generator.getBaseColumn(px + o[0], pz + o[1], heights, random).getBlock(y + 2).isAir()) open++;
                }
                if (open >= 2) return new Gallery(angle, dist, rise, angle * 3, true);
            }
        }
        return null;
    }

    private static boolean standable(NoiseColumn column, int y) {
        BlockState ground = column.getBlock(y);
        if (ground.isAir() || !ground.getFluidState().isEmpty()) return false;
        for (int up = 1; up <= 3; up++) {
            if (!column.getBlock(y + up).isAir()) return false;
        }
        return true;
    }

    private static List<Gallery> blindGalleries(long seed) {
        List<Gallery> out = new ArrayList<>();
        double start = unit(mix(seed + 7)) * 2 * Math.PI;
        for (int i = 0; i < GALLERIES; i++) {
            out.add(new Gallery(start + i * 2 * Math.PI / GALLERIES, GALLERY_END, 0, unit(mix(seed + 31 + i)) * 2 * Math.PI, false));
        }
        return List.copyOf(out);
    }

    /** ¿Cae {@code pos} en la cámara o en su revestimiento denso? Ahí la decoración de las cuevas normales no entra. */
    public static boolean claims(Chamber ch, BlockPos pos) {
        return sq(pos.getX() - ch.x) + sq(pos.getZ() - ch.z) + sq((pos.getY() - ch.floor) * 1.4) < sq(CLAIM);
    }

    private static final double CLAIM = 62;

    /** Aplica cámara, galerías, revestimiento y huevos dentro de la caja dada (normalmente, un chunk). */
    public static void apply(WorldGenLevel level, Chamber ch, int minX, int minZ, int maxX, int maxZ, boolean requireBiome) {
        int lowY = Math.max(level.getMinBuildHeight() + 2, ch.floor - 56);
        int highY = Math.min(level.getMaxBuildHeight() - 2, ch.floor + 64);
        var pos = new BlockPos.MutableBlockPos();

        // 1. Lo excavado y su cáscara. 2. El gradiente, ya con el aire definitivo de esta caja.
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = x + 0.5 - ch.x, dz = z + 0.5 - ch.z;
                if (dx * dx + dz * dz > (SEARCH_TO + 10) * (SEARCH_TO + 10)) continue;
                for (int y = Math.max(lowY, ch.floor - 56); y <= Math.min(highY, ch.floor + 56); y++) {
                    pos.set(x, y, z);
                    carve(level, ch, pos, dx, y - ch.floor, dz);
                }
            }
        }
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                double dx = x + 0.5 - ch.x, dz = z + 0.5 - ch.z;
                if (dx * dx + dz * dz > REACH * REACH) continue;
                for (int y = lowY; y <= highY; y++) {
                    pos.set(x, y, z);
                    if (!rock(level.getBlockState(pos))) continue;
                    Block skin = skin(level, ch, pos);
                    if (skin == null) continue;
                    if (requireBiome && !level.getBiome(pos).is(ModBiomes.NAMEK_NEST_CAVE)) continue;
                    level.setBlock(pos, skin.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        eggs(level, ch, minX, minZ, maxX, maxZ);
        buriedShells(level, ch, minX, minZ, maxX, maxZ);
    }

    private static void carve(WorldGenLevel level, Chamber ch, BlockPos pos, double dx, int dy, double dz) {
        double r = Math.sqrt(dx * dx + dz * dz), th = Math.atan2(dz, dx);
        // El término en dy es lo que hace girar las costillas al subir.
        double rib = Math.cos(3 * th + dy * 0.42);
        double radius = RADIUS + 1.5 * rib, height = HEIGHT + 1.2 * rib;
        double inside = sq(r / radius) + sq(dy / height);
        int ground = ground(r);
        // Las galerías van antes que la cáscara: al revés, el nácar las tapia.
        double gallery = gallery(ch, dx, dy, dz, r);
        if (gallery < 1) {
            air(level, pos);
            return;
        }

        if (r < radius + SHELL && dy >= -3) {
            if (inside < 1 && dy > ground) {
                air(level, pos);
                return;
            }
            double shell = sq(r / (radius + SHELL)) + sq(dy / (height + SHELL));
            if (shell < 1) {
                if (burrow(ch, dx, dy, dz, 0)) {
                    air(level, pos);
                } else if (r < radius && dy <= ground) {
                    // El suelo de la cámara se rellena entero: con line() una cueva de ruido debajo dejaba el montón hueco.
                    Block block = dy < ground ? ModBlocks.NAMEKIAN_STONE.get()
                            : r < 8 ? ModBlocks.NAMEK_SHELL_STONE.get() : ModBlocks.NAMEKIAN_SAND.get();
                    if (!level.getBlockState(pos).is(Blocks.BEDROCK)) level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
                } else if (dy > ground) {
                    line(level, pos, rib > 0.72 ? ModBlocks.NAMEK_NACRE_RIB.get() : ModBlocks.NAMEK_NACRE.get());
                } else {
                    line(level, pos, ModBlocks.NAMEKIAN_STONE.get());
                }
                return;
            }
        }
        if (r > 15 && r < 30) {
            if (burrow(ch, dx, dy, dz, 0)) {
                air(level, pos);
                return;
            }
            if (burrow(ch, dx, dy, dz, 1.3)) {
                line(level, pos, ModBlocks.NAMEK_SHELL_STONE.get());
                return;
            }
        }
        if (gallery < 2 && !level.getBlockState(pos).getFluidState().isEmpty()) {
            // Que una galería que atraviesa un acuífero no nazca inundándose.
            level.setBlock(pos, ModBlocks.NAMEKIAN_STONE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Altura del suelo sobre {@code floor}: montículo bajo los huevos y ondas de arena alrededor. */
    private static int ground(double r) {
        if (r < 8) return (int) Math.round(2.2 * Math.exp(-sq(r / 4.2)));
        return Math.sin(r * 0.9) > 0.55 ? 1 : 0;
    }

    /** Dónde salen los cangrejos: un punto de pie dentro de cada madriguera, cerca de su boca. Misma fórmula que {@link #burrow}. */
    public static List<BlockPos> burrowSpots(Chamber ch) {
        List<BlockPos> out = new ArrayList<>(BURROWS);
        double start = unit(mix(ch.seed + 101)) * 2 * Math.PI;
        for (int i = 0; i < BURROWS; i++) {
            double a = start + (i + 0.5 * unit(mix(ch.seed + 102 + i))) * 2 * Math.PI / BURROWS;
            out.add(new BlockPos(Mth.floor(ch.x + Math.cos(a) * 21.5), ch.floor + 1, Mth.floor(ch.z + Math.sin(a) * 21.5)));
        }
        return out;
    }

    /** ¿Es {@code pos} uno de los puestos donde la cámara pone huevo? Los huevos que un jugador coloque en otro sitio no cuentan. */
    public static boolean isEggSpot(Chamber ch, BlockPos pos) {
        for (BlockPos egg : eggSpots(ch)) {
            if (egg.equals(pos)) return true;
        }
        return false;
    }

    public static List<BlockPos> eggSpots(Chamber ch) {
        List<BlockPos> out = new ArrayList<>(EGGS);
        for (int[] cell : eggCells(ch)) {
            out.add(eggAt(ch, cell[0], cell[1]));
        }
        return out;
    }

    /** Dónde se entierra la madre: de pie sobre lo alto del montículo de los huevos. */
    public static BlockPos motherSpot(Chamber ch) {
        return new BlockPos(ch.x, ch.floor + ground(0) + 1, ch.z);
    }

    private static BlockPos eggAt(Chamber ch, int x, int z) {
        double r = Math.sqrt(sq(x + 0.5 - ch.x) + sq(z + 0.5 - ch.z));
        return new BlockPos(x, ch.floor + ground(r) + 1, z);
    }

    /** Boca de cangrejo: un túnel corto de sección ovalada, mucho más ancho que alto. */
    private static boolean burrow(Chamber ch, double dx, int dy, double dz, double margin) {
        double start = unit(mix(ch.seed + 101)) * 2 * Math.PI;
        for (int i = 0; i < BURROWS; i++) {
            long h = mix(ch.seed + 102 + i);
            double a = start + (i + 0.5 * unit(h)) * 2 * Math.PI / BURROWS;
            double cx = Math.cos(a), cz = Math.sin(a);
            double along = dx * cx + dz * cz;
            double length = 25 + 3.5 * unit(mix(h + 1));
            if (along < 15 || along > length + margin || dy < 1 - margin) continue;
            double side = -dx * cz + dz * cx;
            if (sq(side / (3.6 + margin)) + sq((dy - 1.4) / (1.9 + margin)) < 1) return true;
        }
        return false;
    }

    /** Distancia normalizada a la galería más cercana: por debajo de 1 es aire. */
    private static double gallery(Chamber ch, double dx, int dy, double dz, double r) {
        if (r < 14 || r > SEARCH_TO + 8) return 99;
        double best = 99;
        for (Gallery g : ch.galleries) {
            double cos = Math.cos(g.angle), sin = Math.sin(g.angle);
            double along = dx * cos + dz * sin;
            if (along < 12 || along > g.length + 3) continue;
            double t = Mth.clamp((along - 22) / (g.length - 22), 0, 1);
            // La curva se anula en los dos extremos: la galería acaba exactamente donde está la cueva.
            double off = -dx * sin + dz * cos - 4 * Math.sin(t * Math.PI) * Math.sin(along * 0.07 + g.phase);
            double base = 0.5 + g.rise * smooth(t);
            double up = dy - (base + 2.6);
            double width = 2.7 + 0.6 * Math.sin(along * 0.19 + g.phase);
            if (dy <= Math.floor(base)) {
                if (Math.abs(off) < width + 1.5 && up > -5) best = Math.min(best, 1.5);
                continue;
            }
            best = Math.min(best, sq(off / width) + sq(up / 2.9));
        }
        return best;
    }

    /** El revestimiento de un bloque de piedra namek, o null si se queda como está. */
    private static Block skin(WorldGenLevel level, Chamber ch, BlockPos pos) {
        boolean floor = open(level, pos.above());
        boolean ceiling = !floor && open(level, pos.below());
        boolean wall = false;
        if (!floor && !ceiling) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (open(level, pos.relative(d))) {
                    wall = true;
                    break;
                }
            }
            if (!wall) return null;
        }
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        double d = Math.sqrt(sq(x - ch.x) + sq(z - ch.z) + sq((y - ch.floor) * 1.4))
                + 28 * (noise(ch.seed + 3, x, y, z, 19) - 0.5);
        double patch = noise(ch.seed + 5, x, y, z, 6);
        if (d < 36) {
            if (floor) return patch < 0.55 ? ModBlocks.NAMEK_SHELL_STONE.get() : ModBlocks.NAMEKIAN_SAND.get();
            return ModBlocks.NAMEK_NACRE.get();
        }
        if (d < 62) {
            if (floor) return patch < 0.45 ? ModBlocks.NAMEK_SHELL_STONE.get() : patch < 0.68 ? ModBlocks.NAMEKIAN_SAND.get() : null;
            if (wall) return patch < 0.6 ? ModBlocks.NAMEK_SHELL_STONE.get() : null;
            return patch < 0.35 ? ModBlocks.NAMEK_SHELL_STONE.get() : null;
        }
        if (d < 108) {
            if (floor) return patch < 0.53 ? ModBlocks.NAMEKIAN_SAND.get() : null;
            return wall && patch < 0.33 ? ModBlocks.NAMEK_SHELL_STONE.get() : null;
        }
        if (d < 145 && floor && patch < 0.36) return ModBlocks.NAMEKIAN_SAND.get();
        return null;
    }

    private static boolean open(WorldGenLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir();
    }

    /** Columnas candidatas a concha enterrada; las que no dan con suelo del nido se quedan sin ella. */
    private static final int SHELL_COLUMNS = 7;

    /**
     * Conchas para el pincel en el anillo exterior del suelo. La columna sale de la semilla de la cámara y solo se lee esa
     * columna, así que no depende del orden de los chunks.
     */
    private static void buriedShells(WorldGenLevel level, Chamber ch, int minX, int minZ, int maxX, int maxZ) {
        for (int i = 0; i < SHELL_COLUMNS; i++) {
            long h = mix(ch.seed + 211 + i);
            double a = (i + unit(h)) * 2 * Math.PI / SHELL_COLUMNS, r = 8 + 9 * unit(mix(h));
            int x = ch.x + (int) Math.round(Math.cos(a) * r), z = ch.z + (int) Math.round(Math.sin(a) * r);
            if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
            for (int y = ch.floor + 4; y >= ch.floor - 8; y--) {
                at.set(x, y, z);
                BlockState state = level.getBlockState(at);
                if (state.isAir()) continue;
                if ((state.is(ModBlocks.NAMEK_SHELL_STONE.get()) || state.is(ModBlocks.NAMEKIAN_SAND.get()))
                        && level.getBlockState(at.above()).isAir()) {
                    level.setBlock(at, ModBlocks.NAMEK_BURIED_SHELL.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                    if (level.getBlockEntity(at) instanceof net.minecraft.world.level.block.entity.BrushableBlockEntity brushable) {
                        brushable.setLootTable(BURIED_SHELL_LOOT, h);
                    }
                }
                break;
            }
        }
    }

    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.level.storage.loot.LootTable> BURIED_SHELL_LOOT =
            net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID,
                            "archaeology/namek_buried_shell"));

    private static void eggs(WorldGenLevel level, Chamber ch, int minX, int minZ, int maxX, int maxZ) {
        BlockState egg = ModBlocks.NAMEK_PEARL_EGGS.get().defaultBlockState();
        for (int[] cell : eggCells(ch)) {
            int x = cell[0], z = cell[1];
            if (x < minX || x > maxX || z < minZ || z > maxZ) continue;
            BlockPos at = eggAt(ch, x, z);
            if (level.getBlockState(at).isAir()) level.setBlock(at, egg, Block.UPDATE_CLIENTS);
        }
    }

    /**
     * Las columnas del montón entero, decididas de una vez para la cámara (no por chunk): el cupo es fijo y ningún huevo
     * toca a otro por un lado, solo en diagonal.
     */
    private static List<int[]> eggCells(Chamber ch) {
        List<int[]> candidates = new ArrayList<>();
        for (int x = ch.x - 5; x < ch.x + 5; x++) {
            for (int z = ch.z - 5; z < ch.z + 5; z++) {
                if (sq(x + 0.5 - ch.x) + sq(z + 0.5 - ch.z) < 27) candidates.add(new int[]{x, z});
            }
        }
        candidates.sort(Comparator.comparingLong(c -> mix(ch.seed ^ (c[0] * 341873128712L + c[1] * 132897987541L)) >>> 1));
        List<int[]> chosen = new ArrayList<>();
        for (int[] c : candidates) {
            if (chosen.size() == EGGS) break;
            if (chosen.stream().noneMatch(o -> Math.abs(o[0] - c[0]) + Math.abs(o[1] - c[1]) < 2)) chosen.add(c);
        }
        return chosen;
    }

    private static void air(WorldGenLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || state.is(Blocks.BEDROCK)) return;
        level.setBlock(pos, Blocks.CAVE_AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
    }

    /** La roca que el nido reviste: piedra namek y menas. Por nombre además de por tag: no todas están en c:ores. */
    private static boolean rock(BlockState state) {
        return state.is(ModBlocks.NAMEKIAN_STONE.get()) || state.is(net.neoforged.neoforge.common.Tags.Blocks.ORES)
                || net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_ore");
    }

    /** Piedra namek, menas y fluidos: la cáscara queda limpia, y el aire de una cueva que corta la cámara sigue siendo una entrada. */
    private static void line(WorldGenLevel level, BlockPos pos, Block block) {
        BlockState state = level.getBlockState(pos);
        if (rock(state) || !state.getFluidState().isEmpty()) {
            level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    /** Ruido de valor suavizado en [0, 1]: manchas de {@code cell} bloques, no sal y pimienta. */
    private static double noise(long seed, int x, int y, int z, int cell) {
        int cx = Math.floorDiv(x, cell), cy = Math.floorDiv(y, cell), cz = Math.floorDiv(z, cell);
        double fx = smooth((x - cx * cell) / (double) cell), fy = smooth((y - cy * cell) / (double) cell), fz = smooth((z - cz * cell) / (double) cell);
        double sum = 0;
        for (int i = 0; i < 8; i++) {
            int ax = i & 1, ay = i >> 1 & 1, az = i >> 2 & 1;
            double w = (ax == 1 ? fx : 1 - fx) * (ay == 1 ? fy : 1 - fy) * (az == 1 ? fz : 1 - fz);
            sum += w * unit(mix(seed ^ ((cx + ax) * 73856093L) ^ ((cy + ay) * 19349663L) ^ ((cz + az) * 83492791L)));
        }
        return sum;
    }

    private static double smooth(double t) {
        return t * t * (3 - 2 * t);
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
