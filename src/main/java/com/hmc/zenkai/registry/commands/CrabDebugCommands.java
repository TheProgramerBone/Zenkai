package com.hmc.zenkai.registry.commands;

import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity;
import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity.Attack;
import com.hmc.zenkai.feature.nest.NamekNestSystem;
import com.hmc.zenkai.feature.nest.NamekNests;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.worldgen.NamekNest;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Locale;

/**
 * {@code /zenkai debug crab}: lleva al nido más cercano y saca sus cangrejos; {@code here}: tres delante, en cualquier
 * dimensión y sin nido. De la madre: {@code mother} (ir al nido con ella enterrada y el montón completo), {@code reset}
 * (lo mismo sin moverse, ya dentro de un nido), {@code wake} y {@code attack <cuál>}.
 */
public final class CrabDebugCommands {
    private CrabDebugCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        var attack = Commands.literal("attack");
        for (Attack a : Attack.values()) {
            attack.then(Commands.literal(a.name().toLowerCase(Locale.ROOT)).executes(c -> attack(c, a)));
        }
        return Commands.literal("crab")
                .executes(CrabDebugCommands::nest)
                .then(Commands.literal("here").executes(CrabDebugCommands::here))
                .then(Commands.literal("mother").executes(CrabDebugCommands::mother))
                .then(Commands.literal("reset").executes(CrabDebugCommands::reset))
                .then(Commands.literal("wake").executes(CrabDebugCommands::wake))
                .then(attack);
    }

    private static int nest(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        NamekNest.Chamber chamber = NestDebugCommands.teleportToNearest(c.getSource(), player);
        if (chamber == null) return 0;
        ServerLevel level = player.serverLevel();
        // Los chunks de las madrigueras pueden no estar cargados todavía justo tras el salto.
        for (BlockPos p : NamekNest.burrowSpots(chamber)) level.getChunk(p);
        NamekNestSystem.fill(level, chamber, NamekNestSystem.MAX_CRABS);
        int now = NamekNestSystem.count(level, chamber);
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.crab.nest", now, NamekNestSystem.MAX_CRABS), false);
        return 1;
    }

    private static int mother(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        NamekNest.Chamber chamber = NestDebugCommands.teleportToNearest(c.getSource(), player);
        if (chamber == null) return 0;
        return resetNest(c.getSource(), player.serverLevel(), chamber);
    }

    private static int reset(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        NamekNest.Chamber chamber = level.dimension().location().equals(NamekNestSystem.NAMEK)
                ? NamekNest.chamberAt(level, player.getBlockX(), player.getBlockZ()) : null;
        if (chamber == null) {
            c.getSource().sendFailure(Component.translatable("command.zenkai.crab.no_nest"));
            return 0;
        }
        return resetNest(c.getSource(), level, chamber);
    }

    private static int resetNest(CommandSourceStack source, ServerLevel level, NamekNest.Chamber chamber) {
        for (BlockPos p : NamekNest.eggSpots(chamber)) level.getChunk(p);
        NamekNests.get(level).reset(level, chamber);
        source.sendSuccess(() -> Component.translatable("command.zenkai.crab.mother"), false);
        return 1;
    }

    private static NamekCrabMotherEntity nearest(ServerPlayer player) {
        return player.serverLevel()
                .getEntitiesOfClass(NamekCrabMotherEntity.class, player.getBoundingBox().inflate(96), NamekCrabMotherEntity::isAlive)
                .stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
    }

    private static int wake(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        NamekCrabMotherEntity mother = nearest(player);
        if (mother == null) {
            c.getSource().sendFailure(Component.translatable("command.zenkai.crab.no_mother"));
            return 0;
        }
        mother.wake(player);
        String key = player.isCreative() ? "command.zenkai.crab.woke_creative" : "command.zenkai.crab.woke";
        c.getSource().sendSuccess(() -> Component.translatable(key), false);
        return 1;
    }

    private static int attack(CommandContext<CommandSourceStack> c, Attack attack) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        NamekCrabMotherEntity mother = nearest(player);
        if (mother == null) {
            c.getSource().sendFailure(Component.translatable("command.zenkai.crab.no_mother"));
            return 0;
        }
        mother.wake(player);
        mother.forceAttack(attack);
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.crab.attack", attack.name().toLowerCase(Locale.ROOT)), false);
        return 1;
    }

    private static int here(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
        ServerPlayer player = c.getSource().getPlayerOrException();
        ServerLevel level = player.serverLevel();
        Vec3 look = Vec3.directionFromRotation(0, player.getYRot());
        Vec3 side = new Vec3(-look.z, 0, look.x);
        int out = 0;
        for (int i = -1; i <= 1; i++) {
            Vec3 at = player.position().add(look.scale(4)).add(side.scale(i * 1.6));
            if (ModEntities.NAMEK_CRAB.get().spawn(level, BlockPos.containing(at), MobSpawnType.COMMAND) != null) out++;
        }
        int spawned = out;
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.crab.here", spawned), false);
        return spawned;
    }
}
