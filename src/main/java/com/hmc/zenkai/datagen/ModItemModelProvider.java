package com.hmc.zenkai.datagen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimMaterials;
import net.neoforged.neoforge.client.model.generators.ItemModelBuilder;
import net.neoforged.neoforge.client.model.generators.ItemModelProvider;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.registries.DeferredItem;

import java.util.LinkedHashMap;

public class ModItemModelProvider extends ItemModelProvider {
    public ModItemModelProvider(PackOutput output, ExistingFileHelper existingFileHelper) {
        super(output, Zenkai.MOD_ID, existingFileHelper);
    }

    @Override
    public ItemModelBuilder basicItem(ResourceLocation item) {
        return getBuilder(item.toString())
                .parent(new ModelFile.UncheckedModelFile("item/generated"))
                .texture("layer0", ResourceLocation.fromNamespaceAndPath(item.getNamespace(),
                        com.hmc.zenkai.util.AssetPaths.item(item.getPath())));
    }

    /** Textura propia en su carpeta de familia. Solo para texturas: un modelo padre va con modLoc. */
    private ResourceLocation tex(String path) {
        return modLoc(com.hmc.zenkai.util.AssetPaths.texture(path));
    }

    @Override
    protected void registerModels() {
        basicItem(ModItems.SENZU_BEAN.get());
        basicItem(ModItems.SAIBAMAN_SEED.get());
        // senzu_bag: modelo con overrides por llenado, lo escribe tools/gen_senzu_bag.py.
        basicItem(ModItems.BASIC_CIRCUIT.get());
        basicItem(ModItems.SCISSORS.get());
        basicItem(ModItems.ADVANCED_CIRCUIT.get());
        basicItem(ModItems.KI_TOLERANCE_SUPER.get());
        basicItem(ModItems.KI_TOLERANCE_DIVINE.get());
        basicItem(ModItems.KI_TOLERANCE_LEGENDARY.get());
        basicItem(ModItems.MACHINE_SPEED_UPGRADE.get());
        basicItem(ModItems.MACHINE_STORAGE_UPGRADE.get());
        basicItem(ModItems.MACHINE_EFFICIENCY_UPGRADE.get());
        basicItem(ModItems.TURRET_MODULE.get());
        basicItem(ModItems.TURRET_RANGE_UPGRADE.get());
        basicItem(ModItems.TURRET_COLLECTOR_UPGRADE.get());
        basicItem(ModItems.TURRET_STORAGE_UPGRADE.get());
        basicItem(ModItems.TURRET_CRIT_UPGRADE.get());
        basicItem(ModItems.TURRET_LOOTING_UPGRADE.get());
        basicItem(ModItems.TURRET_LENS_EFFECT_UPGRADE.get());
        basicItem(ModItems.TURRET_MULTISHOT_UPGRADE.get());
        basicItem(ModItems.ENERGY_BATTERY.get());
        basicItem(ModItems.ELITE_CIRCUIT.get());
        basicItem(ModItems.SPACE_POD_ITEM.get());
        basicItem(ModItems.KINTOUN_ITEM.get());
        basicItem(ModItems.SHADOW_KINTOUN_ITEM.get());
        basicItem(ModItems.HALO.get());
        basicItem(ModItems.SCOUTER_RADAR_UPGRADE.get());
        basicItem(ModItems.NAMEKIAN_HERB.get());
        basicItem(ModItems.NAMEK_BERRY.get());
        basicItem(ModItems.NAMEK_CRAB_MEAT.get());
        basicItem(ModItems.COOKED_NAMEK_CRAB_MEAT.get());
        basicItem(ModItems.NAMEK_CRAB_SHELL.get());
        basicItem(ModItems.NAMEK_LAMP_GLAND.get());
        for (var egg : java.util.List.of(ModItems.NAMEK_NAUTILUS_SPAWN_EGG, ModItems.NAMEK_JELLYFISH_SPAWN_EGG)) {
            withExistingParent(egg.getId().getPath(), mcLoc("item/template_spawn_egg"));
        }
        basicItem(ModItems.ARMED_ARMOR_STAND.get()); // la pinza gigante lleva modelo a mano (3D en la mano)
        basicItem(ModItems.DINOSAUR_MEAT.get());
        basicItem(ModItems.COOKED_DINOSAUR_MEAT.get());
        basicItem(ModItems.NAMEK_HIDE.get());
        basicItem(ModItems.LARGE_BONE.get());
        withExistingParent(ModItems.NAMEK_SAUROPOD_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.TREX_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.NAMEK_FROG_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        basicItem(ModItems.NAMEK_FROG_LEGS.get());
        basicItem(ModItems.COOKED_NAMEK_FROG_LEGS.get());
        basicItem(ModItems.JUMPING_GLAND.get());
        withExistingParent(ModItems.NAMEK_FISH_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        basicItem(ModItems.NAMEK_MANTA_EGG.get());
        basicItem(ModItems.NAMEK_MANTA_SCALE.get());
        basicItem(ModItems.NAMEK_MANTA_SADDLEBAGS.get());
        withExistingParent(ModItems.NAMEK_MANTA_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        basicItem(ModItems.NAMEK_FISH.get());
        basicItem(ModItems.COOKED_NAMEK_FISH.get());
        basicItem(ModItems.NAMEK_FISH_LIVER.get());
        basicItem(ModItems.NAMEK_LIVER_STEW.get());
        basicItem(ModItems.AJISA_SIGN.get());
        basicItem(ModItems.AJISA_HANGING_SIGN.get());
        basicItem(ModItems.AJISA_BOAT.get());
        basicItem(ModItems.AJISA_CHEST_BOAT.get());
        basicItem(ModItems.MIRE_SIGN.get());
        basicItem(ModItems.MIRE_HANGING_SIGN.get());
        basicItem(ModItems.MIRE_BOAT.get());
        basicItem(ModItems.MIRE_CHEST_BOAT.get());
        basicItem(ModItems.NAMEK_SWIM_BLADDER.get());
        basicItem(ModItems.NAMEK_TADPOLE_BUCKET.get());
        basicItem(ModItems.NAMEK_FISH_BUCKET.get());
        basicItem(ModItems.NAMEK_FROGSPAWN.get());
        withExistingParent(ModItems.NAMEK_CRAB_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        basicItem(ModItems.NAMEKIAN_HERB_SEEDS.get());
        basicItem(ModItems.HEALING_WATER_BOTTLE.get());
        basicItem(ModItems.TURTLE_MILK.get());
        basicItem(ModItems.PRIDE_FLASK.get());
        basicItem(ModItems.DIVINE_DELICACY.get());
        basicItem(ModItems.KAIO_NOTE.get());
        basicItem(ModItems.HEALING_WATER_BUCKET.get());
        basicItem(ModItems.HFIL_BOILING_WATER_BUCKET.get());
        basicItem(ModItems.RAW_KATCHIN.get());
        basicItem(ModItems.DIRTY_RAW_KATCHIN.get());
        basicItem(ModItems.KATCHIN_INGOT.get());
        basicItem(ModItems.KATCHIN_THREAD.get());
        basicItem(ModItems.KATCHIN_CLOTH.get());
        basicItem(ModItems.KATCHIN_DUST.get());
        basicItem(ModItems.ENERGY_CRYSTAL_DUST.get());
        ModItems.INFUSED_KATCHIN_INGOTS.values().forEach(i -> basicItem(i.get()));
        // Lentes de cristal de Namek (0.7.2): en blanco y una por tipo de ki.
        basicItem(ModItems.NAMEK_LENS_BLANK.get());
        ModItems.NAMEK_LENSES.values().forEach(i -> basicItem(i.get()));
        ModItems.INFUSED_KATCHIN_THREADS.values().forEach(i -> basicItem(i.get()));
        ModItems.INFUSED_KATCHIN_CLOTHS.values().forEach(i -> basicItem(i.get()));
        // armaduras de Zenkai: icono de tools/gen_armaduras.py (textures/item/<set>_<pieza>.png)
        ModItems.DB_ARMOR.values().forEach(m -> m.values().forEach(i -> basicItem(i.get())));
        // pecheras con estilos (ejército de Freezer): un modelo por estilo y un override en el del ítem
        for (var set : com.hmc.zenkai.feature.armor.ArmorSets.ALL) {
            var styles = com.hmc.zenkai.feature.armor.ArmorSets.chestStyles(set.id());
            for (int i = 1; i < styles.size(); i++) {
                String chest = set.id().getPath() + "_chestplate";
                var styled = withExistingParent(chest + "_" + styles.get(i), mcLoc("item/generated"))
                        .texture("layer0", tex("item/" + chest + "_" + styles.get(i)));
                getBuilder(chest).override().predicate(modLoc("armor_style"), i).model(styled).end();
            }
        }
        // armor_pattern: modelo A MANO (models/item/armor_pattern.json) con un icono por set; no generarlo aquí.
        basicItem(ModItems.RESET_TEMPLATE.get());
        basicItem(ModItems.COPY_TEMPLATE.get());
        basicItem(ModItems.TRANSFER_TEMPLATE.get());
        basicItem(ModItems.AUGMENT_TEMPLATE.get());
        basicItem(ModItems.STRENGTH_BLOOD.get());
        basicItem(ModItems.DEXTERITY_BLOOD.get());
        basicItem(ModItems.SPIRIT_BLOOD.get());
        basicItem(ModItems.CONSTITUTION_BLOOD.get());
        basicItem(ModItems.WILLPOWER_BLOOD.get());

        // El item de la puerta es una textura plana propia, no el modelo de bloque.
        basicItem(ModBlocks.AJISA_DOOR.get().asItem());

        withExistingParent("ajisa_fence", mcLoc("block/fence_inventory"))
                .texture("texture", tex("block/ajisa_planks"));
        withExistingParent("ajisa_button", mcLoc("block/button_inventory"))
                .texture("texture", tex("block/ajisa_planks"));
        withExistingParent("ajisa_log", modLoc("block/ajisa_log"));
        withExistingParent("stripped_ajisa_log", modLoc("block/stripped_ajisa_log"));
        withExistingParent("ajisa_wood", modLoc("block/ajisa_wood"));
        withExistingParent("stripped_ajisa_wood", modLoc("block/stripped_ajisa_wood"));
        withExistingParent("ajisa_stairs", modLoc("block/ajisa_stairs"));
        withExistingParent("ajisa_slab", modLoc("block/ajisa_slab"));
        withExistingParent("ajisa_fence_gate", modLoc("block/ajisa_fence_gate"));
        withExistingParent("ajisa_trapdoor", modLoc("block/ajisa_trapdoor_bottom"));
        withExistingParent("ajisa_pressure_plate", modLoc("block/ajisa_pressure_plate"));
        // El item de la puerta es una textura plana propia, no el modelo de bloque.
        basicItem(ModBlocks.MIRE_DOOR.get().asItem());

        withExistingParent("mire_fence", mcLoc("block/fence_inventory"))
                .texture("texture", tex("block/mire_planks"));
        withExistingParent("mire_button", mcLoc("block/button_inventory"))
                .texture("texture", tex("block/mire_planks"));
        withExistingParent("mire_log", modLoc("block/mire_log"));
        withExistingParent("stripped_mire_log", modLoc("block/stripped_mire_log"));
        withExistingParent("mire_wood", modLoc("block/mire_wood"));
        withExistingParent("stripped_mire_wood", modLoc("block/stripped_mire_wood"));
        withExistingParent("mire_stairs", modLoc("block/mire_stairs"));
        withExistingParent("mire_slab", modLoc("block/mire_slab"));
        withExistingParent("mire_fence_gate", modLoc("block/mire_fence_gate"));
        withExistingParent("mire_trapdoor", modLoc("block/mire_trapdoor_bottom"));
        withExistingParent("mire_pressure_plate", modLoc("block/mire_pressure_plate"));
        withExistingParent("energy_generator", modLoc("block/energy_generator"));
        withExistingParent("piece_connector", modLoc("block/piece_connector"));
        withExistingParent("gravity_chamber", modLoc("block/gravity_chamber"));
        basicItem(ModItems.GRAVITY_UPGRADE_COPPER.get());
        basicItem(ModItems.GRAVITY_UPGRADE_IRON.get());
        basicItem(ModItems.GRAVITY_UPGRADE_ENERGY_CRYSTAL.get());
        basicItem(ModItems.GRAVITY_UPGRADE_DIAMOND.get());
        basicItem(ModItems.GRAVITY_UPGRADE_KATCHIN.get());
        basicItem(ModItems.GRAVITY_UPGRADE_NETHERITE.get());

        withExistingParent(ModItems.NAMEKIAN_SPAWN_EGG.getId().getPath(),mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.WARRIOR_SPAWN_EGG.getId().getPath(),mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.YEMMA_SPAWN_EGG.getId().getPath(),mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.GURU_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.SAIBAMAN_SPAWN_EGG.getId().getPath(),mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.RED_OGRE_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.BLUE_OGRE_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.ANGEL_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.SHENLONG_SPAWN_EGG.getId().getPath(),mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.ISAAC_SPAWN_EGG.getId().getPath(),mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.KAMI_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.KORIN_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.TORIBOT_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.BILLS_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.POPO_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.ROSHI_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.GOKU_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.VEGETA_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.FREEZER_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.CELL_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.PICCOLO_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.BABIDI_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.ZARBON_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.DODORIA_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.CUI_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.FRIEZA_SOLDIER_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.FRIEZA_SCOUT_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.GULDO_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.RECOOME_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.BURTER_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.JEICE_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.GINYU_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.NAIL_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.WHIS_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));
        withExistingParent(ModItems.URANAI_BABA_SPAWN_EGG.getId().getPath(), mcLoc("item/template_spawn_egg"));

        basicItem(ModItems.NAMEK_CRYSTAL.get());
        basicItem(ModItems.ENERGY_CRYSTAL.get());
        basicItem(ModItems.SACRED_STONE.get());

        // Escaleras y losas heredan del modelo de bloque; los muros necesitan el modelo
        // "inventory" de vainilla, porque el de bloque son piezas sueltas sin forma completa.
        withExistingParent("sacred_stone_stairs", modLoc("block/sacred_stone_stairs"));
        withExistingParent("sacred_stone_slab", modLoc("block/sacred_stone_slab"));
        withExistingParent("polished_sacred_stone_stairs", modLoc("block/polished_sacred_stone_stairs"));
        withExistingParent("polished_sacred_stone_slab", modLoc("block/polished_sacred_stone_slab"));
        withExistingParent("sacred_stone_brick_stairs", modLoc("block/sacred_stone_brick_stairs"));
        withExistingParent("sacred_stone_brick_slab", modLoc("block/sacred_stone_brick_slab"));
        withExistingParent("cut_katchin_stairs", modLoc("block/cut_katchin_stairs"));
        withExistingParent("cut_katchin_slab", modLoc("block/cut_katchin_slab"));
        withExistingParent("cut_katchin_wall", mcLoc("block/wall_inventory"))
                .texture("wall", tex("block/cut_katchin"));
        withExistingParent("katchin_pillar", modLoc("block/katchin_pillar"));

        withExistingParent("sacred_stone_wall", mcLoc("block/wall_inventory"))
                .texture("wall", tex("block/sacred_stone_block"));
        withExistingParent("polished_sacred_stone_wall", mcLoc("block/wall_inventory"))
                .texture("wall", tex("block/polished_sacred_stone"));
        withExistingParent("sacred_stone_brick_wall", mcLoc("block/wall_inventory"))
                .texture("wall", tex("block/sacred_stone_bricks"));
        for (var v : com.hmc.zenkai.registry.VanillaColoredVariants.ALL) {
            String stairs = v.stairs().getId().getPath();
            String slab = v.slab().getId().getPath();
            withExistingParent(stairs, modLoc("block/" + stairs));
            withExistingParent(slab,   modLoc("block/" + slab));
        }
        for (var fam : ModBlocks.buildingFamilies()) {
            // Ids reales de cada pieza: en los ladrillos no son <familia>_stairs sino
            // <..>_brick_stairs (singular, como en vanilla).
            String stairs = fam.stairs().getId().getPath();
            String slab = fam.slab().getId().getPath();
            String wall = fam.wall().getId().getPath();
            withExistingParent(stairs, modLoc("block/" + stairs));
            withExistingParent(slab,   modLoc("block/" + slab));
            // El muro no tiene modelo de inventario propio: se monta con la textura base.
            withExistingParent(wall, mcLoc("block/wall_inventory"))
                    .texture("wall", tex("block/" + fam.name()));
        }
        registerRaceSkinModels();
    }

    private void trimmedArmorItem(DeferredItem<ArmorItem> itemDeferredItem) {
        final String MOD_ID = Zenkai.MOD_ID; // Change this to your mod id

        ArmorItem armorItem = itemDeferredItem.get();
        trimMaterials.forEach((trimMaterial, value) -> {
            float trimValue = value;

            String armorType = switch (armorItem.getEquipmentSlot()) {
                case HEAD -> "helmet";
                case CHEST -> "chestplate";
                case LEGS -> "leggings";
                case FEET -> "boots";
                default -> "";
            };

            String armorItemPath = armorItem.toString();
            String trimPath = "trims/items/" + armorType + "_trim_" + trimMaterial.location().getPath();
            String currentTrimName = armorItemPath + "_" + trimMaterial.location().getPath() + "_trim";
            ResourceLocation armorItemResLoc = ResourceLocation.parse(armorItemPath);
            ResourceLocation trimResLoc = ResourceLocation.parse(trimPath); // minecraft namespace
            ResourceLocation trimNameResLoc = ResourceLocation.parse(currentTrimName);
            existingFileHelper.trackGenerated(trimResLoc, PackType.CLIENT_RESOURCES, ".png", "textures");

            getBuilder(currentTrimName)
                    .parent(new ModelFile.UncheckedModelFile("item/generated"))
                    .texture("layer0", armorItemResLoc.getNamespace() + ":" + com.hmc.zenkai.util.AssetPaths.item(armorItemResLoc.getPath()))
                    .texture("layer1", trimResLoc);

            this.withExistingParent(itemDeferredItem.getId().getPath(),
                            mcLoc("item/generated"))
                    .override()
                    .model(new ModelFile.UncheckedModelFile(trimNameResLoc.getNamespace() + ":item/" + trimNameResLoc.getPath()))
                    .predicate(mcLoc("trim_type"), trimValue).end()
                    .texture("layer0",
                            ResourceLocation.fromNamespaceAndPath(MOD_ID,
                                    com.hmc.zenkai.util.AssetPaths.item(itemDeferredItem.getId().getPath())));
        });
    }

    private void handheldItem(DeferredItem<?> item) {
        withExistingParent(item.getId().getPath(),
                ResourceLocation.parse("item/handheld")).texture("layer0",
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, com.hmc.zenkai.util.AssetPaths.item(item.getId().getPath())));
    }

    private static final LinkedHashMap<ResourceKey<TrimMaterial>, Float> trimMaterials = new LinkedHashMap<>();
    static {
        trimMaterials.put(TrimMaterials.QUARTZ, 0.1F);
        trimMaterials.put(TrimMaterials.IRON, 0.2F);
        trimMaterials.put(TrimMaterials.NETHERITE, 0.3F);
        trimMaterials.put(TrimMaterials.REDSTONE, 0.4F);
        trimMaterials.put(TrimMaterials.COPPER, 0.5F);
        trimMaterials.put(TrimMaterials.GOLD, 0.6F);
        trimMaterials.put(TrimMaterials.EMERALD, 0.7F);
        trimMaterials.put(TrimMaterials.DIAMOND, 0.8F);
        trimMaterials.put(TrimMaterials.LAPIS, 0.9F);
        trimMaterials.put(TrimMaterials.AMETHYST, 1.0F);
    }

    /**
     * Modelos de inventario de los geo items (skins de raza, pelo, guadaña de ki).
     * GeckoLib los dibuja puestos en el jugador, pero en el inventario Minecraft sigue
     * pidiendo un modelo de item normal; sin él salen como cubo morado y llenan el log de
     * "Unable to load model".
     * Las tres razas comparten cuatro siluetas genéricas: en el inventario estas piezas son
     * un marcador de posición, no un objeto que el jugador vaya a comparar entre sí. Las
     * variantes _colorable y _female tampoco se distinguen ahí, porque lo que cambian es el
     * tinte y el modelo geo en el mundo.
     */
    private void registerRaceSkinModels() {
        flatGroup("race_helmet",
                "human_race_helmet", "human_race_helmet_colorable",
                "human_race_helmet_female", "human_race_helmet_colorable_female",
                "namekian_race_helmet", "namekian_race_helmet_colorable",
                "arcosian_race_helmet");

        flatGroup("race_chestplate",
                "human_race_chestplate", "human_race_chestplate_colorable",
                "human_race_chestplate_female", "human_race_chestplate_colorable_female",
                "namekian_race_chestplate", "namekian_race_chestplate_colorable",
                "arcosian_race_chestplate");

        flatGroup("race_leggings",
                "human_race_leggings", "human_race_leggings_colorable",
                "human_race_leggings_female", "human_race_leggings_colorable_female",
                "namekian_race_leggings", "namekian_race_leggings_colorable",
                "arcosian_race_leggings");

        flatGroup("race_boots",
                "human_race_boots", "human_race_boots_colorable",
                "human_race_boots_female", "human_race_boots_colorable_female",
                "namekian_race_boots", "namekian_race_boots_colorable",
                "arcosian_race_boots");

        // Formas arcosianas, Majin, Namek naranja y Oozaru / Súper Oozaru: mismas siluetas genéricas que arriba.
        String[] slots = {"helmet", "chestplate", "leggings", "boots"};
        String[] arcosianForms = {"second", "third", "final", "fifth", "golden", "black",
                "golden_fifth", "black_fifth"};
        for (String slot : slots) {
            String tex = "race_" + slot;
            for (String form : arcosianForms) {
                flatGroup(tex, "arcosian_" + form + "_form_" + slot);
            }
            flatGroup(tex, "majin_race_" + slot, "majin_race_" + slot + "_female",
                    "namek_orange_" + slot, "oozaru_" + slot, "super_oozaru_" + slot);
        }

        // Las colas van en el slot de pechera: reutilizan su silueta.
        flatGroup("race_chestplate", "tail_loose");

        // Pelo genérico: un solo ítem, con la silueta de casco.
        flatGroup("race_helmet", "hair");
    }

    private void flatGroup(String texture, String... names) {
        ResourceLocation tex = tex("item/" + texture);
        for (String name : names) {
            withExistingParent(name, mcLoc("item/generated")).texture("layer0", tex);
        }
    }
}