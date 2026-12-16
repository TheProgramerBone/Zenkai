package com.hmc.zenkai.feature.namekweather;

import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

/** {@code /zenkai namek weather [clear|rain|storm|great] [segundos]}: ver o forzar el clima de Namek. */
public final class NamekWeatherCommands {
    private NamekWeatherCommands() {}

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        var weather = Commands.literal("weather").executes(NamekWeatherCommands::status);
        String[] words = {"clear", "rain", "storm", "great"};
        NamekWeather.State[] states = NamekWeather.State.values();
        for (int i = 0; i < words.length; i++) {
            NamekWeather.State state = states[i];
            weather.then(Commands.literal(words[i])
                    .executes(c -> set(c, state, -1))
                    .then(Commands.argument("seconds", IntegerArgumentType.integer(1, 1_000_000))
                            .executes(c -> set(c, state, IntegerArgumentType.getInteger(c, "seconds") * 20))));
        }
        return Commands.literal("namek").then(weather);
    }

    private static int status(CommandContext<CommandSourceStack> c) {
        ServerLevel namek = c.getSource().getServer().getLevel(ModDimensions.NAMEK_LEVEL);
        if (namek == null) return missing(c);
        NamekWeather w = NamekWeather.get(namek);
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.namek.weather.status",
                name(w.state()), seconds(w.ticks())), false);
        return 1;
    }

    private static int set(CommandContext<CommandSourceStack> c, NamekWeather.State state, int ticks) {
        ServerLevel namek = c.getSource().getServer().getLevel(ModDimensions.NAMEK_LEVEL);
        if (namek == null) return missing(c);
        int duration = ticks > 0 ? ticks : NamekWeather.defaultTicks(state, namek.getRandom());
        NamekWeather.get(namek).set(namek, state, duration);
        c.getSource().sendSuccess(() -> Component.translatable("command.zenkai.namek.weather.set",
                name(state), seconds(duration)), true);
        return 1;
    }

    private static int missing(CommandContext<CommandSourceStack> c) {
        c.getSource().sendFailure(Component.translatable("command.zenkai.namek.weather.no_dimension"));
        return 0;
    }

    private static Component name(NamekWeather.State state) {
        return Component.translatable("command.zenkai.namek.weather.state." + state.key());
    }

    private static String seconds(int ticks) {
        return ZenkaiNumbers.screen(ticks / 20);
    }
}
