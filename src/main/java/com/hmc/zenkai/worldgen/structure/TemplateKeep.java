package com.hmc.zenkai.worldgen.structure;

import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lo que un guardado desde el mundo NO puede ver y hay que traer de la versión anterior de la plantilla:
 * <ul>
 *   <li><b>Anclas</b> (bloques de estructura en modo Data): colocar la estructura las consume y en el mundo queda aire.</li>
 *   <li><b>Huecos</b> ({@code structure_void}, «no tocar»): en el mundo son aire como cualquier otro, y guardados como
 *   aire borrarían lo que hubiera al colocar.</li>
 * </ul>
 * Reglas: un hueco vuelve si la celda sigue en aire; un ancla vuelve si su celda está en aire y no se ha puesto otra con
 * el mismo nombre en otro sitio (se movió). Para QUITAR un ancla se deja {@code structure_void} (o cualquier otro bloque)
 * en su celda. Solo se aplica si las dos versiones miden lo mismo. Trabaja sobre el NBT: es lógica pura, sin mundo.
 */
public final class TemplateKeep {
    private TemplateKeep() {}

    private static final String STRUCTURE_BLOCK = "minecraft:structure_block";

    public record Anchor(int x, int y, int z, CompoundTag state, CompoundTag nbt) {}

    /** Resumen compacto de la versión anterior: no retiene su NBT (una plantilla gigante ocupa cientos de MB). */
    public record Previous(Vec3i size, BitSet cells, List<Anchor> anchors) {}

    /** Cuántas anclas y huecos se conservaron. */
    public record Kept(int anchors, int voids) {}

    public static Previous read(CompoundTag old) {
        Vec3i size = size(old);
        ListTag palette = old.getList("palette", Tag.TAG_COMPOUND);
        BitSet cells = new BitSet();
        List<Anchor> anchors = new ArrayList<>();
        for (Tag t : old.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            cells.set(index(size, pos));
            if (isAnchor(palette, b)) {
                anchors.add(new Anchor(pos.getInt(0), pos.getInt(1), pos.getInt(2),
                        palette.getCompound(b.getInt("state")).copy(), b.getCompound("nbt").copy()));
            }
        }
        return new Previous(size, cells, anchors);
    }

    /** Modifica {@code fresh} (el guardado recién hecho) con lo que haya que conservar de {@code previous}. */
    public static Kept apply(Previous previous, CompoundTag fresh) {
        Vec3i size = size(fresh);
        ListTag palette = fresh.getList("palette", Tag.TAG_COMPOUND);
        if (!size.equals(previous.size()) || palette.isEmpty()) return new Kept(0, 0);

        Set<Integer> previousAnchorCells = new HashSet<>();
        for (Anchor a : previous.anchors()) {
            previousAnchorCells.add(index(size, a.x(), a.y(), a.z()));
        }

        // Una pasada: se quitan los huecos (lista nueva: borrar de a uno en millones sería cuadrático) y se anotan las
        // celdas de ancla que siguen en aire y las anclas puestas en sitios nuevos.
        ListTag blocks = new ListTag();
        Map<Integer, CompoundTag> airAtAnchor = new HashMap<>();
        Map<String, Integer> moved = new HashMap<>();
        int voids = 0;
        for (Tag t : fresh.getList("blocks", Tag.TAG_COMPOUND)) {
            CompoundTag b = (CompoundTag) t;
            int cell = index(size, b.getList("pos", Tag.TAG_INT));
            boolean air = isAir(palette.getCompound(b.getInt("state")).getString("Name"));
            if (air && !previous.cells().get(cell)) {
                voids++;
                continue;
            }
            if (previousAnchorCells.contains(cell)) {
                if (air) airAtAnchor.put(cell, b);
            } else if (isAnchor(palette, b)) {
                moved.merge(b.getCompound("nbt").getString("metadata"), 1, Integer::sum);
            }
            blocks.add(b);
        }

        int anchors = 0;
        for (Anchor a : previous.anchors()) {
            CompoundTag cell = airAtAnchor.get(index(size, a.x(), a.y(), a.z()));
            if (cell == null) continue;
            String name = a.nbt().getString("metadata");
            if (moved.getOrDefault(name, 0) > 0) {
                moved.merge(name, -1, Integer::sum);
                continue;
            }
            int state = palette.indexOf(a.state());
            if (state < 0) {
                state = palette.size();
                palette.add(a.state().copy());
            }
            cell.putInt("state", state);
            cell.put("nbt", a.nbt().copy());
            anchors++;
        }
        fresh.put("blocks", blocks);
        return new Kept(anchors, voids);
    }

    private static boolean isAnchor(ListTag palette, CompoundTag block) {
        return STRUCTURE_BLOCK.equals(palette.getCompound(block.getInt("state")).getString("Name"))
                && "DATA".equals(block.getCompound("nbt").getString("mode"));
    }

    private static boolean isAir(String name) {
        return name.equals("minecraft:air") || name.equals("minecraft:cave_air") || name.equals("minecraft:void_air");
    }

    private static Vec3i size(CompoundTag tag) {
        ListTag s = tag.getList("size", Tag.TAG_INT);
        return new Vec3i(s.getInt(0), s.getInt(1), s.getInt(2));
    }

    private static int index(Vec3i size, ListTag pos) {
        return index(size, pos.getInt(0), pos.getInt(1), pos.getInt(2));
    }

    private static int index(Vec3i size, int x, int y, int z) {
        return x + size.getX() * (z + size.getZ() * y);
    }
}
