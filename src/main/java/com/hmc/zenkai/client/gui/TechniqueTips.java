package com.hmc.zenkai.client.gui;

import com.hmc.zenkai.feature.race.MajinSatiety;
import com.hmc.zenkai.feature.skills.FormDrivenSkills;
import com.hmc.zenkai.feature.skills.SkillDef;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Tooltip de técnica por SECCIONES (pedido del usuario, 2026-12-25; antes, un párrafo gris de hasta diez renglones): una frase de qué
 * hace y, debajo, líneas cortas con su etiqueta de color y las cifras en dorado. Las secciones salen del idioma
 * ({@code <técnica>.tip.target|gain|use|limit}); la que no exista no se pinta, así que una técnica de addon funciona solo con su desc.
 */
public final class TechniqueTips {
    private TechniqueTips() {}

    private enum Section {
        TARGET(ZenkaiPalette.STAT_MELEE), GAIN(ZenkaiPalette.OK), USE(ZenkaiPalette.STAT_KI), LIMIT(ZenkaiPalette.ERROR);

        final int color;
        final String id = name().toLowerCase(java.util.Locale.ROOT);

        Section(int color) { this.color = color; }
    }

    public static MutableComponent title(Component name) {
        return StatsTips.title(name, ZenkaiPalette.GOLD);
    }

    /** «Etiqueta: texto», con las cifras del texto destacadas. */
    private static MutableComponent labeled(Component label, int color, Component text) {
        return Component.empty()
                .append(label.copy().append(": ").withStyle(s -> s.withColor(color & 0xFFFFFF)))
                .append(StatsTips.highlight(text, ZenkaiPalette.GOLD));
    }

    /** Solo las secciones de la técnica cuyo nombre es {@code nameKey}. */
    public static List<Component> sections(String nameKey) {
        List<Component> out = new ArrayList<>();
        for (Section s : Section.values()) {
            String key = nameKey + ".tip." + s.id;
            if (Language.getInstance().has(key)) {
                out.add(labeled(Component.translatable("tooltip.zenkai.technique." + s.id), s.color, Component.translatable(key)));
            }
        }
        return out;
    }

    /** La frase y sus secciones. */
    public static List<Component> body(String nameKey, String descKey) {
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable(descKey).withStyle(ChatFormatting.WHITE));
        out.addAll(sections(nameKey));
        return out;
    }

    /** Lo mismo en un solo componente con saltos de línea, para {@code Tooltip.create}. */
    public static MutableComponent joined(String nameKey, String descKey) {
        MutableComponent out = Component.empty();
        boolean first = true;
        for (Component line : body(nameKey, descKey)) {
            if (!first) out.append("\n");
            out.append(line);
            first = false;
        }
        return out;
    }

    /** Saciedad del Majin: qué la llena y cuánto cuesta AHORA el siguiente grado frente a con la barra llena. */
    public static List<Component> satiety(Player p) {
        String k = "tooltip.zenkai.satiety.";
        List<Component> out = new ArrayList<>();
        out.add(Component.translatable(k + "what").withStyle(ChatFormatting.WHITE));
        out.add(labeled(Component.translatable(k + "fill.label"), ZenkaiPalette.STAT_MELEE, Component.translatable(k + "fill")));
        out.add(labeled(Component.translatable(k + "grades.label"), ZenkaiPalette.OK, Component.translatable(k + "grades")));
        int grade = MajinSatiety.grade(p);
        if (grade > 0) {
            float mastery = MajinSatiety.bodyMastery(p, grade);
            out.add(labeled(Component.translatable(k + "body.label"), ZenkaiPalette.STAT_KI, Component.translatable(k + "body",
                    ZenkaiNumbers.fmt2(mastery), ZenkaiNumbers.fmt2(1 + MajinSatiety.bonusAt(grade, mastery)),
                    ZenkaiNumbers.fmt2(1 + MajinSatiety.bonusAt(grade, 100)))));
        }
        if (grade > 0) {
            out.add(labeled(Component.translatable(k + "hide.label"), ZenkaiPalette.SECTION_FORM, Component.translatable(k + "hide")));
        }
        int next = MajinSatiety.grade(p) + 1;
        SkillDef def = SkillDef.get(MajinSatiety.SKILL);
        if (def == null || next > 3) return out;
        int now = FormDrivenSkills.tpCostForLevel(def, p, next);
        int full = (int) def.value("tp_by_level", next, def.tpCost());
        MutableComponent price = Component.empty()
                .append(Component.translatable(k + "price.label", Component.translatable("screen.zenkai.prey.grade." + next)).append(": ")
                        .withStyle(s -> s.withColor(ZenkaiPalette.STAT_KI & 0xFFFFFF)))
                .append(StatsTips.colored(ZenkaiNumbers.screen((long) now) + " TP", ZenkaiPalette.GOLD));
        if (now > full) {
            price.append(Component.translatable(k + "price.full", ZenkaiNumbers.screen((long) full)).withStyle(ChatFormatting.GRAY));
        }
        out.add(price);
        return out;
    }
}
