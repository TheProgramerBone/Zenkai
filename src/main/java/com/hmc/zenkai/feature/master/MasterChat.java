package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.Zenkai;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.Arrays;
import java.util.List;

/**
 * La frase de un maestro en el chat, como si hablara un jugador: cabeza, {@code <Nombre>} y lo que dice. La cabeza es un carácter
 * de la fuente {@code zenkai:chat_heads} ({@code tools/gen_master_heads.py}), así que no necesita mixin ni paquete. Cada maestro
 * tiene su color de nombre y su manera de hablar; lo entregado (cifras y nombres) va resaltado.
 */
public final class MasterChat {
    private MasterChat() {}

    public static final ResourceLocation FONT = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "chat_heads");

    /** En el orden de los caracteres de la fuente (MASTERS de {@code tools/gen_master_heads.py}). */
    private static final List<String> HEADS = Arrays.asList("kami", "korin", "kaio", "toribot", "bills", "whis", "roshi",
            "goku", "vegeta", "freezer", "cell", "babidi", "guru", "popo", "piccolo");

    private record Voice(int name, Style speech) {}

    private static final Style PLAIN = Style.EMPTY;
    private static final Style CALM = Style.EMPTY.withItalic(true);
    private static final Style LOUD = Style.EMPTY.withBold(true);

    private static Voice voice(String masterId) {
        return switch (masterId) {
            case "kami" -> new Voice(0x6FE06A, CALM);
            case "korin" -> new Voice(0xEDEDF5, PLAIN);
            case "kaio" -> new Voice(0x6FB4FF, PLAIN);
            case "toribot" -> new Voice(0xFFC928, PLAIN);
            case "bills" -> new Voice(0xC07AE0, PLAIN);
            case "whis" -> new Voice(0x8FDCFF, CALM);
            case "roshi" -> new Voice(0xFF6A55, PLAIN);
            case "goku" -> new Voice(0xFF9A2E, PLAIN);
            case "vegeta" -> new Voice(0x5A86FF, LOUD);
            case "freezer" -> new Voice(0xD57BE8, CALM);
            case "cell" -> new Voice(0x9BD13C, CALM);
            case "babidi" -> new Voice(0xF0D040, PLAIN);
            case "popo" -> new Voice(0x9FB4C8, CALM);
            case "piccolo" -> new Voice(0xA98BE0, PLAIN);
            case "guru" -> new Voice(0x4FBF5B, CALM);
            default -> new Voice(0xFFFFFF, PLAIN);
        };
    }

    /** Frases que se gritan aunque el maestro hable normal. */
    private static boolean shouted(Component text) {
        if (!(text.getContents() instanceof TranslatableContents t)) return false;
        return t.getKey().equals("messages.zenkai.bills.offering.new") || t.getKey().equals("messages.zenkai.babidi.mark");
    }

    public static Component line(String masterId, Component text) {
        Voice voice = voice(masterId);
        MutableComponent out = Component.empty();
        int head = HEADS.indexOf(masterId);
        if (head >= 0) {
            // En blanco: el color del texto teñiría la cara.
            out.append(Component.literal((char) (0xE000 + head) + "\uE100")
                    .withStyle(Style.EMPTY.withFont(FONT).withColor(ChatFormatting.WHITE)));
        }
        Component name = Component.translatable(MasterManager.get(masterId).nameKey()).withColor(voice.name());
        out.append("<").append(name).append("> ");
        Style speech = shouted(text) ? voice.speech().withBold(true) : voice.speech();
        return out.append(Component.empty().withStyle(speech).append(highlighted(text)));
    }

    /** Lo entregado, en dorado. El color propio de la frase se descarta: manda la voz del maestro. */
    private static Component highlighted(Component text) {
        if (!(text.getContents() instanceof TranslatableContents t)) return text.copy();
        Object[] args = Arrays.stream(t.getArgs()).map(a -> (Object) (a instanceof Component c
                ? c.copy().withStyle(ChatFormatting.GOLD)
                : Component.literal(String.valueOf(a)).withStyle(ChatFormatting.GOLD))).toArray();
        return Component.translatable(t.getKey(), args);
    }

    public static void send(ServerPlayer sp, String masterId, Component text) {
        sp.sendSystemMessage(line(masterId, text));
    }
}
