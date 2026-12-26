package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.teleport.InstantTransmissionAttachment;
import com.hmc.zenkai.feature.master.scene.MasterScene;
import com.hmc.zenkai.feature.master.scene.MasterScenes;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacement;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Kaio-sama escucha el universo y te apunta dónde queda la estructura que elijas, de vanilla o de cualquier mod. Una por
 * semana, y solo si la encuentra. Lo que no debe revelar va en el tag {@code zenkai:hidden_from_kaio} o en la lista
 * {@code kaio.banned_structures} de la config del servidor. Cada ubicación se entrega una sola vez en el mundo
 * ({@link MasterFavors#revealed}): pida quien pida ese tipo otra vez, sale la siguiente más cercana que no tenga nadie.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class KaioStructures {
    private KaioStructures() {}

    public static final String MASTER = "kaio", SERVICE = "locate", RECALL = "recall";
    private static final String FAVOR = SimpleMasterService.favor(MASTER, SERVICE);
    /** El alcance de /locate, en separaciones de la estructura (no en chunks). */
    private static final int MAX_RINGS = 100;
    /**
     * La búsqueda se reparte en ticks. {@code findNearestMapStructure} mira las 40.000 posiciones de golpe y sin resultado paró
     * el servidor 53 s en un mundo plano y más de 8 minutos en Namek, donde cada una cuesta calcular el terreno.
     */
    private static final long BUDGET_NANOS = 15_000_000L;
    private static final int MAX_TICKS = 1200;
    private static final int MIN_LISTEN_TICKS = 60;
    /**
     * Trabajo real máximo por petición. Una sola posición no se puede partir y puede pasarse del presupuesto (medido 0,75 s en
     * Namek): después de una cara se descansa en proporción, y al llegar a este total Kaio se rinde sin cobrar.
     */
    private static final long MAX_WORK_NANOS = 10_000_000_000L;

    /** Una por jugador; se atienden de una en una para que el presupuesto sea del servidor y no de cada quien. */
    private static final Map<UUID, Search> SEARCHES = new LinkedHashMap<>();

    /** Las estructuras que Kaio puede buscar en una dimensión. */
    public record Realm(ResourceLocation dimension, List<ResourceLocation> structures) {}

    public static @Nullable Component lock(ServerPlayer sp) {
        if (SEARCHES.containsKey(sp.getUUID())) return Component.translatable("messages.zenkai.kaio.locate.busy");
        return SimpleMasterService.waiting(sp, FAVOR, ServerConfig.kaioLocationDays(), "master.zenkai.service.wait");
    }

    /** Abre el selector. No gasta nada: eso lo hace {@link #request}. */
    public static void open(ServerPlayer sp, int entityId) {
        PacketDistributor.sendToPlayer(sp, new KaioStructuresPayload(entityId, realms(sp)));
    }

    public static List<Realm> realms(ServerPlayer sp) {
        List<Realm> out = new ArrayList<>();
        for (ServerLevel level : sp.server.getAllLevels()) {
            if (!visited(sp, level)) continue;
            List<ResourceLocation> ids = structures(level).stream()
                    .flatMap(h -> h.unwrapKey().stream()).map(ResourceKey::location)
                    .sorted(Comparator.comparing(ResourceLocation::toString)).toList();
            if (!ids.isEmpty()) out.add(new Realm(level.dimension().location(), ids));
        }
        return out;
    }

    /** Lo que Kaio ya apuntó en este mundo, a quien fuera, ordenado por dimensión y estructura. */
    public static List<KaioNote> revealedNotes(MinecraftServer server) {
        List<KaioNote> out = new ArrayList<>();
        for (MasterFavors.Revealed revealed : MasterFavors.allRevealed(server)) {
            String entry = revealed.entry();
            String[] part = entry.split("\\|");   // dimensión | estructura | posición
            if (part.length != 3) continue;
            ResourceLocation dimension = ResourceLocation.tryParse(part[0]), structure = ResourceLocation.tryParse(part[1]);
            if (dimension == null || structure == null) continue;
            BlockPos pos = BlockPos.of(Long.parseLong(part[2]));
            out.add(new KaioNote(structure, dimension, pos.getX(), pos.getZ(), revealed.requester()));
        }
        out.sort(Comparator.comparing((KaioNote n) -> n.dimension().toString()).thenComparing(n -> n.structure().toString())
                .thenComparingInt(KaioNote::x).thenComparingInt(KaioNote::z));
        return out;
    }

    public static @Nullable Component recallLock(ServerPlayer sp) {
        return MasterFavors.allRevealed(sp.server).isEmpty() ? Component.translatable("master.zenkai.kaio.service.recall.none") : null;
    }

    public static void openRecall(ServerPlayer sp, int entityId) {
        PacketDistributor.sendToPlayer(sp, new KaioRecallPayload(entityId, revealedNotes(sp.server)));
    }

    /**
     * Vuelve a entregar la nota de una ubicación ya apuntada, sin coste ni plazo. Lo pedido llega de un cliente: solo vale si
     * de verdad está apuntado en el mundo, y el nombre (el de quien la pidió) lo pone el servidor.
     */
    public static boolean recall(ServerPlayer sp, ResourceLocation dimension, ResourceLocation structure, int x, int z) {
        KaioNote note = revealedNotes(sp.server).stream()
                .filter(n -> n.dimension().equals(dimension) && n.structure().equals(structure) && n.x() == x && n.z() == z)
                .findFirst().orElse(null);
        if (note == null) return false;
        giveNote(sp, note);
        MasterReply.say(sp, MASTER, Component.translatable("messages.zenkai.kaio.recall", KaioNote.structureName(structure), note.coords())
                .withStyle(ChatFormatting.GREEN));
        return true;
    }

    private static void giveNote(ServerPlayer sp, KaioNote note) {
        ItemStack stack = new ItemStack(ModItems.KAIO_NOTE.get());
        stack.set(ModDataComponents.KAIO_NOTE.get(), note);
        SimpleMasterService.give(sp, stack);
    }

    /** Solo dimensiones que ya pisó: el mismo registro de la Transmisión Instantánea, que se lleva aunque no tenga la skill. */
    private static boolean visited(ServerPlayer sp, ServerLevel level) {
        return InstantTransmissionAttachment.get(sp).hasVisitedDimension(level.dimension());
    }

    /** Las que de verdad pueden salir ahí: su grupo está activo en el generador y alguno de sus biomas existe. */
    public static List<Holder<Structure>> structures(ServerLevel level) {
        var source = level.getChunkSource();
        var biomes = source.getGenerator().getBiomeSource().possibleBiomes();
        var banned = ServerConfig.kaioBannedStructures();
        return source.getGeneratorState().possibleStructureSets().stream()
                .flatMap(set -> set.value().structures().stream())
                .map(entry -> entry.structure())
                .filter(s -> !s.is(ModTags.Structures.HIDDEN_FROM_KAIO))
                .filter(s -> s.unwrapKey().map(k -> !isBanned(k.location(), banned)).orElse(true))
                .filter(s -> s.value().biomes().stream().anyMatch(biomes::contains))
                .distinct().toList();
    }

    /** Entradas de la lista: un id entero ({@code minecraft:mansion}) o un mod completo ({@code unmod:*}). */
    public static boolean isBanned(ResourceLocation id, List<? extends String> banned) {
        for (String raw : banned) {
            String entry = raw.trim();
            if (entry.equals(id.toString()) || entry.equals(id.getNamespace() + ":*")) return true;
        }
        return false;
    }

    /** Empieza a buscar; la nota llega al terminar, y solo entonces se gasta la semana. Revalida lo pedido: llega de un cliente. */
    public static boolean request(ServerPlayer sp, int entityId, ResourceLocation dimension, ResourceLocation structure) {
        if (lock(sp) != null) return false;
        ServerLevel level = sp.server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        if (level == null || !visited(sp, level)) return false;
        Holder<Structure> wanted = structures(level).stream()
                .filter(h -> h.unwrapKey().map(k -> k.location().equals(structure)).orElse(false)).findFirst().orElse(null);
        if (wanted == null) return false;
        // Mundo creado sin estructuras: no hay nada que encontrar.
        if (!sp.server.getWorldData().worldGenOptions().generateStructures()) {
            MasterReply.say(sp, MASTER, notFound(structure));
            return false;
        }
        Search search = new Search(level, wanted, origin(sp, level), structure, entityId);
        search.known.addAll(MasterFavors.revealed(sp, revealKey(level, structure)));
        SEARCHES.put(sp.getUUID(), search);
        MasterReply.say(sp, MASTER, Component.translatable("messages.zenkai.kaio.locate.busy"));
        return true;
    }

    private static String revealKey(ServerLevel level, ResourceLocation structure) {
        return level.dimension().location() + "|" + structure;
    }

    private static Component notFound(ResourceLocation structure) {
        return Component.translatable("messages.zenkai.kaio.locate.none", KaioNote.structureName(structure)).withStyle(ChatFormatting.YELLOW);
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        var it = SEARCHES.entrySet().iterator();
        if (!it.hasNext()) return;
        var entry = it.next();
        ServerPlayer sp = e.getServer().getPlayerList().getPlayer(entry.getKey());
        Search search = entry.getValue();
        if (sp == null) { it.remove(); return; }
        try {
            if (!search.done && !search.advance()) return;
            search.done = true;
            if (stillListening(sp, search)) return;
        } catch (RuntimeException ex) {
            // Una estructura rota de otro mod no puede tumbar el servidor por preguntarle a Kaio.
            Zenkai.LOGGER.error("Kaio-sama: falló la búsqueda de {} en {}", search.id, search.level.dimension().location(), ex);
            search.found = null;
        }
        it.remove();
        finish(sp, search);
    }

    /** Kaio escuchando para este jugador, o null si se fue o la petición vino por otro camino. */
    private static @Nullable ZenkaiMasterEntity listener(ServerPlayer sp, Search search) {
        return sp.level().getEntity(search.entityId) instanceof ZenkaiMasterEntity master && master.scene() != null
                && master.scene().player == sp && master.scene().scene == MasterScene.KAIO_LISTEN ? master : null;
    }

    /** La búsqueda suele durar un par de ticks: sin este mínimo el gesto ni se vería. */
    private static boolean stillListening(ServerPlayer sp, Search search) {
        ZenkaiMasterEntity master = listener(sp, search);
        return master != null && master.scene().tick < MIN_LISTEN_TICKS;
    }

    private static void finish(ServerPlayer sp, Search search) {
        // Otro jugador pudo recibir esa misma mientras se buscaba: se vuelve a buscar saltándola.
        if (search.found != null && MasterFavors.revealed(sp, revealKey(search.level, search.id)).contains(search.found.asLong())) {
            Search again = new Search(search.level, search.wanted, search.from, search.id, search.entityId);
            again.known.addAll(MasterFavors.revealed(sp, revealKey(search.level, search.id)));
            SEARCHES.put(sp.getUUID(), again);
            return;
        }
        ZenkaiMasterEntity master = listener(sp, search);
        if (search.found == null) {
            MasterChat.send(sp, MASTER, notFound(search.id));
            if (master != null) master.endScene();
        } else {
            KaioNote note = new KaioNote(search.id, search.level.dimension().location(), search.found.getX(), search.found.getZ(),
                    sp.getGameProfile().getName());
            // Se apunta ya, aunque la nota llegue al final del gesto: nadie más puede llevarse esta ubicación.
            MasterFavors.mark(sp, FAVOR);
            MasterFavors.reveal(sp, revealKey(search.level, search.id), search.found.asLong());
            Consumer<ServerPlayer> deliver = p -> {
                giveNote(p, note);
                MasterChat.send(p, MASTER, Component.translatable("messages.zenkai.kaio.locate", KaioNote.structureName(search.id), note.coords())
                        .withStyle(ChatFormatting.GREEN));
            };
            // Si se aleja, la nota le llega igual: la semana ya está gastada.
            if (master != null) MasterScenes.play(master, sp, MasterScene.KAIO_FOUND, ItemStack.EMPTY, deliver, deliver);
            else deliver.accept(sp);
        }
    }

    /** El recorrido por anillos de ChunkGenerator.getNearestGeneratedStructure, que se puede dejar a medias. */
    public static final class Search {
        private final ServerLevel level;
        private final Holder<Structure> wanted;
        private final BlockPos from;
        private final ResourceLocation id;
        private final int entityId;
        private final List<RandomSpreadStructurePlacement> spreads = new ArrayList<>();
        private boolean started, done;
        private int ring, placement, step, ticks, rest;
        private long worked;
        private @Nullable BlockPos found;
        /** Ubicaciones que ya se entregaron a alguien: se saltan. */
        private final Set<Long> known = new HashSet<>();

        public Search(ServerLevel level, Holder<Structure> wanted, BlockPos from, ResourceLocation id, int entityId) {
            this.level = level;
            this.wanted = wanted;
            this.from = from;
            this.id = id;
            this.entityId = entityId;
        }

        public @Nullable BlockPos found() { return found; }

        /** Avanza lo que cabe en un tick; true al terminar, con o sin resultado. */
        public boolean advance() {
            if (++ticks > MAX_TICKS) return giveUp();
            if (rest > 0) { rest--; return false; }
            long start = System.nanoTime();
            boolean done = work(start);
            long spent = System.nanoTime() - start;
            worked += spent;
            if (done) return true;
            rest = (int) (spent / BUDGET_NANOS) - 1;
            return worked >= MAX_WORK_NANOS && giveUp();
        }

        private boolean giveUp() {
            Zenkai.LOGGER.warn("Kaio-sama: búsqueda de {} en {} abandonada tras {} ms de trabajo ({} anillos). Si se repite, "
                    + "ponla en kaio.banned_structures.", id, level.dimension().location(), worked / 1_000_000, ring);
            return true;
        }

        private boolean work(long start) {
            if (!started) { started = true; prepare(); }
            while (System.nanoTime() - start < BUDGET_NANOS) {
                // El anillo se acaba entero: el primero que aparece no tiene por qué ser el más cercano.
                if (ring > MAX_RINGS || step == 0 && placement == 0 && found != null || spreads.isEmpty()) return true;
                var spread = spreads.get(placement);
                check(spread, step);
                if (++step < Math.max(1, ring * 8)) continue;
                step = 0;
                if (++placement < spreads.size()) continue;
                placement = 0;
                ring++;
            }
            return false;
        }

        private void prepare() {
            for (StructurePlacement p : level.getChunkSource().getGeneratorState().getPlacementsForStructure(wanted)) {
                if (p instanceof RandomSpreadStructurePlacement spread) spreads.add(spread);
            }
            // Las fortalezas van en anillos ya calculados por el juego: ahí la búsqueda de vanilla es inmediata.
            if (spreads.isEmpty()) {
                var hit = level.getChunkSource().getGenerator()
                        .findNearestMapStructure(level, HolderSet.direct(wanted), from, MAX_RINGS, false);
                if (hit != null && !known.contains(hit.getFirst().asLong())) found = hit.getFirst();
            }
        }

        /** Casilla {@code i} del borde del anillo, dando la vuelta por sus cuatro lados. */
        private void check(RandomSpreadStructurePlacement spread, int i) {
            int dx = 0, dz = 0;
            if (ring > 0) {
                int side = i / (ring * 2), along = i % (ring * 2) - ring;
                dx = switch (side) { case 0 -> along; case 1 -> ring; case 2 -> -along; default -> -ring; };
                dz = switch (side) { case 0 -> -ring; case 1 -> along; case 2 -> ring; default -> -along; };
            }
            ChunkPos chunk = spread.getPotentialStructureChunk(level.getChunkSource().getGeneratorState().getLevelSeed(),
                    SectionPos.blockToSectionCoord(from.getX()) + spread.spacing() * dx,
                    SectionPos.blockToSectionCoord(from.getZ()) + spread.spacing() * dz);
            var manager = level.structureManager();
            var result = manager.checkStructurePresence(chunk, wanted.value(), spread, false);
            if (result == StructureCheckResult.START_NOT_PRESENT) return;
            if (result != StructureCheckResult.START_PRESENT) {
                var access = level.getChunk(chunk.x, chunk.z, ChunkStatus.STRUCTURE_STARTS);
                var start = manager.getStartForStructure(SectionPos.bottomOf(access), wanted.value(), access);
                if (start == null || !start.isValid()) return;
            }
            BlockPos pos = spread.getLocatePos(chunk);
            if (known.contains(pos.asLong())) return;
            if (found == null || flat(pos) < flat(found)) found = pos;
        }

        private double flat(BlockPos p) { return from.distSqr(p.atY(from.getY())); }
    }

    /** Desde el punto de reaparición; si está en otra dimensión, desde el spawn del mundo. */
    private static BlockPos origin(ServerPlayer sp, Level level) {
        BlockPos bed = sp.getRespawnPosition();
        return bed != null && sp.getRespawnDimension() == level.dimension() ? bed : level.getSharedSpawnPos();
    }

    public static void forget(UUID id) { SEARCHES.remove(id); }
}
