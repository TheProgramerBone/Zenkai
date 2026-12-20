package com.hmc.zenkai.content.block;

import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Qué piedra imita una lámpara de Namek según sus seis vecinos. Solo aspecto: no toca el estado del bloque. */
public enum NamekianLampStyle {
    PLAIN, BRICKS, POLISHED;

    /** Manda la piedra que más caras toque; en empate, la pulida. Las lámparas vecinas no cuentan. */
    public static NamekianLampStyle at(BlockGetter level, BlockPos pos) {
        int bricks = 0, polished = 0;
        for (Direction d : Direction.values()) {
            BlockState s = level.getBlockState(pos.relative(d));
            if (s.is(ModBlocks.SACRED_STONE_BRICKS.get())) bricks++;
            else if (s.is(ModBlocks.POLISHED_SACRED_STONE.get())) polished++;
        }
        if (polished > 0 && polished >= bricks) return POLISHED;
        return bricks > 0 ? BRICKS : PLAIN;
    }

    /**
     * ¿Se unen los marcos de {@code self} y del vecino {@code other} (en {@code npos})? Solo entre la piedra pulida y
     * una lámpara que la esté imitando, o entre dos lámparas así.
     */
    public static boolean bridges(BlockGetter level, BlockState self, BlockState other, BlockPos npos) {
        boolean selfLamp = self.is(ModBlocks.NAMEKIAN_LAMP.get());
        if (other.is(ModBlocks.NAMEKIAN_LAMP.get())) {
            return (selfLamp || self.is(ModBlocks.POLISHED_SACRED_STONE.get())) && at(level, npos) == POLISHED;
        }
        return selfLamp && other.is(ModBlocks.POLISHED_SACRED_STONE.get());
    }
}
