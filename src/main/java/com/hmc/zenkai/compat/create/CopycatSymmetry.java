package com.hmc.zenkai.compat.create;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;

import java.util.List;

/**
 * Varita de simetría de Create sobre la lámina imitadora (petición del usuario 2026-12-05). La varita solo refleja
 * los eventos de colocar y romper bloques; copiar o limpiar una lámina es un clic sobre ella, así que la lámina
 * pregunta aquí las posiciones espejo y repite la acción en cada una.
 *
 * <p>Puerta sin tipos de Create en sus firmas (como {@link KiMotorFactory}): las clases de Create solo se nombran en
 * {@link CopycatSymmetryLoader}, que la JVM no carga sin Create.
 */
public final class CopycatSymmetry {
    private CopycatSymmetry() {}

    /**
     * Posiciones espejo de {@code pos} según cada varita activa de la barra rápida de {@code player} (sin {@code pos});
     * lista vacía sin Create o sin varita.
     */
    public static List<BlockPos> mirrored(Level level, Player player, BlockPos pos, BlockState state) {
        if (level.isClientSide || !ModList.get().isLoaded("create")) return List.of();
        return CopycatSymmetryLoader.mirrored(player, pos, state);
    }
}
