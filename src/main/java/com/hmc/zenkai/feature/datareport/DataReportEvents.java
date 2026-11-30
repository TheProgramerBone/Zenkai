package com.hmc.zenkai.feature.datareport;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Quién y cuándo ve el {@link DataLoadReport} (P8.3):
 * <ul>
 *   <li>Solo los ops (nivel 2, el mismo que {@code /reload} y que el árbol {@code /zenkai}).</li>
 *   <li>Al entrar, si el informe tiene algo: una línea de chat clicable y el aviso de arriba ({@code ZenkaiNotice}).</li>
 *   <li>Tras un {@code /reload}, solo si la huella del informe cambió: un {@code /reload} sin cambios no repite el aviso.
 *       Si pasa de tener errores a estar vacío, una línea verde «arreglados».</li>
 * </ul>
 * No hace falta un packet propio: el chat lleva el {@code Component} entero y el aviso usa {@link NoticePacket}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class DataReportEvents {
    private DataReportEvents() {}

    public static final int PERMISSION = 2;
    public static final String COMMAND = "/zenkai debug datareport";
    /** Largo del mensaje en la lista de chat; el texto entero sale al pasar el ratón. */
    private static final int MESSAGE_CUT = 72;

    /** Huella del último informe que se dio por avisado (null = aún no hubo carga en esta sesión de servidor). */
    private static String lastFingerprint;
    private static boolean lastHadEntries;

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onServerStarted(ServerStartedEvent event) {
        // La primera carga se avisa a cada op al entrar, no hay a quién avisar todavía.
        lastFingerprint = DataLoadReport.fingerprint();
        lastHadEntries = !DataLoadReport.isEmpty();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer sp)) return;
        if (DataLoadReport.isEmpty() || !isRecipient(sp)) return;
        notifyPlayer(sp);
    }

    /** LOWEST: corre detrás de los manejadores que todavía reconstruyen datos en este evento (p. ej. técnicas). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        // Con jugador = alguien entrando (lo cubre onLogin); sin jugador = fin de un /reload.
        if (event.getPlayer() != null) return;
        MinecraftServer server = event.getPlayerList().getServer();
        for (ServerPlayer sp : recipientsAfterReload(server.getPlayerList().getPlayers())) notifyPlayer(sp);
    }

    /**
     * Decide tras un {@code /reload} a quién avisar y fija la huella nueva. Público para los gametests: con la misma
     * huella devuelve una lista vacía (sin aviso repetido); con otra, los ops de la lista.
     */
    public static List<ServerPlayer> recipientsAfterReload(List<ServerPlayer> online) {
        String fp = DataLoadReport.fingerprint();
        boolean has = !DataLoadReport.isEmpty();
        boolean changed = !fp.equals(lastFingerprint);
        boolean wasDirty = lastHadEntries;
        lastFingerprint = fp;
        lastHadEntries = has;
        // Sin cambios, o de vacío a vacío: nada que decir.
        if (!changed || (!has && !wasDirty)) return List.of();
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer sp : online) if (isRecipient(sp)) out.add(sp);
        return out;
    }

    public static boolean isRecipient(ServerPlayer sp) {
        return sp.hasPermissions(PERMISSION);
    }

    /** Solo para gametests: olvida la huella avisada. */
    public static void resetForTests() {
        lastFingerprint = DataLoadReport.fingerprint();
        lastHadEntries = !DataLoadReport.isEmpty();
    }

    private static void notifyPlayer(ServerPlayer sp) {
        sp.sendSystemMessage(summaryLine());
        int total = DataLoadReport.count(DataLoadReport.Severity.ERROR) + DataLoadReport.count(DataLoadReport.Severity.WARNING);
        if (total > 0) NoticePacket.send(sp, "notice.zenkai.datareport", ZenkaiNumbers.screen(total));
    }

    /** «[Zenkai] 2 errores al cargar datapacks [Ver lista]», o la línea verde de «arreglados». */
    public static Component summaryLine() {
        int errors = DataLoadReport.count(DataLoadReport.Severity.ERROR);
        int warnings = DataLoadReport.count(DataLoadReport.Severity.WARNING);
        MutableComponent line = Component.literal("[Zenkai] ").withStyle(ChatFormatting.GOLD);
        if (errors == 0 && warnings == 0) {
            return line.append(Component.translatable("command.zenkai.datareport.fixed").withStyle(ChatFormatting.GREEN));
        }
        String key = errors > 0 && warnings > 0 ? "command.zenkai.datareport.summary.both"
                : errors > 0 ? "command.zenkai.datareport.summary.errors" : "command.zenkai.datareport.summary.warnings";
        line.append(Component.translatable(key, errors, warnings)
                .withStyle(errors > 0 ? ChatFormatting.RED : ChatFormatting.YELLOW));
        line.append(" ");
        line.append(Component.translatable("command.zenkai.datareport.view").withStyle(Style.EMPTY
                .withColor(ChatFormatting.AQUA).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, COMMAND))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(COMMAND)))));
        return line;
    }

    // ---- /zenkai debug datareport ----

    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("datareport").executes(DataReportEvents::list);
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        for (Component c : listLines()) src.sendSuccess(() -> c, false);
        return DataLoadReport.entries().size();
    }

    /** Las líneas de la lista (públicas para los gametests y las capturas). */
    public static List<Component> listLines() {
        List<Component> out = new ArrayList<>();
        List<DataLoadReport.Entry> entries = DataLoadReport.entries();
        int errors = DataLoadReport.count(DataLoadReport.Severity.ERROR);
        int warnings = DataLoadReport.count(DataLoadReport.Severity.WARNING);
        MutableComponent head = Component.literal("[Zenkai] ").withStyle(ChatFormatting.GOLD);
        if (entries.isEmpty()) {
            out.add(head.append(Component.translatable("command.zenkai.datareport.empty").withStyle(ChatFormatting.GREEN)));
            return out;
        }
        out.add(head.append(Component.translatable("command.zenkai.datareport.header", errors, warnings)
                .withStyle(ChatFormatting.WHITE)));
        for (DataLoadReport.Entry e : entries) {
            boolean err = e.severity() == DataLoadReport.Severity.ERROR;
            MutableComponent where = Component.literal(err ? " ✖ " : " ⚠ ")
                    .withStyle(err ? ChatFormatting.RED : ChatFormatting.YELLOW);
            where.append(Component.literal(e.file().isEmpty() ? e.source() : e.file()).withStyle(ChatFormatting.WHITE));
            if (e.line() > 0) {
                where.append(Component.literal("  "));
                where.append(Component.translatable("command.zenkai.datareport.at", e.line(), e.column())
                        .withStyle(ChatFormatting.GRAY));
            }
            if (e.pack() != null && !e.pack().isEmpty()) {
                where.append(Component.literal("  "));
                where.append(Component.translatable("command.zenkai.datareport.pack", e.pack())
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
            out.add(where);
            // Mensaje recortado con «…» y entero al pasar el ratón (regla: texto recortado = tooltip).
            String full = e.message().getString();
            boolean cut = full.length() > MESSAGE_CUT;
            MutableComponent msg = cut
                    ? Component.literal(full.substring(0, MESSAGE_CUT - 1).stripTrailing() + "…")
                    : e.message().copy();
            out.add(Component.literal("     ").append(msg.withStyle(Style.EMPTY.withColor(ChatFormatting.GRAY)
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, e.message())))));
        }
        int dropped = DataLoadReport.dropped();
        if (dropped > 0) {
            out.add(Component.translatable("command.zenkai.datareport.dropped", dropped).withStyle(ChatFormatting.DARK_GRAY));
        }
        out.add(Component.literal("[Zenkai] ").withStyle(ChatFormatting.GOLD)
                .append(Component.translatable("command.zenkai.datareport.footer").withStyle(ChatFormatting.GRAY)));
        return out;
    }
}
