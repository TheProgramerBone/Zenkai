package com.hmc.zenkai.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Lo que hace vainilla con la barrier y el bloque de luz ({@code ClientLevel#getMarkerParticleTarget}), para los bloques
 * invisibles del mod: en creativo y con su ítem en la mano se ve dónde están puestos. Solo se llama desde
 * {@code animateTick}, que corre únicamente en el cliente.
 */
public final class DevBlockMarkers {
    private DevBlockMarkers() {}

    public static void show(Level level, BlockPos pos, BlockState state) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.gameMode == null || mc.player == null || mc.gameMode.getPlayerMode() != GameType.CREATIVE) return;
        if (!mc.player.getMainHandItem().is(state.getBlock().asItem())) return;
        level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK_MARKER, state),
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0.0, 0.0, 0.0);
    }
}
