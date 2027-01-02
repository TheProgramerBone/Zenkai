package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.data.worldgen.features.FeatureUtils;
import net.minecraft.data.worldgen.placement.PlacementUtils;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.ConfiguredFeature;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.WeightedPlacedFeature;
import net.minecraft.world.level.levelgen.feature.configurations.*;
import net.minecraft.world.level.levelgen.feature.featuresize.TwoLayersFeatureSize;
import com.hmc.zenkai.worldgen.AjisaFoliagePlacer;
import com.hmc.zenkai.worldgen.AjisaTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.GiantTrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.featuresize.FeatureSize;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;
import net.minecraft.world.level.levelgen.structure.templatesystem.RuleTest;
import net.minecraft.world.level.levelgen.structure.templatesystem.TagMatchTest;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.List;

/**
 * Cadena de worldgen: CF -> PF -> BM (configured feature, placed feature, biome modifier).
 * Aquí se define QUÉ se genera y de qué tamaño; el DÓNDE y el CUÁNTO viven en
 * ModPlacedFeatures, y a qué biomas llega, en ModBiomeModifiers.
 *
 * Sobre el segundo parámetro float de OreConfiguration (discardChanceOnAirExposure): NO
 * regula cuánto mineral hay. Solo descarta los bloques de la veta que quedan tocando aire,
 * que bajo tierra son una minoría. Su efecto real es si la veta ASOMA en la pared de una
 * cueva o hay que picarla a ciegas. Por eso las variantes "que se buscan" van a 0.0F y las
 * de fondo a 0.5F.
 */
public class ModConfiguredFeatures {

    // ── Katchin ──────────────────────────────────────────────────────────────
    /** Overworld genérico. Calibrado contra el diamante. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> KATCHIN_ORE_KEY         = registerKey("katchin_ore");
    /** Rocky wasteland. Calibrado contra el oro y visible en cuevas. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> KATCHIN_ORE_EXPOSED_KEY = registerKey("katchin_ore_exposed");
    /** HFIL, el subsuelo del Otherworld. Calibrado contra el hierro. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> KATCHIN_ORE_OW_KEY      = registerKey("katchin_ore_otherworld");
    /** Solo hfil_blood_shore, se SUMA a KATCHIN_ORE_OW_KEY — veta mayor, mismo patrón que KATCHIN_ORE_EXPOSED_KEY. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> KATCHIN_ORE_OW_EXPOSED_KEY = registerKey("katchin_ore_otherworld_exposed");
    /** Islas flotantes del Otherworld. Veta pequeña, ver abajo. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> KATCHIN_ORE_SKY_KEY     = registerKey("katchin_ore_sky");

    // ── Otherworld ───────────────────────────────────────────────────────────
    public static final ResourceKey<ConfiguredFeature<?, ?>> OTHERWORLD_CLOUDS_KEY = registerKey("otherworld_clouds");

    // ── Decoración de biomas sin árboles ────────────────────────────────────
    /** Tronco caído, madera vanilla. Ver FallenLogFeature. Compartida por rocky_wasteland
     *  y los 3 biomas de HFIL — el reparto de rareza vive en ModPlacedFeatures. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> FALLEN_LOG_KEY = registerKey("fallen_log");

    /** Clúster de pinchos altos del HFIL. Ver HfilSpikeFeature. Solo hfil_needle_wastes hoy (ver
     *  ModBiomeGen) — el reparto de rareza vive en ModPlacedFeatures. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_SPIKE_KEY = registerKey("hfil_spike");

    /** Misma forma que HFIL_SPIKE_KEY pero con la roca cálida de las dunas (ver
     *  ModFeatures.HFIL_CINDER_SPIKE) — exclusiva de hfil_cinder_dunes. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_CINDER_SPIKE_KEY = registerKey("hfil_cinder_spike");

    /** Cañón de agujas rocosas (hoodoos/mesas) de rocky_wasteland. Ver RockyWastelandSpireFeature
     *  — el reparto de rareza vive en ModPlacedFeatures. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> ROCKY_WASTELAND_SPIRE_KEY = registerKey("rocky_wasteland_spire");

    /** Montón de huesos/calavera del HFIL. Ver HfilBonePileFeature. Los 3 biomas HFIL — el
     *  reparto de rareza vive en ModPlacedFeatures. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_BONE_PILE_KEY = registerKey("hfil_bone_pile");

    /** Afloramiento de Katchin visible en superficie del HFIL, DELIBERADO — ver
     *  HfilOreBoulderFeature. Los 3 biomas HFIL, el reparto de rareza (más frecuente en
     *  blood_shore, más raro en needle_wastes/cinder_dunes) vive en ModPlacedFeatures. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_BOULDER_KEY = registerKey("hfil_ore_boulder");

    /** Menas propias del HFIL (HfilOres): las mismas configuraciones que la vanilla (tamaño y
     *  descarte al aire), cada una con un objetivo por piedra del HFIL. Sustituyen a
     *  BiomeDefaultFeatures.addDefaultOres en ModBiomeGen.hfilBase. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_COAL           = registerKey("hfil_ore_coal");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_COAL_BURIED    = registerKey("hfil_ore_coal_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_IRON           = registerKey("hfil_ore_iron");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_IRON_SMALL     = registerKey("hfil_ore_iron_small");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_GOLD_BURIED    = registerKey("hfil_ore_gold_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_REDSTONE       = registerKey("hfil_ore_redstone");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_DIAMOND_SMALL  = registerKey("hfil_ore_diamond_small");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_DIAMOND_MEDIUM = registerKey("hfil_ore_diamond_medium");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_DIAMOND_LARGE  = registerKey("hfil_ore_diamond_large");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_DIAMOND_BURIED = registerKey("hfil_ore_diamond_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_LAPIS          = registerKey("hfil_ore_lapis");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_LAPIS_BURIED   = registerKey("hfil_ore_lapis_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ORE_COPPER_SMALL   = registerKey("hfil_ore_copper_small");

    /** Mojones y pozas de Beppu (propuestas C y A). Ver sus features en worldgen/. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_CAIRNS_KEY = registerKey("hfil_cairns");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_BOILING_POOL_KEY = registerKey("hfil_boiling_pool");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_MUD_POT_KEY = registerKey("hfil_mud_pot");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_GEYSER_KEY = registerKey("hfil_geyser");
    /** Propuestas E, F y G. Ver HfilSulfurFieldFeature / HfilGasCraterFeature / HfilOniCauldronFeature. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_SULFUR_FIELD_KEY = registerKey("hfil_sulfur_field");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_GAS_CRATER_KEY = registerKey("hfil_gas_crater");
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_ONI_CAULDRON_KEY = registerKey("hfil_oni_cauldron");    /** Lago de sangre congelada (propuesta D). Ver HfilFrozenLakeFeature. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_FROZEN_LAKE_KEY = registerKey("hfil_frozen_lake");
    /** Janemba Rift: el paisaje de la referencia de Fusion Reborn, por escalas (ver sus Feature). */
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_MOUND_KEY = registerKey("janemba_mound");
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_SPIRE_KEY = registerKey("janemba_spire");
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_RIDGE_KEY = registerKey("janemba_ridge");
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_RIB_KEY = registerKey("janemba_rib");
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_ORB_KEY = registerKey("janemba_orb");
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_DOME_KEY = registerKey("janemba_dome");
    public static final ResourceKey<ConfiguredFeature<?, ?>> JANEMBA_NUB_KEY = registerKey("janemba_nub");
    /** Terrazas de Pamukkale (propuesta B). Ver HfilTerraceFeature. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_TERRACES_KEY = registerKey("hfil_terraces");

    /** Charco de "sangre" (agua vainilla — el tinte lo pone WATER_COLOR del bioma, ver
     *  ModBiomeGen.hfilEffects). Compartido por los 3 biomas HFIL, en el mismo paso LAKES que
     *  ya usan los lagos de lava de BiomeDefaultFeatures.addDefaultCarversAndLakes — al ser dos
     *  features independientes en el mismo paso, se intercalan solas por el terreno sin
     *  necesitar lógica propia que alterne entre una y otra. Fase 5 del rework (ver
     *  Guía: mundo/worldgen.md): usa HfilBloodPoolFeature en vez de
     *  Feature.LAKE — LakeFeature.Configuration solo expone fluido+barrier, no la forma del
     *  hueco, y en juego se veía como un disco tapado en vez de un charco abierto. Ver
     *  HfilBloodPoolFeature para el detalle. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> HFIL_LAKE_BLOOD_KEY = registerKey("hfil_lake_blood");

    // ── Namek: menas ─────────────────────────────────────────────────────────
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_COAL            = registerKey("namek_coal");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_COAL_BURIED     = registerKey("namek_coal_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_IRON            = registerKey("namek_iron");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_IRON_SMALL      = registerKey("namek_iron_small");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_COPPER          = registerKey("namek_copper");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_GOLD            = registerKey("namek_gold");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_GOLD_BURIED     = registerKey("namek_gold_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_REDSTONE        = registerKey("namek_redstone");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_LAPIS           = registerKey("namek_lapis");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_DIAMOND_SMALL   = registerKey("namek_diamond_small");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_DIAMOND_MEDIUM  = registerKey("namek_diamond_medium");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_DIAMOND_LARGE   = registerKey("namek_diamond_large");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_DIAMOND_BURIED  = registerKey("namek_diamond_buried");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CRYSTAL_ORE     = registerKey("namek_crystal_ore");
    public static final ResourceKey<ConfiguredFeature<?, ?>> ENERGY_CRYSTAL_ORE    = registerKey("energy_crystal_ore");
    public static final ResourceKey<ConfiguredFeature<?, ?>> SACRED_STONE_ORE      = registerKey("sacred_stone_ore");

    /** Agujas de roca de Namek. Ver NamekSpireFeature. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_SPIRE_KEY = registerKey("namek_spire");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CRYSTAL_OUTCROP_KEY = registerKey("namek_crystal_outcrop");

    // ── Namek: vegetación ────────────────────────────────────────────────────
    /** Ajisa mediana: la del sapling (tronco fino y curvo, copa en bola). */
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_TREE         = registerKey("ajisa_tree");
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_SMALL        = registerKey("ajisa_small");
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_LARGE        = registerKey("ajisa_large");
    /** Mezclas por bioma: lo que de verdad se coloca en el mundo (pequeñas, medianas y grandes con su peso). */
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_MIX_LIGHT    = registerKey("ajisa_mix_light");
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_MIX_FOREST   = registerKey("ajisa_mix_forest");
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_MIX_GIANT    = registerKey("ajisa_mix_giant");
    /** Árbol de pantano (madera «mire»): tronco 2×2 y copa ancha y baja. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> MIRE_TREE          = registerKey("mire_tree");
    public static final ResourceKey<ConfiguredFeature<?, ?>> AJISA_FLOWER_PATCH = registerKey("ajisa_flower_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_GRASS_PATCH  = registerKey("namek_grass_patch");
    /** Mismas matas con más (90 %) o menos (70 %) planta propia que la vainilla: la proporción cambia por bioma. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_GRASS_PATCH_HIGH = registerKey("namek_grass_patch_high");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_GRASS_PATCH_LOW  = registerKey("namek_grass_patch_low");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_RUSH_PATCH       = registerKey("namek_rush_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_LAMP_PATCH       = registerKey("namek_lamp_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_ALGAE_KEY        = registerKey("namek_algae");
    // Segunda tanda
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_BERRY_PATCH      = registerKey("namek_berry_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_BELLFLOWER_PATCH = registerKey("namek_bellflower_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_STAR_PATCH       = registerKey("namek_star_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_LICHEN           = registerKey("namek_lichen");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_HEALING_POOL     = registerKey("namek_healing_pool");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CAVE_POCKET      = registerKey("namek_cave_pocket");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CAVE_FERN        = registerKey("namek_cave_fern");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CAVE_LAMP        = registerKey("namek_cave_lamp");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CAVE_MOSS        = registerKey("namek_cave_moss");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_NEST             = registerKey("namek_nest");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_GROTTO           = registerKey("namek_grotto");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CAVE_LIFE        = registerKey("namek_cave_life");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_ROOT_CAVE        = registerKey("namek_root_cave");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_ROOT_HALL        = registerKey("namek_root_hall");
    /** Vetas de relleno: rompen el marrón único del subsuelo, como la grava y la tierra de vainilla. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_VEIN_GRAVEL      = registerKey("namek_vein_gravel");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_VEIN_DIRT        = registerKey("namek_vein_dirt");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_SPRING_WATER     = registerKey("namek_spring_water");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_SPRING_LAVA      = registerKey("namek_spring_lava");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_CAVE_ALGAE       = registerKey("namek_cave_algae");
    /** Plantas bajas y acuáticas (1b): bloques de vainilla que se tiñen con la paleta del bioma. */
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_TALL_GRASS_PATCH = registerKey("namek_tall_grass_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_FERN_PATCH   = registerKey("namek_fern_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_REEDS_PATCH  = registerKey("namek_reeds_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_LILY_PATCH   = registerKey("namek_lily_patch");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_SEAGRASS     = registerKey("namek_seagrass");
    public static final ResourceKey<ConfiguredFeature<?, ?>> NAMEK_KELP         = registerKey("namek_kelp");

    private static TreeConfiguration ajisaTree(TrunkPlacer trunk, FoliagePlacer foliage, FeatureSize size) {
        return new TreeConfiguration.TreeConfigurationBuilder(
                BlockStateProvider.simple(ModBlocks.AJISA_LOG.get()), trunk,
                BlockStateProvider.simple(ModBlocks.AJISA_LEAVES.get()), foliage, size)
                .decorators(List.of(new com.hmc.zenkai.worldgen.FarLeavesDecorator(ModBlocks.AJISA_LEAVES.get().defaultBlockState())))
                .ignoreVines().build();
    }

    /** Parche de plantas para suelo de cueva: solo en aire (la supervivencia la comprueba cada bloque). */
    private static net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration cavePatch(
            int tries, int xz, int y, BlockStateProvider block) {
        return new net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration(tries, xz, y,
                PlacementUtils.filtered(Feature.SIMPLE_BLOCK, new SimpleBlockConfiguration(block),
                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.ONLY_IN_AIR_PREDICATE));
    }

    public static void bootstrap(BootstrapContext<ConfiguredFeature<?, ?>> context) {
        RuleTest stoneReplaceables     = new TagMatchTest(BlockTags.STONE_ORE_REPLACEABLES);
        RuleTest deepslateReplaceables = new TagMatchTest(BlockTags.DEEPSLATE_ORE_REPLACEABLES);

        // ── Katchin ──────────────────────────────────────────────────────────
        // DOS objetivos: piedra y deepslate. Hacen falta los dos porque la banda del overworld
        // va de y=-144 a y=16, o sea casi entera por debajo de la transición a deepslate. Con
        // solo stoneReplaceables no saldría prácticamente nada donde más se busca.
        List<OreConfiguration.TargetBlockState> katchinOres = List.of(
                OreConfiguration.target(stoneReplaceables,
                        ModBlocks.KATCHIN_ORE.get().defaultBlockState()),
                OreConfiguration.target(deepslateReplaceables,
                        ModBlocks.DEEPSLATE_KATCHIN_ORE.get().defaultBlockState()));

        // Overworld genérico: veta de 6 con descarte del 50% al aire. No la encuentras
        // paseando por una cueva; hay que picar. Es el goteo, no la fuente.
        register(context, KATCHIN_ORE_KEY, Feature.ORE,
                new OreConfiguration(katchinOres, 6, 0.5F));

        // Rocky wasteland: veta mayor y SIN descarte. Esa es la diferencia real del bioma —
        // aquí el katchin se ve en la pared de la cueva. Se SUMA a la genérica, no la
        // sustituye: el bioma está en is_overworld y recibe las dos.
        register(context, KATCHIN_ORE_EXPOSED_KEY, Feature.ORE,
                new OreConfiguration(katchinOres, 9, 0.0F));

        // Otherworld (HFIL): UN solo objetivo porque el default_block de esa dimensión es un
        // único bloque en el rango entero (HFIL_SCORCHED_STONE desde el rediseño de atmósfera,
        // ver ModBlocks) — no hay deepslate que reemplazar, así que DEEPSLATE_KATCHIN_ORE
        // es exclusivo del overworld. Veta de 9 para igualar al hierro: vainilla reparte
        // 10x9 + 10x4 = 130 en la franja profunda y aquí son 15 tiradas x 9 = 135.
        // Desde 2026-10-02 con un objetivo POR PIEDRA del HFIL (variantes de HfilOres), no el
        // katchin_ore de fondo gris: misma regla que el resto de menas del HFIL.
        register(context, KATCHIN_ORE_OW_KEY, Feature.ORE, new OreConfiguration(
                hfilTargets(HfilOres.Type.KATCHIN), 9, 0.0F));

        // hfil_blood_shore: veta mayor, se SUMA a KATCHIN_ORE_OW_KEY (no la sustituye) — mismo
        // patrón que KATCHIN_ORE_EXPOSED_KEY con la genérica del overworld. Refuerza a propósito
        // la peculiaridad "se ve mineral en la costa de sangre" (que ya salía sola de la
        // surface_rule, floor=HFIL_SCORCHED_STONE sin capa de tierra encima en este bioma).
        register(context, KATCHIN_ORE_OW_EXPOSED_KEY, Feature.ORE, new OreConfiguration(
                hfilTargets(HfilOres.Type.KATCHIN), 12, 0.0F));

        // Islas flotantes: mismo objetivo que HFIL pero NO su tamaño, y por eso es una
        // configured feature aparte. En una plataforma de pocos bloques de grosor una veta de
        // 9 no cabe: asoma por las dos caras y la isla queda con costra de mineral.
        register(context, KATCHIN_ORE_SKY_KEY, Feature.ORE, new OreConfiguration(
                List.of(OreConfiguration.target(stoneReplaceables,
                        ModBlocks.KATCHIN_ORE.get().defaultBlockState())), 4, 0.0F));

        // ── Otherworld ───────────────────────────────────────────────────────
        register(context, OTHERWORLD_CLOUDS_KEY,
                ModFeatures.CLOUD_LAYER.get(), NoneFeatureConfiguration.INSTANCE);

        // ── Decoración de biomas sin árboles ─────────────────────────────────
        register(context, FALLEN_LOG_KEY,
                ModFeatures.FALLEN_LOG.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_SPIKE_KEY,
                ModFeatures.HFIL_SPIKE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_CINDER_SPIKE_KEY,
                ModFeatures.HFIL_CINDER_SPIKE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_CRYSTAL_OUTCROP_KEY,
                ModFeatures.NAMEK_CRYSTAL_OUTCROP.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_SPIRE_KEY,
                ModFeatures.NAMEK_SPIRE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, ROCKY_WASTELAND_SPIRE_KEY,
                ModFeatures.ROCKY_WASTELAND_SPIRE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_BONE_PILE_KEY,
                ModFeatures.HFIL_BONE_PILE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_ORE_BOULDER_KEY,
                ModFeatures.HFIL_ORE_BOULDER.get(), NoneFeatureConfiguration.INSTANCE);
        // Menas del HFIL: tamaño y descarte calcados de OreFeatures vanilla.
        hfilOre(context, HFIL_ORE_COAL,           HfilOres.Type.COAL,     17, 0.0F);
        hfilOre(context, HFIL_ORE_COAL_BURIED,    HfilOres.Type.COAL,     17, 0.5F);
        hfilOre(context, HFIL_ORE_IRON,           HfilOres.Type.IRON,      9, 0.0F);
        hfilOre(context, HFIL_ORE_IRON_SMALL,     HfilOres.Type.IRON,      4, 0.0F);
        hfilOre(context, HFIL_ORE_GOLD_BURIED,    HfilOres.Type.GOLD,      9, 0.5F);
        hfilOre(context, HFIL_ORE_REDSTONE,       HfilOres.Type.REDSTONE,  8, 0.0F);
        hfilOre(context, HFIL_ORE_DIAMOND_SMALL,  HfilOres.Type.DIAMOND,   4, 0.5F);
        hfilOre(context, HFIL_ORE_DIAMOND_MEDIUM, HfilOres.Type.DIAMOND,   8, 0.5F);
        hfilOre(context, HFIL_ORE_DIAMOND_LARGE,  HfilOres.Type.DIAMOND,  12, 0.7F);
        hfilOre(context, HFIL_ORE_DIAMOND_BURIED, HfilOres.Type.DIAMOND,   8, 1.0F);
        hfilOre(context, HFIL_ORE_LAPIS,          HfilOres.Type.LAPIS,     7, 0.0F);
        hfilOre(context, HFIL_ORE_LAPIS_BURIED,   HfilOres.Type.LAPIS,     7, 1.0F);
        hfilOre(context, HFIL_ORE_COPPER_SMALL,   HfilOres.Type.COPPER,   10, 0.0F);

        register(context, HFIL_CAIRNS_KEY,
                ModFeatures.HFIL_CAIRNS.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_BOILING_POOL_KEY,
                ModFeatures.HFIL_BOILING_POOL.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_MUD_POT_KEY,
                ModFeatures.HFIL_MUD_POT.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_GEYSER_KEY,
                ModFeatures.HFIL_GEYSER.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_TERRACES_KEY,
                ModFeatures.HFIL_TERRACES.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_FROZEN_LAKE_KEY,
                ModFeatures.HFIL_FROZEN_LAKE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_MOUND_KEY, ModFeatures.JANEMBA_MOUND.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_SPIRE_KEY, ModFeatures.JANEMBA_SPIRE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_RIDGE_KEY, ModFeatures.JANEMBA_RIDGE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_RIB_KEY, ModFeatures.JANEMBA_RIB.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_ORB_KEY, ModFeatures.JANEMBA_ORB.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_DOME_KEY, ModFeatures.JANEMBA_DOME.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, JANEMBA_NUB_KEY, ModFeatures.JANEMBA_NUB.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_SULFUR_FIELD_KEY,
                ModFeatures.HFIL_SULFUR_FIELD.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_GAS_CRATER_KEY,
                ModFeatures.HFIL_GAS_CRATER.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, HFIL_ONI_CAULDRON_KEY,
                ModFeatures.HFIL_ONI_CAULDRON.get(), NoneFeatureConfiguration.INSTANCE);
        // Ya NO es Feature.LAKE (ver comentario de la key arriba) — HfilBloodPoolFeature cava y
        // rellena a mano, sin capa de barrier por encima del agua, para que el charco quede
        // siempre abierto en vez de tapado.
        register(context, HFIL_LAKE_BLOOD_KEY,
                ModFeatures.HFIL_BLOOD_POOL.get(), NoneFeatureConfiguration.INSTANCE);

        // ── Namek: menas ─────────────────────────────────────────────────────
        // Cada una apunta al tag PROPIO: ningún mod que añada menas al overworld puede colarse
        // en Namek, y estas no pueden aparecer en el overworld.
        RuleTest namekRock = new TagMatchTest(ModTags.Blocks.NAMEKIAN_ORE_REPLACEABLES);

        namekOre(context, NAMEK_VEIN_GRAVEL,    namekRock, ModBlocks.NAMEKIAN_GRAVEL,       33, 0.0F);
        namekOre(context, NAMEK_VEIN_DIRT,      namekRock, ModBlocks.NAMEKIAN_DIRT,         33, 0.0F);
        namekOre(context, NAMEK_COAL,           namekRock, ModBlocks.NAMEKIAN_COAL_ORE,     17, 0.0F);
        namekOre(context, NAMEK_COAL_BURIED,    namekRock, ModBlocks.NAMEKIAN_COAL_ORE,     17, 0.5F);
        namekOre(context, NAMEK_IRON,           namekRock, ModBlocks.NAMEKIAN_IRON_ORE,      9, 0.0F);
        namekOre(context, NAMEK_IRON_SMALL,     namekRock, ModBlocks.NAMEKIAN_IRON_ORE,      4, 0.0F);
        namekOre(context, NAMEK_COPPER,         namekRock, ModBlocks.NAMEKIAN_COPPER_ORE,   10, 0.0F);
        namekOre(context, NAMEK_GOLD,           namekRock, ModBlocks.NAMEKIAN_GOLD_ORE,      9, 0.0F);
        namekOre(context, NAMEK_GOLD_BURIED,    namekRock, ModBlocks.NAMEKIAN_GOLD_ORE,      9, 0.5F);
        namekOre(context, NAMEK_REDSTONE,       namekRock, ModBlocks.NAMEKIAN_REDSTONE_ORE,  8, 0.0F);
        namekOre(context, NAMEK_LAPIS,          namekRock, ModBlocks.NAMEKIAN_LAPIS_ORE,     7, 0.0F);
        namekOre(context, NAMEK_DIAMOND_SMALL,  namekRock, ModBlocks.NAMEKIAN_DIAMOND_ORE,   4, 0.5F);
        namekOre(context, NAMEK_DIAMOND_MEDIUM, namekRock, ModBlocks.NAMEKIAN_DIAMOND_ORE,   8, 0.5F);
        namekOre(context, NAMEK_DIAMOND_LARGE,  namekRock, ModBlocks.NAMEKIAN_DIAMOND_ORE,  12, 0.7F);
        namekOre(context, NAMEK_DIAMOND_BURIED, namekRock, ModBlocks.NAMEKIAN_DIAMOND_ORE,   8, 1.0F);
        namekOre(context, NAMEK_CRYSTAL_ORE,    namekRock, ModBlocks.NAMEK_CRYSTAL_ORE,      4, 0.0F);
        namekOre(context, ENERGY_CRYSTAL_ORE,   namekRock, ModBlocks.ENERGY_CRYSTAL_ORE,     4, 0.5F);
        namekOre(context, SACRED_STONE_ORE,     namekRock, ModBlocks.SACRED_STONE_ORE,      12, 0.0F);

        // ── Namek: vegetación ────────────────────────────────────────────────
        // Ajisa canon: tronco fino y curvo, copa en bola. Tres tamaños con piezas de vanilla (sin placers propios).
        register(context, AJISA_SMALL, Feature.TREE, ajisaTree(
                new AjisaTrunkPlacer(5, 2, 1, 0),
                new AjisaFoliagePlacer(ConstantInt.of(2), ConstantInt.of(1)),
                new TwoLayersFeatureSize(1, 0, 2)));
        register(context, AJISA_TREE, Feature.TREE, ajisaTree(
                new AjisaTrunkPlacer(10, 3, 1, 0),
                new AjisaFoliagePlacer(ConstantInt.of(3), ConstantInt.of(2)),
                new TwoLayersFeatureSize(1, 0, 2)));
        register(context, AJISA_LARGE, Feature.TREE, ajisaTree(
                new AjisaTrunkPlacer(18, 4, 2, 1),
                new AjisaFoliagePlacer(ConstantInt.of(5), ConstantInt.of(4)),
                new TwoLayersFeatureSize(2, 0, 4)));

        var smallP = PlacementUtils.inlinePlaced(context.lookup(Registries.CONFIGURED_FEATURE).getOrThrow(AJISA_SMALL));
        var mediumP = PlacementUtils.inlinePlaced(context.lookup(Registries.CONFIGURED_FEATURE).getOrThrow(AJISA_TREE));
        var largeP = PlacementUtils.inlinePlaced(context.lookup(Registries.CONFIGURED_FEATURE).getOrThrow(AJISA_LARGE));
        register(context, AJISA_MIX_LIGHT, Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(List.of(
                new WeightedPlacedFeature(mediumP, 0.25F)), smallP));
        register(context, AJISA_MIX_FOREST, Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(List.of(
                new WeightedPlacedFeature(largeP, 0.12F), new WeightedPlacedFeature(mediumP, 0.40F)), smallP));
        register(context, AJISA_MIX_GIANT, Feature.RANDOM_SELECTOR, new RandomFeatureConfiguration(List.of(
                new WeightedPlacedFeature(largeP, 0.55F), new WeightedPlacedFeature(mediumP, 0.30F)), smallP));

        // Árbol de pantano: tronco gigante 2×2 con una copa elíptica de 15 de ancho y ~5 de alto.
        register(context, MIRE_TREE, Feature.TREE, new TreeConfiguration.TreeConfigurationBuilder(
                BlockStateProvider.simple(ModBlocks.MIRE_LOG.get()),
                new GiantTrunkPlacer(6, 2, 2),
                BlockStateProvider.simple(ModBlocks.MIRE_LEAVES.get()),
                new AjisaFoliagePlacer(ConstantInt.of(7), ConstantInt.of(2), 35),
                new TwoLayersFeatureSize(1, 1, 2))
                .decorators(List.of(new com.hmc.zenkai.worldgen.FarLeavesDecorator(ModBlocks.MIRE_LEAVES.get().defaultBlockState()),
                        new com.hmc.zenkai.worldgen.MossVinesDecorator(0.06f, 5),
                        new com.hmc.zenkai.worldgen.MireRootsDecorator()))
                .ignoreVines().build());

        // Flor de ajisa: mata de hasta 32 intentos, como las flores de vainilla.
        register(context, AJISA_FLOWER_PATCH, Feature.FLOWER,
                FeatureUtils.simpleRandomPatchConfiguration(32,
                        PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                                new SimpleBlockConfiguration(
                                        BlockStateProvider.simple(ModBlocks.AJISA_FLOWER.get())))));

        // Plantas bajas (1b, 2026-12-15): mata de rocío / tallo cian / helecho espiral PROPIOS, con la vainilla de relleno
        // (pedido del usuario: bajar la proporción de la vainilla sin quitarla). Peso propio : vainilla = 85:15 de base, 90:10
        // en el bosque gigante y 70:30 en colinas, agujas y orilla. Se tiñen con la hierba del bioma, igual que la vainilla.
        register(context, NAMEK_GRASS_PATCH, Feature.RANDOM_PATCH, grassPatch(32, ModBlocks.NAMEK_DEW_TUFT.get(), 85, Blocks.SHORT_GRASS, 15));
        register(context, NAMEK_GRASS_PATCH_HIGH, Feature.RANDOM_PATCH, grassPatch(32, ModBlocks.NAMEK_DEW_TUFT.get(), 90, Blocks.SHORT_GRASS, 10));
        register(context, NAMEK_GRASS_PATCH_LOW, Feature.RANDOM_PATCH, grassPatch(32, ModBlocks.NAMEK_DEW_TUFT.get(), 70, Blocks.SHORT_GRASS, 30));

        // Planta alta y helecho (doble altura: SIMPLE_BLOCK pone la mitad de arriba solo).
        register(context, NAMEK_TALL_GRASS_PATCH, Feature.RANDOM_PATCH, grassPatch(24, ModBlocks.NAMEK_CYAN_STALK.get(), 85, Blocks.TALL_GRASS, 15));
        register(context, NAMEK_FERN_PATCH, Feature.RANDOM_PATCH, grassPatch(20, ModBlocks.NAMEK_SPIRAL_FERN.get(), 85, Blocks.FERN, 15));

        // Junco azul: pegado al agua (una de las cuatro casillas vecinas del suelo es agua), como la caña de vainilla.
        register(context, NAMEK_RUSH_PATCH, Feature.RANDOM_PATCH,
                FeatureUtils.simpleRandomPatchConfiguration(16,
                        PlacementUtils.filtered(Feature.SIMPLE_BLOCK,
                                new SimpleBlockConfiguration(BlockStateProvider.simple(ModBlocks.NAMEK_BLUE_RUSH.get())),
                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.allOf(
                                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.ONLY_IN_AIR_PREDICATE,
                                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.anyOf(
                                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesFluids(new net.minecraft.core.Vec3i(1, -1, 0), net.minecraft.world.level.material.Fluids.WATER),
                                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesFluids(new net.minecraft.core.Vec3i(-1, -1, 0), net.minecraft.world.level.material.Fluids.WATER),
                                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesFluids(new net.minecraft.core.Vec3i(0, -1, 1), net.minecraft.world.level.material.Fluids.WATER),
                                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesFluids(new net.minecraft.core.Vec3i(0, -1, -1), net.minecraft.world.level.material.Fluids.WATER))))));

        // Hongo lámpara: matas pequeñas y densas (el hongo se sostiene sobre cualquier suelo firme: ver NamekLampMushroomBlock).
        register(context, NAMEK_LAMP_PATCH, Feature.RANDOM_PATCH,
                new RandomPatchConfiguration(10, 5, 2,
                        PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                                new SimpleBlockConfiguration(BlockStateProvider.simple(ModBlocks.NAMEK_LAMP_MUSHROOM.get())))));

        // Arbusto de baya: unos pocos, casi siempre ya con fruta (el pasto de los herbívoros).
        register(context, NAMEK_BERRY_PATCH, Feature.RANDOM_PATCH,
                FeatureUtils.simpleRandomPatchConfiguration(6,
                        PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                                new SimpleBlockConfiguration(new net.minecraft.world.level.levelgen.feature.stateproviders.WeightedStateProvider(
                                        net.minecraft.util.random.SimpleWeightedRandomList.<net.minecraft.world.level.block.state.BlockState>builder()
                                                .add(ModBlocks.NAMEK_BERRY_BUSH.get().defaultBlockState()
                                                        .setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 3), 3)
                                                .add(ModBlocks.NAMEK_BERRY_BUSH.get().defaultBlockState()
                                                        .setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 2), 1))))));
        // Flores: como la flor de ajisa (mata de hasta 32 intentos).
        register(context, NAMEK_BELLFLOWER_PATCH, Feature.FLOWER,
                FeatureUtils.simpleRandomPatchConfiguration(32, PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                        new SimpleBlockConfiguration(BlockStateProvider.simple(ModBlocks.NAMEK_BELLFLOWER.get())))));
        register(context, NAMEK_STAR_PATCH, Feature.FLOWER,
                FeatureUtils.simpleRandomPatchConfiguration(32, PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                        new SimpleBlockConfiguration(BlockStateProvider.simple(ModBlocks.NAMEK_STAR_FLOWER.get())))));
        // Liquen de roca: se pega a las caras de la piedra namek (paredes de colinas y agujas), buscando hasta 12 bloques.
        register(context, NAMEK_LICHEN, Feature.MULTIFACE_GROWTH,
                new net.minecraft.world.level.levelgen.feature.configurations.MultifaceGrowthConfiguration(
                        (net.minecraft.world.level.block.MultifaceBlock) ModBlocks.NAMEK_ROCK_LICHEN.get(), 12, true, true, true, 0.5F,
                        net.minecraft.core.HolderSet.direct(ModBlocks.NAMEKIAN_STONE.get().builtInRegistryHolder(),
                                ModBlocks.NAMEKIAN_COBBLESTONE.get().builtInRegistryHolder())));

        // Alga de Namek: una llamada = un intento (ver NamekAlgaeFeature).
        register(context, NAMEK_ALGAE_KEY, ModFeatures.NAMEK_ALGAE.get(), NoneFeatureConfiguration.INSTANCE);

        // ── Cuevas de Namek (1d). Los parches no llevan heightmap: el placed feature les da el punto con environment_scan.
        register(context, NAMEK_HEALING_POOL, ModFeatures.NAMEK_HEALING_POOL.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_CAVE_POCKET, ModFeatures.NAMEK_CAVE_POCKET.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_CAVE_ALGAE, ModFeatures.NAMEK_CAVE_ALGAE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_CAVE_FERN, Feature.RANDOM_PATCH, cavePatch(24, 5, 2,
                BlockStateProvider.simple(ModBlocks.NAMEK_SPIRAL_FERN.get())));
        register(context, NAMEK_CAVE_LAMP, Feature.RANDOM_PATCH, cavePatch(10, 4, 2,
                BlockStateProvider.simple(ModBlocks.NAMEK_LAMP_MUSHROOM.get())));
        register(context, NAMEK_NEST, ModFeatures.NAMEK_NEST.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_GROTTO, ModFeatures.NAMEK_GROTTO.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_CAVE_LIFE, ModFeatures.NAMEK_CAVE_LIFE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_ROOT_CAVE, ModFeatures.NAMEK_ROOT_CAVE.get(), NoneFeatureConfiguration.INSTANCE);
        register(context, NAMEK_ROOT_HALL, ModFeatures.NAMEK_ROOT_HALL.get(), NoneFeatureConfiguration.INSTANCE);
        // Los manantiales de vainilla solo brotan de piedras de vainilla: en Namek no salía ninguno.
        var springRock = net.minecraft.core.HolderSet.direct(ModBlocks.NAMEKIAN_STONE.get().builtInRegistryHolder(),
                ModBlocks.NAMEKIAN_DIRT.get().builtInRegistryHolder());
        register(context, NAMEK_SPRING_WATER, Feature.SPRING, new net.minecraft.world.level.levelgen.feature.configurations.SpringConfiguration(
                net.minecraft.world.level.material.Fluids.WATER.defaultFluidState(), true, 4, 1, springRock));
        register(context, NAMEK_SPRING_LAVA, Feature.SPRING, new net.minecraft.world.level.levelgen.feature.configurations.SpringConfiguration(
                net.minecraft.world.level.material.Fluids.LAVA.defaultFluidState(), true, 4, 1, springRock));
        register(context, NAMEK_CAVE_MOSS, Feature.BLOCK_COLUMN,
                new net.minecraft.world.level.levelgen.feature.configurations.BlockColumnConfiguration(
                        List.of(net.minecraft.world.level.levelgen.feature.configurations.BlockColumnConfiguration.layer(
                                        net.minecraft.util.valueproviders.UniformInt.of(0, 3),
                                        BlockStateProvider.simple(ModBlocks.NAMEK_MOSS_VINES_PLANT.get())),
                                net.minecraft.world.level.levelgen.feature.configurations.BlockColumnConfiguration.layer(
                                        net.minecraft.util.valueproviders.ConstantInt.of(1),
                                        BlockStateProvider.simple(ModBlocks.NAMEK_MOSS_VINES.get()))),
                        net.minecraft.core.Direction.DOWN,
                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.ONLY_IN_AIR_PREDICATE, true));
        // Juncos: la caña de azúcar de vainilla (se tiñe con la hierba) pegada al agua, como en el pantano vanilla.
        register(context, NAMEK_REEDS_PATCH, Feature.RANDOM_PATCH,
                FeatureUtils.simpleRandomPatchConfiguration(20,
                        PlacementUtils.filtered(Feature.BLOCK_COLUMN,
                                BlockColumnConfiguration.simple(
                                        net.minecraft.util.valueproviders.BiasedToBottomInt.of(2, 4),
                                        BlockStateProvider.simple(Blocks.SUGAR_CANE)),
                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.allOf(net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.ONLY_IN_AIR_PREDICATE,
                                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.wouldSurvive(Blocks.SUGAR_CANE.defaultBlockState(),
                                                net.minecraft.core.BlockPos.ZERO)))));
        // Nenúfares sobre el agua somera.
        register(context, NAMEK_LILY_PATCH, Feature.RANDOM_PATCH,
                new RandomPatchConfiguration(10, 7, 3,
                        PlacementUtils.filtered(Feature.SIMPLE_BLOCK,
                                new SimpleBlockConfiguration(BlockStateProvider.simple(Blocks.LILY_PAD)),
                                net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.allOf(net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesBlocks(Blocks.AIR),
                                        net.minecraft.world.level.levelgen.blockpredicates.BlockPredicate.matchesBlocks(new net.minecraft.core.Vec3i(0, -1, 0), Blocks.WATER)))));
        // Algas del fondo: hierba marina y laminarias de vainilla.
        register(context, NAMEK_SEAGRASS, Feature.SEAGRASS, new ProbabilityFeatureConfiguration(0.3F));
        register(context, NAMEK_KELP, Feature.KELP, FeatureConfiguration.NONE);
    }

    /** Mata de tierra con mezcla ponderada propia:vainilla. {@code tries} = intentos del parche. */
    private static RandomPatchConfiguration grassPatch(int tries, Block own, int ownWeight, Block vanilla, int vanillaWeight) {
        return FeatureUtils.simpleRandomPatchConfiguration(tries,
                PlacementUtils.onlyWhenEmpty(Feature.SIMPLE_BLOCK,
                        new SimpleBlockConfiguration(new net.minecraft.world.level.levelgen.feature.stateproviders.WeightedStateProvider(
                                net.minecraft.util.random.SimpleWeightedRandomList.<net.minecraft.world.level.block.state.BlockState>builder()
                                        .add(own.defaultBlockState(), ownWeight)
                                        .add(vanilla.defaultBlockState(), vanillaWeight)))));
    }

    public static ResourceKey<ConfiguredFeature<?, ?>> registerKey(String name) {
        return ResourceKey.create(Registries.CONFIGURED_FEATURE,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name));
    }

    private static <FC extends FeatureConfiguration, F extends Feature<FC>> void register(
            BootstrapContext<ConfiguredFeature<?, ?>> context,
            ResourceKey<ConfiguredFeature<?, ?>> key, F feature, FC configuration) {
        context.register(key, new ConfiguredFeature<>(feature, configuration));
    }

    /** size = bloques por veta, discard = probabilidad de descartar la veta si está expuesta al aire. */
    /** Una veta del HFIL: un objetivo por piedra (calcinada, pálida, ceniza), cada una con SU
     *  variante de la mena — la veta que cruza dos piedras cambia de fondo, no de mineral. */
    private static void hfilOre(BootstrapContext<ConfiguredFeature<?, ?>> ctx,
                                ResourceKey<ConfiguredFeature<?, ?>> key, HfilOres.Type type,
                                int size, float discardOnAir) {
        register(ctx, key, Feature.ORE, new OreConfiguration(hfilTargets(type), size, discardOnAir));
    }

    /** Un objetivo por piedra del HFIL, cada uno con su variante de la mena. */
    private static List<OreConfiguration.TargetBlockState> hfilTargets(HfilOres.Type type) {
        List<OreConfiguration.TargetBlockState> targets = new java.util.ArrayList<>();
        for (HfilOres.Stone stone : HfilOres.Stone.values()) {
            targets.add(OreConfiguration.target(
                    new net.minecraft.world.level.levelgen.structure.templatesystem.BlockMatchTest(stone.host.get()),
                    HfilOres.get(stone, type).get().defaultBlockState()));
        }
        return targets;
    }

    private static void namekOre(BootstrapContext<ConfiguredFeature<?, ?>> ctx,
                                 ResourceKey<ConfiguredFeature<?, ?>> key,
                                 RuleTest target, DeferredBlock<Block> ore,
                                 int size, float discardOnAir) {
        register(ctx, key, Feature.ORE, new OreConfiguration(
                List.of(OreConfiguration.target(target, ore.get().defaultBlockState())),
                size, discardOnAir));
    }
}