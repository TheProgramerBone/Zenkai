package com.hmc.zenkai.feature.skilltree;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;


/**
 * Comandos de depuración del skill tree: {@code /zenkai debug tree audience|trial|ritual}.
 * Herramienta de desarrollo, igual que el resto de /zenkai debug: no hay claves de lang a propósito.
 */
public final class SkillTreeDebug {
    private SkillTreeDebug() {}

    public static int audience(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setGodKiAudience(!att.hasGodKiAudience());
        com.hmc.zenkai.feature.player.PlayerLifeCycle.sync(sp);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.tree.audience", String.valueOf(att.hasGodKiAudience())), false);
        return 1;
    }

    public static int trial(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        boolean ok = GodKi.startTrial(sp, "whis");
        ctx.getSource().sendSuccess(() -> (ok ? Component.translatable("command.zenkai.tree.trial.started") : Component.translatable("command.zenkai.tree.trial.failed")), false);
        return ok ? 1 : 0;
    }

    /** Rodea al jugador de muñecos que cuentan como participantes: hay que cargar ki (flujo real). */
    public static int ritualDummies(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        int n = GodKi.debugSpawnRitualDummies(sp);
        boolean cand = GodKi.ritualCandidate(sp);
        ctx.getSource().sendSuccess(() -> (cand ? Component.translatable("command.zenkai.tree.ritual.dummies", n) : Component.translatable("command.zenkai.tree.ritual.dummies_not_candidate", n)), false);
        return n;
    }

    /** Completa el ritual al instante si el jugador es candidato (cadena mortal y requisitos). */
    public static int ritual(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer sp = ctx.getSource().getPlayerOrException();
        boolean ok = GodKi.debugCompleteRitual(sp);
        ctx.getSource().sendSuccess(() -> (ok ? Component.translatable("command.zenkai.tree.ritual.done") : Component.translatable("command.zenkai.tree.ritual.not_candidate")), false);
        return ok ? 1 : 0;
    }
}
