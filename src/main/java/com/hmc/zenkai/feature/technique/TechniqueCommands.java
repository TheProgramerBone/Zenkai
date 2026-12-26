package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.technique.TechniqueDef.Kind;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Edición en caliente de los números de las técnicas.
 *
 *   /zenkai tech &lt;ki|physical&gt; &lt;id&gt; info
 *   /zenkai tech &lt;ki|physical&gt; &lt;id&gt; set &lt;campo&gt; &lt;valor&gt;
 *   /zenkai tech &lt;ki|physical&gt; &lt;id&gt; reset &lt;campo|all&gt;
 *   /zenkai tech dump [ki|physical|all]
 *   /zenkai tech unlock &lt;all|ki|physical|id&gt; [jugadores]
 *
 * Existe para acortar el ciclo de balance: cambiar un número, verlo aplicado en el mismo tick
 * al conjunto de conectados, y volcarlo a JSON cuando el número es el bueno.
 *
 * VIVE FUERA DE ModCommands a propósito y se cuelga del mismo literal {@code /zenkai}:
 * Brigadier fusiona los hijos cuando dos registros comparten raíz (precedente:
 * un comando de calibración de brazo, eliminado el 2026-11-01). El requisito de permiso se repite aquí porque el nodo raíz que
 * gana la fusión es el primero en registrarse, y no puedo depender de ese orden.
 *
 * NO PARSEA NI VALIDA NADA POR SU CUENTA: los tipos, rangos y defaults son de
 * {@link TechniqueField}, y la composición de capas es de {@link TechniqueManager}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class TechniqueCommands {
    private TechniqueCommands() {}

    private static final String ALL = "all";

    @SubscribeEvent
    public static void onRegister(RegisterCommandsEvent e) {
        e.getDispatcher().register(Commands.literal("zenkai")
                .requires(cs -> cs.hasPermission(2))
                .then(tech()));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> tech() {
        return Commands.literal("tech")
                .then(unlock())
                .then(Commands.literal("dump")
                        .executes(ctx -> dump(ctx, Set.of(Kind.KI, Kind.PHYSICAL)))
                        .then(Commands.argument("scope", StringArgumentType.word())
                                .suggests(SCOPES)
                                .executes(ctx -> {
                                    String raw = StringArgumentType.getString(ctx, "scope");
                                    Set<Kind> kinds = TechniqueDump.scope(raw);
                                    if (kinds == null) return fail(ctx, Component.translatable("command.zenkai.technique.bad_scope", raw));
                                    return dump(ctx, kinds);
                                })))
                .then(Commands.argument("kind", StringArgumentType.word()).suggests(KINDS)
                        .then(Commands.argument("id", StringArgumentType.word()).suggests(IDS)
                                .then(Commands.literal("info")
                                        .executes(TechniqueCommands::info))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("field", StringArgumentType.word())
                                                .suggests(FIELDS)
                                                .then(Commands.argument("value", StringArgumentType.string())
                                                        .suggests(CURRENT_VALUE)
                                                        .executes(TechniqueCommands::set))))
                                .then(Commands.literal("reset")
                                        .then(Commands.argument("field", StringArgumentType.word())
                                                .suggests(FIELDS_OR_ALL)
                                                .executes(TechniqueCommands::reset)))));
    }

    // ── unlock ───────────────────────────────────────────────────────────────

    /**
     * Aprende técnicas de golpe, para probar sin farmear TP.
     * GRATIS Y SIN COMPROBAR NADA: no cobra TP, no mira el presupuesto de MIND y no exige
     * maestro delante para las técnicas firma. Es un comando de administrador (permiso 2), y
     * su razón de ser es justo saltarse el embudo que TechniquePacket.handleUnlock aplica al
     * jugador. Que MindBudget.free() se quede en negativo es un efecto ESPERADO y ya
     * contemplado (ver su javadoc): la pantalla lo enseña en rojo, no rompe nada.
     * Sin contrapartida "lock" a propósito: olvidar una técnica ya se hace desde la papelera
     * de TechniquesScreen, que además devuelve el TP.
     */
    private static LiteralArgumentBuilder<CommandSourceStack> unlock() {
        return Commands.literal("unlock")
                .then(Commands.argument("what", StringArgumentType.word()).suggests(UNLOCKABLES)
                        .executes(ctx -> unlock(ctx,
                                List.of(ctx.getSource().getPlayerOrException()),
                                StringArgumentType.getString(ctx, "what")))
                        .then(Commands.argument("players", EntityArgument.players())
                                .executes(ctx -> unlock(ctx,
                                        EntityArgument.getPlayers(ctx, "players"),
                                        StringArgumentType.getString(ctx, "what")))));
    }

    private static int unlock(CommandContext<CommandSourceStack> ctx,
                              Collection<ServerPlayer> targets, String what) {
        String w = what.toLowerCase(Locale.ROOT);
        List<KiTechniqueType> ki = new ArrayList<>();
        List<PhysicalTechnique> phys = new ArrayList<>();

        // Los ÁMBITOS se resuelven antes que los ids sueltos, y por separado: si "ki" cayera
        // por el mismo camino que un id se confundiría con una técnica que se llamara así.
        // Solo entran las que tienen JSON: sin def, una técnica no se puede disparar ni
        // guardar, así que "desbloquearla" no significaría nada (ver TechniqueDef).
        boolean allKi = w.equals(ALL) || w.equals(Kind.KI.folder());
        boolean allPhys = w.equals(ALL) || w.equals(Kind.PHYSICAL.folder());
        if (allKi) {
            for (KiTechniqueType t : KiTechniqueType.values()) if (t.enabled()) ki.add(t);
        }
        if (allPhys) {
            for (PhysicalTechnique t : PhysicalTechnique.values()) if (t.enabled()) phys.add(t);
        }
        if (!allKi && !allPhys) {
            KiTechniqueType k = KiTechniqueType.byName(w);
            PhysicalTechnique ph = PhysicalTechnique.byName(w);
            if (k != null && k.enabled()) ki.add(k);
            else if (ph != null && ph.enabled()) phys.add(ph);
            else return fail(ctx, Component.translatable("command.zenkai.technique.unknown_or_disabled", what));
        }
        if (ki.isEmpty() && phys.isEmpty()) {
            return fail(ctx, Component.translatable("command.zenkai.technique.none_active", what));
        }

        int total = 0;
        for (ServerPlayer sp : targets) {
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            int n = 0;
            for (KiTechniqueType t : ki) {
                if (TechniquePacket.grant(att, t)) n++;
            }
            for (PhysicalTechnique t : phys) {
                // Sin su nodo del árbol, InnateTechniques.ensure la retiraba enseguida; las de otra raza no se dan.
                if (!InnateTechniques.availableTo(t, att.getRace())) continue;
                InnateTechniques.grantNode(att, t);
                if (!att.techniques().isUnlocked(t)) { att.techniques().unlock(t); n++; }
            }
            if (n > 0) PlayerLifeCycle.sync(sp);
            total += n;
            final int shown = n;
            final String who = sp.getGameProfile().getName();
            ctx.getSource().sendSuccess(() -> (shown > 0 ? Component.translatable("command.zenkai.technique.unlock.done", shown, who) : Component.translatable("command.zenkai.technique.unlock.had", who)), true);
        }
        return total;
    }

    // ── info ─────────────────────────────────────────────────────────────────

    private static int info(CommandContext<CommandSourceStack> ctx) {
        Kind kind = kind(ctx);
        if (kind == null) return fail(ctx, Component.translatable("command.zenkai.technique.bad_kind"));
        String id = id(ctx);
        if (!TechniqueManager.exists(kind, id)) return fail(ctx, Component.translatable("command.zenkai.technique.unknown", kind.folder() + "/" + id));

        MinecraftServer server = ctx.getSource().getServer();
        TechniqueOverrides ov = TechniqueOverrides.get(server);
        Map<TechniqueField, Object> overrides = ov.values(kind, id);
        TechniqueManager.Base base = TechniqueManager.base(kind, id);
        TechniqueDef eff = TechniqueDef.get(kind, id);

        final Component head = Component.literal("§6=== " + kind.folder() + "/" + id + " ===  ")
                .append(eff != null ? Component.translatable("command.zenkai.technique.info.active") : Component.translatable("command.zenkai.technique.info.disabled"))
                .append(overrides.isEmpty() ? Component.empty() : Component.literal("  ").append(Component.translatable("command.zenkai.technique.info.overrides", overrides.size())));
        ctx.getSource().sendSuccess(() -> head, false);

        for (TechniqueField f : TechniqueField.of(kind)) {
            final Object value = eff != null ? f.get(eff) : f.factoryDefault();
            final boolean over = overrides.containsKey(f);
            final boolean fromPack = base != null && base.declared().contains(f);

            final String origin = over ? "§e[override]" : (fromPack ? "§a[datapack]" : "§8[default]");
            final String line = "§f  " + f.key() + " §7= §b" + f.format(value) + "  " + origin;
            ctx.getSource().sendSuccess(() -> Component.literal(line), false);

            // Solo se detallan las capas de debajo cuando hay alguna: en un campo que es puro
            // default no hay nada que contar y la lista se vuelve ilegible.
            if (over || fromPack) {
                StringBuilder sb = new StringBuilder("§8      ");
                if (over && fromPack) {
                    sb.append("datapack: ").append(f.format(f.get(base.def()))).append(" · ");
                } else if (over) {
                    sb.append("datapack: - · ");
                }
                sb.append("default: ").append(f.format(f.factoryDefault()));
                final String sub = sb.toString();
                ctx.getSource().sendSuccess(() -> Component.literal(sub), false);
            }
        }
        return 1;
    }

    // ── set ──────────────────────────────────────────────────────────────────

    private static int set(CommandContext<CommandSourceStack> ctx) {
        Kind kind = kind(ctx);
        if (kind == null) return fail(ctx, Component.translatable("command.zenkai.technique.bad_kind"));
        String id = id(ctx);
        if (!TechniqueManager.exists(kind, id)) return fail(ctx, Component.translatable("command.zenkai.technique.unknown", kind.folder() + "/" + id));

        String fieldRaw = StringArgumentType.getString(ctx, "field");
        TechniqueField f = TechniqueField.byKey(fieldRaw);
        if (f == null || !f.applies(kind)) return fail(ctx, Component.translatable("command.zenkai.technique.bad_field", kind.folder(), fieldRaw, fieldNames(kind)));

        String valueRaw = StringArgumentType.getString(ctx, "value");
        Object parsed;
        try {
            parsed = f.parse(valueRaw);
        } catch (IllegalArgumentException ex) {
            return fail(ctx, Component.translatable("command.zenkai.technique.bad_value", f.key(), String.valueOf(f.type()), valueRaw));
        }

        MinecraftServer server = ctx.getSource().getServer();
        TechniqueOverrides ov = TechniqueOverrides.get(server);
        TechniqueDef before = TechniqueDef.get(kind, id);
        final boolean wasDisabled = before == null;
        final String old = f.format(before != null ? f.get(before) : f.factoryDefault());

        Object stored = ov.set(kind, id, f, parsed);
        TechniqueManager.rebuildAndSync(server);

        final String line = "§6[Zenkai] §f" + kind.folder() + "/" + id + " §7" + f.key()
                + ": §8" + old + " §7→ §b" + f.format(stored) + " §e[override]";
        ctx.getSource().sendSuccess(() -> Component.literal(line), true);

        if (!f.format(stored).equals(f.format(parsed))) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.set.clamped"), false);
        }
        if (wasDisabled) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.set.enabled"), true);
        }
        return 1;
    }

    // ── reset ────────────────────────────────────────────────────────────────

    private static int reset(CommandContext<CommandSourceStack> ctx) {
        Kind kind = kind(ctx);
        if (kind == null) return fail(ctx, Component.translatable("command.zenkai.technique.bad_kind"));
        String id = id(ctx);
        if (!TechniqueManager.exists(kind, id)) return fail(ctx, Component.translatable("command.zenkai.technique.unknown", kind.folder() + "/" + id));

        String fieldRaw = StringArgumentType.getString(ctx, "field");
        MinecraftServer server = ctx.getSource().getServer();
        TechniqueOverrides ov = TechniqueOverrides.get(server);

        if (fieldRaw.equalsIgnoreCase(ALL)) {
            int n = ov.clearAll(kind, id);
            if (n == 0) return fail(ctx, Component.translatable("command.zenkai.technique.no_overrides", kind.folder() + "/" + id));
            TechniqueManager.rebuildAndSync(server);
            final Component line = Component.translatable("command.zenkai.technique.reset.all", kind.folder() + "/" + id, n);
            ctx.getSource().sendSuccess(() -> line, true);
            warnIfDisabled(ctx, kind, id);
            return 1;
        }

        TechniqueField f = TechniqueField.byKey(fieldRaw);
        if (f == null || !f.applies(kind)) return fail(ctx, Component.translatable("command.zenkai.technique.bad_field", kind.folder(), fieldRaw, fieldNames(kind) + "|all"));
        if (!ov.clear(kind, id, f)) return fail(ctx, Component.translatable("command.zenkai.technique.no_override_field", f.key(), kind.folder() + "/" + id));

        TechniqueManager.rebuildAndSync(server);
        TechniqueDef after = TechniqueDef.get(kind, id);
        TechniqueManager.Base base = TechniqueManager.base(kind, id);
        final String value = f.format(after != null ? f.get(after) : f.factoryDefault());
        final String origin = (base != null && base.declared().contains(f)) ? "datapack" : "default";
        final String line = "§6[Zenkai] §f" + kind.folder() + "/" + id + " §7" + f.key()
                + " §7→ §b" + value + " §8(" + origin + ")";
        ctx.getSource().sendSuccess(() -> Component.literal(line), true);
        warnIfDisabled(ctx, kind, id);
        return 1;
    }

    /** Un reset puede dejar sin def a una técnica que solo existía por overrides. Eso la
     *  desactiva en cualquier parte, así que no puede pasar en silencio. */
    private static void warnIfDisabled(CommandContext<CommandSourceStack> ctx, Kind kind, String id) {
        if (TechniqueDef.get(kind, id) == null) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.reset.disabled", kind.folder() + "/" + id), true);
        }
    }

    // ── dump ─────────────────────────────────────────────────────────────────

    private static int dump(CommandContext<CommandSourceStack> ctx, Set<Kind> kinds) {
        MinecraftServer server = ctx.getSource().getServer();
        TechniqueDump.Result r = TechniqueDump.run(server, kinds);

        if (r.error() != null) {
            return fail(ctx, Component.translatable("command.zenkai.technique.dump.failed", r.written(), String.valueOf(r.error())));
        }
        if (r.written() == 0) {
            return fail(ctx, Component.translatable("command.zenkai.technique.dump.nothing"));
        }

        final String path = TechniqueDump.prettyPath(server, r.packRoot());
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.dump.done", r.written(), path), true);
        ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.dump.hint", TechniqueDump.PACK_NAME), false);
        if (r.mirror() != null && r.mirrorError() == null) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.dump.mirror", String.valueOf(r.mirror())), false);
        } else if (r.mirrorError() != null) {
            ctx.getSource().sendSuccess(() -> Component.translatable("command.zenkai.technique.dump.mirror_failed", String.valueOf(r.mirrorError())), false);
        }
        return r.written();
    }

    // ── Utilidades ───────────────────────────────────────────────────────────

    private static Kind kind(CommandContext<CommandSourceStack> ctx) {
        return Kind.byFolder(StringArgumentType.getString(ctx, "kind").toLowerCase(Locale.ROOT));
    }

    private static String id(CommandContext<CommandSourceStack> ctx) {
        return StringArgumentType.getString(ctx, "id").toLowerCase(Locale.ROOT);
    }

    private static String fieldNames(Kind kind) {
        List<String> names = new ArrayList<>();
        for (TechniqueField f : TechniqueField.of(kind)) names.add(f.key());
        return String.join("|", names);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, Component msg) {
        ctx.getSource().sendFailure(Component.literal("[Zenkai] ").append(msg));
        return 0;
    }

    // ── Autocompletado ───────────────────────────────────────────────────────

    /** Los argumentos anteriores pueden no estar parseados todavía mientras se escribe. */
    private static Kind kindOrNull(CommandContext<CommandSourceStack> ctx) {
        try {
            return Kind.byFolder(ctx.getArgument("kind", String.class).toLowerCase(Locale.ROOT));
        } catch (Exception ex) {
            return null;
        }
    }

    private static String idOrNull(CommandContext<CommandSourceStack> ctx) {
        try {
            return ctx.getArgument("id", String.class).toLowerCase(Locale.ROOT);
        } catch (Exception ex) {
            return null;
        }
    }

    /** Ámbitos + cada técnica con JSON, para que la barra de comandos sea el catálogo: es la
     *  única lista donde se ven de una vez las de ki y las físicas que existen de verdad. */
    private static final SuggestionProvider<CommandSourceStack> UNLOCKABLES = (ctx, b) -> {
        List<String> out = new ArrayList<>();
        out.add(ALL);
        out.add(Kind.KI.folder());
        out.add(Kind.PHYSICAL.folder());
        for (KiTechniqueType t : KiTechniqueType.values()) if (t.enabled()) out.add(t.id());
        for (PhysicalTechnique t : PhysicalTechnique.values()) if (t.enabled()) out.add(t.id());
        return SharedSuggestionProvider.suggest(out, b);
    };

    private static final SuggestionProvider<CommandSourceStack> KINDS =
            (ctx, b) -> SharedSuggestionProvider.suggest(List.of("ki", "physical"), b);

    private static final SuggestionProvider<CommandSourceStack> SCOPES =
            (ctx, b) -> SharedSuggestionProvider.suggest(TechniqueDump.scopes(), b);

    private static final SuggestionProvider<CommandSourceStack> IDS = (ctx, b) -> {
        Kind kind = kindOrNull(ctx);
        List<String> ids = new ArrayList<>();
        if (kind == null || kind == Kind.KI) {
            for (KiTechniqueType t : KiTechniqueType.values()) ids.add(t.id());
        }
        if (kind == null || kind == Kind.PHYSICAL) {
            for (PhysicalTechnique t : PhysicalTechnique.values()) ids.add(t.id());
        }
        return SharedSuggestionProvider.suggest(ids, b);
    };

    private static final SuggestionProvider<CommandSourceStack> FIELDS = (ctx, b) -> {
        Kind kind = kindOrNull(ctx);
        List<String> names = new ArrayList<>();
        for (TechniqueField f : TechniqueField.values()) {
            if (kind == null || f.applies(kind)) names.add(f.key());
        }
        return SharedSuggestionProvider.suggest(names, b);
    };

    private static final SuggestionProvider<CommandSourceStack> FIELDS_OR_ALL = (ctx, b) -> {
        Kind kind = kindOrNull(ctx);
        List<String> names = new ArrayList<>();
        names.add(ALL);
        for (TechniqueField f : TechniqueField.values()) {
            if (kind == null || f.applies(kind)) names.add(f.key());
        }
        return SharedSuggestionProvider.suggest(names, b);
    };

    /** Sugiere el valor efectivo actual: escribir un número encima de lo que hay es más rápido
     *  que consultar el info antes de cada ajuste. */
    private static final SuggestionProvider<CommandSourceStack> CURRENT_VALUE = (ctx, b) -> {
        Kind kind = kindOrNull(ctx);
        String id = idOrNull(ctx);
        if (kind == null || id == null) return b.buildFuture();
        TechniqueField f;
        try {
            f = TechniqueField.byKey(ctx.getArgument("field", String.class));
        } catch (Exception ex) {
            return b.buildFuture();
        }
        if (f == null || !f.applies(kind)) return b.buildFuture();
        TechniqueDef def = TechniqueDef.get(kind, id);
        Object v = def != null ? f.get(def) : f.factoryDefault();
        return SharedSuggestionProvider.suggest(List.of(f.format(v)), b);
    };
}
