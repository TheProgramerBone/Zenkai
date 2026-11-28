package com.hmc.zenkai.registry.commands;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.attachment.AttachmentType;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * {@code /zenkai debug dump <jugador> [alcance]} (P8.1, idea de DragonMineZ): escribe en {@code zenkai_debug/<jugador>.log}
 * (carpeta del servidor) el estado de Zenkai del jugador en SNBT con sangría, para reproducir un bug sin pedir capturas.
 *
 * <p>Qué entra: stats (skills, árbol, técnicas, raza, estado), formas, entrenamiento, Transmisión Instantánea, crónica de
 * Rage, cuerpo en brazos y la party. Qué NO entra: la biblioteca de peinados propios ({@code saveFull} la mete, aquí se
 * usa {@code save()}: es arte del jugador, pesa mucho y no ayuda a reproducir nada) y nada de red (IP) ni de cuenta.
 *
 * <p>Un attachment que el jugador no tiene se escribe como «(sin datos)» con {@code hasData}: pedirlo con
 * {@code getData} lo CREARÍA con valores por defecto, y un volcado de diagnóstico no debe cambiar al jugador.
 *
 * <p>El SNBT se arma en el hilo del servidor (copiar NBT es barato y los attachments no son seguros entre hilos) y el
 * archivo se escribe en {@code Util.ioPool()}: un historial enorme no congela el tick esperando al disco.
 */
public final class DebugDump {
    private DebugDump() {}

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** Alcances, en el orden en que salen en el archivo. «all» es la suma de cada uno. */
    private static final Map<String, Function<ServerPlayer, String>> SCOPES = new LinkedHashMap<>();
    static {
        SCOPES.put("stats", p -> attachment(p, ZenkaiDataAttachments.PLAYER_STATS, a -> a.save()));
        SCOPES.put("visual", p -> attachment(p, ZenkaiDataAttachments.PLAYER_VISUAL, a -> a.save()));
        SCOPES.put("form", p -> attachment(p, ZenkaiDataAttachments.PLAYER_FORM, a -> a.save()));
        SCOPES.put("training", p -> attachment(p, ZenkaiDataAttachments.TRAINING, a -> a.save()));
        SCOPES.put("teleport", p -> attachment(p, ZenkaiDataAttachments.INSTANT_TRANSMISSION, a -> a.save()));
        SCOPES.put("rage", p -> attachment(p, ZenkaiDataAttachments.RAGE_CHRONICLE, a -> a.save()));
        SCOPES.put("carried", p -> attachment(p, ZenkaiDataAttachments.CARRIED_BODY,
                a -> com.hmc.zenkai.feature.player.death.CarriedBody.CODEC
                        .encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, a).result()
                        .filter(CompoundTag.class::isInstance).map(CompoundTag.class::cast)
                        .orElseGet(CompoundTag::new)));
        SCOPES.put("party", DebugDump::party);
    }

    public static List<String> scopeIds() {
        var ids = new java.util.ArrayList<String>();
        ids.add("all");
        ids.addAll(SCOPES.keySet());
        return ids;
    }

    /** {@code dump <jugador> [alcance]}, colgado de {@code /zenkai debug}. */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("dump")
                .then(Commands.argument("player", EntityArgument.player())
                        .executes(c -> dump(c, "all"))
                        .then(Commands.argument("scope", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(scopeIds(), b))
                                .executes(c -> dump(c, StringArgumentType.getString(c, "scope")))));
    }

    private static <T> String attachment(ServerPlayer p, Supplier<AttachmentType<T>> type, Function<T, CompoundTag> save) {
        if (!p.hasData(type)) return "(sin datos)";
        return NbtUtils.prettyPrint(save.apply(p.getData(type)));
    }

    private static String party(ServerPlayer p) {
        PartyManager.Party party = PartyManager.get(p.server).partyOf(p.getUUID());
        if (party == null) return "(sin party)";
        StringBuilder sb = new StringBuilder();
        sb.append("id: ").append(party.id).append('\n');
        sb.append("líder: ").append(name(p.server, party.leaderId)).append('\n');
        sb.append("fuego amigo: ").append(party.friendlyFire).append(", tamaño máximo: ").append(party.maxSize).append('\n');
        sb.append("miembros:\n");
        for (UUID m : party.members) sb.append("  - ").append(name(p.server, m)).append('\n');
        return sb.toString();
    }

    private static String name(MinecraftServer server, UUID id) {
        ServerPlayer online = server.getPlayerList().getPlayer(id);
        return (online != null ? online.getGameProfile().getName() : "(desconectado)") + " " + id;
    }

    /** Texto del volcado; público para el gametest (que comprueba que no se cuela la biblioteca de peinados). */
    public static String build(ServerPlayer p, String scope) {
        StringBuilder sb = new StringBuilder(4096);
        String version = ModList.get().getModContainerById(Zenkai.MOD_ID)
                .map(m -> m.getModInfo().getVersion().toString()).orElse("?");
        sb.append("# Zenkai ").append(version).append(" — volcado de ").append(p.getGameProfile().getName())
                .append(" (").append(p.getUUID()).append(")\n");
        sb.append("# ").append(LocalDateTime.now().format(STAMP)).append(", alcance: ").append(scope).append('\n');
        sb.append("dimensión: ").append(p.level().dimension().location())
                .append(", pos: ").append(String.format(java.util.Locale.ROOT, "%.1f %.1f %.1f", p.getX(), p.getY(), p.getZ()))
                .append(", modo: ").append(p.gameMode.getGameModeForPlayer().getName())
                .append(", vida: ").append(String.format(java.util.Locale.ROOT, "%.1f/%.1f", p.getHealth(), p.getMaxHealth()))
                .append(", vivo: ").append(p.isAlive()).append('\n');
        for (var e : SCOPES.entrySet()) {
            if (!scope.equals("all") && !scope.equals(e.getKey())) continue;
            sb.append("\n== ").append(e.getKey()).append(" ==\n");
            try {
                sb.append(e.getValue().apply(p)).append('\n');
            } catch (RuntimeException ex) {
                // Un attachment roto no debe tumbar el volcado entero: justo es lo que se quiere ver.
                sb.append("(error al volcar: ").append(ex).append(")\n");
            }
        }
        return sb.toString();
    }

    private static int dump(CommandContext<CommandSourceStack> ctx, String scope) throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        if (!scope.equals("all") && !SCOPES.containsKey(scope)) {
            src.sendFailure(Component.literal("[Zenkai] Alcance desconocido «" + scope + "». Opciones: " + String.join(", ", scopeIds())));
            return 0;
        }
        ServerPlayer target = EntityArgument.getPlayer(ctx, "player");
        String text = build(target, scope);
        MinecraftServer server = src.getServer();
        Path dir = server.getServerDirectory().resolve("zenkai_debug").toAbsolutePath().normalize();
        Path file = dir.resolve(target.getGameProfile().getName() + ".log");
        CompletableFuture.runAsync(() -> {
            try {
                Files.createDirectories(dir);
                Files.writeString(file, text, StandardCharsets.UTF_8);
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            }
        }, Util.ioPool()).whenComplete((ok, err) -> server.execute(() -> {
            if (err != null) {
                Zenkai.LOGGER.error("[Zenkai] No se pudo escribir el volcado {}", file, err);
                src.sendFailure(Component.literal("[Zenkai] No se pudo escribir " + file + ": " + err.getCause()));
                return;
            }
            src.sendSuccess(() -> Component.literal("[Zenkai] Volcado de " + target.getGameProfile().getName()
                    + " (" + scope + ", " + text.length() + " caracteres): ").withStyle(ChatFormatting.GOLD)
                    .append(pathLink(src, dir, file)), false);
        }));
        return 1;
    }

    /**
     * Ruta clicable. Abrir la carpeta ({@code OPEN_FILE}) solo funciona para el anfitrión de una partida local: el códec de
     * red de {@code ClickEvent} RECHAZA {@code OPEN_FILE} (no es «allowed from server»), y en la conexión en memoria del
     * anfitrión no se codifica nada. A un jugador remoto de un servidor dedicado o LAN, codificarlo fallaría al enviarlo:
     * a ese se le da «copiar al portapapeles» (la carpeta está en la máquina del servidor, no en la suya).
     */
    private static Component pathLink(CommandSourceStack src, Path dir, Path file) {
        String shown = file.toString();
        boolean localHost = src.getEntity() instanceof ServerPlayer sp && src.getServer().isSingleplayerOwner(sp.getGameProfile());
        if (localHost) {
            return Component.literal(shown).withStyle(s -> s.withUnderlined(true).withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_FILE, dir.toString()))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Abrir la carpeta"))));
        }
        if (src.getEntity() instanceof ServerPlayer) {
            return Component.literal(shown).withStyle(s -> s.withUnderlined(true).withColor(ChatFormatting.AQUA)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, shown))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal("Copiar la ruta (está en el servidor)"))));
        }
        return Component.literal(shown);
    }
}
