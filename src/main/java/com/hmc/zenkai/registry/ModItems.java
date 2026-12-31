package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.item.*;
import com.hmc.zenkai.feature.race.layer.GeoLayerArmorItem;
import com.hmc.zenkai.feature.skills.SkillEffects;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.DeferredSpawnEggItem;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Zenkai.MOD_ID);

    /** Senzu: de 16 en 16 desde el 2026-11-26 (antes 64), para que la bolsa de senzu tenga sentido (hasta 64 dentro). */
    public static final DeferredItem<Item> SENZU_BEAN = ITEMS.registerItem("senzu_bean",
            SenzuBean::new,
            new SenzuBean.Properties().stacksTo(16));

    /** Bolsa de senzu (2026-11-26): guarda hasta 64 senzu como un bundle; clic derecho come una. Ver SenzuBagItem. */
    public static final DeferredItem<Item> SENZU_BAG = ITEMS.registerItem("senzu_bag",
            com.hmc.zenkai.content.item.SenzuBagItem::new,
            new Item.Properties().stacksTo(1));

    /** Leche de la Tortuga (Roshi, una al día): quita la fatiga de entrenar y no deja que vuelva durante un rato. */
    public static final DeferredItem<Item> TURTLE_MILK = ITEMS.registerItem("turtle_milk",
            props -> new com.hmc.zenkai.content.item.MasterDrinkItem(props, sp -> {
                var training = sp.getData(ZenkaiDataAttachments.TRAINING.get());
                for (var cat : com.hmc.zenkai.feature.training.TrainingCategory.values()) training.setFatigue(cat, 0);
                sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(ModEffects.TURTLE_REST,
                        com.hmc.zenkai.content.effect.TurtleRestEffect.DURATION_TICKS));
            }), new Item.Properties().stacksTo(16));

    /** Frasco de Orgullo (Vegeta, uno al día): más daño a cambio de no curarse. */
    public static final DeferredItem<Item> PRIDE_FLASK = ITEMS.registerItem("pride_flask",
            props -> new com.hmc.zenkai.content.item.MasterDrinkItem(props, sp -> sp.addEffect(
                    com.hmc.zenkai.content.effect.SaiyanPrideEffect.instance())), new Item.Properties().stacksTo(16));

    /** Tarta de Fresas con Helado (receta de Tori-Bot): trae a Whis y a Bills un rato. */
    public static final DeferredItem<Item> DIVINE_DELICACY = ITEMS.registerItem("divine_delicacy",
            com.hmc.zenkai.content.item.DivineDelicacyItem::new, new Item.Properties().stacksTo(16).rarity(net.minecraft.world.item.Rarity.RARE));

    /** Nota de Kaio-sama con la estructura que le pediste (componente KAIO_NOTE). */
    public static final DeferredItem<Item> KAIO_NOTE = ITEMS.registerItem("kaio_note",
            com.hmc.zenkai.content.item.KaioNoteItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<Item> DRAGON_BALL_RADAR = ITEMS.registerItem("dragon_ball_radar",
            DragonRadarItem::new,
            new Item.Properties()
                    .stacksTo(1)
                    .rarity(Rarity.UNCOMMON));

    public static final DeferredItem<Item> ALL_DRAGON_BALLS_ITEM = ITEMS.registerItem("all_dragon_balls",
            props -> new BlockItem(ModBlocks.ALL_DRAGON_BALLS.get(), props),
            new Item.Properties().stacksTo(1));

    public static final DeferredItem<Item> NAMEK_ALL_DRAGON_BALLS_ITEM = ITEMS.registerItem("namek_all_dragon_balls",
            props -> new BlockItem(ModBlocks.NAMEK_ALL_DRAGON_BALLS.get(), props),
            new Item.Properties().stacksTo(1));

    /** Caramelo del Rayo de caramelo del Majin (ver MajinCandyItem). */
    public static final DeferredItem<Item> MAJIN_CANDY = ITEMS.registerItem("majin_candy",
            com.hmc.zenkai.content.item.MajinCandyItem::new, new Item.Properties().stacksTo(16)
                    .food(new net.minecraft.world.food.FoodProperties.Builder()
                            .nutrition(4).saturationModifier(0.3f).alwaysEdible().fast().build()));

    /** Lo que deja una presa de al menos la mitad del PL del Majin: la misma masa que el caramelo, más comida. */
    public static final DeferredItem<Item> MAJIN_CHOCOLATE = ITEMS.registerItem("majin_chocolate",
            com.hmc.zenkai.content.item.MajinCandyItem::new, new Item.Properties().stacksTo(16)
                    .food(new net.minecraft.world.food.FoodProperties.Builder()
                            .nutrition(8).saturationModifier(0.6f).alwaysEdible().fast().build()));

    /** Tijeras: abren solo la pestaña Pelo de la apariencia (ScissorsItem). */
    public static final DeferredItem<Item> SCISSORS = ITEMS.registerItem("scissors",
            com.hmc.zenkai.content.item.ScissorsItem::new, new Item.Properties().stacksTo(1));

    /**
     * Alma: la sueltan los ogros del HFIL (25 % por tabla de botín, con Looting) y Uranai Baba cobra
     * {@code permadeath.visit_soul_cost} por cada visita a la Tierra. Textura animada 16x16 (tools/gen_soul_item.py).
     */
    public static final DeferredItem<Item> SOUL = ITEMS.registerItem("soul",
            Item::new, new Item.Properties().rarity(Rarity.UNCOMMON));

    public static final DeferredItem<Item> BASIC_CIRCUIT =ITEMS.registerItem("basic_circuit",
            Item::new, new Item.Properties());

    public static final DeferredItem<Item> ADVANCED_CIRCUIT = ITEMS.registerItem("advanced_circuit",
            Item::new, new Item.Properties());

    public static final DeferredItem<Item> ELITE_CIRCUIT = ITEMS.registerItem("elite_circuit",
            Item::new, new Item.Properties());

    public static final DeferredItem<Item> SCOUTER_RADAR_UPGRADE = ITEMS.registerItem("scouter_radar_upgrade",
            Item::new, new Item.Properties());

    public static final DeferredItem<Item> SPACE_POD_ITEM = ITEMS.registerItem("space_pod_item",
            SpacePodItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<Item> CAPSULE_SHIP = ITEMS.registerItem("capsule_ship",
            com.hmc.zenkai.content.item.CapsuleShipItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<Item> KINTOUN_ITEM = ITEMS.registerItem("kintoun_item",
            KintounItem::new, new Item.Properties().stacksTo(1));

    public static final DeferredItem<Item> SHADOW_KINTOUN_ITEM = ITEMS.registerItem("kintoun_shadow_item",
            ShadowKintounItem::new, new Item.Properties().stacksTo(1));

    /** Mineral en bruto. Solo la fundición lo convierte en lingote. */
    public static final DeferredItem<Item> RAW_KATCHIN = ITEMS.registerItem("raw_katchin",
            Item::new, new Item.Properties());

    /** Intermedio de la cadena de Mekanism: mena machacada, todavía con roca pegada.
     *  NO es polvo de katchin — el metal no se pulveriza; lo que se rompe es la piedra que
     *  lo envuelve, igual que la escoria antigua en la cadena de netherita. */
    public static final DeferredItem<Item> DIRTY_RAW_KATCHIN = ITEMS.registerItem("dirty_raw_katchin",
            Item::new, new Item.Properties());

    // ── Mejoras de máquina y batería (0.7.0, Fase 2b) ────────────────────────
    // La tolerancia a Ki Normal (id «base») viene de serie en las máquinas: solo hay mejora para los otros tres tipos.
    // Desde el 2026-11-23 van en UNA sola ranura y cada nivel absorbe a los de debajo (KiContainmentChamberBlockEntity.tolerates).
    public static final DeferredItem<Item> KI_TOLERANCE_SUPER = ITEMS.registerItem("ki_tolerance_super",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> KI_TOLERANCE_DIVINE = ITEMS.registerItem("ki_tolerance_divine",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> KI_TOLERANCE_LEGENDARY = ITEMS.registerItem("ki_tolerance_legendary",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.RARE));
    public static final DeferredItem<Item> MACHINE_SPEED_UPGRADE = ITEMS.registerItem("machine_speed_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(16));
    public static final DeferredItem<Item> MACHINE_STORAGE_UPGRADE = ITEMS.registerItem("machine_storage_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(16));
    /** Eficiencia de fluido (2026-11-24): recorta el fluido de Ki que gasta la máquina (turbo, infusión, imbuido). */
    public static final DeferredItem<Item> MACHINE_EFFICIENCY_UPGRADE = ITEMS.registerItem("machine_efficiency_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    // Módulo de torreta y sus mejoras (0.7.2): el Módulo abre la segunda pantalla; el tope de cada pila es su máximo.
    public static final DeferredItem<Item> TURRET_MODULE = ITEMS.registerItem("turret_module",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_RANGE_UPGRADE = ITEMS.registerItem("turret_range_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(2).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_COLLECTOR_UPGRADE = ITEMS.registerItem("turret_collector_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_STORAGE_UPGRADE = ITEMS.registerItem("turret_storage_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(2).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_CRIT_UPGRADE = ITEMS.registerItem("turret_crit_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(4).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_LOOTING_UPGRADE = ITEMS.registerItem("turret_looting_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(3).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_LENS_EFFECT_UPGRADE = ITEMS.registerItem("turret_lens_effect_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> TURRET_MULTISHOT_UPGRADE = ITEMS.registerItem("turret_multishot_upgrade",
            com.hmc.zenkai.content.item.MachineUpgradeItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> ENERGY_BATTERY = ITEMS.registerItem("energy_battery",
            com.hmc.zenkai.content.item.EnergyBatteryItem::new, new Item.Properties());
    // Mejoras de la cámara de gravedad (Fase 3): fijan la g máxima de la consola.
    public static final DeferredItem<Item> GRAVITY_UPGRADE_COPPER = ITEMS.registerItem("gravity_upgrade_copper",
            p -> new com.hmc.zenkai.content.item.GravityUpgradeItem(10, p), new Item.Properties());
    public static final DeferredItem<Item> GRAVITY_UPGRADE_IRON = ITEMS.registerItem("gravity_upgrade_iron",
            p -> new com.hmc.zenkai.content.item.GravityUpgradeItem(25, p), new Item.Properties());
    public static final DeferredItem<Item> GRAVITY_UPGRADE_ENERGY_CRYSTAL = ITEMS.registerItem("gravity_upgrade_energy_crystal",
            p -> new com.hmc.zenkai.content.item.GravityUpgradeItem(50, p), new Item.Properties().rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> GRAVITY_UPGRADE_DIAMOND = ITEMS.registerItem("gravity_upgrade_diamond",
            p -> new com.hmc.zenkai.content.item.GravityUpgradeItem(100, p), new Item.Properties().rarity(Rarity.UNCOMMON));
    public static final DeferredItem<Item> GRAVITY_UPGRADE_KATCHIN = ITEMS.registerItem("gravity_upgrade_katchin",
            p -> new com.hmc.zenkai.content.item.GravityUpgradeItem(250, p), new Item.Properties().rarity(Rarity.RARE));
    public static final DeferredItem<Item> GRAVITY_UPGRADE_NETHERITE = ITEMS.registerItem("gravity_upgrade_netherite",
            p -> new com.hmc.zenkai.content.item.GravityUpgradeItem(500, p), new Item.Properties().rarity(Rarity.EPIC).fireResistant());
    /** Muñeco de entrenamiento colocable (receta vanilla: heno sobre armor stand). */
    public static final DeferredItem<Item> TRAINING_DUMMY = ITEMS.registerItem("training_dummy",
            com.hmc.zenkai.content.item.TrainingDummyItem::new, new Item.Properties());

    /**
     * Soporte para armaduras con brazos (receta: soporte + 2 palos). Es el ítem de vainilla con {@code ShowArms} puesto en
     * sus datos de entidad; al romper el soporte lo devuelve {@code ArmorStandArmsDropMixin}.
     */
    public static final DeferredItem<Item> ARMED_ARMOR_STAND = ITEMS.registerItem("armed_armor_stand",
            p -> new net.minecraft.world.item.ArmorStandItem(p), armedStandProperties());

    private static Item.Properties armedStandProperties() {
        net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("id", "minecraft:armor_stand");
        tag.putBoolean("ShowArms", true);
        return new Item.Properties().stacksTo(16).component(net.minecraft.core.component.DataComponents.ENTITY_DATA,
                net.minecraft.world.item.component.CustomData.of(tag));
    }

    /** Dron de entrenamiento (Fase 4): va en la consola de la cámara de gravedad; 10 usos. */
    public static final DeferredItem<Item> TRAINING_DRONE = ITEMS.registerItem("training_drone",
            com.hmc.zenkai.content.item.TrainingDroneItem::new, new Item.Properties().rarity(Rarity.UNCOMMON));

    /**
     * Cápsulas Hoi-Poi (Fase 6), una por rango. Las ids siguen el patrón {@code capsule_<metal>}: CapsuleItemIds reconoce
     * una cápsula escrita en un NBT por ese prefijo (cápsulas dentro de cápsulas), así que no se renombran.
     */
    public static final DeferredItem<Item> CAPSULE_COPPER = capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier.COPPER, Rarity.COMMON);
    public static final DeferredItem<Item> CAPSULE_IRON = capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier.IRON, Rarity.COMMON);
    public static final DeferredItem<Item> CAPSULE_GOLD = capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier.GOLD, Rarity.UNCOMMON);
    public static final DeferredItem<Item> CAPSULE_DIAMOND = capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier.DIAMOND, Rarity.UNCOMMON);
    public static final DeferredItem<Item> CAPSULE_KATCHIN = capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier.KATCHIN, Rarity.RARE);
    public static final DeferredItem<Item> CAPSULE_NETHERITE = capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier.NETHERITE, Rarity.EPIC);

    /** Control remoto de cápsulas (pedido 2026-11-25): vincula hasta 8 cápsulas colocadas y las abre o recoge a distancia. */
    /** Cápsula-baúl (0.7.2): guarda un contenedor entero con su contenido. Id con prefijo capsule_: CapsuleItemIds la
     *  reconoce, así ninguna cápsula (Hoi-Poi o baúl) captura un contenedor que lleve una dentro. */
    public static final DeferredItem<Item> CAPSULE_CHEST = ITEMS.registerItem("capsule_chest",
            com.hmc.zenkai.content.item.CapsuleChestItem::new, new Item.Properties().rarity(Rarity.UNCOMMON));

    public static final DeferredItem<Item> CAPSULE_REMOTE = ITEMS.registerItem("capsule_remote",
            com.hmc.zenkai.content.item.CapsuleRemoteItem::new, new Item.Properties().rarity(Rarity.UNCOMMON));

    private static DeferredItem<Item> capsuleItem(com.hmc.zenkai.feature.capsule.CapsuleTier tier, Rarity rarity) {
        Item.Properties props = new Item.Properties().rarity(rarity);
        if (tier == com.hmc.zenkai.feature.capsule.CapsuleTier.NETHERITE) props.fireResistant();
        return ITEMS.registerItem("capsule_" + tier.id(), p -> new com.hmc.zenkai.content.item.CapsuleItem(tier, p), props);
    }

    /** Ítem de cada rango (para el pick-block del bloque colocado y las recetas). */
    public static Item capsule(com.hmc.zenkai.feature.capsule.CapsuleTier tier) {
        return switch (tier) {
            case COPPER -> CAPSULE_COPPER.get();
            case IRON -> CAPSULE_IRON.get();
            case GOLD -> CAPSULE_GOLD.get();
            case DIAMOND -> CAPSULE_DIAMOND.get();
            case KATCHIN -> CAPSULE_KATCHIN.get();
            case NETHERITE -> CAPSULE_NETHERITE.get();
        };
    }

    /** Llave: pantalla de caras en cruz y desmontar (WrenchItem). En el tag c:tools/wrench. */
    public static final DeferredItem<Item> WRENCH = ITEMS.registerItem("wrench",
            com.hmc.zenkai.content.item.WrenchItem::new, new Item.Properties());

    /** El metal más duro del Universo 7. No es un tier de herramienta: es material
     *  estructural y de equipo. Ver PowerMining para por qué no se pica con un pico. */
    public static final DeferredItem<Item> KATCHIN_INGOT = ITEMS.registerItem("katchin_ingot",
            Item::new, new Item.Properties().rarity(Rarity.RARE));
    /**
     * Hilo y tela de katchin (Fase 5a de la 0.7.0): el katchin es el material ÚNICO de fabricación de armaduras (modelo de
     * DMZ, §3.4); el lingote sirve para lo metálico y el hilo/tela para la ropa. Mesa de crafteo: 1 lingote → 4 hilos y
     * 4 hilos en 2×2 → 1 tela (decisión 2026-11-22).
     */
    public static final DeferredItem<Item> KATCHIN_THREAD = ITEMS.registerItem("katchin_thread",
            Item::new, new Item.Properties().rarity(Rarity.RARE));
    public static final DeferredItem<Item> KATCHIN_CLOTH = ITEMS.registerItem("katchin_cloth",
            Item::new, new Item.Properties().rarity(Rarity.RARE));

    /**
     * Katchin infundido como ítems propios (rework del 2026-11-23): 4 niveles × lingote, hilo y tela; el bloque de cada
     * nivel está en ModBlocks. Ids con el prefijo del FLUIDO del nivel (ki_base/ki_super/ki_divine/ki_legendary, decisión
     * del usuario): «Ki Base» se llama «Ki Normal» solo en la traducción. Agrupados por forma para el orden del creativo.
     */
    public static final java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>> INFUSED_KATCHIN_INGOTS =
            infusedKatchin(InfusedKatchinItem.Form.INGOT, "ingot");
    public static final java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>> INFUSED_KATCHIN_THREADS =
            infusedKatchin(InfusedKatchinItem.Form.THREAD, "thread");
    public static final java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>> INFUSED_KATCHIN_CLOTHS =
            infusedKatchin(InfusedKatchinItem.Form.CLOTH, "cloth");

    /**
     * Lente de cristal de Namek (0.7.2, tanda de base y supervivencia): la lente en blanco sale de la mesa y la infusora
     * da una por tipo de ki (ids con el prefijo del fluido, como el katchin infundido). El tipo es el tier de la máquina.
     */
    public static final DeferredItem<Item> NAMEK_LENS_BLANK = ITEMS.registerItem("namek_lens_blank",
            p -> new com.hmc.zenkai.content.item.NamekLensItem(null, p), new Item.Properties().rarity(Rarity.UNCOMMON));
    public static final java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>> NAMEK_LENSES =
            namekLenses();

    private static java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>> namekLenses() {
        var map = new java.util.EnumMap<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>>(
                com.hmc.zenkai.feature.kichamber.KiEnergyType.class);
        for (var t : com.hmc.zenkai.feature.kichamber.KiEnergyType.values()) {
            Rarity r = t.ordinal() >= com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE.ordinal() ? Rarity.EPIC : Rarity.RARE;
            // Id «namek_lens_<base|super|divine|legendary>»: el sufijo del fluido sin el prefijo «ki_».
            map.put(t, ITEMS.registerItem("namek_lens_" + t.fluidName().substring(3),
                    p -> new com.hmc.zenkai.content.item.NamekLensItem(t, p), new Item.Properties().rarity(r)));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    private static java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>> infusedKatchin(
            InfusedKatchinItem.Form form, String suffix) {
        var map = new java.util.EnumMap<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredItem<Item>>(
                com.hmc.zenkai.feature.kichamber.KiEnergyType.class);
        for (var t : com.hmc.zenkai.feature.kichamber.KiEnergyType.values()) {
            Rarity r = t.ordinal() >= com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE.ordinal() ? Rarity.EPIC : Rarity.RARE;
            map.put(t, ITEMS.registerItem(t.fluidName() + "_katchin_" + suffix,
                    p -> new InfusedKatchinItem(t, form, p), new Item.Properties().rarity(r)));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    // ── Armaduras de Dragon Ball (Fase 5b de la 0.7.0): solo de la máquina de fabricación ──
    /**
     * Piezas de cada set de {@link com.hmc.zenkai.feature.armor.ArmorSets#ALL}, id {@code <set>_<pieza>}. Se registran en bucle
     * desde los datos del set: un set nuevo solo añade su {@code Def} (más geo, textura, iconos, recetas y lang).
     */
    public static final java.util.Map<net.minecraft.resources.ResourceLocation,
            java.util.Map<ArmorItem.Type, DeferredItem<com.hmc.zenkai.content.item.ZenkaiArmorItem>>> DB_ARMOR = registerDbArmor();

    /** Pieza de un set (o null si el set no la tiene, p. ej. el casco de un set sin tocado). */
    public static @org.jetbrains.annotations.Nullable Item dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.Def set, ArmorItem.Type type) {
        var piezas = DB_ARMOR.get(set.id());
        var it = piezas == null ? null : piezas.get(type);
        return it == null ? null : it.get();
    }

    /**
     * El material se lee DENTRO del supplier del ítem, nunca al cargar la clase: ModArmorMaterials toca ModItems (ítem de
     * reparación) en su propio static, y leer aquí sus campos en ese momento los veía aún a null (ciclo de inicialización).
     * Las 12 piezas de la primera tanda salían con material nulo y el creativo reventaba en isRaceArmor (2026-11-22).
     */
    private static java.util.Map<net.minecraft.resources.ResourceLocation,
            java.util.Map<ArmorItem.Type, DeferredItem<com.hmc.zenkai.content.item.ZenkaiArmorItem>>> registerDbArmor() {
        var out = new java.util.LinkedHashMap<net.minecraft.resources.ResourceLocation,
                java.util.Map<ArmorItem.Type, DeferredItem<com.hmc.zenkai.content.item.ZenkaiArmorItem>>>();
        for (var set : com.hmc.zenkai.feature.armor.ArmorSets.ALL) {
            var piezas = new java.util.EnumMap<ArmorItem.Type, DeferredItem<com.hmc.zenkai.content.item.ZenkaiArmorItem>>(ArmorItem.Type.class);
            for (ArmorItem.Type type : set.piezas()) {
                piezas.put(type, ITEMS.register(set.id().getPath() + "_" + type.getName(), () ->
                        new com.hmc.zenkai.content.item.ZenkaiArmorItem(set.id(), ModArmorMaterials.materialFor(set), type,
                                new Item.Properties().durability(type.getDurability(ModArmorMaterials.durabilityFor(set)))
                                        .rarity(Rarity.UNCOMMON))));
            }
            out.put(set.id(), java.util.Collections.unmodifiableMap(piezas));
        }
        return java.util.Collections.unmodifiableMap(out);
    }

    /**
     * Patrón de armadura (Fase 5b): UN ítem; el set que diseña va en el componente {@code zenkai:armor_pattern}. Así un
     * addon o un datapack añade sets nuevos (recetas de fabricación + patrón en loot) sin registrar ítems. No se gasta
     * al fabricar (decisión 2026-11-22). Los tres básicos salen por receta (papel + tintes); los de personajes, de cofres.
     */
    public static final DeferredItem<Item> ARMOR_PATTERN = ITEMS.registerItem("armor_pattern",
            com.hmc.zenkai.content.item.ArmorPatternItem::new, new Item.Properties().stacksTo(1));
    /**
     * Plantillas de atributos (Fase 5c): reiniciar, copiar, transferir y aumentar lo imbuido de una pieza. Cuatro ítems
     * (no uno con componente como el patrón): cada uno tiene su arte, su receta y su entrada de loot. Ver AttributeTemplates.
     */
    public static final DeferredItem<Item> RESET_TEMPLATE = template("reset_template", com.hmc.zenkai.feature.armor.AttributeTemplates.Kind.RESET);
    public static final DeferredItem<Item> COPY_TEMPLATE = template("copy_template", com.hmc.zenkai.feature.armor.AttributeTemplates.Kind.COPY);
    public static final DeferredItem<Item> TRANSFER_TEMPLATE = template("transfer_template", com.hmc.zenkai.feature.armor.AttributeTemplates.Kind.TRANSFER);
    public static final DeferredItem<Item> AUGMENT_TEMPLATE = template("augment_template", com.hmc.zenkai.feature.armor.AttributeTemplates.Kind.AUGMENT);

    private static DeferredItem<Item> template(String id, com.hmc.zenkai.feature.armor.AttributeTemplates.Kind kind) {
        return ITEMS.registerItem(id, p -> new com.hmc.zenkai.content.item.AttributeTemplateItem(kind, p),
                new Item.Properties().rarity(Rarity.UNCOMMON));
    }

    /** Sangre por ATRIBUTO (Fase 5b, P2; 2026-11-22 el usuario pidió quitar el «por raza»: así un zombi puede soltar
     *  Sangre de Fuerza sin que suene raro). Cada una sube su atributo en la pestaña de atributos; la calidad (+1/+2/+5)
     *  va en el componente {@code zenkai:blood_quality}. Los ids viejos por raza (saiyan_blood…) se migran con
     *  {@link #registerLegacyAliases}: excepción aprobada por el usuario a la regla de no renombrar ids. */
    public static final DeferredItem<Item> STRENGTH_BLOOD = blood("strength_blood", com.hmc.zenkai.feature.ZenkaiAttributes.STRENGTH);
    public static final DeferredItem<Item> DEXTERITY_BLOOD = blood("dexterity_blood", com.hmc.zenkai.feature.ZenkaiAttributes.DEXTERITY);
    public static final DeferredItem<Item> SPIRIT_BLOOD = blood("spirit_blood", com.hmc.zenkai.feature.ZenkaiAttributes.SPIRIT);
    public static final DeferredItem<Item> CONSTITUTION_BLOOD = blood("constitution_blood", com.hmc.zenkai.feature.ZenkaiAttributes.CONSTITUTION);
    public static final DeferredItem<Item> WILLPOWER_BLOOD = blood("willpower_blood", com.hmc.zenkai.feature.ZenkaiAttributes.WILLPOWER);

    /** Ids viejos de las sangres (por raza, 0.7.0 de desarrollo) → los nuevos por atributo: las pilas guardadas en
     *  mundos y cofres cargan como la sangre nueva del mismo atributo. Se llama una vez al registrar. */
    public static void registerLegacyAliases() {
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "saiyan_blood"),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "strength_blood"));
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "human_blood"),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "dexterity_blood"));
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "namekian_blood"),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "spirit_blood"));
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "majin_blood"),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "constitution_blood"));
        ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "arcosian_blood"),
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "willpower_blood"));
        // La armadura Saiyan se retiró: es la del ejército de Freezer.
        for (String piece : new String[]{"_chestplate", "_leggings", "_boots"}) {
            ITEMS.addAlias(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "saiyan_armor" + piece),
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "frieza_force_armor" + piece));
        }
    }

    private static DeferredItem<Item> blood(String id, com.hmc.zenkai.feature.ZenkaiAttributes attr) {
        return ITEMS.registerItem(id, p -> new com.hmc.zenkai.content.item.BloodItem(attr, p), new Item.Properties());
    }

    // ── Recursos exclusivos de Namek ─────────────────────────────────────────
    public static final DeferredItem<Item> NAMEK_CRYSTAL = ITEMS.registerItem("namek_crystal",
            Item::new, new Item.Properties());

    public static final DeferredItem<Item> ENERGY_CRYSTAL = ITEMS.registerItem("energy_crystal",
            Item::new, new Item.Properties());

    /** Polvos del Triturador (Fase 5d): el de katchin se funde en lingote; ambos son ingrediente de recetas nuevas. */
    public static final DeferredItem<Item> KATCHIN_DUST = ITEMS.registerItem("katchin_dust",
            Item::new, new Item.Properties());
    public static final DeferredItem<Item> ENERGY_CRYSTAL_DUST = ITEMS.registerItem("energy_crystal_dust",
            Item::new, new Item.Properties());

    public static final DeferredItem<Item> SACRED_STONE = ITEMS.registerItem("sacred_stone",
            Item::new, new Item.Properties());

    /** Semilla. ItemNameBlockItem hace que el item se llame como él y coloque el cultivo. */
    public static final DeferredItem<Item> NAMEKIAN_HERB_SEEDS = ITEMS.registerItem("namekian_herb_seeds",
            props -> new ItemNameBlockItem(ModBlocks.NAMEKIAN_HERB_CROP.get(), props),
            new Item.Properties());

    /** Baya de Namek: comida y semilla del arbusto de baya (se planta con clic derecho en la tierra). */
    public static final DeferredItem<Item> NAMEK_BERRY = ITEMS.registerItem("namek_berry",
            props -> new ItemNameBlockItem(ModBlocks.NAMEK_BERRY_BUSH.get(), props),
            new Item.Properties().food(new FoodProperties.Builder().nutrition(2).saturationModifier(0.3f)
                    .effect(() -> new net.minecraft.world.effect.MobEffectInstance(ModEffects.HARVEST, 600, 0), 1.0f).build()));

    /** Lo que sueltan los cangrejos de cueva: carne (cocida rinde como un filete) y caparazón (4 = 1 bloque de nácar). */
    public static final DeferredItem<Item> NAMEK_CRAB_MEAT = ITEMS.registerItem("namek_crab_meat",
            Item::new, new Item.Properties().food(new FoodProperties.Builder().nutrition(3).saturationModifier(0.3f).build()));
    public static final DeferredItem<Item> COOKED_NAMEK_CRAB_MEAT = ITEMS.registerItem("cooked_namek_crab_meat",
            Item::new, new Item.Properties().food(new FoodProperties.Builder().nutrition(8).saturationModifier(0.8f).build()));
    public static final DeferredItem<Item> NAMEK_CRAB_SHELL = ITEMS.registerItem("namek_crab_shell",
            Item::new, new Item.Properties());

    /** Lo que suelta el saurópodo de Namek: carne, cuero (vale como cuero) y un hueso grande (abono). */
    public static final DeferredItem<Item> DINOSAUR_MEAT = ITEMS.registerItem("dinosaur_meat",
            Item::new, new Item.Properties().food(new FoodProperties.Builder().nutrition(4).saturationModifier(0.3f).build()));
    public static final DeferredItem<Item> COOKED_DINOSAUR_MEAT = ITEMS.registerItem("cooked_dinosaur_meat",
            Item::new, new Item.Properties().food(new FoodProperties.Builder().nutrition(10).saturationModifier(0.8f).build()));
    public static final DeferredItem<Item> NAMEK_HIDE = ITEMS.registerItem("namek_hide",
            Item::new, new Item.Properties());
    public static final DeferredItem<Item> LARGE_BONE = ITEMS.registerItem("large_bone",
            Item::new, new Item.Properties());

    /** Trofeo de la madre del nido: en la mano secundaria alarga 2 bloques el alcance. No se gasta. */
    public static final DeferredItem<Item> NAMEK_GIANT_CLAW = ITEMS.registerItem("namek_giant_claw",
            Item::new, new Item.Properties().stacksTo(1).rarity(net.minecraft.world.item.Rarity.UNCOMMON)
                    .attributes(ItemAttributeModifiers.builder().add(
                            net.minecraft.world.entity.ai.attributes.Attributes.BLOCK_INTERACTION_RANGE,
                            new net.minecraft.world.entity.ai.attributes.AttributeModifier(
                                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("zenkai", "giant_claw_reach"), 2.0,
                                    net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE),
                            net.minecraft.world.entity.EquipmentSlotGroup.OFFHAND).build()));

    /** Producto de la cosecha. Ingrediente del líquido curativo. */
    public static final DeferredItem<Item> NAMEKIAN_HERB = ITEMS.registerItem("namekian_herb",
            Item::new, new Item.Properties());

    /** El agua curativa de la saga de Namek. Se bebe, regeneración media, devuelve botella. */
    public static final DeferredItem<Item> HEALING_WATER_BOTTLE = ITEMS.registerItem("healing_water_bottle",
            HealingWaterItem::new, new Item.Properties()
                    .stacksTo(16)
                    .food(new FoodProperties.Builder()
                            .nutrition(0)
                            .saturationModifier(0f)
                            .alwaysEdible()
                            .effect(() -> new MobEffectInstance(MobEffects.REGENERATION, 200, 1), 1.0f)
                            .build()));

    /** Vacuna de genes (0.7.2): la siguiente vez que la cámara de contención de ki aplique el rebote, sumará la mitad de tiempo. */
    public static final DeferredItem<Item> GENES_VACCINE = ITEMS.registerItem("genes_vaccine",
            com.hmc.zenkai.content.item.GenesVaccineItem::new, new Item.Properties().stacksTo(8));

    /** Antibiótico de genes (0.7.2): quita el rebote al instante, en jugadores y mobs. */
    public static final DeferredItem<Item> GENES_ANTIBIOTIC = ITEMS.registerItem("genes_antibiotic",
            com.hmc.zenkai.content.item.GenesAntibioticItem::new, new Item.Properties().stacksTo(8));

    /** Cubo del agua curativa en forma de fluido (ver ModFluids/HealingWaterBlock). Se
     *  coloca/recoge igual que un cubo de agua normal: BucketItem vanilla ya cubre eso, no
     *  hace falta subclase propia. */
    public static final DeferredItem<Item> HEALING_WATER_BUCKET = ITEMS.registerItem("healing_water_bucket",
            p -> new BucketItem(ModFluids.HEALING_WATER.get(), p),
            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET));

    /** Cubo del agua hirviendo del HFIL (ver ModFluids.HFIL_BOILING_WATER): BucketItem vanilla, el
     *  fluido quema por contacto al colocarla (HfilBoilingWaterBlock). */
    public static final DeferredItem<Item> HFIL_BOILING_WATER_BUCKET = ITEMS.registerItem("hfil_boiling_water_bucket",
            p -> new BucketItem(ModFluids.HFIL_BOILING_WATER.get(), p),
            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET));

    /** Cubos de los cuatro fluidos de Ki (0.7.0): BucketItem vanilla, como el agua curativa. Tenerlos
     *  da un logro oculto cada uno (data/zenkai/advancement/ki_bucket_*.json). */
    public static final DeferredItem<Item> KI_BASE_BUCKET = ITEMS.registerItem("ki_base_bucket",
            p -> new BucketItem(ModFluids.KI_BASE.source().get(), p),
            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET));
    public static final DeferredItem<Item> KI_SUPER_BUCKET = ITEMS.registerItem("ki_super_bucket",
            p -> new BucketItem(ModFluids.KI_SUPER.source().get(), p),
            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET));
    public static final DeferredItem<Item> KI_DIVINE_BUCKET = ITEMS.registerItem("ki_divine_bucket",
            p -> new BucketItem(ModFluids.KI_DIVINE.source().get(), p),
            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET));
    public static final DeferredItem<Item> KI_LEGENDARY_BUCKET = ITEMS.registerItem("ki_legendary_bucket",
            p -> new BucketItem(ModFluids.KI_LEGENDARY.source().get(), p),
            new Item.Properties().stacksTo(1).craftRemainder(Items.BUCKET));

    public static final DeferredItem<Item> WARRIOR_SPAWN_EGG = ITEMS.register("namekian_warrior_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEKIAN_WARRIOR,0x28ad1b ,0x26b9fe, new Item.Properties()));

    public static final DeferredItem<Item> NAMEKIAN_SPAWN_EGG = ITEMS.register("namekian_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEKIAN,0x28ad1b ,0xfdfefe, new Item.Properties()));

    public static final DeferredItem<Item> NAMEK_LAMP_GLAND = ITEMS.registerItem("namek_lamp_gland",
            Item::new, new Item.Properties());
    public static final DeferredItem<Item> NAMEK_NAUTILUS_SPAWN_EGG = ITEMS.register("namek_nautilus_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_NAUTILUS, 0x4E9686, 0xE2CED6, new Item.Properties()));
    public static final DeferredItem<Item> NAMEK_JELLYFISH_SPAWN_EGG = ITEMS.register("namek_jellyfish_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_JELLYFISH, 0x68C4D6, 0xFFAAD6, new Item.Properties()));
    public static final DeferredItem<Item> NAMEK_CRAB_SPAWN_EGG = ITEMS.register("namek_crab_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_CRAB, 0xDE7062, 0xFAE8D6, new Item.Properties()));

    // Rana namek: ancas (comida), glándula (poción de Salto) y el renacuajo en cubeta.
    public static final DeferredItem<Item> NAMEK_FROG_LEGS = ITEMS.registerItem("namek_frog_legs", Item::new,
            new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(2).saturationModifier(0.3F).build()));
    public static final DeferredItem<Item> COOKED_NAMEK_FROG_LEGS = ITEMS.registerItem("cooked_namek_frog_legs", Item::new,
            new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(6).saturationModifier(0.6F).build()));
    public static final DeferredItem<Item> JUMPING_GLAND = ITEMS.registerItem("jumping_gland", Item::new, new Item.Properties());
    /** Huevos de rana con toque de seda: solo sobre agua, y conservan la piel de los dos padres. */
    public static final DeferredItem<Item> NAMEK_FROGSPAWN = ITEMS.register("namek_frogspawn",
            () -> new net.minecraft.world.item.PlaceOnWaterBlockItem(ModBlocks.NAMEK_FROGSPAWN.get(), new Item.Properties()));
    public static final DeferredItem<Item> NAMEK_TADPOLE_BUCKET = ITEMS.register("namek_tadpole_bucket",
            () -> new com.hmc.zenkai.content.entity.namek.NamekTadpoleBucketItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> NAMEK_FROG_SPAWN_EGG = ITEMS.register("namek_frog_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_FROG, 0x8EBA42, 0xF0E8A0, new Item.Properties()));
    // Pez gigante de Namek: pescado (comida fuerte), aceite (combustible) y vejiga (poción de Respiración acuática).
    public static final DeferredItem<Item> NAMEK_FISH_BUCKET = ITEMS.register("namek_fish_bucket",
            () -> new com.hmc.zenkai.content.entity.namek.NamekFishBucketItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> NAMEK_FISH = ITEMS.registerItem("namek_fish", Item::new,
            new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(3).saturationModifier(0.3F).build()));
    public static final DeferredItem<Item> COOKED_NAMEK_FISH = ITEMS.registerItem("cooked_namek_fish", Item::new,
            new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(9).saturationModifier(0.8F).build()));
    public static final DeferredItem<Item> NAMEK_FISH_LIVER = ITEMS.registerItem("namek_fish_liver", Item::new, new Item.Properties());
    /** El uso del hígado: un guiso que devuelve ki durante un rato y deja el cuenco. */
    public static final DeferredItem<Item> AJISA_SIGN = ITEMS.register("ajisa_sign", () -> new net.minecraft.world.item.SignItem(
            new Item.Properties().stacksTo(16), ModBlocks.AJISA_SIGN.get(), ModBlocks.AJISA_WALL_SIGN.get()));
    public static final DeferredItem<Item> AJISA_HANGING_SIGN = ITEMS.register("ajisa_hanging_sign", () -> new net.minecraft.world.item.HangingSignItem(
            ModBlocks.AJISA_HANGING_SIGN.get(), ModBlocks.AJISA_WALL_HANGING_SIGN.get(), new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> AJISA_BOAT = ITEMS.register("ajisa_boat", () -> new net.minecraft.world.item.BoatItem(
            false, ModBoatTypes.AJISA.getValue(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> AJISA_CHEST_BOAT = ITEMS.register("ajisa_chest_boat", () -> new net.minecraft.world.item.BoatItem(
            true, ModBoatTypes.AJISA.getValue(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> MIRE_SIGN = ITEMS.register("mire_sign", () -> new net.minecraft.world.item.SignItem(
            new Item.Properties().stacksTo(16), ModBlocks.MIRE_SIGN.get(), ModBlocks.MIRE_WALL_SIGN.get()));
    public static final DeferredItem<Item> MIRE_HANGING_SIGN = ITEMS.register("mire_hanging_sign", () -> new net.minecraft.world.item.HangingSignItem(
            ModBlocks.MIRE_HANGING_SIGN.get(), ModBlocks.MIRE_WALL_HANGING_SIGN.get(), new Item.Properties().stacksTo(16)));
    public static final DeferredItem<Item> MIRE_BOAT = ITEMS.register("mire_boat", () -> new net.minecraft.world.item.BoatItem(
            false, ModBoatTypes.MIRE.getValue(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> MIRE_CHEST_BOAT = ITEMS.register("mire_chest_boat", () -> new net.minecraft.world.item.BoatItem(
            true, ModBoatTypes.MIRE.getValue(), new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> NAMEK_LIVER_STEW = ITEMS.registerItem("namek_liver_stew",
            Item::new, new Item.Properties().stacksTo(1).food(new FoodProperties.Builder().nutrition(6).saturationModifier(0.6f)
                    .alwaysEdible()
                    .usingConvertsTo(net.minecraft.world.item.Items.BOWL)
                    .effect(() -> new net.minecraft.world.effect.MobEffectInstance(ModEffects.KI_SIMMER,
                            com.hmc.zenkai.content.effect.KiSimmerEffect.DURATION_TICKS, 0), 1.0f).build()));
    public static final DeferredItem<Item> NAMEK_SWIM_BLADDER = ITEMS.registerItem("namek_swim_bladder", Item::new, new Item.Properties());
    public static final DeferredItem<Item> NAMEK_FISH_SPAWN_EGG = ITEMS.register("namek_fish_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_FISH, 0x46967E, 0xEC9480, new Item.Properties()));
    public static final DeferredItem<Item> NAMEK_MANTA_EGG = ITEMS.register("namek_manta_egg",
            () -> new net.minecraft.world.item.BlockItem(ModBlocks.NAMEK_MANTA_EGG.get(), new Item.Properties()));
    public static final DeferredItem<Item> NAMEK_MANTA_SCALE = ITEMS.registerItem("namek_manta_scale", Item::new, new Item.Properties());
    public static final DeferredItem<Item> NAMEK_MANTA_SADDLEBAGS = ITEMS.registerItem("namek_manta_saddlebags", Item::new, new Item.Properties().stacksTo(1));
    public static final DeferredItem<Item> NAMEK_MANTA_SPAWN_EGG = ITEMS.register("namek_manta_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_MANTA, 0x46967E, 0xE0E4B6, new Item.Properties()));
    public static final DeferredItem<Item> TREX_SPAWN_EGG = ITEMS.register("trex_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.TREX, 0xD8803A, 0xF6E0AC, new Item.Properties()));
    public static final DeferredItem<Item> NAMEK_SAUROPOD_SPAWN_EGG = ITEMS.register("namek_sauropod_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAMEK_SAUROPOD, 0x4A9C7A, 0xDEE2B2, new Item.Properties()));
    public static final DeferredItem<Item> YEMMA_SPAWN_EGG =ITEMS.register("yemma_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.YEMMA,0xc96a6f,0x565f97, new Item.Properties()));
    /** Gurú: piel namek y pañuelo rosa. */
    public static final DeferredItem<Item> GURU_SPAWN_EGG = ITEMS.register("guru_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.GURU, 0x2F8F1E, 0xD44C73, new Item.Properties()));

    public static final DeferredItem<Item> SAIBAMAN_SPAWN_EGG = ITEMS.register("saibaman_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.SAIBAMAN,0xd3cf5d,0x18460d, new Item.Properties()));

    /** Fuerzas de Freezer y Nail: piel, y pelo o ropa. */
    public static final DeferredItem<Item> ZARBON_SPAWN_EGG = ITEMS.register("zarbon_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.ZARBON, 0x8fbdb1, 0x1f7044, new Item.Properties()));
    public static final DeferredItem<Item> DODORIA_SPAWN_EGG = ITEMS.register("dodoria_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.DODORIA, 0xd4708e, 0x2f3a68, new Item.Properties()));
    public static final DeferredItem<Item> CUI_SPAWN_EGG = ITEMS.register("cui_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.CUI, 0x8f68aa, 0x2a2b3a, new Item.Properties()));
    public static final DeferredItem<Item> FRIEZA_SOLDIER_SPAWN_EGG = ITEMS.register("frieza_soldier_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.FRIEZA_SOLDIER, 0x70a4bc, 0xc4acc8, new Item.Properties()));
    public static final DeferredItem<Item> FRIEZA_SCOUT_SPAWN_EGG = ITEMS.register("frieza_scout_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.FRIEZA_SCOUT, 0x68569e, 0xbe9b46, new Item.Properties()));
    public static final DeferredItem<Item> GULDO_SPAWN_EGG = ITEMS.register("guldo_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.GULDO, 0x8aac32, 0xd8dce4, new Item.Properties()));
    public static final DeferredItem<Item> RECOOME_SPAWN_EGG = ITEMS.register("recoome_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.RECOOME, 0xe8ac6c, 0xd23f20, new Item.Properties()));
    public static final DeferredItem<Item> BURTER_SPAWN_EGG = ITEMS.register("burter_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.BURTER, 0x3f70bd, 0xc07030, new Item.Properties()));
    public static final DeferredItem<Item> JEICE_SPAWN_EGG = ITEMS.register("jeice_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.JEICE, 0xd24c30, 0xe6eaee, new Item.Properties()));
    public static final DeferredItem<Item> GINYU_SPAWN_EGG = ITEMS.register("ginyu_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.GINYU, 0x9a7398, 0x24222e, new Item.Properties()));
    public static final DeferredItem<Item> NAIL_SPAWN_EGG = ITEMS.register("nail_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.NAIL, 0x28ad1b, 0x372647, new Item.Properties()));

    /** Semilla de Saibaman: la sueltan los salvajes y sirve para fabricar su nido. */
    public static final DeferredItem<Item> SAIBAMAN_SEED = ITEMS.register("saibaman_seed",
            () -> new Item(new Item.Properties()));

    /** Ogros del HFIL: piel y camiseta blanca de cada uno. */
    public static final DeferredItem<Item> RED_OGRE_SPAWN_EGG = ITEMS.register("red_ogre_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.RED_OGRE, 0xC8241C, 0xE8E2DC, new Item.Properties()));
    public static final DeferredItem<Item> BLUE_OGRE_SPAWN_EGG = ITEMS.register("blue_ogre_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.BLUE_OGRE, 0x6EC8DC, 0x7A5AC8, new Item.Properties()));
    /** Ángel del capullo de Freezer: túnica blanca y aro dorado. */
    public static final DeferredItem<Item> ANGEL_SPAWN_EGG = ITEMS.register("angel_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.ANGEL, 0xF2F2F0, 0xF0C966, new Item.Properties()));

    public static final DeferredItem<Item> SHENLONG_SPAWN_EGG = ITEMS.register("shenlong_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.SHENLONG,0x2E8B57,0xD2B48C,new Item.Properties()));

    public static final DeferredItem<Item> ISAAC_SPAWN_EGG = ITEMS.register("isaac_spawn_egg",
    () -> new DeferredSpawnEggItem(ModEntities.ISAAC,0xe4c7c5,0x9c716f, new Item.Properties()));

    /** Maestros: color dominante de su modelo y el de su detalle más reconocible. Kami: túnica
     *  blanca y piel namek; Korin: pelo blanco y bastón; Tori-Bot: chapa gris azulada y rojo. */
    public static final DeferredItem<Item> KAMI_SPAWN_EGG = ITEMS.register("kami_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.KAMI, 0xE5E5E5, 0x2DC31E, new Item.Properties()));
    public static final DeferredItem<Item> KORIN_SPAWN_EGG = ITEMS.register("korin_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.KORIN, 0xEAEEEF, 0x5C3A22, new Item.Properties()));
    public static final DeferredItem<Item> URANAI_BABA_SPAWN_EGG = ITEMS.register("uranai_baba_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.URANAI_BABA, 0x1E1E24, 0x82F7CB, new Item.Properties()));
    public static final DeferredItem<Item> TORIBOT_SPAWN_EGG = ITEMS.register("toribot_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.TORIBOT, 0xC0C5E2, 0xCC2C2A, new Item.Properties()));
    public static final DeferredItem<Item> BILLS_SPAWN_EGG = ITEMS.register("bills_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.BILLS, 0x86648F, 0x146CCC, new Item.Properties()));
    public static final DeferredItem<Item> WHIS_SPAWN_EGG = ITEMS.register("whis_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.WHIS, 0x9CC4DA, 0x68182F, new Item.Properties()));

    public static final DeferredItem<Item> POPO_SPAWN_EGG = ITEMS.register("popo_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.POPO, 0x26232B, 0xD4D9E0, new Item.Properties()));
    public static final DeferredItem<Item> ROSHI_SPAWN_EGG = ITEMS.register("roshi_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.ROSHI, 0xF28C34, 0x49772B, new Item.Properties()));
    public static final DeferredItem<Item> GOKU_SPAWN_EGG = ITEMS.register("goku_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.GOKU, 0xE8611C, 0x1E3C78, new Item.Properties()));
    public static final DeferredItem<Item> VEGETA_SPAWN_EGG = ITEMS.register("vegeta_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.VEGETA, 0x20327A, 0xE8EBF0, new Item.Properties()));
    public static final DeferredItem<Item> FREEZER_SPAWN_EGG = ITEMS.register("freezer_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.FREEZER, 0xE8EBF0, 0x532E74, new Item.Properties()));
    public static final DeferredItem<Item> CELL_SPAWN_EGG = ITEMS.register("cell_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.CELL, 0x62A02A, 0x1B1B28, new Item.Properties()));
    public static final DeferredItem<Item> BABIDI_SPAWN_EGG = ITEMS.register("babidi_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.BABIDI, 0xCDA832, 0xF0701E, new Item.Properties()));

    public static final DeferredItem<Item> PICCOLO_SPAWN_EGG = ITEMS.register("piccolo_spawn_egg",
            () -> new DeferredSpawnEggItem(ModEntities.PICCOLO, 0x5A9A3C, 0x5A2A86, new Item.Properties()));

    // ── Pesas de entrenamiento ───────────────────────────────────────────────
    // Los rangos son los que definen la escalera: el máximo de las de Goku es el mínimo de
    // las de Piccolo, así que llevar las dos a tope da 2100 t y no hay hueco entre tramos.
    // El caparazón es el primer escalón: lo da Roshi, mucho antes que Kaio-sama sus muñequeras.
    public static final DeferredItem<WeightArmorItem> WEIGHTED_TURTLE_SHELL =
            ITEMS.register("weighted_turtle_shell", () -> new WeightArmorItem(
                    "geo/item/weighted_turtle_shell.geo.json",
                    "textures/models/armor/weighted_turtle_shell.png",
                    1.0, 20.0));

    public static final DeferredItem<WeightArmorItem> WEIGHTED_STRAPS =
            ITEMS.register("weighted_straps", () -> new WeightArmorItem(
                    "geo/item/weighted_straps.geo.json",
                    "textures/models/armor/weighted_straps.png",
                    5.0, 100.0));

    public static final DeferredItem<WeightArmorItem> WEIGHTED_CAPE =
            ITEMS.register("weighted_cape", () -> new WeightArmorItem(
                    "geo/item/weighted_cape.geo.json",
                    "textures/models/armor/weighted_cape.png",
                    100.0, 2000.0));

    /** El turbante de Piccolo: la única pesa de cabeza, y se suma a la del pecho. */
    public static final DeferredItem<WeightArmorItem> WEIGHTED_TURBAN =
            ITEMS.register("weighted_turban", () -> new WeightArmorItem(ArmorItem.Type.HELMET,
                    "geo/item/weighted_turban.geo.json",
                    "textures/models/armor/weighted_turban.png",
                    20.0, 200.0));


    //Razas
    public static final DeferredItem<GeoLayerArmorItem> NAMEKIAN_RACE_HELMET =
            ITEMS.register("namekian_race_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint()
                            .hideOnHelmet("antena1", "antena2", "orejaiz", "orejade")
                            .hideOnEarGear("orejaiz"));

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_CHESTPLATE =
            ITEMS.register("namekian_race_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_LEGGINGS =
            ITEMS.register("namekian_race_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_BOOTS =
            ITEMS.register("namekian_race_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_HELMET_COLORABLE =
            ITEMS.register("namekian_race_helmet_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("antena1", "antena2", "orejaiz", "orejade")
                            .hideOnEarGear("orejaiz"));

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_CHESTPLATE_COLORABLE =
            ITEMS.register("namekian_race_chestplate_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_LEGGINGS_COLORABLE =
            ITEMS.register("namekian_race_leggings_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEKIAN_RACE_BOOTS_COLORABLE =
            ITEMS.register("namekian_race_boots_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/namekian_player.geo.json",
                            "textures/models/races/namekian/namekian_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    // Namekiano Naranja (namek_orange). Misma lógica que Golden/Black del Arcosiano: geo PROPIA en
    // races/ (copia del cuerpo del namekiano, talla normal; el tamaño lo da "scale" en namek_orange.json),
    // textura de color fijo en orange_form/ (el base recoloreado), región de cara en FaceRegions y
    // layer_colors del JSON de la forma: "0" = blanco (el tinte de piel verde no multiplica el naranja)
    // y "4" = color de boca/nariz.
    public static final Supplier<GeoLayerArmorItem> NAMEK_ORANGE_HELMET =
            ITEMS.register("namek_orange_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/namek_orange_player.geo.json",
                            "textures/models/races/namekian/orange_form/namek_orange_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("antena1", "antena2", "orejaiz", "orejade")
                            .hideOnEarGear("orejaiz"));

    public static final Supplier<GeoLayerArmorItem> NAMEK_ORANGE_CHESTPLATE =
            ITEMS.register("namek_orange_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/namek_orange_player.geo.json",
                            "textures/models/races/namekian/orange_form/namek_orange_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEK_ORANGE_LEGGINGS =
            ITEMS.register("namek_orange_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/namek_orange_player.geo.json",
                            "textures/models/races/namekian/orange_form/namek_orange_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> NAMEK_ORANGE_BOOTS =
            ITEMS.register("namek_orange_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/namek_orange_player.geo.json",
                            "textures/models/races/namekian/orange_form/namek_orange_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_HELMET =
            ITEMS.register("human_race_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_CHESTPLATE =
            ITEMS.register("human_race_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_LEGGINGS =
            ITEMS.register("human_race_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_BOOTS =
            ITEMS.register("human_race_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_HELMET_COLORABLE =
            ITEMS.register("human_race_helmet_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_CHESTPLATE_COLORABLE =
            ITEMS.register("human_race_chestplate_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_LEGGINGS_COLORABLE =
            ITEMS.register("human_race_leggings_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_BOOTS_COLORABLE =
            ITEMS.register("human_race_boots_colorable", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/human_player.geo.json",
                            "textures/models/races/human/human_player_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    // ── Human/Saiyan FEMENINO (modelo + textura femeninos) ─────────────────────
    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_HELMET_FEMALE =
            ITEMS.register("human_race_helmet_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_CHESTPLATE_FEMALE =
            ITEMS.register("human_race_chestplate_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_LEGGINGS_FEMALE =
            ITEMS.register("human_race_leggings_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_BOOTS_FEMALE =
            ITEMS.register("human_race_boots_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.NONE).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_HELMET_COLORABLE_FEMALE =
            ITEMS.register("human_race_helmet_colorable_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_CHESTPLATE_COLORABLE_FEMALE =
            ITEMS.register("human_race_chestplate_colorable_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_LEGGINGS_COLORABLE_FEMALE =
            ITEMS.register("human_race_leggings_colorable_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> HUMAN_RACE_BOOTS_COLORABLE_FEMALE =
            ITEMS.register("human_race_boots_colorable_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/human_player_female.geo.json",
                            "textures/models/races/human/human_player_female_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_RACE_HELMET =
            ITEMS.register("arcosian_race_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/arcosian_first_form_player.geo.json",
                            "textures/models/races/arcosian/first_form/arcosian_first_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("casco", "cacho", "cacho2", "cacho3"));

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_RACE_CHESTPLATE =
            ITEMS.register("arcosian_race_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/arcosian_first_form_player.geo.json",
                            "textures/models/races/arcosian/first_form/arcosian_first_form_player_layer_0.png",
                            "animations/races/freezer.animation.json"
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_RACE_LEGGINGS =
            ITEMS.register("arcosian_race_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/arcosian_first_form_player.geo.json",
                            "textures/models/races/arcosian/first_form/arcosian_first_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_RACE_BOOTS =
            ITEMS.register("arcosian_race_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/arcosian_first_form_player.geo.json",
                            "textures/models/races/arcosian/first_form/arcosian_first_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    // Transformaciones arcosianas (second/third/final/golden/black). A diferencia de
    // namek_giant/namek_god/human_*/majin_* (que reusan a propósito el cuerpo de su raza, ver
    // body_items:{} en su JSON), CADA forma arcosiana tiene su propio modelo geo distinto —
    // no hay ninguna que reuse el cuerpo de arcosian_first_form_player. second/third/final ya
    // tienen geo y textura en geo/races + textures/models/races (capas con
    // tools/gen_arcosian_form_layers.py); golden/black/fifth siguen registradas sin
    // .geo.json/textura (rutas geo/forms), Notas: trabajo/pendientes/arte-y-modelos.md — el sistema
    // de RaceSkinSlots.backedOrEmpty evita que crashee o se vea nada raro mientras tanto.
    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_SECOND_FORM_HELMET =
            ITEMS.register("arcosian_second_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/arcosian_second_form_player.geo.json",
                            "textures/models/races/arcosian/second_form/arcosian_second_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("casco", "cacho", "cacho2", "cacho3"));

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_SECOND_FORM_CHESTPLATE =
            ITEMS.register("arcosian_second_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/arcosian_second_form_player.geo.json",
                            "textures/models/races/arcosian/second_form/arcosian_second_form_player_layer_0.png",
                            "animations/races/freezer.animation.json"
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_SECOND_FORM_LEGGINGS =
            ITEMS.register("arcosian_second_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/arcosian_second_form_player.geo.json",
                            "textures/models/races/arcosian/second_form/arcosian_second_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_SECOND_FORM_BOOTS =
            ITEMS.register("arcosian_second_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/arcosian_second_form_player.geo.json",
                            "textures/models/races/arcosian/second_form/arcosian_second_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_THIRD_FORM_HELMET =
            ITEMS.register("arcosian_third_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/arcosian_third_form_player.geo.json",
                            "textures/models/races/arcosian/third_form/arcosian_third_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("casco", "cacho", "cacho2", "cacho3", "cacho4"));

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_THIRD_FORM_CHESTPLATE =
            ITEMS.register("arcosian_third_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/arcosian_third_form_player.geo.json",
                            "textures/models/races/arcosian/third_form/arcosian_third_form_player_layer_0.png",
                            "animations/races/freezer.animation.json"
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_THIRD_FORM_LEGGINGS =
            ITEMS.register("arcosian_third_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/arcosian_third_form_player.geo.json",
                            "textures/models/races/arcosian/third_form/arcosian_third_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_THIRD_FORM_BOOTS =
            ITEMS.register("arcosian_third_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/arcosian_third_form_player.geo.json",
                            "textures/models/races/arcosian/third_form/arcosian_third_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FINAL_FORM_HELMET =
            ITEMS.register("arcosian_final_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/arcosian_final_form_player.geo.json",
                            "textures/models/races/arcosian/final_form/arcosian_final_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("casco", "vol_craneo"));

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FINAL_FORM_CHESTPLATE =
            ITEMS.register("arcosian_final_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/arcosian_final_form_player.geo.json",
                            "textures/models/races/arcosian/final_form/arcosian_final_form_player_layer_0.png",
                            "animations/races/freezer.animation.json"
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FINAL_FORM_LEGGINGS =
            ITEMS.register("arcosian_final_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/arcosian_final_form_player.geo.json",
                            "textures/models/races/arcosian/final_form/arcosian_final_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FINAL_FORM_BOOTS =
            ITEMS.register("arcosian_final_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/arcosian_final_form_player.geo.json",
                            "textures/models/races/arcosian/final_form/arcosian_final_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FORM_HELMET =
            ITEMS.register("arcosian_golden_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/arcosian_golden_form_player.geo.json",
                            "textures/models/races/arcosian/golden_form/arcosian_golden_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("casco", "vol_craneo"));

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FORM_CHESTPLATE =
            ITEMS.register("arcosian_golden_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/arcosian_golden_form_player.geo.json",
                            "textures/models/races/arcosian/golden_form/arcosian_golden_form_player_layer_0.png",
                            "animations/races/freezer.animation.json"
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FORM_LEGGINGS =
            ITEMS.register("arcosian_golden_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/arcosian_golden_form_player.geo.json",
                            "textures/models/races/arcosian/golden_form/arcosian_golden_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FORM_BOOTS =
            ITEMS.register("arcosian_golden_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/arcosian_golden_form_player.geo.json",
                            "textures/models/races/arcosian/golden_form/arcosian_golden_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FORM_HELMET =
            ITEMS.register("arcosian_black_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/arcosian_black_form_player.geo.json",
                            "textures/models/races/arcosian/black_form/arcosian_black_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint()
                            .hideOnHelmet("casco", "vol_craneo"));

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FORM_CHESTPLATE =
            ITEMS.register("arcosian_black_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/arcosian_black_form_player.geo.json",
                            "textures/models/races/arcosian/black_form/arcosian_black_form_player_layer_0.png",
                            "animations/races/freezer.animation.json"
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FORM_LEGGINGS =
            ITEMS.register("arcosian_black_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/arcosian_black_form_player.geo.json",
                            "textures/models/races/arcosian/black_form/arcosian_black_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FORM_BOOTS =
            ITEMS.register("arcosian_black_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/arcosian_black_form_player.geo.json",
                            "textures/models/races/arcosian/black_form/arcosian_black_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    // Oozaru / Super Oozaru: cuerpo de mono propio (tools/gen_oozaru.py), el mismo geo para las
    // dos formas y solo cambia la textura (pelaje marrón / dorado). Sin channel/faceOverlays/
    // bodyTint: el color del pelaje es fijo y la cara va horneada en el modelo (por eso
    // FaceOverlayGeoLayer, TailResolver y HairResolver se apagan en estas dos formas). La
    // animación (respiración, cola, mandíbula, orejas) va en HEAD y CHEST: cada ranura solo
    // anima los huesos que pinta. FEET no pinta nada (sus huesos armor*Boot están vacíos), pero
    // tiene que existir: sin él, FormSkinResolver dejaría los pies de la raza x3 dentro de los
    // del mono.
    public static final Supplier<GeoLayerArmorItem> OOZARU_HELMET =
            ITEMS.register("oozaru_helmet", () -> oozaruBody(ArmorItem.Type.HELMET, "oozaru", true));
    public static final Supplier<GeoLayerArmorItem> OOZARU_CHESTPLATE =
            ITEMS.register("oozaru_chestplate", () -> oozaruBody(ArmorItem.Type.CHESTPLATE, "oozaru", true));
    public static final Supplier<GeoLayerArmorItem> OOZARU_LEGGINGS =
            ITEMS.register("oozaru_leggings", () -> oozaruBody(ArmorItem.Type.LEGGINGS, "oozaru", false));
    public static final Supplier<GeoLayerArmorItem> OOZARU_BOOTS =
            ITEMS.register("oozaru_boots", () -> oozaruBody(ArmorItem.Type.BOOTS, "oozaru", false));
    public static final Supplier<GeoLayerArmorItem> SUPER_OOZARU_HELMET =
            ITEMS.register("super_oozaru_helmet", () -> oozaruBody(ArmorItem.Type.HELMET, "super_oozaru", true));
    public static final Supplier<GeoLayerArmorItem> SUPER_OOZARU_CHESTPLATE =
            ITEMS.register("super_oozaru_chestplate", () -> oozaruBody(ArmorItem.Type.CHESTPLATE, "super_oozaru", true));
    public static final Supplier<GeoLayerArmorItem> SUPER_OOZARU_LEGGINGS =
            ITEMS.register("super_oozaru_leggings", () -> oozaruBody(ArmorItem.Type.LEGGINGS, "super_oozaru", false));
    public static final Supplier<GeoLayerArmorItem> SUPER_OOZARU_BOOTS =
            ITEMS.register("super_oozaru_boots", () -> oozaruBody(ArmorItem.Type.BOOTS, "super_oozaru", false));

    private static GeoLayerArmorItem oozaruBody(ArmorItem.Type type, String texture, boolean animated) {
        return new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, type, new Item.Properties(),
                "geo/races/oozaru_player.geo.json",
                "textures/models/races/saiyan/oozaru/" + texture + "_player.png",
                animated ? "animations/races/oozaru.animation.json" : "");
    }

    // Fifth Form Path (0.3.0, Guía: jugador/jugador-razas-formas.md): dos
    // formas nuevas tras black_form — golden_fifth_form (extensión mortal) y black_fifth_form
    // (primera forma divina del Arcosiano). Mismo patrón exacto que las 5 formas Arcosian ya
    // existentes: sin .geo.json/textura todavía, cae limpio al cuerpo de black_form vía el
    // mismo fallback (RaceSkinSlots.backedOrEmpty) — no crashea, ver
    // Notas: trabajo/pendientes/arte-y-modelos.md.
    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FIFTH_FORM_HELMET =
            ITEMS.register("arcosian_golden_fifth_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/forms/arcosian_golden_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/golden_fifth_form/arcosian_golden_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FIFTH_FORM_CHESTPLATE =
            ITEMS.register("arcosian_golden_fifth_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/forms/arcosian_golden_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/golden_fifth_form/arcosian_golden_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FIFTH_FORM_LEGGINGS =
            ITEMS.register("arcosian_golden_fifth_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/forms/arcosian_golden_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/golden_fifth_form/arcosian_golden_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_GOLDEN_FIFTH_FORM_BOOTS =
            ITEMS.register("arcosian_golden_fifth_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/forms/arcosian_golden_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/golden_fifth_form/arcosian_golden_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FIFTH_FORM_HELMET =
            ITEMS.register("arcosian_black_fifth_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/forms/arcosian_black_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/black_fifth_form/arcosian_black_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FIFTH_FORM_CHESTPLATE =
            ITEMS.register("arcosian_black_fifth_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/forms/arcosian_black_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/black_fifth_form/arcosian_black_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FIFTH_FORM_LEGGINGS =
            ITEMS.register("arcosian_black_fifth_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/forms/arcosian_black_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/black_fifth_form/arcosian_black_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_BLACK_FIFTH_FORM_BOOTS =
            ITEMS.register("arcosian_black_fifth_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/forms/arcosian_black_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/black_fifth_form/arcosian_black_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    // fifth_form (0.3.0): nodo central del que cuelgan golden_fifth_form y black_fifth_form.
    // Mismo patrón y mismo fallback limpio que las demás formas Arcosian (sin .geo.json/textura
    // todavía cae al cuerpo de la forma anterior, RaceSkinSlots.backedOrEmpty).
    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FIFTH_FORM_HELMET =
            ITEMS.register("arcosian_fifth_form_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/forms/arcosian_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/fifth_form/arcosian_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FIFTH_FORM_CHESTPLATE =
            ITEMS.register("arcosian_fifth_form_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/forms/arcosian_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/fifth_form/arcosian_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FIFTH_FORM_LEGGINGS =
            ITEMS.register("arcosian_fifth_form_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/forms/arcosian_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/fifth_form/arcosian_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> ARCOSIAN_FIFTH_FORM_BOOTS =
            ITEMS.register("arcosian_fifth_form_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/forms/arcosian_fifth_form_player.geo.json",
                            "textures/models/races/arcosian/fifth_form/arcosian_fifth_form_player_layer_0.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    // Majin. Cuatro variantes como Human/Saiyan (género x color) porque comparte con ellos
    // la silueta humanoide y el selector de género de AppearanceScreen, que ya lo incluye en
    // isTintRace. A diferencia de ellos NO tiene pelo: HairResolver filtra por raza y el
    // majin no entra, que es lo correcto — su "pelo" será una capa propia, no un peinado.
    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_HELMET =
            ITEMS.register("majin_race_helmet", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/majin_player.geo.json",
                            "textures/models/races/majin/majin_player_colorable.png",
                            "animations/races/majin.animation.json" // apéndices de cabeza
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_CHESTPLATE =
            ITEMS.register("majin_race_chestplate", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/majin_player.geo.json",
                            "textures/models/races/majin/majin_player_colorable.png",
                            // Sin animación: los apéndices que se mueven van en el casco (huesos de la cabeza).
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_LEGGINGS =
            ITEMS.register("majin_race_leggings", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/majin_player.geo.json",
                            "textures/models/races/majin/majin_player_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_BOOTS =
            ITEMS.register("majin_race_boots", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/majin_player.geo.json",
                            "textures/models/races/majin/majin_player_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_HELMET_FEMALE =
            ITEMS.register("majin_race_helmet_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/races/majin_player_female.geo.json",
                            "textures/models/races/majin/majin_player_female_colorable.png",
                            "animations/races/majin.animation.json" // apéndices de cabeza
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_CHESTPLATE_FEMALE =
            ITEMS.register("majin_race_chestplate_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/races/majin_player_female.geo.json",
                            "textures/models/races/majin/majin_player_female_colorable.png",
                            "" // ver el comentario en MAJIN_RACE_CHESTPLATE
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_LEGGINGS_FEMALE =
            ITEMS.register("majin_race_leggings_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.LEGGINGS,
                            new Item.Properties(),
                            "geo/races/majin_player_female.geo.json",
                            "textures/models/races/majin/majin_player_female_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    public static final Supplier<GeoLayerArmorItem> MAJIN_RACE_BOOTS_FEMALE =
            ITEMS.register("majin_race_boots_female", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.BOOTS,
                            new Item.Properties(),
                            "geo/races/majin_player_female.geo.json",
                            "textures/models/races/majin/majin_player_female_colorable.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.SKIN).faceOverlays().bodyTint());

    //Halo
    public static final DeferredItem<GeoLayerArmorItem> HALO =
            ITEMS.register("halo", () -> new GeoLayerArmorItem(
                    ArmorMaterials.LEATHER, ArmorItem.Type.HELMET,
                    new Item.Properties(),
                    "geo/item/halo.geo.json",
                    "textures/models/races/common/halo.png",
                    ""));

    public static final DeferredItem<ScouterItem> SCOUTER =
            ITEMS.register("scouter", () -> new ScouterItem(
                    ArmorMaterials.IRON,
                    new Item.Properties(),
                    "geo/item/scouter.geo.json",
                    "textures/models/armor/scouter.png"));

    // Pelo GENÉRICO (S5, 2026-10-01): UN item para cualquier peinado del catálogo de datapack
    // (HairCatalog). El peinado viaja en el componente HAIR_STYLE del stack virtual que construye
    // HairResolver, y de ahí salen modelo y textura en cada render. Un peinado nuevo = geo + PNG +
    // JSON en zenkai_hair_styles, sin registrar nada aquí. La geo/textura de abajo son solo el
    // respaldo si el componente falta o apunta a un peinado que no existe.
    public static final Supplier<GeoLayerArmorItem> HAIR =
            ITEMS.register("hair", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.HELMET,
                            new Item.Properties(),
                            "geo/hair/classic.geo.json",
                            "textures/customization/hair/classic.png",
                            ""
                    ).channel(GeoLayerArmorItem.ColorChannel.HAIR)
                     .stackModel(com.hmc.zenkai.feature.race.hair.HairStacks::model)
                     .stackTexture(com.hmc.zenkai.feature.race.hair.HairStacks::texture));

    // Cola de Saiyan (dos variantes cosméticas, ver TailResolver/TailGeoLayer).
    // CHESTPLATE y NO LEGGINGS/HELMET — no es un capricho, es un requisito real de GeckoLib:
    // GeoArmorRenderer.applyBoneVisibilityBySlot() solo muestra los huesos "armorRightLeg"/
    // "armorLeftLeg" durante el pase de LEGGINGS (comprobado decompilando geckolib-neoforge-
    // 4.8.4.jar), NUNCA "armorBody". Como el hueso raíz de la cola ("cola"/"colacintura") cuelga
    // de "torso" → "armorBody" (mismo patrón que el propio arcosiano, que solo se ve completo
    // porque viste las 4 ranuras a la vez), con LEGGINGS la cola cargaba bien pero quedaba oculta
    // en TODOS los casos sin ningún error en el log — el pase de CHESTPLATE sí muestra armorBody
    // (+brazos). HEAD queda descartado aparte porque esa ranura ya la comparten pelo+halo+scouter
    // en secuencia. La ranura vanilla sigue siendo solo el "vehículo" que usa HumanoidArmorLayer
    // para invocar al renderer de GeckoLib — la geometría real la pone el .geo.json propio (Halo
    // ya lo demuestra: HELMET pero flota sobre la cabeza, no "es" un casco).
    // Sin canal de tinte propio (NONE, el default): el color de la cola no depende de la piel
    // ni del pelo elegidos por el jugador, siempre lo pone TailResolver vía DYED_COLOR según la
    // forma activa (ver GeoLayerArmorRenderer.getRenderColor y FormDef.tailRgb).
    public static final Supplier<GeoLayerArmorItem> TAIL_LOOSE =
            ITEMS.register("tail_loose", () ->
                    new GeoLayerArmorItem(ModArmorMaterials.RACE_ARMOR_MATERIAL, ArmorItem.Type.CHESTPLATE,
                            new Item.Properties(),
                            "geo/tail/tail_loose.geo.json",
                            "textures/customization/tail/tail_loose.png",
                            "animations/races/tail_loose.animation.json"
                    ));

    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
        registerLegacyAliases();
    }
}