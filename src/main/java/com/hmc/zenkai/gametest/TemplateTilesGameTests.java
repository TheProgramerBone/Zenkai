package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.structure.TemplateTiles;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Las plantillas grandes (una por estructura desde 2026-12-03) se colocan por trozos en memoria ({@link TemplateTiles}).
 * Este test comprueba, bloque a bloque, que la unión de los trozos es EXACTAMENTE la plantilla: misma posición, mismo
 * estado y mismo NBT de block entity, sin bloques perdidos ni repetidos, y cada entidad en su sitio. Si falla, la
 * estructura saldría con huecos.
 *
 * Usa una plantilla hecha aquí, que cruza las fronteras de trozo, y la real más pequeña ({@code htc}). Hasta 2026-12-08
 * recorría además las tres gigantes y ella sola se llevaba unos 22 de los 32 s de la fase de pruebas; de esas solo se
 * comprueba que sigan en el mod, sin cargarlas.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TemplateTilesGameTests {
    private TemplateTilesGameTests() {}

    private static final String[] GIANTS = {"kami", "otherworld_palace", "kaiosama"};

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tilesReproduceTheWholeTemplate(GameTestHelper h) {
        for (String name : GIANTS) {
            ResourceLocation file = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "structure/" + name + ".nbt");
            h.assertTrue(h.getLevel().getServer().getResourceManager().getResource(file).isPresent(), "falta " + file);
        }
        StructureTemplate made = synthetic();
        // Que la plantilla de prueba llegue llena: vacía, la comparación pasaría sin comprobar nada.
        CompoundTag saved = made.save(new CompoundTag());
        h.assertTrue(saved.getList("blocks", Tag.TAG_COMPOUND).size() == 96 && saved.getList("entities", Tag.TAG_COMPOUND).size() == 1
                && TemplateTiles.split(made).tiles().size() == 18, "la plantilla de prueba no cubre lo que dice");
        checkSplit(h, "de prueba", made);
        StructureTemplate htc = h.getLevel().getStructureManager()
                .get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "htc")).orElse(null);
        h.assertTrue(htc != null, "falta la plantilla htc");
        checkSplit(h, "htc", htc);
        h.succeed();
    }

    /**
     * 40×70×35: tres trozos en X y en Z y dos en altura. Bloques a los dos lados de cada frontera, con estados que llevan
     * propiedades, un cofre con contenido y una entidad al otro lado de las tres.
     */
    private static StructureTemplate synthetic() {
        ListTag palette = new ListTag();
        BlockState[] states = { Blocks.STONE.defaultBlockState(), Blocks.CHEST.defaultBlockState(),
                Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST) };
        for (BlockState state : states) palette.add(NbtUtils.writeBlockState(state));
        ListTag blocks = new ListTag();
        int i = 0;
        for (int x : new int[] {0, 15, 16, 31, 32, 39}) {
            for (int y : new int[] {0, 63, 64, 69}) {
                for (int z : new int[] {0, 15, 16, 34}) {
                    CompoundTag block = new CompoundTag();
                    block.put("pos", ints(x, y, z));
                    int state = i++ % states.length;
                    block.putInt("state", state);
                    if (states[state].is(Blocks.CHEST)) {
                        CompoundTag nbt = new CompoundTag();
                        nbt.putString("id", "minecraft:chest");
                        nbt.putString("CustomName", "\"" + x + " " + y + " " + z + "\"");
                        block.put("nbt", nbt);
                    }
                    blocks.add(block);
                }
            }
        }
        CompoundTag stand = new CompoundTag();
        stand.putString("id", "minecraft:armor_stand");
        CompoundTag entity = new CompoundTag();
        ListTag at = new ListTag();
        for (double d : new double[] {17.5, 64, 33.5}) at.add(DoubleTag.valueOf(d));
        entity.put("pos", at);
        entity.put("blockPos", ints(17, 64, 33));
        entity.put("nbt", stand);
        ListTag entities = new ListTag();
        entities.add(entity);

        CompoundTag tag = new CompoundTag();
        tag.put("size", ints(40, 70, 35));
        tag.put("palette", palette);
        tag.put("blocks", blocks);
        tag.put("entities", entities);
        StructureTemplate template = new StructureTemplate();
        template.load(BuiltInRegistries.BLOCK.asLookup(), tag);
        return template;
    }

    private static ListTag ints(int a, int b, int c) {
        ListTag list = new ListTag();
        for (int v : new int[] {a, b, c}) list.add(IntTag.valueOf(v));
        return list;
    }

    private static void checkSplit(GameTestHelper h, String name, StructureTemplate full) {
        // Bloques de la plantilla entera, por posición: estado + NBT.
        CompoundTag ft = full.save(new CompoundTag());
        ListTag fpal = ft.getList("palette", Tag.TAG_COMPOUND);
        Long2ObjectOpenHashMap<String> expected = new Long2ObjectOpenHashMap<>();
        for (Tag t : ft.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            expected.put(pos(b.getList("pos", Tag.TAG_INT), 0, 0, 0), describe(b, fpal));
        }
        List<String> entities = new ArrayList<>(entities(ft, BlockPos.ZERO));

        TemplateTiles.Tiles tiles = TemplateTiles.split(full);
        h.assertTrue(tiles.size().equals(full.getSize()), name + ": tamaño distinto");
        int seen = 0;
        for (TemplateTiles.Tile tile : tiles.tiles()) {
            CompoundTag tt = tile.template().save(new CompoundTag());
            ListTag tpal = tt.getList("palette", Tag.TAG_COMPOUND);
            BlockPos o = tile.offset();
            for (Tag t : tt.getList("blocks", Tag.TAG_COMPOUND)) {
                CompoundTag b = (CompoundTag) t;
                long k = pos(b.getList("pos", Tag.TAG_INT), o.getX(), o.getY(), o.getZ());
                String want = expected.remove(k);
                h.assertTrue(want != null, name + ": bloque sobrante o repetido en " + BlockPos.of(k));
                h.assertTrue(Objects.equals(want, describe(b, tpal)), name + ": bloque distinto en " + BlockPos.of(k));
                seen++;
            }
            for (String e : entities(tt, o)) h.assertTrue(entities.remove(e), name + ": entidad sobrante o movida " + e);
        }
        h.assertTrue(expected.isEmpty(), name + ": " + expected.size() + " bloques perdidos (vistos " + seen + ")");
        h.assertTrue(entities.isEmpty(), name + ": entidades perdidas " + entities);
    }

    /** Cada entidad como «id en posición», con la posición ya llevada a coordenadas de la plantilla entera. */
    private static List<String> entities(CompoundTag template, BlockPos offset) {
        List<String> out = new ArrayList<>();
        for (Tag t : template.getList("entities", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) t;
            ListTag p = e.getList("pos", Tag.TAG_DOUBLE);
            out.add(e.getCompound("nbt").getString("id") + " en " + (p.getDouble(0) + offset.getX()) + ", "
                    + (p.getDouble(1) + offset.getY()) + ", " + (p.getDouble(2) + offset.getZ()));
        }
        return out;
    }

    private static long pos(ListTag p, int ox, int oy, int oz) {
        return BlockPos.asLong(p.getInt(0) + ox, p.getInt(1) + oy, p.getInt(2) + oz);
    }

    /** Estado real (no el índice: vainilla renumera la paleta al guardar cada plantilla) + NBT del block entity. */
    private static String describe(CompoundTag b, ListTag palette) {
        return palette.getCompound(b.getInt("state")) + "|" + (b.contains("nbt") ? b.getCompound("nbt").toString() : "");
    }
}
