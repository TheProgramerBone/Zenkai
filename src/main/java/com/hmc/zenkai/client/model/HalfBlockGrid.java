package com.hmc.zenkai.client.model;

import com.hmc.zenkai.content.block.NamekianLampStyle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.BitSet;
import java.util.List;
import java.util.function.Predicate;

/**
 * Ocupación por medios bloques (octantes) del cubo 3x3x3 alrededor de un bloque: 6x6x6 celdas, cada una «del grupo»
 * (la forma de un bloque que se une contiene su centro) y/o «ocupada» (la tapa cualquier bloque opaco o del grupo).
 * Las escaleras están hechas de octantes, así que con esto se sabe, trozo a trozo, si la superficie de una cara sigue
 * en el mismo plano al otro lado de un borde: dentro del propio bloque (la L del lateral) o en el vecino (una escalera
 * recta junto a una de esquina, que tiene otra forma pero la misma contrahuella).
 */
final class HalfBlockGrid {
    private static final List<AABB> FULL = List.of(new AABB(0, 0, 0, 1, 1, 1));

    private final BitSet group = new BitSet(216);
    private final BitSet occupied = new BitSet(216);

    HalfBlockGrid(BlockAndTintGetter level, BlockPos pos, Predicate<BlockState> inGroup) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        BlockState self = level.getBlockState(pos);
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) for (int dz = -1; dz <= 1; dz++) {
            m.setWithOffset(pos, dx, dy, dz);
            BlockState st = level.getBlockState(m);
            if (st.isAir()) continue;
            // La lámpara de Namek que imita la piedra pulida cuenta como del grupo para el bloque entero.
            boolean g = inGroup.test(st) || NamekianLampStyle.bridges(level, self, st, m);
            VoxelShape shape = g ? st.getShape(level, m) : st.canOcclude() ? st.getOcclusionShape(level, m) : null;
            if (shape == null || shape.isEmpty()) continue;
            // El cubo entero (el caso común en una pared) no necesita desglosar la forma en cajas.
            List<AABB> boxes = shape == Shapes.block() ? FULL : shape.toAabbs();
            for (int ox = 0; ox < 2; ox++) for (int oy = 0; oy < 2; oy++) for (int oz = 0; oz < 2; oz++) {
                double cx = ox * 0.5 + 0.25, cy = oy * 0.5 + 0.25, cz = oz * 0.5 + 0.25;
                boolean in = false;
                for (AABB b : boxes) if (b.contains(cx, cy, cz)) { in = true; break; }
                if (!in) continue;
                int i = index((dx + 1) * 2 + ox, (dy + 1) * 2 + oy, (dz + 1) * 2 + oz);
                occupied.set(i);
                if (g) group.set(i);
            }
        }
    }

    private static int index(int x, int y, int z) {
        return (x * 6 + y) * 6 + z;
    }

    private static int cell(float coord) {
        return (int) Math.floor((coord + 1f) * 2f);
    }

    private boolean get(BitSet set, float x, float y, float z) {
        int ix = cell(x), iy = cell(y), iz = cell(z);
        if (ix < 0 || iy < 0 || iz < 0 || ix > 5 || iy > 5 || iz > 5) return false;
        return set.get(index(ix, iy, iz));
    }

    /**
     * ¿La cara {@code face} que pasa por {@code c} (centro de un trozo de medio bloque, en coordenadas del bloque) sigue
     * medio bloque más allá en {@code a} (y {@code b}, para la diagonal)? Sí si la celda de detrás de ese punto es del
     * grupo y la de delante está libre (la superficie sigue en el mismo plano) o también es del grupo (la superficie se
     * dobla hacia dentro: huella contra contrahuella).
     *
     * <p>Lo segundo es a propósito (2026-12-05): el marco va solo por las aristas SALIENTES. Al principio la arista
     * entrante entre la huella y la contrahuella llevaba marco en las dos caras, pero solo donde el quad era de medio
     * bloque (la huella de la escalera recta, enmarcada por los dos lados como un slab) y no donde era entero (la de la
     * escalera de esquina): el usuario vio en una pirámide una raya oscura suelta delante de la contrahuella, solo en
     * las rectas, y la huella de una escalera suelta enmarcada por los cuatro lados.
     */
    boolean continues(float[] c, Direction face, Direction a, @Nullable Direction b) {
        float x = c[0] + 0.5f * a.getStepX() - 0.25f * face.getStepX();
        float y = c[1] + 0.5f * a.getStepY() - 0.25f * face.getStepY();
        float z = c[2] + 0.5f * a.getStepZ() - 0.25f * face.getStepZ();
        if (b != null) {
            x += 0.5f * b.getStepX();
            y += 0.5f * b.getStepY();
            z += 0.5f * b.getStepZ();
        }
        if (!get(group, x, y, z)) return false;
        float fx = x + 0.5f * face.getStepX(), fy = y + 0.5f * face.getStepY(), fz = z + 0.5f * face.getStepZ();
        return !get(occupied, fx, fy, fz) || get(group, fx, fy, fz);
    }
}
