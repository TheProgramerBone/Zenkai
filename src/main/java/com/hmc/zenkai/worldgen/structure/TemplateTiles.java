package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Parte EN MEMORIA una plantilla grande en trozos de {@link #TILE_XZ}×{@link #TILE_Y}×{@link #TILE_XZ}, para colocarla
 * por chunks sin pagar la plantilla entera en cada uno. El archivo sigue siendo UNO ({@code kami.nbt},
 * {@code otherworld_palace.nbt}…): los trozos no existen en disco.
 *
 * <p>Por qué hace falta: {@code StructureTemplate.placeInWorld} pasa la lista ENTERA de bloques por
 * {@code processBlockInfos} (posición, procesadores, un objeto nuevo por bloque) y solo DESPUÉS descarta lo que cae fuera
 * de la caja del chunk. Con Kami en una sola pieza eran 1,2 M de bloques procesados por cada chunk que toca la torre
 * (~50), y el palacio de Yemma (3,8 M) en la reposición de chunks regenerados (P8.5) lo mismo por chunk. Con trozos de
 * 16 de lado, un chunk solo procesa los 1-4 trozos que pisa. Los segmentos viejos de 48 lo hacían a medias y por
 * accidente; aquí sale solo y del tamaño justo.
 *
 * <p>Memoria: tras trocear, la plantilla entera se quita de la caché del {@link StructureTemplateManager}, así que solo
 * vive una copia (los trozos). Por eso el resto del mod pide el TAMAÑO aquí ({@link Tiles#size()}) y no al gestor, que
 * volvería a cargarla entera. La caché se vacía en cada {@code /reload} (un datapack puede cambiar la plantilla), al
 * parar el servidor y, para una plantilla, con {@link #invalidate} ({@code /zenkai struct save}).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class TemplateTiles {
    private TemplateTiles() {}

    /** Lado del trozo en X/Z: 16 = un chunk, así un chunk pisa como mucho 2×2 trozos por capa. */
    public static final int TILE_XZ = 16;
    /** Alto del trozo. No cambia cuánto se procesa por chunk (la columna entera hace falta); solo afina la caja. */
    public static final int TILE_Y = 64;

    /** Un trozo: su índice en la rejilla, su offset dentro de la plantilla y la plantilla recortada. */
    public record Tile(int tx, int ty, int tz, BlockPos offset, StructureTemplate template) {}

    /** Plantilla troceada: tamaño de la original y los trozos que tienen algo (los vacíos no se guardan). */
    public record Tiles(Vec3i size, List<Tile> tiles, Map<Long, Tile> byIndex) {
        public @Nullable Tile tile(int tx, int ty, int tz) {
            return byIndex.get(key(tx, ty, tz));
        }

        public boolean isEmpty() {
            return tiles.isEmpty();
        }
    }

    private static final Map<ResourceLocation, Optional<Tiles>> CACHE = new ConcurrentHashMap<>();
    private static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("Zenkai-Structures");
    /** Recursos de datos del servidor (se fija en cada recarga): de aquí se lee el .nbt en streaming. */
    private static volatile ResourceManager RM;

    /**
     * Los trozos de la plantilla {@code id}, o vacío si no existe. Seguro desde los hilos de worldgen: la primera llamada
     * por plantilla trocea y las demás esperan a ese resultado.
     */
    public static Optional<Tiles> get(StructureTemplateManager mgr, ResourceLocation id) {
        return CACHE.computeIfAbsent(id, k -> {
            Tiles streamed = streamTiles(k);
            if (streamed != null) return Optional.of(streamed);
            Optional<StructureTemplate> full = mgr.get(k);
            if (full.isEmpty()) return Optional.empty();
            Tiles tiles = split(full.get());
            mgr.remove(k);   // una sola copia en memoria: la troceada
            return Optional.of(tiles);
        });
    }

    /**
     * Tamaño de la plantilla {@code id} leyendo SOLO su cabecera del archivo (el resto se salta sin construir objetos).
     * Sirve para las cajas de las estructuras fijas al arrancar el servidor: pedirlo a {@link #get} troceaba el palacio del
     * Otherworld (11 MB) en cada arranque solo para saber cuánto mide, y con 4 GB de heap ya reventaba la memoria.
     * Si ya está troceada se usa esa; si el archivo no se puede leer así, cae a {@link #get}.
     */
    public static Optional<Vec3i> size(net.minecraft.server.MinecraftServer server, StructureTemplateManager mgr,
                                       ResourceLocation id) {
        Optional<Tiles> cached = CACHE.get(id);
        if (cached != null) return cached.map(Tiles::size);
        ResourceLocation file = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "structure/" + id.getPath() + ".nbt");
        int[] out = new int[3];
        int[] n = {0};
        try (java.io.InputStream in = server.getResourceManager().getResource(file).orElseThrow().open()) {
            net.minecraft.nbt.NbtIo.parseCompressed(in, new net.minecraft.nbt.StreamTagVisitor() {
                private static final ValueResult C = ValueResult.CONTINUE;
                @Override public ValueResult visitEnd() { return C; }
                @Override public ValueResult visit(String v) { return C; }
                @Override public ValueResult visit(byte v) { return C; }
                @Override public ValueResult visit(short v) { return C; }
                @Override public ValueResult visit(int v) {
                    if (n[0] < 3) out[n[0]++] = v;   // solo se entra en la lista «size»: los únicos enteros son los suyos
                    return n[0] >= 3 ? ValueResult.BREAK : C;
                }
                @Override public ValueResult visit(long v) { return C; }
                @Override public ValueResult visit(float v) { return C; }
                @Override public ValueResult visit(double v) { return C; }
                @Override public ValueResult visit(byte[] v) { return C; }
                @Override public ValueResult visit(int[] v) { return C; }
                @Override public ValueResult visit(long[] v) { return C; }
                @Override public ValueResult visitList(net.minecraft.nbt.TagType<?> t, int s) { return C; }
                @Override public EntryResult visitEntry(net.minecraft.nbt.TagType<?> t) { return EntryResult.ENTER; }
                @Override public EntryResult visitEntry(net.minecraft.nbt.TagType<?> t, String name) {
                    return name.equals("size") ? EntryResult.ENTER : EntryResult.SKIP;
                }
                @Override public EntryResult visitElement(net.minecraft.nbt.TagType<?> t, int i) { return EntryResult.ENTER; }
                @Override public ValueResult visitContainerEnd() { return C; }
                @Override public ValueResult visitRootEntry(net.minecraft.nbt.TagType<?> t) { return ValueResult.CONTINUE; }
            }, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
        } catch (Exception e) {
            return get(mgr, id).map(Tiles::size);
        }
        if (n[0] < 3) return get(mgr, id).map(Tiles::size);
        return Optional.of(new Vec3i(out[0], out[1], out[2]));
    }

    /** Olvida los trozos de una plantilla (se acaba de reescribir). */
    public static void invalidate(ResourceLocation id) {
        CACHE.remove(id);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) rm -> { RM = rm; CACHE.clear(); });
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        CACHE.clear();
    }

    private static long key(int tx, int ty, int tz) {
        return ((long) tx & 0x1FFFFF) | (((long) ty & 0x1FFFFF) << 21) | (((long) tz & 0x1FFFFF) << 42);
    }

    /**
     * Trocea pasando por el NBT de la plantilla ya cargada (ya pasó por el DataFixer): cada trozo es una plantilla normal
     * con la paleta completa y solo sus bloques y entidades, en coordenadas relativas al trozo. Así la colocación de cada
     * trozo es exactamente la de vainilla (block entities, waterlogging, marcadores de datos).
     */
    public static Tiles split(StructureTemplate full) {
        CompoundTag tag = full.save(new CompoundTag());
        Vec3i size = full.getSize();
        ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
        boolean multiPalette = palette.isEmpty() && tag.contains("palettes", Tag.TAG_LIST);

        Map<Long, ListTag> blocks = new HashMap<>();
        Map<Long, ListTag> entities = new HashMap<>();
        Map<Long, int[]> index = new HashMap<>();

        // Memoria: el NBT de una plantilla grande pesa ~400 bytes por bloque (el palacio del Otherworld, GB), así que NO se
        // copia cada bloque: se reescribe su posición en el propio compuesto (este `tag` es nuestro, lo acaba de crear
        // `save`) y se vacía la lista original. Con copias el pico era el triple y un heap de 2 GB no lo aguantaba.
        ListTag srcBlocks = tag.getList("blocks", Tag.TAG_COMPOUND);
        for (int i = 0, n = srcBlocks.size(); i < n; i++) {
            CompoundTag b = srcBlocks.getCompound(i);
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            int tx = x / TILE_XZ, ty = y / TILE_Y, tz = z / TILE_XZ;
            long k = key(tx, ty, tz);
            index.putIfAbsent(k, new int[]{tx, ty, tz});
            b.put("pos", intList(x - tx * TILE_XZ, y - ty * TILE_Y, z - tz * TILE_XZ));
            blocks.computeIfAbsent(k, kk -> new ListTag()).add(b);
        }
        srcBlocks.clear();
        groupEntities(tag.getList("entities", Tag.TAG_COMPOUND), entities, index);

        List<Tile> tiles = new ArrayList<>();
        Map<Long, Tile> byIndex = new HashMap<>();
        for (Map.Entry<Long, int[]> en : index.entrySet()) {
            int[] i = en.getValue();
            int ox = i[0] * TILE_XZ, oy = i[1] * TILE_Y, oz = i[2] * TILE_XZ;
            CompoundTag tt = new CompoundTag();
            tt.put("size", intList(Math.min(TILE_XZ, size.getX() - ox), Math.min(TILE_Y, size.getY() - oy),
                    Math.min(TILE_XZ, size.getZ() - oz)));
            if (multiPalette) tt.put("palettes", tag.get("palettes"));
            else tt.put("palette", palette);
            // remove: el trozo ya cargado no necesita su NBT, que se libera mientras se siguen cargando los demás.
            ListTag own = blocks.remove(en.getKey());
            tt.put("blocks", own == null ? new ListTag() : own);
            tt.put("entities", entities.getOrDefault(en.getKey(), new ListTag()));
            StructureTemplate part = new StructureTemplate();
            part.load(BuiltInRegistries.BLOCK.asLookup(), tt);
            Tile tile = new Tile(i[0], i[1], i[2], new BlockPos(ox, oy, oz), part);
            tiles.add(tile);
            byIndex.put(en.getKey(), tile);
        }
        return new Tiles(size, List.copyOf(tiles), Map.copyOf(byIndex));
    }

    /** Reparte las entidades de la plantilla por trozo (coordenadas relativas al trozo) y anota los trozos que tocan. */
    private static void groupEntities(ListTag src, Map<Long, ListTag> entities, Map<Long, int[]> index) {
        for (Tag t : src) {
            CompoundTag e = (CompoundTag) t;
            ListTag bp = e.getList("blockPos", Tag.TAG_INT);
            ListTag p = e.getList("pos", Tag.TAG_DOUBLE);
            int tx = Math.floorDiv(bp.getInt(0), TILE_XZ), ty = Math.floorDiv(bp.getInt(1), TILE_Y),
                    tz = Math.floorDiv(bp.getInt(2), TILE_XZ);
            long k = key(tx, ty, tz);
            index.putIfAbsent(k, new int[]{tx, ty, tz});
            int ox = tx * TILE_XZ, oy = ty * TILE_Y, oz = tz * TILE_XZ;
            CompoundTag ne = e.copy();
            ne.put("blockPos", intList(bp.getInt(0) - ox, bp.getInt(1) - oy, bp.getInt(2) - oz));
            ListTag np = new ListTag();
            np.add(net.minecraft.nbt.DoubleTag.valueOf(p.getDouble(0) - ox));
            np.add(net.minecraft.nbt.DoubleTag.valueOf(p.getDouble(1) - oy));
            np.add(net.minecraft.nbt.DoubleTag.valueOf(p.getDouble(2) - oz));
            ne.put("pos", np);
            entities.computeIfAbsent(k, kk -> new ListTag()).add(ne);
        }
    }

    /**
     * Trocea LEYENDO el .nbt en streaming, sin construir nunca el NBT entero ni la plantilla completa: de cada bloque solo
     * se guardan 12 bytes (posición empaquetada + estado) y, si lo tiene, su NBT de block entity. Los trozos se cargan uno a
     * uno desde un NBT pequeño que se descarta. Así el palacio del Otherworld (millones de bloques) cabe en un heap de 2 GB;
     * por el camino de {@link #split} el NBT entero pesaba ~400 bytes por bloque.
     *
     * <p>Devuelve null (= usar el camino de siempre) si no se puede leer así: archivo que no está en los recursos de datos,
     * paleta múltiple, formato raro, o un DataVersion que no es el actual (esos necesitan el DataFixer de vainilla).
     */
    private static @Nullable Tiles streamTiles(ResourceLocation id) {
        ResourceManager rm = RM;
        if (rm == null) return null;
        var res = rm.getResource(ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "structure/" + id.getPath() + ".nbt"));
        if (res.isEmpty()) return null;
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(
                new java.util.zip.GZIPInputStream(res.get().open(), 1 << 16), 1 << 16))) {
            return readStream(in);
        } catch (Exception e) {
            LOGGER.warn("[Zenkai] Lectura en streaming de {} fallida, se usa la carga normal: {}", id, e.toString());
            return null;
        }
    }

    private static @Nullable Tiles readStream(java.io.DataInputStream in) throws java.io.IOException {
        net.minecraft.nbt.NbtAccounter acc = net.minecraft.nbt.NbtAccounter.unlimitedHeap();
        if (in.readByte() != Tag.TAG_COMPOUND) return null;
        in.readUTF();
        CompoundTag root = new CompoundTag();
        long[] pos = new long[0];
        int[] state = new int[0];
        Map<Integer, CompoundTag> blockEntities = new HashMap<>();
        while (true) {
            byte type = in.readByte();
            if (type == Tag.TAG_END) break;
            String name = in.readUTF();
            if (type != Tag.TAG_LIST || !name.equals("blocks")) {
                root.put(name, net.minecraft.nbt.TagTypes.getType(type).load(in, acc));
                continue;
            }
            byte elem = in.readByte();
            int count = in.readInt();
            if (count > 0 && elem != Tag.TAG_COMPOUND) return null;
            pos = new long[Math.max(count, 0)];
            state = new int[pos.length];
            for (int i = 0; i < count; i++) {
                int x = 0, y = 0, z = 0, st = 0;
                while (true) {
                    byte bt = in.readByte();
                    if (bt == Tag.TAG_END) break;
                    String bn = in.readUTF();
                    if (bt == Tag.TAG_LIST && bn.equals("pos")) {
                        if (in.readByte() != Tag.TAG_INT || in.readInt() != 3) return null;
                        x = in.readInt(); y = in.readInt(); z = in.readInt();
                    } else if (bt == Tag.TAG_INT && bn.equals("state")) {
                        st = in.readInt();
                    } else if (bt == Tag.TAG_COMPOUND && bn.equals("nbt")) {
                        blockEntities.put(i, (CompoundTag) net.minecraft.nbt.TagTypes.getType(bt).load(in, acc));
                    } else {
                        net.minecraft.nbt.TagTypes.getType(bt).load(in, acc);
                    }
                }
                pos[i] = ((long) x & 0x1FFFFF) | (((long) y & 0x1FFFFF) << 21) | (((long) z & 0x1FFFFF) << 42);
                state[i] = st;
            }
        }
        // Lo que necesita el DataFixer de vainilla se carga por el camino normal.
        if (!root.contains("DataVersion", Tag.TAG_INT)
                || root.getInt("DataVersion") != net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion()
                || !root.contains("palette", Tag.TAG_LIST) || !root.contains("size", Tag.TAG_LIST)) return null;

        ListTag sz = root.getList("size", Tag.TAG_INT);
        Vec3i size = new Vec3i(sz.getInt(0), sz.getInt(1), sz.getInt(2));
        ListTag palette = root.getList("palette", Tag.TAG_COMPOUND);
        int nTx = Math.max(1, (size.getX() + TILE_XZ - 1) / TILE_XZ);
        int nTy = Math.max(1, (size.getY() + TILE_Y - 1) / TILE_Y);
        int nTz = Math.max(1, (size.getZ() + TILE_XZ - 1) / TILE_XZ);
        if ((long) nTx * nTy * nTz >= Integer.MAX_VALUE) return null;

        // Se ordena por trozo (clave en los 32 bits altos, índice del bloque en los bajos): el orden dentro del trozo se mantiene.
        int n = pos.length;
        long[] order = new long[n];
        for (int i = 0; i < n; i++) {
            long p = pos[i];
            int x = (int) (p & 0x1FFFFF), y = (int) ((p >> 21) & 0x1FFFFF), z = (int) ((p >> 42) & 0x1FFFFF);
            long lin = ((long) (y / TILE_Y) * nTz + z / TILE_XZ) * nTx + x / TILE_XZ;
            order[i] = (lin << 32) | i;
        }
        java.util.Arrays.sort(order);

        Map<Long, ListTag> entities = new HashMap<>();
        Map<Long, int[]> entityOnly = new HashMap<>();
        groupEntities(root.getList("entities", Tag.TAG_COMPOUND), entities, entityOnly);

        List<Tile> tiles = new ArrayList<>();
        Map<Long, Tile> byIndex = new HashMap<>();
        int from = 0;
        while (from < n) {
            long lin = order[from] >>> 32;
            int to = from;
            while (to < n && (order[to] >>> 32) == lin) to++;
            int tx = (int) (lin % nTx), tz = (int) ((lin / nTx) % nTz), ty = (int) (lin / ((long) nTx * nTz));
            int ox = tx * TILE_XZ, oy = ty * TILE_Y, oz = tz * TILE_XZ;
            ListTag list = new ListTag();
            for (int j = from; j < to; j++) {
                int i = (int) order[j];
                long p = pos[i];
                CompoundTag b = new CompoundTag();
                b.put("pos", intList((int) (p & 0x1FFFFF) - ox, (int) ((p >> 21) & 0x1FFFFF) - oy, (int) ((p >> 42) & 0x1FFFFF) - oz));
                b.putInt("state", state[i]);
                CompoundTag be = blockEntities.get(i);
                if (be != null) b.put("nbt", be);
                list.add(b);
            }
            long k = key(tx, ty, tz);
            entityOnly.remove(k);
            addTile(tiles, byIndex, size, palette, list, entities.remove(k), tx, ty, tz);
            from = to;
        }
        // Trozos que solo tienen entidades.
        for (Map.Entry<Long, int[]> en : entityOnly.entrySet()) {
            int[] i = en.getValue();
            addTile(tiles, byIndex, size, palette, new ListTag(), entities.remove(en.getKey()), i[0], i[1], i[2]);
        }
        return new Tiles(size, List.copyOf(tiles), Map.copyOf(byIndex));
    }

    private static void addTile(List<Tile> tiles, Map<Long, Tile> byIndex, Vec3i size, ListTag palette, ListTag blocks,
                                @Nullable ListTag ents, int tx, int ty, int tz) {
        int ox = tx * TILE_XZ, oy = ty * TILE_Y, oz = tz * TILE_XZ;
        CompoundTag tt = new CompoundTag();
        tt.put("size", intList(Math.min(TILE_XZ, size.getX() - ox), Math.min(TILE_Y, size.getY() - oy),
                Math.min(TILE_XZ, size.getZ() - oz)));
        tt.put("palette", palette);
        tt.put("blocks", blocks);
        tt.put("entities", ents == null ? new ListTag() : ents);
        StructureTemplate part = new StructureTemplate();
        part.load(BuiltInRegistries.BLOCK.asLookup(), tt);
        Tile tile = new Tile(tx, ty, tz, new BlockPos(ox, oy, oz), part);
        tiles.add(tile);
        byIndex.put(key(tx, ty, tz), tile);
    }

    private static ListTag intList(int a, int b, int c) {
        ListTag l = new ListTag();
        l.add(net.minecraft.nbt.IntTag.valueOf(a));
        l.add(net.minecraft.nbt.IntTag.valueOf(b));
        l.add(net.minecraft.nbt.IntTag.valueOf(c));
        return l;
    }
}
