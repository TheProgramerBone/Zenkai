package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.levelgen.structure.Structure;

public class ModTags {
    public static class Blocks {
        public static final TagKey<Block> DRAGON_BALLS_BLOCK = createTag("dragon_balls_block");
        /** Bloques que ninguna plantilla de worldgen ({@code zenkai:single_template}) puede pisar: las esferas y sus piedras. */
        public static final TagKey<Block> TEMPLATE_PROTECTED = createTag("template_protected");
        public static final TagKey<Block> NAMEKIAN_ORE_REPLACEABLES = createTag("namekian_ore_replaceables");
        public static final TagKey<Block> KI_INDESTRUCTIBLE = createTag("ki_indestructible");
        /** Huevos de cangrejo del nido de Namek: romper uno enfurecerá a la madre (fauna, bloque 3 de la 1d). */
        public static final TagKey<Block> NAMEK_CRAB_EGGS = createTag("namek_crab_eggs");
        /** Bloques que una cápsula Hoi-Poi NO guarda (se quedan en el mundo): esferas, máquinas ligadas a su sitio, bedrock,
         *  spawners, portales… Ampliable por datapack (P18). */
        public static final TagKey<Block> CAPSULE_BLACKLIST_BLOCKS = createTag("capsule_blacklist_blocks");

        private static TagKey<Block> createTag(String name) {
            return BlockTags.create(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,name));
        }

    }

    public static class Items{

        public static final TagKey<Item> DRAGON_BALLS_ITEM = createTag("dragon_balls_item");
        /** Objetos que el deseo "Quiero más de..." NUNCA duplica, diga lo que diga la config: las esferas
         *  (#dragon_balls_item), los bloques de las siete fundidas y las piedras de esfera (sueltan esferas
         *  al romperse, así que duplicarlas sería una forma de farmearlas). Es un tag, o sea data-driven:
         *  un datapack puede ampliarlo. */
        public static final TagKey<Item> WISH_BANNED = createTag("wish_banned");
        /** Lo que la cámara de contención de ki acepta como cebo: comidas de animales, ampliable por datapack. */
        public static final TagKey<Item> KI_CHAMBER_BAIT = createTag("ki_chamber_bait");
        /** Lo que atrae, cría y hace crecer al saurópodo de Namek. */
        public static final TagKey<Item> SAUROPOD_FOOD = createTag("sauropod_food");
        public static final TagKey<Item> KEEPS_HAIR = createTag("keeps_hair");
        /** Objetos que ocupan la OREJA IZQUIERDA del portador (el scouter se apoya en ella): hacen desaparecer esa oreja del cuerpo
         *  de la raza que la tenga (Namekiano), declarada por el ítem de raza con {@code hideOnEarGear}. Distinto de keeps_hair
         *  (que dice «no cubro el cráneo»): el halo no toca ninguna oreja. Se lee en la ranura de casco y en la de Curios. */
        public static final TagKey<Item> COVERS_EAR = createTag("covers_ear");
        /** Objetos de cabeza que tapan pelo, antenas y cuernos como un casco pero dejan las OREJAS fuera (el turbante de
         *  Piccolo). Los que además dejan ver el pelo van en keeps_hair. */
        public static final TagKey<Item> KEEPS_EARS = createTag("keeps_ears");
        /** Objetos que «take_all» NUNCA retira del jugador al intercambiar armadura: el scouter, el halo y las pesas son
         *  armaduras de verdad que ocupan ranuras de armadura. Data-driven: un datapack o mod puede ampliarlo. */
        public static final TagKey<Item> NO_ARMOR_SWAP = createTag("no_armor_swap");
        public static final TagKey<Item> AJISA_LOGS = createTag("ajisa_logs");
        public static final TagKey<Item> MIRE_LOGS = createTag("mire_logs");
        public static final TagKey<Item> WORLDGEN_DEBRIS = createTag("worldgen_debris");
        /** Combustibles EXTRA del generador, además de los quemables de vanilla. El cristal
         *  de energía entra por aquí: no es leña, pero arde mucho más. */

        private static TagKey<Item> createTag(String name) {
            return ItemTags.create(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,name));
        }

    }

    public static class Structures {
        public static final TagKey<Structure> DRAGON_BALLS =
                TagKey.create(Registries.STRUCTURE,
                        ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "dragon_balls"));
        /** Lo que Kaio-sama se niega a localizar (las esferas: para eso está el radar). Ampliable por datapack. */
        public static final TagKey<Structure> HIDDEN_FROM_KAIO =
                TagKey.create(Registries.STRUCTURE,
                        ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "hidden_from_kaio"));
    }

    public static class EntityTypes {
        /** Mobs que merecen escala de jefe. El resto se reparte por MobCategory. */
        public static final TagKey<EntityType<?>> BOSSES = createTag("bosses");
        /** No se puede agarrar con la técnica Agarre (jefes y similares). */
        public static final TagKey<EntityType<?>> UNGRABBABLE = createTag("ungrabbable");
        /** Seres con ki divino (Ángeles, Janemba…): el Ki Sense de quien no tiene God Ki los
         *  percibe como una firma desconocida y tenue (skill tree F5). */
        public static final TagKey<EntityType<?>> DIVINE = createTag("divine");
        /** No les afecta la gravedad de la cámara de gravedad (maestros y NPC). Ampliable por datapack. */
        public static final TagKey<EntityType<?>> GRAVITY_IMMUNE = createTag("gravity_immune");
        /** Entidades que una cápsula Hoi-Poi NO guarda: jefes, maestros, Shenlong, cuerpos de jugador… (P10/P18). */
        public static final TagKey<EntityType<?>> CAPSULE_BLACKLIST = createTag("capsule_blacklist");

        /** Carga de la nave comunitaria: suman o vetan sobre la regla de {@code ShipCargo}. El veto manda. */
        public static final TagKey<EntityType<?>> SHIP_CARGO = createTag("ship_cargo");
        public static final TagKey<EntityType<?>> SHIP_CARGO_DENIED = createTag("ship_cargo_denied");

        /** Ni la Absorción ni el Rayo de caramelo del Majin los tocan (cuerpos de jugador, nubes voladoras). Ampliable por datapack. */
        public static final TagKey<EntityType<?>> ABSORB_IMMUNE = createTag("absorb_immune");

        private static TagKey<EntityType<?>> createTag(String name) {
            return TagKey.create(Registries.ENTITY_TYPE,
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name));
        }
    }
}
