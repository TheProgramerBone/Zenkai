package com.hmc.zenkai.compat.create;

import com.simibubi.create.content.equipment.symmetryWand.SymmetryWandItem;
import com.simibubi.create.content.equipment.symmetryWand.mirror.SymmetryMirror;
import com.simibubi.create.infrastructure.config.AllConfigs;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Aquí SÍ se nombran clases de Create. Solo se carga desde {@link CopycatSymmetry} con Create presente.
 *
 * <p>Copia lo que hace {@code SymmetryWandItem.apply} (Create 6.0.10, leído con javap): por cada varita de la barra
 * rápida que esté activa y a menos de {@code maxSymmetryWandRange} del espejo, {@code mirror.process(map)} sobre un
 * mapa con la posición original, y se toman las demás posiciones del mapa.
 */
final class CopycatSymmetryLoader {
    private CopycatSymmetryLoader() {}

    static List<BlockPos> mirrored(Player player, BlockPos pos, BlockState state) {
        Set<BlockPos> out = new LinkedHashSet<>();
        int range = AllConfigs.server().equipment.maxSymmetryWandRange.get();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (!(stack.getItem() instanceof SymmetryWandItem) || !SymmetryWandItem.isEnabled(stack)) continue;
            SymmetryMirror mirror = SymmetryWandItem.getMirror(stack);
            if (mirror == null || mirror.getPosition().distanceTo(Vec3.atLowerCornerOf(pos)) > range) continue;
            Map<BlockPos, BlockState> map = new HashMap<>();
            map.put(pos, state);
            mirror.process(map);
            for (BlockPos p : map.keySet()) {
                if (!p.equals(pos)) out.add(p);
            }
        }
        return new ArrayList<>(out);
    }
}
