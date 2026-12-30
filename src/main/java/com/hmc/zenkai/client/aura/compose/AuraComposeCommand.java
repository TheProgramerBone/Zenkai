package com.hmc.zenkai.client.aura.compose;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.flame.AuraSystemDispatcher;
import com.hmc.zenkai.client.aura.flame.AuraSystemMode;
import com.hmc.zenkai.client.aura.compose.component.AuraComponentTypes;
import com.hmc.zenkai.feature.aura.AuraSignatureRegistry;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.util.profiling.InactiveProfiler;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.TreeSet;

/**
 * {@code /zenkaiaura} — comando SOLO-CLIENTE para probar el aura compuesta en caliente (mismo
 * espíritu que {@code /zenkaiauraflame} y {@code /zkvfx}: solo en memoria, se pierde al cerrar).
 * Afecta solo al aura PROPIA; los demás jugadores se siguen viendo con su forma real.
 * <ul>
 *   <li>{@code system auto|composed|legacy|config} — qué sistema dibuja el aura, para comparar
 *       la nueva con la clásica sin reiniciar; {@code config} = volver a la opción aura.system.</li>
 *   <li>{@code type <aura_type>|clear} — fuerza el estilo y la firma de un aura_type (ssj, ssj2,
 *       god, blue, ultra_ego...) sin cambiar de forma.</li>
 *   <li>{@code family <familia>|clear} — fuerza la familia desnuda (flame, divine, dark_dense).</li>
 *   <li>{@code debug on|off} — overlay con la composición activa (familia, cuerpo, componentes,
 *       estados, LOD).</li>
 *   <li>{@code reload} — relee solo los estilos (assets/zenkai/zenkai_aura_styles). En desarrollo,
 *       {@code ./gradlew processResources} antes.</li>
 *   <li>{@code layer <capa> on|off|solo} / {@code layer all} — apaga o aísla una capa del aura propia
 *       ({@code body}, {@code trail} o el tipo de un componente: motes, electricity, wisps, shell,
 *       strands).</li>
 *   <li>{@code state <estado> on|off|auto} / {@code state reset} — fuerza un estado dinámico
 *       (charging, high_charge, transforming, turbo, kaioken, low_ki, suppressed, flying,
 *       perturbed) sin gastar ki ni cambiar nada en el servidor.</li>
 *   <li>{@code transform} — reproduce la secuencia de transformación del estilo actual.</li>
 *   <li>{@code look fps <n>} / {@code look bands3 on|off} / {@code look whitecap <0..1>} / {@code look topfill <0..1>} /
 *       {@code look reset} — prueba de dirección de arte (2026-10-26): movimiento a saltos, tres
 *       bandas duras y tope de blanco del borde, para CUALQUIER aura compuesta.</li>
 *   <li>{@code dummies <legendary|divine|ssj|formas...>|clear} — jugadores falsos en fila, cada uno en una forma y
 *       cargando ki (ver {@link AuraDummies}): comparar auras y humo de silueta de varias formas a la vez.</li>
 *   <li>{@code compare <aura_type>|off} — dibuja un aura fantasma con otro aura_type a tu derecha,
 *       con tu misma pose y tu mismo poder: dos auras lado a lado sin reiniciar.</li>
 * </ul>
 * La calibración fina de la llama sigue en {@code /zenkaiauraflame set|list|reset}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class AuraComposeCommand {

    private AuraComposeCommand() {}

    @SubscribeEvent
    public static void onRegister(RegisterClientCommandsEvent event) {
        if (net.neoforged.fml.loading.FMLEnvironment.production) return; // herramienta de ajuste: solo en desarrollo
        event.getDispatcher().register(Commands.literal("zenkaiaura")
                .then(Commands.literal("system")
                        .then(Commands.literal("auto").executes(c -> system(c.getSource(), AuraSystemMode.AUTO)))
                        .then(Commands.literal("composed").executes(c -> system(c.getSource(), AuraSystemMode.COMPOSED)))
                        .then(Commands.literal("legacy").executes(c -> system(c.getSource(), AuraSystemMode.FORCE_LEGACY)))
                        .then(Commands.literal("config").executes(c -> system(c.getSource(), null))))
                .then(Commands.literal("type")
                        .then(Commands.literal("clear").executes(c -> type(c.getSource(), null)))
                        .then(Commands.argument("aura_type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(knownTypes(), b))
                                .executes(c -> type(c.getSource(), StringArgumentType.getString(c, "aura_type")))))
                .then(Commands.literal("family")
                        .then(Commands.literal("clear").executes(c -> family(c.getSource(), null)))
                        .then(Commands.argument("family", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(AuraFamilies.ids(), b))
                                .executes(c -> family(c.getSource(), StringArgumentType.getString(c, "family")))))
                .then(Commands.literal("debug")
                        .then(Commands.literal("on").executes(c -> debug(c.getSource(), true)))
                        .then(Commands.literal("off").executes(c -> debug(c.getSource(), false))))
                .then(Commands.literal("reload").executes(c -> reload(c.getSource())))
                .then(Commands.literal("layer")
                        .then(Commands.literal("all").executes(c -> layerAll(c.getSource())))
                        .then(Commands.argument("layer", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(layerIds(), b))
                                .then(Commands.literal("on").executes(c -> layer(c.getSource(), StringArgumentType.getString(c, "layer"), "on")))
                                .then(Commands.literal("off").executes(c -> layer(c.getSource(), StringArgumentType.getString(c, "layer"), "off")))
                                .then(Commands.literal("solo").executes(c -> layer(c.getSource(), StringArgumentType.getString(c, "layer"), "solo")))))
                .then(Commands.literal("state")
                        .then(Commands.literal("reset").executes(c -> stateReset(c.getSource())))
                        .then(Commands.argument("state", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        Arrays.stream(AuraDynamics.State.values()).map(AuraDynamics.State::id), b))
                                .then(Commands.literal("on").executes(c -> state(c.getSource(), StringArgumentType.getString(c, "state"), Boolean.TRUE)))
                                .then(Commands.literal("off").executes(c -> state(c.getSource(), StringArgumentType.getString(c, "state"), Boolean.FALSE)))
                                .then(Commands.literal("auto").executes(c -> state(c.getSource(), StringArgumentType.getString(c, "state"), null)))))
                .then(Commands.literal("transform").executes(c -> transform(c.getSource())))
                .then(Commands.literal("look")
                        .then(Commands.literal("reset").executes(c -> { AuraDebug.lookTopFill = 0f; return look(c.getSource(), 60f, true, 0.10f); }))
                        .then(Commands.literal("topfill")
                                .then(Commands.argument("fill", FloatArgumentType.floatArg(0f, 1f))
                                        .executes(c -> {
                                            AuraDebug.lookTopFill = FloatArgumentType.getFloat(c, "fill");
                                            return look(c.getSource(), AuraDebug.lookFps, AuraDebug.lookBands3, AuraDebug.lookWhiteCap);
                                        })))
                        .then(Commands.literal("fps")
                                .then(Commands.argument("fps", FloatArgumentType.floatArg(0f, 60f))
                                        .executes(c -> look(c.getSource(), FloatArgumentType.getFloat(c, "fps"),
                                                AuraDebug.lookBands3, AuraDebug.lookWhiteCap))))
                        .then(Commands.literal("bands3")
                                .then(Commands.literal("on").executes(c -> look(c.getSource(), AuraDebug.lookFps, true, AuraDebug.lookWhiteCap)))
                                .then(Commands.literal("off").executes(c -> look(c.getSource(), AuraDebug.lookFps, false, AuraDebug.lookWhiteCap))))
                        .then(Commands.literal("whitecap")
                                .then(Commands.argument("cap", FloatArgumentType.floatArg(0f, 1f))
                                        .executes(c -> look(c.getSource(), AuraDebug.lookFps, AuraDebug.lookBands3,
                                                FloatArgumentType.getFloat(c, "cap"))))))
                .then(Commands.literal("dummies")
                        .then(Commands.literal("clear").executes(c -> dummies(c.getSource(), null)))
                        .then(Commands.literal("idle")
                                .then(Commands.literal("on").executes(c -> dummiesIdle(c.getSource(), true)))
                                .then(Commands.literal("off").executes(c -> dummiesIdle(c.getSource(), false))))
                        .then(Commands.argument("forms", StringArgumentType.greedyString())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(
                                        java.util.stream.Stream.concat(AuraDummies.PRESETS.keySet().stream(),
                                                java.util.stream.Stream.of("ssj2", "ssj_god", "ssj_blue", "ultra_instinct")), b))
                                .executes(c -> dummies(c.getSource(), StringArgumentType.getString(c, "forms")))))
                .then(Commands.literal("compare")
                        .then(Commands.literal("off").executes(c -> compare(c.getSource(), null)))
                        .then(Commands.argument("aura_type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(knownTypes(), b))
                                .executes(c -> compare(c.getSource(), StringArgumentType.getString(c, "aura_type"))))));
    }

    private static TreeSet<String> knownTypes() {
        TreeSet<String> all = new TreeSet<>(AuraStyleManager.loadedTypes());
        all.addAll(AuraSignatureRegistry.all().keySet());
        all.add("default");
        return all;
    }

    private static int system(CommandSourceStack src, @Nullable AuraSystemMode mode) {
        AuraSystemDispatcher.setSessionOverride(mode);
        Component which = AuraSystemDispatcher.useComposed()
                ? Component.translatable("command.zenkai.aura.new")
                : Component.translatable("command.zenkai.aura.classic");
        Component from = mode == null ? Component.translatable("command.zenkai.aura.from_config") : Component.translatable("command.zenkai.aura.from_session");
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.mode", String.valueOf(AuraSystemDispatcher.effectiveMode()), from, which), false);
        return 1;
    }

    private static int type(CommandSourceStack src, @Nullable String t) {
        AuraDebug.typeOverride = t;
        AuraStyle s = AuraStyleManager.get(t);
        src.sendSuccess(() -> t == null ? Component.translatable("command.zenkai.aura.type_form")
                : Component.translatable("command.zenkai.aura.type_forced", t, s.family().id(), AuraStyleManager.loadedTypes().contains(t) ? Component.empty() : Component.translatable("command.zenkai.aura.no_style")), false);
        return 1;
    }

    private static int family(CommandSourceStack src, @Nullable String id) {
        if (id != null && AuraFamilies.get(id) == null) {
            src.sendFailure(Component.translatable("command.zenkai.aura.unknown_family", id, String.valueOf(AuraFamilies.ids())));
            return 0;
        }
        AuraDebug.familyOverride = id;
        src.sendSuccess(() -> id == null ? Component.translatable("command.zenkai.aura.family_style")
                : Component.translatable("command.zenkai.aura.family_forced", id), false);
        return 1;
    }

    private static int debug(CommandSourceStack src, boolean on) {
        AuraDebug.hud = on;
        if (!on) AuraDebug.LINES.clear();
        src.sendSuccess(() -> on ? Component.translatable("command.zenkai.aura.debug_on") : Component.translatable("command.zenkai.aura.debug_off"), false);
        return 1;
    }

    private static TreeSet<String> layerIds() {
        TreeSet<String> ids = new TreeSet<>(AuraComponentTypes.ids());
        ids.add("body");
        ids.add("trail");
        return ids;
    }

    private static int layer(CommandSourceStack src, String layer, String mode) {
        if (!layerIds().contains(layer)) {
            src.sendFailure(Component.translatable("command.zenkai.aura.unknown_layer", layer, String.valueOf(layerIds())));
            return 0;
        }
        switch (mode) {
            case "off" -> AuraDebug.DISABLED.add(layer);
            case "solo" -> AuraDebug.solo = layer;
            default -> {
                AuraDebug.DISABLED.remove(layer);
                if (layer.equals(AuraDebug.solo)) AuraDebug.solo = null;
            }
        }
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.layer", layer, mode, AuraDebug.solo != null ? Component.translatable("command.zenkai.aura.layer_solo", AuraDebug.solo) : Component.empty(), AuraDebug.DISABLED.isEmpty() ? Component.empty() : Component.translatable("command.zenkai.aura.layer_off", String.valueOf(AuraDebug.DISABLED))), false);
        return 1;
    }

    private static int layerAll(CommandSourceStack src) {
        AuraDebug.DISABLED.clear();
        AuraDebug.solo = null;
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.layers_all"), false);
        return 1;
    }

    private static int state(CommandSourceStack src, String id, @Nullable Boolean on) {
        AuraDynamics.State st = null;
        for (AuraDynamics.State s : AuraDynamics.State.values()) if (s.id().equals(id)) st = s;
        if (st == null) {
            src.sendFailure(Component.translatable("command.zenkai.aura.unknown_state", id));
            return 0;
        }
        if (on == null) AuraDebug.FORCED.remove(st);
        else AuraDebug.FORCED.put(st, on);
        Component value = on == null ? Component.translatable("command.zenkai.aura.state_real") : on ? Component.translatable("command.zenkai.aura.state_on") : Component.translatable("command.zenkai.aura.state_offf");
        Component text = Component.translatable("command.zenkai.aura.state", id, value, String.valueOf(AuraDebug.FORCED));
        src.sendSuccess(() -> text, false);
        return 1;
    }

    private static int stateReset(CommandSourceStack src) {
        AuraDebug.FORCED.clear();
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.states_reset"), false);
        return 1;
    }

    private static int transform(CommandSourceStack src) {
        AuraDebug.burstRequested = true;
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.transform"), false);
        return 1;
    }

    private static int look(CommandSourceStack src, float fps, boolean bands3, float whiteCap) {
        AuraDebug.lookFps = fps;
        AuraDebug.lookBands3 = bands3;
        AuraDebug.lookWhiteCap = whiteCap;
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.look", fps > 0f ? Component.translatable("command.zenkai.aura.look_fps", fps) : Component.translatable("command.zenkai.aura.look_smooth"), bands3 ? Component.translatable("command.zenkai.aura.look_bands3") : Component.translatable("command.zenkai.aura.look_bands"), whiteCap > 0f ? Component.translatable("command.zenkai.aura.look_cap", whiteCap) : Component.translatable("command.zenkai.aura.look_white"), AuraDebug.lookTopFill > 0f ? Component.translatable("command.zenkai.aura.look_fill", AuraDebug.lookTopFill) : Component.empty()), false);
        return 1;
    }

    /** {@code /zenkaiaura dummies <preset|formas...>}: muñecos cargando ki en fila (ver {@link AuraDummies}). */
    private static int dummies(CommandSourceStack src, @Nullable String forms) {
        if (forms == null) {
            AuraDummies.clear();
            src.sendSuccess(() -> Component.translatable("command.zenkai.aura.dummies_cleared"), false);
            return 1;
        }
        java.util.List<String> unknown = new java.util.ArrayList<>();
        int n = AuraDummies.spawn(java.util.Arrays.asList(forms.trim().split("\\s+")), unknown);
        if (n < 0) {
            src.sendFailure(Component.translatable("command.zenkai.aura.no_world"));
            return 0;
        }
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.dummies", n, unknown.isEmpty() ? Component.empty() : Component.translatable("command.zenkai.aura.unknown_forms", String.valueOf(unknown))), false);
        return n;
    }

    /** {@code /zenkaiaura dummies idle on|off}: muñecos sin cargar (solo el contorno de silueta), para capturas A/B. */
    private static int dummiesIdle(CommandSourceStack src, boolean on) {
        AuraDummies.idle = on;
        src.sendSuccess(() -> on ? Component.translatable("command.zenkai.aura.dummies_idle") : Component.translatable("command.zenkai.aura.dummies_charging"), false);
        return 1;
    }

    private static int compare(CommandSourceStack src, @Nullable String t) {
        AuraDebug.compareType = t;
        src.sendSuccess(() -> t == null ? Component.translatable("command.zenkai.aura.compare_off")
                : Component.translatable("command.zenkai.aura.compare", t, AuraStyleManager.get(t).family().id()), false);
        return 1;
    }

    private static int reload(CommandSourceStack src) {
        AuraStyleManager.INSTANCE.reloadNow(Minecraft.getInstance().getResourceManager(), InactiveProfiler.INSTANCE);
        src.sendSuccess(() -> Component.translatable("command.zenkai.aura.reloaded", String.valueOf(AuraStyleManager.loadedTypes())), false);
        return 1;
    }
}
