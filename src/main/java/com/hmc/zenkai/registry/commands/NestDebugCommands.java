package com.hmc.zenkai.registry.commands;

import com.hmc.zenkai.worldgen.NamekNest;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatches;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * {@code /zenkai debug nest}: lleva a la cámara del nido de cangrejos más cercano. {@code /locate biome} no sirve para
 * esto: deja en el borde de una mancha de 500 bloques y la cámara está en su centro.
 */
public final class NestDebugCommands {
    private NestDebugCommands() {}

    private static final int SEARCH = 8192, STEP = 128;

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("nest").executes(NestDebugCommands::run);
    }

    private static int run(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        return teleportToNearest(c.getSource(), c.getSource().getPlayerOrException()) == null ? 0 : 1;
    }

    /** Lleva al jugador a la cámara más cercana y la devuelve, o null (con el porqué ya dicho al jugador). */
    static NamekNest.Chamber teleportToNearest(CommandSourceStack source, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!level.dimension().location().toString().equals("zenkai:namek")) {
            source.sendFailure(Component.translatable("command.zenkai.nest.wrong_dimension"));
            return null;
        }
        NamekCavePatches patches = NamekNest.patches(level);
        int px = player.getBlockX(), pz = player.getBlockZ();
        NamekCavePatches.Center best = null;
        double bestSq = Double.MAX_VALUE;
        for (int x = -SEARCH; x <= SEARCH; x += STEP) {
            for (int z = -SEARCH; z <= SEARCH; z += STEP) {
                double reach = Math.sqrt((double) x * x + (double) z * z) - 400;
                if (reach > 0 && reach * reach > bestSq) continue;
                NamekCavePatches.Center found = patches.centerAt(px + x, pz + z);
                if (found == null || found.type() != NamekCavePatches.Type.NEST) continue;
                double sq = Math.pow(found.x() - px, 2) + Math.pow(found.z() - pz, 2);
                if (sq < bestSq) {
                    bestSq = sq;
                    best = found;
                }
            }
        }
        NamekNest.Chamber chamber = best == null ? null : NamekNest.chamberAt(level, best.x(), best.z());
        if (chamber == null) {
            source.sendFailure(Component.translatable("command.zenkai.nest.none", SEARCH));
            return null;
        }
        player.teleportTo(level, chamber.x() + 0.5, chamber.floor() + 4, chamber.z() - 14.5, 0.0F, 0.0F);
        source.sendSuccess(() -> Component.translatable("command.zenkai.nest.found",
                chamber.x(), chamber.floor(), chamber.z()), false);
        return chamber;
    }
}
