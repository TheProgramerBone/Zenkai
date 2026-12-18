package com.hmc.zenkai.client.gui;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Estructura común de los tooltips de Mis Estadísticas (maqueta aprobada 2026-12-17): título en negrita del color del
 * dato, texto en gris, cifras destacadas y la nota al pie (valor exacto, invertido) en gris oscuro y cursiva.
 * El resultado es UN componente con saltos de línea: lo parte {@link TooltipText}.
 */
public final class StatsTips {
    private StatsTips() {}

    /** Porcentajes, multiplicadores y sumas con signo dentro de una frase ya traducida. */
    private static final Pattern BONUS = Pattern.compile(
            "(?<![\\p{L}\\d])(?:[+\\-]?\\d+(?:[.,]\\d+)?\\s?%|x\\d+(?:[.,]\\d+)?|\\+\\d+(?:[.,]\\d+)?)");

    /** Arranca un tooltip con su título. La raíz va vacía para que ningún renglón herede el estilo del anterior. */
    public static MutableComponent title(Component title, int color) {
        return Component.empty().append(title.copy().withStyle(s -> s.withColor(color & 0xFFFFFF).withBold(true)));
    }

    /** Añade un renglón gris. Los argumentos con estilo propio conservan su color. */
    public static MutableComponent body(MutableComponent tip, Component text) {
        return tip.append("\n").append(text.copy().withStyle(ChatFormatting.GRAY));
    }

    /** Añade un renglón tal cual, con el estilo que ya traiga. */
    public static MutableComponent line(MutableComponent tip, Component text) {
        return tip.append("\n").append(text);
    }

    /** Hueco y nota al pie. */
    public static MutableComponent note(MutableComponent tip, Component text) {
        return tip.append("\n\n").append(text.copy().withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    public static MutableComponent colored(String text, int color) {
        return Component.literal(text).withStyle(s -> s.withColor(color & 0xFFFFFF));
    }

    /** Frase traducida en gris con sus bonos resaltados en {@code color}. */
    public static MutableComponent highlight(Component text, int color) {
        String s = text.getString();
        MutableComponent out = Component.empty();
        Matcher m = BONUS.matcher(s);
        int from = 0;
        while (m.find()) {
            out.append(Component.literal(s.substring(from, m.start())).withStyle(ChatFormatting.GRAY));
            out.append(colored(m.group(), color));
            from = m.end();
        }
        return out.append(Component.literal(s.substring(from)).withStyle(ChatFormatting.GRAY));
    }
}
