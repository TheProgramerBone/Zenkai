package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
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

    /**
     * Los trozos de la plantilla {@code id}, o vacío si no existe. Seguro desde los hilos de worldgen: la primera llamada
     * por plantilla trocea y las demás esperan a ese resultado.
     */
    public static Optional<Tiles> get(StructureTemplateManager mgr, ResourceLocation id) {
        return CACHE.computeIfAbsent(id, k -> {
            Optional<StructureTemplate> full = mgr.get(k);
            if (full.isEmpty()) return Optional.empty();
            Tiles tiles = split(full.get());
            mgr.remove(k);   // una sola copia en memoria: la troceada
            return Optional.of(tiles);
        });
    }

    /** Olvida los trozos de una plantilla (se acaba de reescribir). */
    public static void invalidate(ResourceLocation id) {
        CACHE.remove(id);
    }

    @SubscribeEvent
    public static void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener((ResourceManagerReloadListener) rm -> CACHE.clear());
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

        for (Tag t : tag.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
            int tx = x / TILE_XZ, ty = y / TILE_Y, tz = z / TILE_XZ;
            long k = key(tx, ty, tz);
            index.putIfAbsent(k, new int[]{tx, ty, tz});
            CompoundTag nb = b.copy();
            nb.put("pos", intList(x - tx * TILE_XZ, y - ty * TILE_Y, z - tz * TILE_XZ));
            blocks.computeIfAbsent(k, kk -> new ListTag()).add(nb);
        }
        for (Tag t : tag.getList("entities", Tag.TAG_COMPOUND)) {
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
            tt.put("blocks", blocks.getOrDefault(en.getKey(), new ListTag()));
            tt.put("entities", entities.getOrDefault(en.getKey(), new ListTag()));
            StructureTemplate part = new StructureTemplate();
            part.load(BuiltInRegistries.BLOCK.asLookup(), tt);
            Tile tile = new Tile(i[0], i[1], i[2], new BlockPos(ox, oy, oz), part);
            tiles.add(tile);
            byIndex.put(en.getKey(), tile);
        }
        return new Tiles(size, List.copyOf(tiles), Map.copyOf(byIndex));
    }

    private static ListTag intList(int a, int b, int c) {
        ListTag l = new ListTag();
        l.add(net.minecraft.nbt.IntTag.valueOf(a));
        l.add(net.minecraft.nbt.IntTag.valueOf(b));
        l.add(net.minecraft.nbt.IntTag.valueOf(c));
        return l;
    }
}
