package com.hmc.zenkai.feature.radar;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.worldgen.DragonBallIndex;
import com.hmc.zenkai.worldgen.LootedDragonBalls;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Consumer;

/**
 * Dónde hay esferas del dragón. ÚNICO buscador: lo usan el radar, el modo RADAR del scouter y la bola de Uranai Baba.
 * <p>
 * POR QUÉ NO {@code findNearestMapStructure}: su radio va en separaciones de estructura y no en chunks, así que «32» eran unas
 * 30.000 posiciones miradas en un solo tick. Con esa misma función y 40.000 posiciones Kaio-sama paró el servidor 53 s en un
 * mundo plano y más de 8 minutos en Namek. Además solo devolvía una por tipo: si la de cuatro estrellas más cercana ya
 * estaba recogida, había que descartar las de cuatro estrellas del mundo entero.
 * <p>
 * CÓMO: cada juego de esferas reparte una posición por casilla de una rejilla. Lo que hay en cada casilla no cambia nunca, así
 * que se averigua una vez ({@link #step}), con un presupuesto por tick común al servidor, y se recuerda. {@link #scan} solo
 * lee lo ya sabido y pide lo que falta, de cerca a lejos: es barato y se puede llamar cada segundo por jugador.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class DragonBallTracker {
    private DragonBallTracker() {}

    /**
     * Una esfera localizada. {@code stars} 0 = no se sabe; {@code exact} = hay un bloque comprobado (si no, su altura es
     * desconocida); {@code carried} = la lleva un jugador y la posición es aproximada.
     */
    public record Ball(BlockPos pos, int stars, boolean exact, boolean carried) {
        public double flatSqr(BlockPos from) { return DragonBallTracker.flatSqr(pos, from); }
    }

    /** {@code searching} = quedan casillas por averiguar dentro del alcance: el resultado aún puede mejorar. */
    public record Scan(List<Ball> balls, boolean searching) {}

    private static final long BUDGET_NANOS = 4_000_000L;
    /** Tras una casilla cara se descansa en proporción, con este tope (una sola llegó a costar 0,75 s en Namek). */
    private static final int MAX_REST_TICKS = 100;
    /** Radio en que se miran bloques de verdad (esferas sueltas de mundos viejos o puestas por comando). */
    private static final int LOCAL_RADIUS = 64;
    /** Margen entre la posición de la estructura y su esfera. */
    private static final int MATCH_RADIUS = 32;
    /** Tamaño de la zona borrosa en que se ve a quien lleva una esfera encima. */
    private static final int CARRIED_BLUR = 32;
    private static final int MAX_CARRIED = 8;
    private static final int LOCATE_TIMEOUT_TICKS = 600;

    private static final byte UNKNOWN = 0, ABSENT = -1, SOME_BALL = 8;   // 1..7 = esa estrella

    /** La rejilla de un juego de esferas en una dimensión. */
    private static final class Grid {
        final RandomSpreadStructurePlacement placement;
        final List<Holder<Structure>> structures = new ArrayList<>();
        final Long2ByteOpenHashMap cells = new Long2ByteOpenHashMap();
        final LongOpenHashSet queued = new LongOpenHashSet();

        Grid(RandomSpreadStructurePlacement placement) { this.placement = placement; }

        ChunkPos chunk(ServerLevel level, int cx, int cz) {
            return placement.getPotentialStructureChunk(level.getChunkSource().getGeneratorState().getLevelSeed(),
                    cx * placement.spacing(), cz * placement.spacing());
        }
    }

    private static final class Probe {
        final ServerLevel level;
        final Grid grid;
        final int cx, cz, ring;
        final long order = probes++;
        int next;

        Probe(ServerLevel level, Grid grid, int cx, int cz, int ring) {
            this.level = level;
            this.grid = grid;
            this.cx = cx;
            this.cz = cz;
            this.ring = ring;
        }
    }

    private record Locate(ServerLevel level, BlockPos from, int range, int deadline, Consumer<Ball> done) {}

    private static final Map<ResourceKey<Level>, List<Grid>> GRIDS = new HashMap<>();
    private static long probes;
    /** Primero lo cercano a quien pregunta: por orden de llegada, quien enciende el suyo esperaba a las zonas lejanas de los demás. */
    private static final PriorityQueue<Probe> QUEUE =
            new PriorityQueue<>(Comparator.<Probe>comparingInt(p -> p.ring).thenComparingLong(p -> p.order));
    private static final Map<UUID, Locate> LOCATES = new LinkedHashMap<>();
    private static int rest;

    // ── Consulta ─────────────────────────────────────────────────────────────

    /**
     * Esferas a {@code range} bloques en horizontal, de cerca a lejos. {@code perStar} = la más cercana de cada estrella; si no,
     * las {@code count} más cercanas.
     */
    public static Scan scan(ServerLevel level, BlockPos from, int range, int count, boolean perStar) {
        Map<Long, Ball> found = new LinkedHashMap<>();
        LootedDragonBalls registry = LootedDragonBalls.get(level);

        for (BlockPos p : DragonBallIndex.within(level, from, Math.min(range, LOCAL_RADIUS))) addReal(level, found, p);

        // Colocadas por jugadores, aunque su chunk esté descargado: el radar de la serie también las ve en una casa.
        List<BlockPos> gone = new ArrayList<>();
        for (long l : registry.placed()) {
            BlockPos p = BlockPos.of(l);
            if (flatSqr(p, from) > (double) range * range) continue;
            if (level.getChunkSource().getChunkNow(p.getX() >> 4, p.getZ() >> 4) == null) found.putIfAbsent(l, new Ball(p, 0, true, false));
            else if (level.getBlockState(p).is(ModTags.Blocks.DRAGON_BALLS_BLOCK)) addReal(level, found, p);
            else gone.add(p);   // se fundió, explotó o la quitó un comando
        }
        gone.forEach(registry::forgetPlaced);

        boolean searching = false;
        for (Grid grid : grids(level)) {
            searching |= scanGrid(level, grid, registry, from, range, perStar ? 1 : count, found);
        }

        List<Ball> balls = new ArrayList<>(found.values());
        balls.removeIf(b -> b.flatSqr(from) > (double) range * range);
        balls.sort(Comparator.comparingDouble(b -> b.flatSqr(from)));
        if (perStar) {
            Set<Integer> seen = new HashSet<>();
            balls.removeIf(b -> !seen.add(b.stars()));
        }
        return new Scan(balls.size() > count ? List.copyOf(balls.subList(0, count)) : List.copyOf(balls), searching);
    }

    /** Recorre la rejilla por anillos; para en el primero que no se sabe entero, para averiguar siempre lo cercano antes. */
    private static boolean scanGrid(ServerLevel level, Grid grid, LootedDragonBalls registry, BlockPos from, int range,
                                    int need, Map<Long, Ball> found) {
        int spacing = grid.placement.spacing();
        int ox = Math.floorDiv(from.getX() >> 4, spacing), oz = Math.floorDiv(from.getZ() >> 4, spacing);
        int last = range / (spacing * 16) + 1, hits = 0;
        boolean closing = false;

        for (int ring = 0; ring <= last; ring++) {
            boolean incomplete = false;
            for (int dx = -ring; dx <= ring; dx++) {
                int stepZ = Math.abs(dx) == ring ? 1 : Math.max(1, ring * 2);
                for (int dz = -ring; dz <= ring; dz += stepZ) {
                    int cx = ox + dx, cz = oz + dz;
                    byte cell = grid.cells.get(ChunkPos.asLong(cx, cz));
                    if (cell == ABSENT) continue;
                    // Fuera del alcance no se averigua: en los bordes sobraría casi un anillo entero de trabajo.
                    BlockPos pos = grid.placement.getLocatePos(grid.chunk(level, cx, cz));
                    if (flatSqr(pos, from) > (double) range * range) continue;
                    if (cell == UNKNOWN) {
                        incomplete = true;
                        if (grid.queued.add(ChunkPos.asLong(cx, cz))) QUEUE.add(new Probe(level, grid, cx, cz, ring));
                    } else if (addNatural(level, grid, cx, cz, cell, pos, registry, found)) {
                        hits++;
                    }
                }
            }
            if (incomplete) return true;
            if (closing) return false;
            // Una casilla del anillo siguiente puede quedar más cerca que esta: se mira uno más y se para.
            closing = hits >= need;
        }
        return false;
    }

    /** true si ahí sigue habiendo una esfera. Con la zona cargada mandan los bloques; sin cargar, el registro de recogidas. */
    private static boolean addNatural(ServerLevel level, Grid grid, int cx, int cz, byte cell, BlockPos pos,
                                      LootedDragonBalls registry, Map<Long, Ball> found) {
        if (areaLoaded(level, pos)) {
            List<BlockPos> real = DragonBallIndex.within(level, pos, MATCH_RADIUS + 8);
            if (real.isEmpty()) {
                registry.markLooted(pos);   // explosión, comando o mundo generado antes de que hubiera esferas ahí
                return false;
            }
            for (BlockPos p : real) {
                addReal(level, found, p);
                int stars = starsOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock()));
                if (cell == SOME_BALL && stars > 0) grid.cells.put(ChunkPos.asLong(cx, cz), (byte) stars);
            }
            return true;
        }
        if (registry.isLootedNear(pos, MATCH_RADIUS)) return false;
        found.putIfAbsent(pos.asLong(), new Ball(pos, cell == SOME_BALL ? 0 : cell, false, false));
        return true;
    }

    private static void addReal(ServerLevel level, Map<Long, Ball> found, BlockPos p) {
        found.put(p.asLong(), new Ball(p, starsOf(BuiltInRegistries.BLOCK.getKey(level.getBlockState(p).getBlock())), true, false));
    }

    /** Quién lleva esferas encima (radar de nivel IV), con la posición redondeada a zonas de {@link #CARRIED_BLUR} bloques. */
    public static List<Ball> carried(ServerPlayer viewer, int range) {
        if (!ServerConfig.radarDetectsPlayers()) return List.of();
        List<Ball> out = new ArrayList<>();
        for (ServerPlayer p : viewer.serverLevel().players()) {
            if (p == viewer || p.isSpectator() || flatSqr(p.blockPosition(), viewer.blockPosition()) > (double) range * range) continue;
            if (!p.getInventory().contains(ModTags.Items.DRAGON_BALLS_ITEM)) continue;
            out.add(new Ball(new BlockPos(blur(p.getBlockX()), p.getBlockY(), blur(p.getBlockZ())), 0, false, true));
        }
        out.sort(Comparator.comparingDouble(b -> b.flatSqr(viewer.blockPosition())));
        return out.size() > MAX_CARRIED ? out.subList(0, MAX_CARRIED) : out;
    }

    private static int blur(int v) { return Math.floorDiv(v, CARRIED_BLUR) * CARRIED_BLUR + CARRIED_BLUR / 2; }

    /** Busca la más cercana sin prisa y avisa al terminar (null = no hay). Una por jugador; false si ya tenía otra en curso. */
    public static boolean locate(ServerPlayer asker, ServerLevel level, BlockPos from, int range, Consumer<@Nullable Ball> done) {
        return LOCATES.putIfAbsent(asker.getUUID(),
                new Locate(level, from, range, asker.server.getTickCount() + LOCATE_TIMEOUT_TICKS, done)) == null;
    }

    // ── Trabajo repartido ────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        work();
        int now = e.getServer().getTickCount();
        if (LOCATES.isEmpty() || now % 5 != 0) return;
        for (var entry : List.copyOf(LOCATES.entrySet())) {
            Locate l = entry.getValue();
            Scan s = scan(l.level, l.from, l.range, 1, false);
            if (s.searching() && now < l.deadline) continue;
            LOCATES.remove(entry.getKey());
            l.done.accept(s.balls().isEmpty() ? null : s.balls().getFirst());
        }
    }

    private static void work() {
        if (rest > 0) { rest--; return; }
        if (QUEUE.isEmpty()) return;
        long start = System.nanoTime(), spent;
        do {
            Probe p = QUEUE.peek();
            if (step(p)) {
                QUEUE.poll();
                p.grid.queued.remove(ChunkPos.asLong(p.cx, p.cz));
            }
            spent = System.nanoTime() - start;
        } while (spent < BUDGET_NANOS && !QUEUE.isEmpty());
        rest = (int) Math.min(MAX_REST_TICKS, spent / BUDGET_NANOS - 1);
    }

    /** Pregunta por UNA estructura de la casilla; true cuando ya se sabe qué hay. No genera chunks: basta con que pueda salir. */
    private static boolean step(Probe p) {
        byte result = ABSENT;
        Holder<Structure> s = p.grid.structures.get(p.next);
        try {
            StructureCheckResult r = p.level.structureManager()
                    .checkStructurePresence(p.grid.chunk(p.level, p.cx, p.cz), s.value(), p.grid.placement, false);
            if (r == StructureCheckResult.START_NOT_PRESENT) {
                if (++p.next < p.grid.structures.size()) return false;
            } else {
                // Un juego con varias candidatas (aldeas de Namek) no dice cuál saldrá hasta que el chunk exista.
                boolean certain = r == StructureCheckResult.START_PRESENT || p.grid.structures.size() == 1;
                int stars = certain ? s.unwrapKey().map(k -> starsOf(k.location())).orElse(0) : 0;
                result = stars > 0 ? (byte) stars : SOME_BALL;
            }
        } catch (RuntimeException ex) {
            // Una estructura rota de un datapack no puede tumbar el servidor por encender un radar.
            Zenkai.LOGGER.error("Radar del Dragón: falló la casilla {},{} de {}", p.cx, p.cz, s.unwrapKey().orElse(null), ex);
        }
        p.grid.cells.put(ChunkPos.asLong(p.cx, p.cz), result);
        return true;
    }

    // ── Auxiliares ───────────────────────────────────────────────────────────

    private static List<Grid> grids(ServerLevel level) {
        return GRIDS.computeIfAbsent(level.dimension(), k -> {
            if (!level.getServer().getWorldData().worldGenOptions().generateStructures()) return List.of();
            var tag = level.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(ModTags.Structures.DRAGON_BALLS);
            if (tag.isEmpty()) return List.of();
            Map<StructurePlacement, Grid> out = new IdentityHashMap<>();
            List<Grid> ordered = new ArrayList<>();
            for (Holder<Structure> s : tag.get()) {
                for (StructurePlacement p : level.getChunkSource().getGeneratorState().getPlacementsForStructure(s)) {
                    if (!(p instanceof RandomSpreadStructurePlacement spread)) continue;
                    out.computeIfAbsent(p, x -> { Grid g = new Grid(spread); ordered.add(g); return g; }).structures.add(s);
                }
            }
            return ordered;
        });
    }

    /** Las estrellas van en el nombre: {@code dragon_ball_4}, {@code namek_village_ball_4}… 0 si no acaba en 1..7. */
    public static int starsOf(ResourceLocation id) {
        String path = id.getPath();
        int d = path.charAt(path.length() - 1) - '0';
        return path.contains("ball_") && d >= 1 && d <= 7 ? d : 0;
    }

    /** 5x5 chunks: con solo el del centro, una esfera en el chunk de al lado aún sin cargar se daría por recogida. */
    private static boolean areaLoaded(ServerLevel level, BlockPos pos) {
        int cx = pos.getX() >> 4, cz = pos.getZ() >> 4;
        if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        for (int x = cx - 2; x <= cx + 2; x++) {
            for (int z = cz - 2; z <= cz + 2; z++) if (level.getChunkSource().getChunkNow(x, z) == null) return false;
        }
        return true;
    }

    private static double flatSqr(BlockPos a, BlockPos b) {
        double dx = a.getX() - b.getX(), dz = a.getZ() - b.getZ();
        return dx * dx + dz * dz;
    }

    /** En un jugador, el siguiente mundo comparte proceso: sin esto heredaría las esferas del anterior. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        GRIDS.clear();
        QUEUE.clear();
        LOCATES.clear();
        rest = 0;
        DragonBallIndex.clear();
    }
}
