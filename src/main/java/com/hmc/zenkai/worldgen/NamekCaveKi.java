package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.content.block.NamekCrackedStoneBlock;
import com.hmc.zenkai.content.block.NamekHangingCrystalBlock;
import com.hmc.zenkai.registry.ModGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Lo que un impacto de ki le hace a los bloques de cueva de Namek: derrumba la roca agrietada (la mancha entera) y suelta
 * los cristales colgantes. Va aparte del grifeo de ki porque no exige el efecto Explosivo: cualquier técnica que impacte
 * abre una bolsa. Lo generado por el mundo cede siempre; lo colocado por un jugador, solo con {@code zenkai_enableKiGriefing}.
 */
public final class NamekCaveKi {
    private NamekCaveKi() {}

    private static final double MIN_RADIUS = 1.5;
    private static final double MAX_RADIUS = 4.0;
    private static final int MAX_COLLAPSE = 24;

    public static void onImpact(ServerLevel level, Vec3 center, double radius, Entity owner) {
        double r = Mth.clamp(radius, MIN_RADIUS, MAX_RADIUS);
        boolean grief = ModGameRules.enableKiGriefing(level.getServer());
        BlockPos min = BlockPos.containing(center.x - r, center.y - r, center.z - r);
        BlockPos max = BlockPos.containing(center.x + r, center.y + r, center.z + r);
        Set<BlockPos> cracked = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            BlockState state = level.getBlockState(p);
            if (state.getBlock() instanceof NamekCrackedStoneBlock) {
                if (yields(level, p, state.getValue(NamekCrackedStoneBlock.NATURAL), grief)) cracked.add(p.immutable());
            } else if (state.getBlock() instanceof NamekHangingCrystalBlock) {
                if (yields(level, p, state.getValue(NamekHangingCrystalBlock.NATURAL), grief)) {
                    NamekHangingCrystalBlock.release(level, p.immutable());
                }
            }
        }
        ArrayDeque<BlockPos> queue = new ArrayDeque<>(cracked);
        while (!queue.isEmpty() && cracked.size() < MAX_COLLAPSE) {
            BlockPos at = queue.poll();
            for (Direction d : Direction.values()) {
                BlockPos next = at.relative(d);
                BlockState state = level.getBlockState(next);
                if (state.getBlock() instanceof NamekCrackedStoneBlock && !cracked.contains(next)
                        && yields(level, next, state.getValue(NamekCrackedStoneBlock.NATURAL), grief)) {
                    cracked.add(next);
                    queue.add(next);
                }
            }
        }
        for (BlockPos p : cracked) level.destroyBlock(p, true, owner);
    }

    private static boolean yields(ServerLevel level, BlockPos pos, boolean natural, boolean grief) {
        return (natural || grief) && !ProtectedZones.isProtected(level, pos);
    }
}
