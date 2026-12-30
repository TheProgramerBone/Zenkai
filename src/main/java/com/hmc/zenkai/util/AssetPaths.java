package com.hmc.zenkai.util;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Carpeta de familia de las texturas de {@code textures/block} y {@code textures/item}. Los sitios que deducen la ruta
 * por el id (datagen, fluidos, textura conectada) pasan por aquí.
 *
 * <p>Las reglas son las de {@code tools/organize_assets.py} (tablas BLOCK e ITEM): si cambia una, cambiar la otra.
 * El orden importa, gana la primera que encaja.</p>
 */
public final class AssetPaths {

    private static final List<Map.Entry<Pattern, String>> BLOCK = List.of(
            rule("^ki_(base|super|divine|legendary)_(still|flow)$", "fluids"),
            rule("(^|_)hfil_", "hfil"),
            rule("katchin", "katchin"),
            rule("^(stripped_)?ajisa_", "ajisa"),
            rule("^(stripped_)?mire_", "mire"),
            rule("^capsule_", "capsules"),
            rule("dragon_ball", "dragon_balls"),
            rule("^namek(ian)?_|_namek_crystal", "namek"),
            rule("^structural_concrete_", "concrete"),
            rule("sacred_stone", "sacred_stone"),
            rule("^saibaman_", "saibaman"),
            rule("^(energy_cable|fluid_pipe|item_pipe|energy_tank|creative_energy_tank|fluid_tank)", "transport"),
            rule("^(armor_fabricator|barrier_generator|crusher|energy_generator|imbuing_station|ki_infuser|ki_condenser|ki_refiner|ki_motor|"
                    + "gravity_chamber|recovery_tank|transmission_beacon|ki_turret|lens_crystal|machine_monitor|"
                    + "upgrade_bench|ki_containment_chamber)", "machines"),
            rule("", "misc"));

    private static final List<Map.Entry<Pattern, String>> ITEM = List.of(
            rule("katchin", "katchin"),
            rule("^armor_pattern|_template$", "templates"),
            rule("^(goku|vegeta|piccolo|saiyan_armor|frieza_force_armor|whis_robe|bills_robe|race|weighted)_", "armor"),
            rule("^capsule", "capsules"),
            rule("dragon_ball", "dragon_balls"),
            rule("_blood$", "blood"),
            rule("upgrade|^ki_tolerance_|^turret_module", "upgrades"),
            rule("_(bucket|bottle)$", "buckets"),
            rule("^namek_lens", "lenses"),
            rule("^scouter", "scouter"),
            rule("^senzu", "senzu"),
            rule("^training_", "training"),
            rule("circuit|^energy_|_crystal$", "materials"),
            rule("", "misc"));

    private AssetPaths() { }

    private static Map.Entry<Pattern, String> rule(String regex, String folder) {
        return Map.entry(Pattern.compile(regex), folder);
    }

    /** {@code "crusher_front"} → {@code "block/machines/crusher_front"}. */
    public static String block(String name) {
        return "block/" + folder(BLOCK, name) + "/" + name;
    }

    /** {@code "senzu_bean"} → {@code "item/senzu/senzu_bean"}. */
    public static String item(String name) {
        return "item/" + folder(ITEM, name) + "/" + name;
    }

    /** Aplica la familia a una ruta {@code block/x} o {@code item/x}; cualquier otra se devuelve igual. */
    public static String texture(String path) {
        int slash = path.indexOf('/');
        if (slash < 0 || path.indexOf('/', slash + 1) >= 0) return path;
        String name = path.substring(slash + 1);
        return switch (path.substring(0, slash)) {
            case "block" -> block(name);
            case "item" -> item(name);
            default -> path;
        };
    }

    private static String folder(List<Map.Entry<Pattern, String>> rules, String name) {
        for (var rule : rules) {
            if (rule.getKey().matcher(name).find()) return rule.getValue();
        }
        throw new IllegalStateException("Sin familia para " + name);
    }
}
