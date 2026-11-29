package com.hmc.zenkai.registry.commands;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Confirmación en dos pasos para comandos que BORRAN (P8.2, idea de {@code /dmzrestoreupdate} de DragonMineZ).
 *
 * <p>El comando destructivo no actúa: guarda la acción pendiente y manda al chat un botón «[Confirmar]» que ejecuta
 * {@code /zenkai confirm <clave>}. La petición caduca a los {@link #TTL_MS} ms y queda atada a QUIEN la pidió (UUID del
 * jugador o, sin entidad, el nombre de la fuente: consola, bloque de comandos), así que otra cuenta no puede confirmarla
 * aunque vea la clave: busca en SU propia ranura y no encuentra nada. Una petición nueva del mismo emisor sustituye a
 * la anterior (una sola pendiente por emisor: un botón viejo del chat ya no confirma lo que se pidió después, porque
 * la clave no coincide).
 *
 * <p>La acción guarda el {@link CommandContext} original y vuelve a resolver los selectores AL CONFIRMAR: si un objetivo
 * se desconectó entre medias, el selector ya no lo encuentra en vez de actuar sobre un {@code ServerPlayer} viejo.
 *
 * <p>{@code /zenkai confirm} sin clave confirma la única pendiente del emisor: la consola no puede pulsar el botón y las
 * herramientas de captura ({@code RaceFlowShots}) no conocen la clave aleatoria.
 */
public final class ConfirmCommands {
    private ConfirmCommands() {}

    /** Caducidad de una petición: 60 s, como en el diseño. */
    public static final long TTL_MS = 60_000L;

    @FunctionalInterface
    public interface Action {
        int run() throws CommandSyntaxException;
    }

    /** Lo que se pidió, con su clave y su caducidad (reloj de {@link Util#getMillis()}). */
    public record Pending(String token, Component what, Action action, long expiresAt) {}

    /** Resultado de intentar confirmar; la lógica es pura (tiempo inyectado) para poder probarla en un gametest. */
    public enum Outcome { OK, NONE, EXPIRED, WRONG_TOKEN }

    /** Almacén de peticiones por emisor. Separado del comando para probarlo sin servidor ni chat. */
    public static final class Store {
        private final Map<String, Pending> byIssuer = new HashMap<>();

        public Pending put(String issuer, Component what, Action action, long now) {
            String token = Integer.toHexString(ThreadLocalRandom.current().nextInt(0x100000, 0x1000000)).toLowerCase(Locale.ROOT);
            Pending p = new Pending(token, what, action, now + TTL_MS);
            byIssuer.put(issuer, p);
            return p;
        }

        /** Saca la petición si la clave cuadra y no caducó; una caducada se borra igual (no se puede revivir). */
        public Outcome take(String issuer, String token, long now, Pending[] out) {
            Pending p = byIssuer.get(issuer);
            if (p == null) return Outcome.NONE;
            if (now > p.expiresAt()) { byIssuer.remove(issuer); return Outcome.EXPIRED; }
            if (token != null && !token.equalsIgnoreCase(p.token())) return Outcome.WRONG_TOKEN;
            byIssuer.remove(issuer);
            out[0] = p;
            return Outcome.OK;
        }

        public void clear() { byIssuer.clear(); }
    }

    private static final Store STORE = new Store();

    /** Clave del emisor: el UUID de su entidad o, sin entidad, «src:» + el nombre de la fuente. */
    public static String issuerKey(CommandSourceStack src) {
        return src.getEntity() != null ? src.getEntity().getStringUUID() : "src:" + src.getTextName();
    }

    /**
     * Pide confirmación para {@code action}. Devuelve 0: el comando aún no hizo nada (lo que lea
     * {@code /execute store result} no debe contar como éxito).
     */
    public static int request(CommandContext<CommandSourceStack> ctx, Component what, Action action)
            throws CommandSyntaxException {
        CommandSourceStack src = ctx.getSource();
        // Gamerule zenkai_confirmDestructiveCommands apagada: se ejecuta directamente (pruebas, bloques de comandos).
        if (!src.getServer().getGameRules().getBoolean(com.hmc.zenkai.registry.ModGameRules.CONFIRM_DESTRUCTIVE_COMMANDS)) {
            return action.run();
        }
        Pending p = STORE.put(issuerKey(src), what, action, Util.getMillis());
        String cmd = "/zenkai confirm " + p.token();
        Component button = Component.literal("[Confirmar]").withStyle(s -> s
                .withColor(ChatFormatting.RED).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, cmd))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(cmd))));
        src.sendSuccess(() -> Component.literal("[Zenkai] ").withStyle(ChatFormatting.GOLD)
                .append(what.copy().withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" no se puede deshacer. ").withStyle(ChatFormatting.GRAY))
                .append(button)
                .append(Component.literal(" (caduca en " + TTL_MS / 1000 + " s; desde la consola: «zenkai confirm "
                        + p.token() + "»)").withStyle(ChatFormatting.DARK_GRAY)), false);
        return 0;
    }

    /** {@code /zenkai confirm [clave]}. */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("confirm")
                .executes(c -> confirm(c, null))
                .then(Commands.argument("token", StringArgumentType.word())
                        .executes(c -> confirm(c, StringArgumentType.getString(c, "token"))));
    }

    private static int confirm(CommandContext<CommandSourceStack> ctx, String token) throws CommandSyntaxException {
        Pending[] out = new Pending[1];
        Outcome o = STORE.take(issuerKey(ctx.getSource()), token, Util.getMillis(), out);
        switch (o) {
            case NONE -> ctx.getSource().sendFailure(Component.literal("[Zenkai] No tienes nada pendiente de confirmar."));
            case EXPIRED -> ctx.getSource().sendFailure(Component.literal("[Zenkai] La petición caducó: vuelve a lanzar el comando."));
            case WRONG_TOKEN -> ctx.getSource().sendFailure(Component.literal(
                    "[Zenkai] Esa clave no es la de tu última petición (se pidió otra cosa después)."));
            case OK -> { return out[0].action().run(); }
        }
        return 0;
    }
}
