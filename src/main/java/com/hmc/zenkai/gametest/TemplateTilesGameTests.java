package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.structure.TemplateTiles;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Objects;

/**
 * Las plantillas grandes (una por estructura desde 2026-12-03) se colocan por trozos en memoria ({@link TemplateTiles}).
 * Este test comprueba, bloque a bloque, que la unión de los trozos es EXACTAMENTE la plantilla: misma posición, mismo
 * estado y mismo NBT de block entity, sin bloques perdidos ni repetidos. Si falla, la estructura saldría con huecos.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TemplateTilesGameTests {
    private TemplateTilesGameTests() {}

    private static final String[] TEMPLATES = {"kami", "otherworld_palace", "kaiosama", "htc"};

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 400)
    public static void tilesReproduceTheWholeTemplate(GameTestHelper h) {
        var mgr = h.getLevel().getStructureManager();
        for (String name : TEMPLATES) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name);
            StructureTemplate full = mgr.get(id).orElse(null);
            h.assertTrue(full != null, "falta la plantilla " + id);

            // Bloques de la plantilla entera, por posición: estado + NBT.
            CompoundTag ft = full.save(new CompoundTag());
            ListTag fpal = ft.getList("palette", Tag.TAG_COMPOUND);
            Long2ObjectOpenHashMap<String> expected = new Long2ObjectOpenHashMap<>();
            for (Tag t : ft.getList("blocks", Tag.TAG_COMPOUND)) {
                CompoundTag b = (CompoundTag) t;
                expected.put(pos(b.getList("pos", Tag.TAG_INT), 0, 0, 0), describe(b, fpal));
            }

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
            }
            h.assertTrue(expected.isEmpty(), name + ": " + expected.size() + " bloques perdidos (vistos " + seen + ")");
        }
        h.succeed();
    }

    private static long pos(ListTag p, int ox, int oy, int oz) {
        return BlockPos.asLong(p.getInt(0) + ox, p.getInt(1) + oy, p.getInt(2) + oz);
    }

    /** Estado real (no el índice: vainilla renumera la paleta al guardar cada plantilla) + NBT del block entity. */
    private static String describe(CompoundTag b, ListTag palette) {
        return palette.getCompound(b.getInt("state")) + "|" + (b.contains("nbt") ? b.getCompound("nbt").toString() : "");
    }
}
