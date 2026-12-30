package com.hmc.zenkai.client.aura.flame;

import com.hmc.zenkai.Zenkai;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

/**
 * {@code /zenkaiauraflame set <param> <valor>} / {@code reset} / {@code list} — calibración en
 * caliente de los centros de la llama ({@link AuraFlameTuning}), solo en memoria y solo cliente
 * (mismo espíritu que {@code /zkvfx}). {@code list} escribe también al log para copiar los valores
 * buenos de vuelta al código.
 * <p>
 * El cambio de sistema de aura (nueva / clásica) ya no vive aquí: es {@code /zenkaiaura system}
 * (override de sesión) o la opción {@code aura.system} de la config.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class AuraFlameDebugCommand {

    private AuraFlameDebugCommand() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        if (net.neoforged.fml.loading.FMLEnvironment.production) return; // herramienta de ajuste: solo en desarrollo
        event.getDispatcher().register(
                Commands.literal("zenkaiauraflame")
                        // Calibración en caliente de la llama exterior (AuraFlameTuning), solo en
                        // memoria, mismo espíritu que /zkvfx.
                        .then(Commands.literal("set")
                                .then(Commands.argument("param", StringArgumentType.word())
                                        .suggests((ctx, b) -> SharedSuggestionProvider.suggest(
                                                Arrays.stream(AuraFlameTuning.Param.values()).map(p -> p.key), b))
                                        .then(Commands.argument("value", FloatArgumentType.floatArg(-20f, 64f))
                                                .executes(ctx -> tune(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "param"),
                                                        FloatArgumentType.getFloat(ctx, "value"))))))
                        .then(Commands.literal("reset").executes(ctx -> {
                            AuraFlameTuning.reset();
                            ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.auraflame.reset"), false);
                            return 1;
                        }))
                        .then(Commands.literal("list").executes(ctx -> list(ctx.getSource()))));
    }

    private static int tune(CommandSourceStack src, String key, float value) {
        AuraFlameTuning.Param p = AuraFlameTuning.Param.byKey(key);
        if (p == null) {
            src.sendFailure(Component.translatable("command.zenkai.auraflame.unknown", key));
            return 0;
        }
        AuraFlameTuning.set(p, value);
        src.sendSuccess(() -> Component.translatable("command.zenkai.auraflame.set", p.key, value, p.def), false);
        return 1;
    }

    private static int list(CommandSourceStack src) {
        StringBuilder sb = new StringBuilder();
        for (AuraFlameTuning.Param p : AuraFlameTuning.Param.values()) {
            sb.append("\n  ").append(p.key).append(" = ").append(AuraFlameTuning.get(p));
            if (AuraFlameTuning.isOverridden(p)) sb.append("  (default ").append(p.def).append(')');
        }
        String text = sb.toString();
        src.sendSuccess(() -> Component.translatable("command.zenkai.auraflame.list", text), false);
        // También al log, para copiar los valores buenos de vuelta al código.
        Zenkai.LOGGER.info(text);
        return 1;
    }

}
