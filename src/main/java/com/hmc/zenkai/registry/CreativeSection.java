package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

import java.util.Locale;
import java.util.Set;

/**
 * Secciones de la pestaña creativa, en el orden en que salen. El contenido se ordena en
 * {@link ModCreativeModeTabs} y los carteles los pinta el cliente (CreativeSectionBanners).
 *
 * Cada sección necesita: su cartel en {@code tools/gen_creative_banners.py} (mismo id) y la clave
 * {@code creativetab.zenkai.section.<id>} en los dos lang.
 *
 * La sección de un ítem se deduce de su clase y de su id, así que un ítem nuevo cae solo en su
 * sitio si sigue los nombres de su familia; una máquina nueva hay que sumarla a {@link #MACHINE_IDS}
 * (si no, sale en «Construcción»).
 */
public enum CreativeSection {
    ADVENTURE(0xFFF0B0),
    TRAINING(0xFFE2C4),
    ARMOR(0xE6E4FF),
    MACHINES(0xD4FBFF),
    MATERIALS(0xF6D8FF),
    BUILDING(0xF6E9D6),
    NAMEK(0xDCFFD4),
    /** HFIL y Otro Mundo juntos: título blanco con contorno, el fondo de nube es demasiado claro para la sombra. */
    OTHERWORLD(0xFFFFFF, 0x5A3408),
    CREATURES(0xEEFFC4),
    /** Herramientas para montar estructuras y el manual técnico, al final. */
    DEV(0xFFE9A0);

    private static final Set<String> MACHINE_IDS = Set.of(
            "upgrade_bench", "energy_generator", "energy_cable", "fluid_pipe", "item_pipe", "energy_tank", "creative_energy_tank",
            "fluid_tank", "ki_containment_chamber", "recovery_tank", "barrier_generator", "ki_turret",
            "transmission_beacon", "armor_fabricator", "crusher", "imbuing_station", "ki_infuser", "ki_condenser", "ki_refiner",
            "ki_motor", "gravity_chamber", "gravity_chamber_port", "wrench", "energy_battery",
            "turret_module");

    /** Herramientas para servidores y mapas: no se usan jugando. Cada una es un {@code ServerToolItem}, con su explicación. */
    private static final Set<String> DEV_IDS = Set.of("npc_marker", "piece_connector", "invisible_ladder", "htc_portal", "refill_chest");

    /** Aunque sean de la cadena de Saibaman, se usan jugando: no son huevos de criatura. */
    private static final Set<String> SAIBAMAN = Set.of("saibaman_seed", "saibaman_nest");

    private final int textColor;

    private final int outlineColor;

    CreativeSection(int textColor) {
        this(textColor, -1);
    }

    CreativeSection(int textColor, int outlineColor) {
        this.textColor = textColor;
        this.outlineColor = outlineColor;
    }

    /** Color del contorno del título, o -1 si lleva la sombra normal. */
    public int outlineColor() {
        return outlineColor;
    }

    public int textColor() {
        return textColor;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    public ResourceLocation banner() {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "creative/section_" + id());
    }

    public String langKey() {
        return "creativetab.zenkai.section." + id();
    }

    /** El orden de las preguntas importa: cada una asume que las anteriores ya descartaron lo suyo. */
    public static CreativeSection of(Item item) {
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        boolean block = item instanceof BlockItem;

        if (DEV_IDS.contains(path)) return DEV;
        if (item instanceof SpawnEggItem) return CREATURES;
        // La comida va junta en Aventura, venga de donde venga (petición del usuario, 2026-12-20).
        if (item.components().has(net.minecraft.core.component.DataComponents.FOOD)) return ADVENTURE;
        if (SAIBAMAN.contains(path)) return ADVENTURE;
        // El alma la sueltan los ogros del HFIL y se gasta para volver de la muerte.
        if (path.contains("hfil") || path.equals("soul") || path.equals("otherworld_cloud")
                || path.startsWith("htc_")) return OTHERWORLD;
        // Las esferas y el radar juntos, antes de que «namek» o «es un bloque» las separen.
        if (path.contains("dragon_ball")) return ADVENTURE;
        // Antes que «katchin»: hay una cápsula de katchin.
        if (path.startsWith("capsule_")) return ADVENTURE;
        if (path.startsWith("weighted_") || path.startsWith("training_")
                || (path.startsWith("scouter") && !MACHINE_IDS.contains(path))) return TRAINING;
        if (item instanceof ArmorItem || path.equals("armor_pattern") || path.endsWith("_template")) return ARMOR;
        if (MACHINE_IDS.contains(path) || path.endsWith("_upgrade") || path.contains("_upgrade_")
                || path.startsWith("ki_tolerance_")) return MACHINES;
        // El katchin tallado es decoración; el resto del katchin es la cadena de material.
        if (path.startsWith("cut_katchin") || path.equals("katchin_pillar")
                || path.startsWith("structural_concrete")) return BUILDING;
        // Los cristales sueltos son material; sus menas y bloques se quedan con el terreno de Namek.
        if (path.contains("katchin") || path.endsWith("_circuit") || path.startsWith("namek_lens")
                || (path.startsWith("ki_") && path.endsWith("_bucket"))
                || path.endsWith("_blood") || path.startsWith("genes_")
                || path.equals("namek_crystal") || path.equals("energy_crystal")
                || path.equals("energy_crystal_dust")) return MATERIALS;
        if (path.contains("namek") || path.contains("ajisa") || path.contains("mire_") || path.contains("sacred_stone")
                || path.startsWith("energy_crystal")) return NAMEK;
        return block ? BUILDING : ADVENTURE;
    }
}
