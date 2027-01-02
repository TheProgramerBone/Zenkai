package com.hmc.zenkai.datagen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.conditions.IConditionBuilder;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class ModRecipeProvider extends RecipeProvider implements IConditionBuilder {
    public ModRecipeProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
        super(output, registries);
    }

    @Override
    protected void buildRecipes(@NotNull RecipeOutput recipeOutput) {
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModItems.AJISA_SIGN.get(), 3)
                .pattern("###").pattern("###").pattern(" / ")
                .define('#', ModBlocks.AJISA_PLANKS.get()).define('/', Items.STICK)
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModItems.AJISA_HANGING_SIGN.get(), 6)
                .pattern("C C").pattern("###").pattern("###")
                .define('C', Items.CHAIN).define('#', ModBlocks.STRIPPED_AJISA_LOG.get())
                .unlockedBy("has_stripped_ajisa_log", has(ModBlocks.STRIPPED_AJISA_LOG.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.TRANSPORTATION, ModItems.AJISA_BOAT.get())
                .pattern("# #").pattern("###").define('#', ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);
        ShapelessRecipeBuilder.shapeless(RecipeCategory.TRANSPORTATION, ModItems.AJISA_CHEST_BOAT.get())
                .requires(Items.CHEST).requires(ModItems.AJISA_BOAT.get())
                .unlockedBy("has_ajisa_boat", has(ModItems.AJISA_BOAT.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModItems.MIRE_SIGN.get(), 3)
                .pattern("###").pattern("###").pattern(" / ")
                .define('#', ModBlocks.MIRE_PLANKS.get()).define('/', Items.STICK)
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModItems.MIRE_HANGING_SIGN.get(), 6)
                .pattern("C C").pattern("###").pattern("###")
                .define('C', Items.CHAIN).define('#', ModBlocks.STRIPPED_MIRE_LOG.get())
                .unlockedBy("has_stripped_mire_log", has(ModBlocks.STRIPPED_MIRE_LOG.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.TRANSPORTATION, ModItems.MIRE_BOAT.get())
                .pattern("# #").pattern("###").define('#', ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);
        ShapelessRecipeBuilder.shapeless(RecipeCategory.TRANSPORTATION, ModItems.MIRE_CHEST_BOAT.get())
                .requires(Items.CHEST).requires(ModItems.MIRE_BOAT.get())
                .unlockedBy("has_mire_boat", has(ModItems.MIRE_BOAT.get())).save(recipeOutput);
        net.minecraft.data.recipes.ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, com.hmc.zenkai.registry.ModItems.ARMED_ARMOR_STAND.get())
                .pattern("SAS")
                .define('S', net.minecraft.world.item.Items.STICK)
                .define('A', net.minecraft.world.item.Items.ARMOR_STAND)
                .unlockedBy("has_armor_stand", has(net.minecraft.world.item.Items.ARMOR_STAND)).save(recipeOutput);
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_1.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_7)
                .unlockedBy("has_dragon_ball_7", has(ModBlocks.DRAGON_BALL_7)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_7.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_6)
                .unlockedBy("has_dragon_ball_6", has(ModBlocks.DRAGON_BALL_6)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_6.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_5)
                .unlockedBy("has_dragon_ball_5", has(ModBlocks.DRAGON_BALL_5)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_5.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_4)
                .unlockedBy("has_dragon_ball_4", has(ModBlocks.DRAGON_BALL_4)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_4.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_3)
                .unlockedBy("has_dragon_ball_3", has(ModBlocks.DRAGON_BALL_3)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_3.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_2)
                .unlockedBy("has_dragon_ball_2", has(ModBlocks.DRAGON_BALL_2)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.DRAGON_BALL_2.get(), 1)
                .requires(ModBlocks.DRAGON_BALL_1)
                .unlockedBy("has_dragon_ball_1", has(ModBlocks.DRAGON_BALL_1)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_1.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_7)
                .unlockedBy("has_namek_dragon_ball_7", has(ModBlocks.NAMEK_DRAGON_BALL_7)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_7.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_6)
                .unlockedBy("has_namek_dragon_ball_6", has(ModBlocks.NAMEK_DRAGON_BALL_6)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_6.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_5)
                .unlockedBy("has_namek_dragon_ball_5", has(ModBlocks.NAMEK_DRAGON_BALL_5)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_5.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_4)
                .unlockedBy("has_namek_dragon_ball_4", has(ModBlocks.NAMEK_DRAGON_BALL_4)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_4.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_3)
                .unlockedBy("has_namek_dragon_ball_3", has(ModBlocks.NAMEK_DRAGON_BALL_3)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_3.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_2)
                .unlockedBy("has_namek_dragon_ball_2", has(ModBlocks.NAMEK_DRAGON_BALL_2)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModBlocks.NAMEK_DRAGON_BALL_2.get(), 1)
                .requires(ModBlocks.NAMEK_DRAGON_BALL_1)
                .unlockedBy("has_namek_dragon_ball_1", has(ModBlocks.NAMEK_DRAGON_BALL_1)).save(recipeOutput);

        List<ItemLike> NAMEKIAN_COBBLESTONE = List.of(ModBlocks.NAMEKIAN_COBBLESTONE);
        oreSmelting(recipeOutput, NAMEKIAN_COBBLESTONE, RecipeCategory.MISC, ModBlocks.NAMEKIAN_STONE.get(), 0.1f, 200, "namekian");
        oreBlasting(recipeOutput, List.of(ModItems.RAW_KATCHIN), RecipeCategory.MISC,
                ModItems.KATCHIN_INGOT.get(), 1.5f, 400, "katchin");

        // Nido de Saibaman: cuatro semillas en las esquinas, roca del páramo en los lados y tierra estéril en el centro.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.SAIBAMAN_NEST.get(), 1)
                .pattern("SRS")
                .pattern("RDR")
                .pattern("SRS")
                .define('S', ModItems.SAIBAMAN_SEED)
                .define('R', ModBlocks.ROCKY_BLOCK)
                .define('D', net.minecraft.world.level.block.Blocks.COARSE_DIRT)
                .unlockedBy("has_saibaman_seed", has(ModItems.SAIBAMAN_SEED)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.UPGRADE_BENCH.get(), 1)
                .pattern("ICI")
                .pattern("CAC")
                .pattern("IGI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G',Tags.Items.GLASS_BLOCKS)
                .define('C',Tags.Items.INGOTS_COPPER)
                .define('A',ModItems.ADVANCED_CIRCUIT)
                .unlockedBy("has_scouter",has(ModItems.SCOUTER)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.ENERGY_GENERATOR.get(), 1)
                .pattern("III")
                .pattern("PKP")
                .pattern("CFC")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('P', ItemTags.PLANKS)
                .define('C',Tags.Items.INGOTS_COPPER)
                .define('F',Blocks.FURNACE)
                .define('K',ModItems.KATCHIN_INGOT)
                .unlockedBy("has_scouter",has(Blocks.FURNACE)).save(recipeOutput);

        // Mejoras de máquina y batería (Fase 2b). Recetas PROVISIONALES: el coste sube con el tipo
        // de Ki, y la Legendaria es la más cara a propósito (katchin + circuito de élite).
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.KI_TOLERANCE_SUPER.get(), 1)
                .pattern(" G ").pattern("GCG").pattern(" E ")
                .define('G', Tags.Items.INGOTS_GOLD)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_advanced_circuit", has(ModItems.ADVANCED_CIRCUIT)).save(recipeOutput);
        // Tolerancias SECUENCIALES (2026-11-24): la Divina se fabrica a partir de la Súper y la Legendaria de la Divina.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.KI_TOLERANCE_DIVINE.get(), 1)
                .pattern(" D ").pattern("DTD").pattern("ECE")
                .define('D', Tags.Items.GEMS_DIAMOND)
                .define('T', ModItems.KI_TOLERANCE_SUPER)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_tolerance_super", has(ModItems.KI_TOLERANCE_SUPER)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.KI_TOLERANCE_LEGENDARY.get(), 1)
                .pattern(" K ").pattern("KTK").pattern("ECE")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('T', ModItems.KI_TOLERANCE_DIVINE)
                .define('C', ModItems.ELITE_CIRCUIT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_tolerance_divine", has(ModItems.KI_TOLERANCE_DIVINE)).save(recipeOutput);
        // Eficiencia de fluido: a propósito cara (katchin + circuito de élite + cristales), pedido del usuario 2026-11-24.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.MACHINE_EFFICIENCY_UPGRADE.get(), 1)
                .pattern(" K ").pattern("ECE").pattern(" K ")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', ModItems.ELITE_CIRCUIT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_elite_circuit", has(ModItems.ELITE_CIRCUIT)).save(recipeOutput);
        // Módulo de torreta y sus mejoras (0.7.2). Decisión del usuario 2026-12-09: el Módulo lleva cristal de energía (exige haber
        // llegado a las menas de cristal, sin pedir katchin) y las mejoras se escalonan POR POTENCIA: alcance, recolección y almacén
        // baratas (hierro + circuito avanzado + objeto); crítico, saqueo y efecto de lente suman cristal de energía; el disparo
        // múltiple, lo más fuerte, pide katchin y circuito de élite.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_MODULE.get(), 1)
                .pattern("IEI").pattern("RCR").pattern("IEI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_advanced_circuit", has(ModItems.ADVANCED_CIRCUIT)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_RANGE_UPGRADE.get(), 1)
                .pattern(" X ").pattern("ICI").pattern(" R ")
                .define('X', net.minecraft.world.item.Items.SPYGLASS)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_COLLECTOR_UPGRADE.get(), 1)
                .pattern(" X ").pattern("ICI").pattern(" R ")
                .define('X', net.minecraft.world.item.Items.HOPPER)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_STORAGE_UPGRADE.get(), 1)
                .pattern(" X ").pattern("ICI").pattern(" R ")
                .define('X', Tags.Items.CHESTS_WOODEN)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_CRIT_UPGRADE.get(), 1)
                .pattern(" X ").pattern("ICI").pattern("RER")
                .define('X', Tags.Items.GEMS_DIAMOND)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_LOOTING_UPGRADE.get(), 1)
                .pattern(" X ").pattern("ICI").pattern("RER")
                .define('X', Tags.Items.STORAGE_BLOCKS_LAPIS)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_LENS_EFFECT_UPGRADE.get(), 1)
                .pattern(" X ").pattern("ICI").pattern("RER")
                .define('X', ModItems.ENERGY_CRYSTAL)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TURRET_MULTISHOT_UPGRADE.get(), 1)
                .pattern(" X ").pattern("KCK").pattern(" R ")
                .define('X', net.minecraft.world.item.Items.DISPENSER)
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', ModItems.ELITE_CIRCUIT)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_turret_module", has(ModItems.TURRET_MODULE)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.MACHINE_SPEED_UPGRADE.get(), 1)
                .pattern(" R ").pattern("RCR").pattern(" U ")
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('U', Tags.Items.INGOTS_COPPER)
                .unlockedBy("has_advanced_circuit", has(ModItems.ADVANCED_CIRCUIT)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.MACHINE_STORAGE_UPGRADE.get(), 1)
                .pattern(" I ").pattern("ICI").pattern(" U ")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .define('U', Tags.Items.INGOTS_COPPER)
                .unlockedBy("has_advanced_circuit", has(ModItems.ADVANCED_CIRCUIT)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.ENERGY_BATTERY.get(), 1)
                .pattern(" U ").pattern("IEI").pattern("IRI")
                .define('U', Tags.Items.INGOTS_COPPER)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL)).save(recipeOutput);

        // Cápsulas Hoi-Poi (Fase 6): cuatro lingotes de su rango + perla de ender + cristal de energía, por tags c: para
        // que valga el material de cualquier mod. La de COBRE va sin cristal (decisión del usuario 2026-11-24, P12): el
        // cristal solo sale en Namek, y la cápsula de cobre tiene que ser temprana de verdad.
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.CAPSULE_COPPER.get(), 1)
                .pattern(" I ").pattern("IPI").pattern(" I ")
                .define('I', Tags.Items.INGOTS_COPPER)
                .define('P', Tags.Items.ENDER_PEARLS)
                .unlockedBy("has_ender_pearl", has(Tags.Items.ENDER_PEARLS)).save(recipeOutput);
        capsuleRecipe(recipeOutput, ModItems.CAPSULE_IRON.get(), Tags.Items.INGOTS_IRON);
        capsuleRecipe(recipeOutput, ModItems.CAPSULE_GOLD.get(), Tags.Items.INGOTS_GOLD);
        capsuleRecipe(recipeOutput, ModItems.CAPSULE_DIAMOND.get(), Tags.Items.GEMS_DIAMOND);
        capsuleRecipe(recipeOutput, ModItems.CAPSULE_KATCHIN.get(), itemtag("c:ingots/katchin"));
        capsuleRecipe(recipeOutput, ModItems.CAPSULE_NETHERITE.get(), Tags.Items.INGOTS_NETHERITE);
        // Bolsa de senzu (decisión del usuario 2026-11-26): como el bundle, cuero y cordel; sin senzu en la receta, que solo
        // las da Korin.
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.SENZU_BAG.get(), 1)
                .pattern(" S ").pattern("L L").pattern(" L ")
                .define('S', Tags.Items.STRINGS)
                .define('L', Tags.Items.LEATHERS)
                .unlockedBy("has_senzu", has(ModItems.SENZU_BEAN.get())).save(recipeOutput);
        // Control remoto de cápsulas (decisión del usuario 2026-11-25): katchin + el chip de FE (circuito avanzado, como
        // el dron) + perla de ender, que es lo que da el alcance a distancia.
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.CAPSULE_REMOTE.get(), 1)
                .pattern(" P ").pattern("KCK").pattern(" K ")
                .define('P', Tags.Items.ENDER_PEARLS)
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .unlockedBy("has_capsule_copper", has(ModItems.CAPSULE_COPPER.get())).save(recipeOutput);

        // Cápsula-baúl (0.7.2). Receta PROVISIONAL: un cofre envuelto en katchin y el circuito básico que lo «comprime».
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.CAPSULE_CHEST.get(), 1)
                .pattern(" K ").pattern("KCK").pattern(" B ")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', Tags.Items.CHESTS_WOODEN)
                .define('B', itemtag("c:circuits/basic"))
                .unlockedBy("has_capsule_copper", has(ModItems.CAPSULE_COPPER.get())).save(recipeOutput);

        // Transporte (provisional, como el resto de la 0.7.0): cables y tuberías salen de seis en seis.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.ENERGY_CABLE.get(), 6)
                .pattern("III").pattern("CRC").pattern("III")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', Tags.Items.INGOTS_COPPER)
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.FLUID_PIPE.get(), 6)
                .pattern("III").pattern("GGG").pattern("III")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G', Tags.Items.GLASS_BLOCKS)
                .unlockedBy("has_iron", has(Tags.Items.INGOTS_IRON)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.ITEM_PIPE.get(), 6)
                .pattern("III").pattern("GCG").pattern("III")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G', Tags.Items.GLASS_BLOCKS)
                .define('C', Tags.Items.CHESTS_WOODEN)
                .unlockedBy("has_iron", has(Tags.Items.INGOTS_IRON)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.ENERGY_TANK.get(), 1)
                .pattern("ICI").pattern("CEC").pattern("ICI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', Tags.Items.INGOTS_COPPER)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.FLUID_TANK.get(), 1)
                .pattern("IGI").pattern("G G").pattern("IGI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G', Tags.Items.GLASS_BLOCKS)
                .unlockedBy("has_iron", has(Tags.Items.INGOTS_IRON)).save(recipeOutput);

        // Cámara de contención de ki. Receta PROVISIONAL de la Fase 2a (se revisa con el katchin en la 5a). Da DOS piezas
        // (multibloque desde la 0.7.2, decisión del usuario 2026-12-09): la cámara básica de 1x1x2 cuesta lo de siempre.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 2)
                .pattern("IGI")
                .pattern("GEG")
                .pattern("IRI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G', Tags.Items.GLASS_BLOCKS)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL)).save(recipeOutput);

        // Generador de barrera (0.7.2). Receta PROVISIONAL: cristales de Namek alrededor de un circuito de élite.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.BARRIER_GENERATOR.get(), 1)
                .pattern("NGN")
                .pattern("KCK")
                .pattern("KKK")
                .define('N', ModItems.NAMEK_CRYSTAL)
                .define('G', Tags.Items.GLASS_BLOCKS)
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', itemtag("c:circuits/elite"))
                .unlockedBy("has_namek_crystal", has(ModItems.NAMEK_CRYSTAL)).save(recipeOutput);

        // Torreta de ki (0.7.2). Receta PROVISIONAL: dispensador (el disparo), lingotes de katchin, circuito avanzado.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.KI_TURRET.get(), 1)
                .pattern(" D ")
                .pattern("KCK")
                .pattern("KKK")
                .define('D', net.minecraft.world.item.Items.DISPENSER)
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', itemtag("c:circuits/advanced"))
                .unlockedBy("has_katchin_ingot", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        // Baliza de Transmisión (0.7.2). Receta PROVISIONAL: perla de ender (el salto), cristal de Namek y katchin.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.TRANSMISSION_BEACON.get(), 1)
                .pattern(" N ")
                .pattern(" P ")
                .pattern("KCK")
                .define('N', ModItems.NAMEK_CRYSTAL)
                .define('P', Tags.Items.ENDER_PEARLS)
                .define('K', ModItems.KATCHIN_INGOT)
                .define('C', itemtag("c:circuits/basic"))
                .unlockedBy("has_namek_crystal", has(ModItems.NAMEK_CRYSTAL)).save(recipeOutput);

        // Tanque de recuperación (0.7.2). Receta PROVISIONAL: cristal en el frente, cristal de Namek (curación) y circuito.
        // Da DOS piezas (multibloque, como la cámara de contención): el tanque básico de 1x1x2 cuesta lo de siempre.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.RECOVERY_TANK.get(), 2)
                .pattern("IGI")
                .pattern("GNG")
                .pattern("ICI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G', Tags.Items.GLASS_BLOCKS)
                .define('N', ModItems.NAMEK_CRYSTAL)
                .define('C', itemtag("c:circuits/basic"))
                .unlockedBy("has_namek_crystal", has(ModItems.NAMEK_CRYSTAL)).save(recipeOutput);

        // Máquina de fabricación (Fase 5b). Receta PROVISIONAL: katchin, circuito avanzado y una mesa de crafteo.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.ARMOR_FABRICATOR.get(), 1)
                .pattern("KAK").pattern("ITI").pattern("KRK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('A', ModItems.ADVANCED_CIRCUIT)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('T', net.minecraft.world.item.Items.CRAFTING_TABLE)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        // Triturador (Fase 5d). Receta PROVISIONAL: como la fabricadora con una piedra de afilar (el molino de Create es
        // de piedra) en vez de la mesa.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.CRUSHER.get(), 1)
                .pattern("KAK").pattern("IGI").pattern("KRK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('A', ModItems.ADVANCED_CIRCUIT)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G', net.minecraft.world.item.Items.GRINDSTONE)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);
        // Polvo de katchin → lingote (horno y alto horno), como el polvo de Mekanism.
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smelting(net.minecraft.world.item.crafting.Ingredient.of(ModItems.KATCHIN_DUST.get()), RecipeCategory.MISC,
                ModItems.KATCHIN_INGOT.get(), 0.7f, 200)
                .unlockedBy("has_katchin_dust", has(ModItems.KATCHIN_DUST)).save(recipeOutput, "zenkai:katchin_ingot_from_dust_smelting");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.blasting(net.minecraft.world.item.crafting.Ingredient.of(ModItems.KATCHIN_DUST.get()), RecipeCategory.MISC,
                ModItems.KATCHIN_INGOT.get(), 0.7f, 100)
                .unlockedBy("has_katchin_dust", has(ModItems.KATCHIN_DUST)).save(recipeOutput, "zenkai:katchin_ingot_from_dust_blasting");

        // Cangrejos de cueva de Namek: la carne en horno, ahumador y fogata, y el caparazón de vuelta a nácar.
        // Saurópodo de Namek: carne a cocinar, cuero namek a cuero (las recetas de vainilla piden el ítem, no el tag)
        // y el hueso grande a polvo de hueso (en el triturador rinde más: recipe/crushing/large_bone.json).
        // Rana namek: ancas cocidas.
        var frogLegs = net.minecraft.world.item.crafting.Ingredient.of(ModItems.NAMEK_FROG_LEGS.get());
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smelting(frogLegs, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_FROG_LEGS.get(), 0.35f, 200)
                .unlockedBy("has_namek_frog_legs", has(ModItems.NAMEK_FROG_LEGS)).save(recipeOutput, "zenkai:cooked_namek_frog_legs_from_smelting");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smoking(frogLegs, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_FROG_LEGS.get(), 0.35f, 100)
                .unlockedBy("has_namek_frog_legs", has(ModItems.NAMEK_FROG_LEGS)).save(recipeOutput, "zenkai:cooked_namek_frog_legs_from_smoking");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.campfireCooking(frogLegs, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_FROG_LEGS.get(), 0.35f, 600)
                .unlockedBy("has_namek_frog_legs", has(ModItems.NAMEK_FROG_LEGS)).save(recipeOutput, "zenkai:cooked_namek_frog_legs_from_campfire_cooking");
        var namekFish = net.minecraft.world.item.crafting.Ingredient.of(ModItems.NAMEK_FISH.get());
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smelting(namekFish, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_FISH.get(), 0.35f, 200)
                .unlockedBy("has_namek_fish", has(ModItems.NAMEK_FISH)).save(recipeOutput, "zenkai:cooked_namek_fish_from_smelting");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smoking(namekFish, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_FISH.get(), 0.35f, 100)
                .unlockedBy("has_namek_fish", has(ModItems.NAMEK_FISH)).save(recipeOutput, "zenkai:cooked_namek_fish_from_smoking");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.campfireCooking(namekFish, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_FISH.get(), 0.35f, 600)
                .unlockedBy("has_namek_fish", has(ModItems.NAMEK_FISH)).save(recipeOutput, "zenkai:cooked_namek_fish_from_campfire_cooking");
        var sauropodMeat = net.minecraft.world.item.crafting.Ingredient.of(ModItems.DINOSAUR_MEAT.get());
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smelting(sauropodMeat, RecipeCategory.FOOD, ModItems.COOKED_DINOSAUR_MEAT.get(), 0.35f, 200)
                .unlockedBy("has_dinosaur_meat", has(ModItems.DINOSAUR_MEAT)).save(recipeOutput, "zenkai:cooked_dinosaur_meat_from_smelting");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smoking(sauropodMeat, RecipeCategory.FOOD, ModItems.COOKED_DINOSAUR_MEAT.get(), 0.35f, 100)
                .unlockedBy("has_dinosaur_meat", has(ModItems.DINOSAUR_MEAT)).save(recipeOutput, "zenkai:cooked_dinosaur_meat_from_smoking");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.campfireCooking(sauropodMeat, RecipeCategory.FOOD, ModItems.COOKED_DINOSAUR_MEAT.get(), 0.35f, 600)
                .unlockedBy("has_dinosaur_meat", has(ModItems.DINOSAUR_MEAT)).save(recipeOutput, "zenkai:cooked_dinosaur_meat_from_campfire_cooking");
        net.minecraft.data.recipes.ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Items.LEATHER)
                .requires(ModItems.NAMEK_HIDE)
                .unlockedBy("has_namek_hide", has(ModItems.NAMEK_HIDE)).save(recipeOutput, "zenkai:leather_from_namek_hide");
        net.minecraft.data.recipes.ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Items.BONE_MEAL, 6)
                .requires(ModItems.LARGE_BONE)
                .unlockedBy("has_large_bone", has(ModItems.LARGE_BONE)).save(recipeOutput, "zenkai:bone_meal_from_large_bone");

        var crabMeat = net.minecraft.world.item.crafting.Ingredient.of(ModItems.NAMEK_CRAB_MEAT.get());
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smelting(crabMeat, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_CRAB_MEAT.get(), 0.35f, 200)
                .unlockedBy("has_namek_crab_meat", has(ModItems.NAMEK_CRAB_MEAT)).save(recipeOutput, "zenkai:cooked_namek_crab_meat_from_smelting");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smoking(crabMeat, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_CRAB_MEAT.get(), 0.35f, 100)
                .unlockedBy("has_namek_crab_meat", has(ModItems.NAMEK_CRAB_MEAT)).save(recipeOutput, "zenkai:cooked_namek_crab_meat_from_smoking");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.campfireCooking(crabMeat, RecipeCategory.FOOD, ModItems.COOKED_NAMEK_CRAB_MEAT.get(), 0.35f, 600)
                .unlockedBy("has_namek_crab_meat", has(ModItems.NAMEK_CRAB_MEAT)).save(recipeOutput, "zenkai:cooked_namek_crab_meat_from_campfire_cooking");
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.NAMEK_NACRE.get(), 1)
                .pattern("SS").pattern("SS")
                .define('S', ModItems.NAMEK_CRAB_SHELL)
                .unlockedBy("has_namek_crab_shell", has(ModItems.NAMEK_CRAB_SHELL)).save(recipeOutput, "zenkai:namek_nacre_from_crab_shell");
        namekUses(recipeOutput);

        // Estación de imbuido (separada de la fabricadora el 2026-11-23). Receta PROVISIONAL: como la fabricadora con un
        // soporte para pociones en vez de la mesa (imbuir con sangre es «alquimia» de la armadura).
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.IMBUING_STATION.get(), 1)
                .pattern("KAK").pattern("IBI").pattern("KRK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('A', ModItems.ADVANCED_CIRCUIT)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('B', net.minecraft.world.item.Items.BREWING_STAND)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        // Cámara de gravedad (Fase 3). Recetas PROVISIONALES como las de la 2b.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.GRAVITY_CHAMBER.get(), 1)
                .pattern("IAI").pattern("KEK").pattern("IRI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('A', ModItems.ADVANCED_CIRCUIT)
                .define('K', ModItems.KATCHIN_INGOT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.GRAVITY_CHAMBER_PORT.get(), 2)
                .pattern("IUI").pattern("UCU").pattern("IUI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('U', Tags.Items.INGOTS_COPPER)
                .define('C', ModBlocks.ENERGY_CABLE.get())
                .unlockedBy("has_gravity_chamber", has(ModBlocks.GRAVITY_CHAMBER.get())).save(recipeOutput);
        // Mejoras: bloque del material en el centro y la mejora anterior debajo (la de cobre, un circuito básico).
        gravityUpgrade(recipeOutput, ModItems.GRAVITY_UPGRADE_COPPER.get(),
                Ingredient.of(Tags.Items.STORAGE_BLOCKS_COPPER), Ingredient.of(ModItems.BASIC_CIRCUIT));
        gravityUpgrade(recipeOutput, ModItems.GRAVITY_UPGRADE_IRON.get(),
                Ingredient.of(Tags.Items.STORAGE_BLOCKS_IRON), Ingredient.of(ModItems.GRAVITY_UPGRADE_COPPER));
        gravityUpgrade(recipeOutput, ModItems.GRAVITY_UPGRADE_ENERGY_CRYSTAL.get(),
                Ingredient.of(ModBlocks.ENERGY_CRYSTAL_BLOCK.get()), Ingredient.of(ModItems.GRAVITY_UPGRADE_IRON));
        gravityUpgrade(recipeOutput, ModItems.GRAVITY_UPGRADE_DIAMOND.get(),
                Ingredient.of(Tags.Items.STORAGE_BLOCKS_DIAMOND), Ingredient.of(ModItems.GRAVITY_UPGRADE_ENERGY_CRYSTAL));
        gravityUpgrade(recipeOutput, ModItems.GRAVITY_UPGRADE_KATCHIN.get(),
                Ingredient.of(ModBlocks.KATCHIN_BLOCK.get()), Ingredient.of(ModItems.GRAVITY_UPGRADE_DIAMOND));
        gravityUpgrade(recipeOutput, ModItems.GRAVITY_UPGRADE_NETHERITE.get(),
                Ingredient.of(Tags.Items.INGOTS_NETHERITE), Ingredient.of(ModItems.GRAVITY_UPGRADE_KATCHIN));

        // Dron de entrenamiento (Fase 4): katchin + el «chip de FE», que es el circuito avanzado (decisión 2026-11-22).
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.TRAINING_DRONE.get(), 1)
                .pattern(" K ").pattern("ICI").pattern(" K ")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('C', ModItems.ADVANCED_CIRCUIT)
                .unlockedBy("has_gravity_chamber", has(ModBlocks.GRAVITY_CHAMBER.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.HALO.get(),1)
                .pattern("YYY")
                .pattern("Y Y")
                .pattern("YYY")
                .define('Y', Items.YELLOW_WOOL)
                .unlockedBy("has_wool", has(Items.YELLOW_WOOL)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.SCOUTER.get(),1)
                .pattern("III")
                .pattern("IGI")
                .pattern("RCR")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G',Tags.Items.GLASS_BLOCKS)
                .define('C',ModItems.ADVANCED_CIRCUIT)
                .define('R',Tags.Items.DUSTS_REDSTONE)
                .unlockedBy("has_advanced_circuit", has(ModItems.ADVANCED_CIRCUIT)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.SCOUTER_RADAR_UPGRADE.get(),1)
                .pattern("IEI")
                .pattern("GDG")
                .pattern("ICI")
                .define('I', Tags.Items.INGOTS_IRON)
                .define('G',Tags.Items.GLASS_BLOCKS)
                .define('D', ModTags.Items.DRAGON_BALLS_ITEM)
                .define('C',ModItems.ELITE_CIRCUIT)
                .define('E',Items.EMERALD)
                .unlockedBy("has_scouter", has(ModItems.SCOUTER)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC,ModItems.DRAGON_BALL_RADAR.get(),1)
                .pattern("ICI")
                .pattern("ADA")
                .pattern("ICI")
                .define('D', Items.DIAMOND)
                .define('I', Items.IRON_INGOT)
                .define('A', Items.AMETHYST_SHARD)
                .define('C', itemtag("c:circuits/advanced"))
                .unlockedBy("has_amethyst",has(Items.AMETHYST_SHARD)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModBlocks.NAMEKIAN_LAMP.get(), 1)
                .pattern(" S ")
                .pattern("SCS")
                .pattern(" S ")
                .define('S', ModItems.SACRED_STONE.get())
                .define('C', ModItems.ENERGY_CRYSTAL.get())
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL.get())).save(recipeOutput);

        // Lámina imitadora: barata porque es decorativa. Cortapiedras 1 hierro -> 8; mesa 2 hierros en columna -> 16 (en fila es la placa de presión pesada).
        stonecut(recipeOutput, Items.IRON_INGOT, ModBlocks.COPYCAT_SHEET.get(), 8);
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.COPYCAT_SHEET.get(), 16)
                .pattern("I")
                .pattern("I")
                .define('I', Items.IRON_INGOT)
                .unlockedBy("has_iron_ingot", has(Items.IRON_INGOT)).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.FOOD, ModItems.HEALING_WATER_BOTTLE.get(), 1)
                .requires(Items.POTION)
                .requires(ModItems.NAMEKIAN_HERB.get(), 2)
                .unlockedBy("has_namekian_herb", has(ModItems.NAMEKIAN_HERB.get())).save(recipeOutput);

        // Cubo entero, no una dosis: más hierbas que la botella (2).
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModItems.HEALING_WATER_BUCKET.get(), 1)
                .requires(Items.WATER_BUCKET)
                .requires(ModItems.NAMEKIAN_HERB.get(), 4)
                .unlockedBy("has_namekian_herb", has(ModItems.NAMEKIAN_HERB.get())).save(recipeOutput);


        ShapedRecipeBuilder.shaped(RecipeCategory.MISC,ModItems.SPACE_POD_ITEM.get(),1)
                .pattern("IRI")
                .pattern("BCB")
                .pattern("IRI")
                .define('I', Items.IRON_INGOT)
                .define('B', itemtag("c:circuits/basic"))
                .define('R', Items.RED_DYE)
                .define('C', itemtag("c:circuits/advanced"))
                .unlockedBy("has_amethyst",has(Items.IRON_INGOT)).save(recipeOutput);

        // Tijeras: dos hojas de hierro cruzadas con sus anillas (pepitas).
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, ModItems.SCISSORS.get(), 1)
                .pattern("I N")
                .pattern(" I ")
                .pattern("N I")
                .define('I', Items.IRON_INGOT)
                .define('N', Items.IRON_NUGGET)
                .unlockedBy("has_iron", has(Items.IRON_INGOT)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC,ModItems.BASIC_CIRCUIT.get(),1)
                .pattern(" C ")
                .pattern("CRC")
                .pattern(" C ")
                .define('R', Items.REDSTONE)
                .define('C', itemtag("c:ingots/copper"))
                .unlockedBy("has_redstone",has(Items.REDSTONE)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC,ModItems.ADVANCED_CIRCUIT.get(),1)
                .pattern(" G ")
                .pattern("ICI")
                .pattern(" G ")
                .define('I', Items.IRON_INGOT)
                .define('G', Items.GOLD_INGOT)
                .define('C', itemtag("c:circuits/basic"))
                .unlockedBy("has_basic",has(ModItems.BASIC_CIRCUIT)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC,ModItems.ELITE_CIRCUIT.get(),1)
                .pattern(" L ")
                .pattern("DCD")
                .pattern(" L ")
                .define('D', Items.DIAMOND)
                .define('L', Items.LAPIS_LAZULI)
                .define('C', itemtag("c:circuits/advanced"))
                .unlockedBy("has_advanced",has(ModItems.ADVANCED_CIRCUIT)).save(recipeOutput);

        // Lente de cristal de Namek en blanco (0.7.2, decisión del usuario 2026-12-07): 4 cristales + panel de vidrio +
        // circuito básico. La lente de cada tipo sale de la infusora (tools/gen_ki_infusion_recipes.py).
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.NAMEK_LENS_BLANK.get(), 1)
                .pattern("CGC")
                .pattern("CBC")
                .define('C', ModItems.NAMEK_CRYSTAL.get())
                .define('G', Tags.Items.GLASS_PANES)
                .define('B', itemtag("c:circuits/basic"))
                .unlockedBy("has_namek_crystal", has(ModItems.NAMEK_CRYSTAL.get())).save(recipeOutput);

        // ── Katchin ──────────────────────────────────────────────────────────
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.KATCHIN_BLOCK.get(), 1)
                .pattern("KK").pattern("KK")
                .define('K', ModItems.KATCHIN_INGOT.get())
                .unlockedBy("has_katchin_ingot", has(ModItems.KATCHIN_INGOT))
                .save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModItems.KATCHIN_INGOT.get(), 4)
                .requires(ModBlocks.KATCHIN_BLOCK)
                .unlockedBy("has_katchin_block", has(ModBlocks.KATCHIN_BLOCK))
                .save(recipeOutput, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "katchin_ingot_from_block"));

        // Hilo y tela de katchin (Fase 5a, decisión 2026-11-22): mesa de crafteo, sin máquina.
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModItems.KATCHIN_THREAD.get(), 4)
                .requires(ModItems.KATCHIN_INGOT)
                .unlockedBy("has_katchin_ingot", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.KATCHIN_CLOTH.get(), 1)
                .pattern("TT").pattern("TT")
                .define('T', ModItems.KATCHIN_THREAD.get())
                .unlockedBy("has_katchin_thread", has(ModItems.KATCHIN_THREAD)).save(recipeOutput);

        // Katchin infundido (rework del 2026-11-23): las mismas cuatro recetas por nivel, sin mezcla (cada una pide
        // el ítem de SU nivel). El lingote infundido solo sale de la infusora.
        for (var t : com.hmc.zenkai.feature.kichamber.KiEnergyType.values()) {
            Item ingot = ModItems.INFUSED_KATCHIN_INGOTS.get(t).get();
            Item thread = ModItems.INFUSED_KATCHIN_THREADS.get(t).get();
            Item cloth = ModItems.INFUSED_KATCHIN_CLOTHS.get(t).get();
            Block block = ModBlocks.INFUSED_KATCHIN_BLOCKS.get(t).get();
            String n = t.fluidName() + "_katchin";
            ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, block, 1)
                    .pattern("KK").pattern("KK").define('K', ingot)
                    .unlockedBy("has_" + n + "_ingot", has(ingot)).save(recipeOutput);
            ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ingot, 4).requires(block)
                    .unlockedBy("has_" + n + "_block", has(block))
                    .save(recipeOutput, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, n + "_ingot_from_block"));
            ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, thread, 4).requires(ingot)
                    .unlockedBy("has_" + n + "_ingot", has(ingot)).save(recipeOutput);
            ShapedRecipeBuilder.shaped(RecipeCategory.MISC, cloth, 1)
                    .pattern("TT").pattern("TT").define('T', thread)
                    .unlockedBy("has_" + n + "_thread", has(thread)).save(recipeOutput);
        }

        // Infusora de Ki (Fase 5c). Receta PROVISIONAL como las de la 2b: katchin, circuito avanzado, cristal de
        // energía (la ventana de ki) y un caldero (el baño donde se infunde).
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.KI_INFUSER.get(), 1)
                .pattern("KAK").pattern("ECE").pattern("KRK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('A', ModItems.ADVANCED_CIRCUIT)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .define('C', Items.CAULDRON)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        // Condensador de Ki (0.7.2 §3.8): la fuente lenta y renovable. Circuito BÁSICO y UN cristal energético.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.KI_CONDENSER.get(), 1)
                .pattern("KGK").pattern("GEG").pattern("KBK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('G', Items.GLASS_PANE)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .define('B', ModItems.BASIC_CIRCUIT)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        // Refinador de Ki (0.7.2 §3.8): la máquina de tier alto. Circuito AVANZADO.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModBlocks.KI_REFINER.get(), 1)
                .pattern("KAK").pattern("GEG").pattern("KRK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('A', ModItems.ADVANCED_CIRCUIT)
                .define('G', Items.GLASS_PANE)
                .define('E', ModItems.ENERGY_CRYSTAL)
                .define('R', Tags.Items.STORAGE_BLOCKS_REDSTONE)
                .unlockedBy("has_katchin", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        // Plantillas de atributos (Fase 5c). Como la plantilla de mejora de netherita (decisión del usuario 2026-11-22):
        // NO se fabrican desde cero, solo se DUPLICAN teniendo una, para obligar a explorar (salen de cofres). Mesa:
        // 7 lingotes de katchin + la plantilla + el motivo de la acción → 2. La máquina de fabricación las duplica con
        // menos material pero mucha FE (recetas zenkai:template_duplication).
        attributeTemplate(recipeOutput, ModItems.RESET_TEMPLATE.get(), Ingredient.of(Items.SPONGE));
        attributeTemplate(recipeOutput, ModItems.COPY_TEMPLATE.get(), Ingredient.of(Items.BOOK));
        attributeTemplate(recipeOutput, ModItems.TRANSFER_TEMPLATE.get(), Ingredient.of(Tags.Items.ENDER_PEARLS));
        attributeTemplate(recipeOutput, ModItems.AUGMENT_TEMPLATE.get(), Ingredient.of(ModItems.ENERGY_CRYSTAL));

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.CUT_KATCHIN.get(), 4)
                .pattern("KK")
                .pattern("KK")
                .define('K', ModBlocks.KATCHIN_BLOCK.get())
                .unlockedBy("has_katchin_block", has(ModBlocks.KATCHIN_BLOCK.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.KATCHIN_PILLAR.get(), 2)
                .pattern("K")
                .pattern("K")
                .define('K', ModBlocks.CUT_KATCHIN.get())
                .unlockedBy("has_cut_katchin", has(ModBlocks.CUT_KATCHIN.get())).save(recipeOutput);

        sacredFamily(recipeOutput, ModBlocks.CUT_KATCHIN.get(),
                ModBlocks.CUT_KATCHIN_STAIRS.get(), ModBlocks.CUT_KATCHIN_SLAB.get(), ModBlocks.CUT_KATCHIN_WALL.get());
        stonecut(recipeOutput, ModBlocks.KATCHIN_BLOCK.get(), ModBlocks.CUT_KATCHIN.get(), 4);
        stonecut(recipeOutput, ModBlocks.KATCHIN_BLOCK.get(), ModBlocks.KATCHIN_PILLAR.get(), 4);

        // Las pesas: el lastre es katchin. Es lo que le da su primer uso al material.
        // El caparazón es la primera, antes de tener katchin: se lastra con hierro.
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.WEIGHTED_TURTLE_SHELL.get(), 1)
                .pattern("LSL").pattern("SIS").pattern("LSL")
                .define('S', Items.TURTLE_SCUTE)
                .define('I', Tags.Items.STORAGE_BLOCKS_IRON)
                .define('L', Tags.Items.LEATHERS)
                .unlockedBy("has_turtle_scute", has(Items.TURTLE_SCUTE)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.WEIGHTED_STRAPS.get(), 1)
                .pattern("LKL").pattern("K K").pattern("LKL")
                .define('K', ModItems.KATCHIN_INGOT.get())
                .define('L', Tags.Items.LEATHERS)
                .unlockedBy("has_katchin_ingot", has(ModItems.KATCHIN_INGOT)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.WEIGHTED_CAPE.get(), 1)
                .pattern("WKW").pattern("KKK").pattern("WKW")
                .define('K', ModItems.KATCHIN_INGOT.get())
                .define('W', Items.WHITE_WOOL)
                .unlockedBy("has_weighted_straps", has(ModItems.WEIGHTED_STRAPS)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, ModItems.WEIGHTED_TURBAN.get(), 1)
                .pattern("WPW").pattern("K K")
                .define('K', ModItems.KATCHIN_INGOT.get())
                .define('W', Items.WHITE_WOOL)
                .define('P', Items.PURPLE_WOOL)
                .unlockedBy("has_weighted_straps", has(ModItems.WEIGHTED_STRAPS)).save(recipeOutput);

        // ── Ajisa ────────────────────────────────────────────────────────────

        // Raíces de la cueva: cuatro delgadas en cuadro dan madera de raíz (que da tablas como un tronco) y dos, palos.
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModBlocks.NAMEK_ROOT_MOSS_CARPET.get(), 3)
                .pattern("MM").define('M', ModBlocks.NAMEK_ROOT_MOSS.get())
                .unlockedBy("has_namek_root_moss", has(ModBlocks.NAMEK_ROOT_MOSS.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.AJISA_ROOTWOOD.get())
                .pattern("RR").pattern("RR").define('R', ModBlocks.AJISA_ROOT.get())
                .unlockedBy("has_ajisa_root", has(ModBlocks.AJISA_ROOT.get())).save(recipeOutput);
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Items.STICK, 2)
                .pattern("R").pattern("R").define('R', ModBlocks.AJISA_ROOT.get())
                .unlockedBy("has_ajisa_root", has(ModBlocks.AJISA_ROOT.get()))
                .save(recipeOutput, "zenkai:stick_from_ajisa_root");
        ShapelessRecipeBuilder.shapeless(RecipeCategory.BUILDING_BLOCKS, ModBlocks.AJISA_PLANKS.get(), 4)
                .requires(ModTags.Items.AJISA_LOGS)
                .unlockedBy("has_ajisa_log", has(ModTags.Items.AJISA_LOGS)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.AJISA_WOOD.get(), 3)
                .pattern("LL").pattern("LL")
                .define('L', ModBlocks.AJISA_LOG.get())
                .unlockedBy("has_ajisa_log", has(ModBlocks.AJISA_LOG.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.STRIPPED_AJISA_WOOD.get(), 3)
                .pattern("LL").pattern("LL")
                .define('L', ModBlocks.STRIPPED_AJISA_LOG.get())
                .unlockedBy("has_stripped_ajisa_log", has(ModBlocks.STRIPPED_AJISA_LOG.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.AJISA_STAIRS.get(), 4)
                .pattern("P  ").pattern("PP ").pattern("PPP")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.AJISA_SLAB.get(), 6)
                .pattern("PPP")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModBlocks.AJISA_FENCE.get(), 3)
                .pattern("PSP").pattern("PSP")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .define('S', Items.STICK)
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.AJISA_FENCE_GATE.get(), 1)
                .pattern("SPS").pattern("SPS")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .define('S', Items.STICK)
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.AJISA_DOOR.get(), 3)
                .pattern("PP").pattern("PP").pattern("PP")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.AJISA_TRAPDOOR.get(), 2)
                .pattern("PPP").pattern("PPP")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.REDSTONE, ModBlocks.AJISA_BUTTON.get(), 1)
                .requires(ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.AJISA_PRESSURE_PLATE.get(), 1)
                .pattern("PP")
                .define('P', ModBlocks.AJISA_PLANKS.get())
                .unlockedBy("has_ajisa_planks", has(ModBlocks.AJISA_PLANKS.get())).save(recipeOutput);

        // ── Ajisa ────────────────────────────────────────────────────────────

        ShapelessRecipeBuilder.shapeless(RecipeCategory.BUILDING_BLOCKS, ModBlocks.MIRE_PLANKS.get(), 4)
                .requires(ModTags.Items.MIRE_LOGS)
                .unlockedBy("has_mire_log", has(ModTags.Items.MIRE_LOGS)).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.MIRE_WOOD.get(), 3)
                .pattern("LL").pattern("LL")
                .define('L', ModBlocks.MIRE_LOG.get())
                .unlockedBy("has_mire_log", has(ModBlocks.MIRE_LOG.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.STRIPPED_MIRE_WOOD.get(), 3)
                .pattern("LL").pattern("LL")
                .define('L', ModBlocks.STRIPPED_MIRE_LOG.get())
                .unlockedBy("has_stripped_mire_log", has(ModBlocks.STRIPPED_MIRE_LOG.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.MIRE_STAIRS.get(), 4)
                .pattern("P  ").pattern("PP ").pattern("PPP")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.MIRE_SLAB.get(), 6)
                .pattern("PPP")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModBlocks.MIRE_FENCE.get(), 3)
                .pattern("PSP").pattern("PSP")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .define('S', Items.STICK)
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.MIRE_FENCE_GATE.get(), 1)
                .pattern("SPS").pattern("SPS")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .define('S', Items.STICK)
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.MIRE_DOOR.get(), 3)
                .pattern("PP").pattern("PP").pattern("PP")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.MIRE_TRAPDOOR.get(), 2)
                .pattern("PPP").pattern("PPP")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.REDSTONE, ModBlocks.MIRE_BUTTON.get(), 1)
                .requires(ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.REDSTONE, ModBlocks.MIRE_PRESSURE_PLATE.get(), 1)
                .pattern("PP")
                .define('P', ModBlocks.MIRE_PLANKS.get())
                .unlockedBy("has_mire_planks", has(ModBlocks.MIRE_PLANKS.get())).save(recipeOutput);

        // ── Menas de Namek ───────────────────────────────────────────────────
        // ── Compactado de cristales ──────────────────────────────────────────

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.NAMEK_CRYSTAL_BLOCK.get(), 1)
                .pattern("CCC").pattern("CCC").pattern("CCC")
                .define('C', ModItems.NAMEK_CRYSTAL.get())
                .unlockedBy("has_namek_crystal", has(ModItems.NAMEK_CRYSTAL.get())).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModItems.NAMEK_CRYSTAL.get(), 9)
                .requires(ModBlocks.NAMEK_CRYSTAL_BLOCK.get())
                .unlockedBy("has_namek_crystal_block", has(ModBlocks.NAMEK_CRYSTAL_BLOCK.get()))
                .save(recipeOutput, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_crystal_from_block"));

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.ENERGY_CRYSTAL_BLOCK.get(), 1)
                .pattern("CCC").pattern("CCC").pattern("CCC")
                .define('C', ModItems.ENERGY_CRYSTAL.get())
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL.get())).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModItems.ENERGY_CRYSTAL.get(), 9)
                .requires(ModBlocks.ENERGY_CRYSTAL_BLOCK.get())
                .unlockedBy("has_energy_crystal_block", has(ModBlocks.ENERGY_CRYSTAL_BLOCK.get()))
                .save(recipeOutput, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "energy_crystal_from_block"));

        // ── Piedra Sagrada ───────────────────────────────────────────────────
        
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.SACRED_STONE_BLOCK.get(), 1)
                .pattern("SS").pattern("SS")
                .define('S', ModItems.SACRED_STONE.get())
                .unlockedBy("has_sacred_stone", has(ModItems.SACRED_STONE.get())).save(recipeOutput);

        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, ModItems.SACRED_STONE.get(), 4)
                .requires(ModBlocks.SACRED_STONE_BLOCK.get())
                .unlockedBy("has_sacred_stone_block", has(ModBlocks.SACRED_STONE_BLOCK.get()))
                .save(recipeOutput, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "sacred_stone_from_block"));

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.POLISHED_SACRED_STONE.get(), 4)
                .pattern("SS").pattern("SS")
                .define('S', ModBlocks.SACRED_STONE_BLOCK.get())
                .unlockedBy("has_sacred_stone_block", has(ModBlocks.SACRED_STONE_BLOCK.get())).save(recipeOutput);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.SACRED_STONE_BRICKS.get(), 4)
                .pattern("SS").pattern("SS")
                .define('S', ModBlocks.POLISHED_SACRED_STONE.get())
                .unlockedBy("has_polished_sacred_stone", has(ModBlocks.POLISHED_SACRED_STONE.get())).save(recipeOutput);

        sacredFamily(recipeOutput, ModBlocks.SACRED_STONE_BLOCK.get(),
                ModBlocks.SACRED_STONE_STAIRS.get(), ModBlocks.SACRED_STONE_SLAB.get(), ModBlocks.SACRED_STONE_WALL.get());
        sacredFamily(recipeOutput, ModBlocks.POLISHED_SACRED_STONE.get(),
                ModBlocks.POLISHED_SACRED_STONE_STAIRS.get(), ModBlocks.POLISHED_SACRED_STONE_SLAB.get(), ModBlocks.POLISHED_SACRED_STONE_WALL.get());
        sacredFamily(recipeOutput, ModBlocks.SACRED_STONE_BRICKS.get(),
                ModBlocks.SACRED_STONE_BRICK_STAIRS.get(), ModBlocks.SACRED_STONE_BRICK_SLAB.get(), ModBlocks.SACRED_STONE_BRICK_WALL.get());

        // Cantero: cada variante puede saltar directamente a las siguientes de la cadena,
        // igual que la piedra vanilla. Ahorra pasos intermedios y es lo que espera el jugador.
        stonecut(recipeOutput, ModBlocks.SACRED_STONE_BLOCK.get(), ModBlocks.POLISHED_SACRED_STONE.get(), 1);
        stonecut(recipeOutput, ModBlocks.SACRED_STONE_BLOCK.get(), ModBlocks.SACRED_STONE_BRICKS.get(), 1);
        stonecut(recipeOutput, ModBlocks.POLISHED_SACRED_STONE.get(), ModBlocks.SACRED_STONE_BRICKS.get(), 1);

        // Janemba Rift: natural → pulido → ladrillos (2x2 → 4 en cada paso, como la piedra de
        // deepslate vanilla), y el cantero salta pasos. Escaleras/losa/muro de cada variante a partir
        // de esa variante salen del bucle de buildingFamilies (sacredFamily).
        riftChain(recipeOutput, ModBlocks.HFIL_VOID_STONE.get(),
                ModBlocks.POLISHED_HFIL_VOID_STONE.get(), ModBlocks.HFIL_VOID_STONE_BRICKS.get());
        riftChain(recipeOutput, ModBlocks.HFIL_CORRUPTED_FLESH.get(),
                ModBlocks.POLISHED_HFIL_CORRUPTED_FLESH.get(), ModBlocks.HFIL_CORRUPTED_FLESH_BRICKS.get());
        riftChain(recipeOutput, ModBlocks.HFIL_JANEMBA_BLUE_MASS.get(),
                ModBlocks.POLISHED_HFIL_JANEMBA_BLUE_MASS.get(), ModBlocks.HFIL_JANEMBA_BLUE_MASS_BRICKS.get());
        janembaBubbleDyeing(recipeOutput);

        // Rocas naturales del HFIL (2026-10-06): misma cadena que el Rift. La arenisca de ceniza
        // sigue a la vanilla: la lisa se funde (como smooth_sandstone) y la cortada sale 2x2 → 4 o
        // por el cantero (como cut_sandstone).
        riftChain(recipeOutput, ModBlocks.HFIL_SCORCHED_STONE.get(),
                ModBlocks.POLISHED_HFIL_SCORCHED_STONE.get(), ModBlocks.HFIL_SCORCHED_STONE_BRICKS.get());
        riftChain(recipeOutput, ModBlocks.HFIL_PALE_STONE.get(),
                ModBlocks.POLISHED_HFIL_PALE_STONE.get(), ModBlocks.HFIL_PALE_STONE_BRICKS.get());
        oreSmelting(recipeOutput, List.of(ModBlocks.HFIL_CINDER_SANDSTONE.get()), RecipeCategory.BUILDING_BLOCKS,
                ModBlocks.SMOOTH_HFIL_CINDER_SANDSTONE.get(), 0.1f, 200, "smooth_hfil_cinder_sandstone");
        twoByTwo(recipeOutput, ModBlocks.HFIL_CINDER_SANDSTONE.get(), ModBlocks.CUT_HFIL_CINDER_SANDSTONE.get());
        stonecutWithPieces(recipeOutput, ModBlocks.HFIL_CINDER_SANDSTONE.get(), ModBlocks.CUT_HFIL_CINDER_SANDSTONE.get());

        // Menas del HFIL: se funden como su mena vanilla (mismo resultado y experiencia).
        ModBlocks.HFIL_ORES.values().forEach(m -> m.forEach((type, ore) -> {
            if (type.smeltResult == null) return; // Katchin: se funde el crudo, no la mena
            String group = "hfil_" + type.key;
            oreSmelting(recipeOutput, List.of(ore.get()), RecipeCategory.MISC, type.smeltResult.get(), type.smeltXp, 200, group);
            oreBlasting(recipeOutput, List.of(ore.get()), RecipeCategory.MISC, type.smeltResult.get(), type.smeltXp, 100, group);
        }));

        // Usos de los bloques del HFIL (2026-10-04): la arena de ceniza se funde a vidrio y se
        // compacta en arenisca (2x2, como la vanilla); la roca calcinada se funde a piedra lisa;
        // la costra de azufre, con carbón vegetal, da pólvora (azufre + carbón: la mitad de la receta
        // real de la pólvora negra; el salitre no existe en el juego).
        oreSmelting(recipeOutput, List.of(ModBlocks.HFIL_CINDER_SAND.get()), RecipeCategory.BUILDING_BLOCKS,
                Items.GLASS, 0.1f, 200, "hfil_glass");
        oreSmelting(recipeOutput, List.of(ModBlocks.HFIL_SCORCHED_STONE.get()), RecipeCategory.BUILDING_BLOCKS,
                Items.STONE, 0.1f, 200, "hfil_stone");
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.HFIL_CINDER_SANDSTONE.get(), 1)
                .pattern("SS")
                .pattern("SS")
                .define('S', ModBlocks.HFIL_CINDER_SAND.get())
                .unlockedBy("has_hfil_cinder_sand", has(ModBlocks.HFIL_CINDER_SAND.get()))
                .save(recipeOutput);
        ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, Items.GUNPOWDER, 2)
                .requires(ModBlocks.HFIL_SULFUR_CRUST.get())
                .requires(Items.CHARCOAL)
                .unlockedBy("has_hfil_sulfur_crust", has(ModBlocks.HFIL_SULFUR_CRUST.get()))
                .save(recipeOutput);

        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_IRON_ORE.get()),   RecipeCategory.MISC, Items.IRON_INGOT,   0.7f, 200, "namekian_iron");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_IRON_ORE.get()),   RecipeCategory.MISC, Items.IRON_INGOT,   0.7f, 100, "namekian_iron");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_GOLD_ORE.get()),   RecipeCategory.MISC, Items.GOLD_INGOT,   1.0f, 200, "namekian_gold");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_GOLD_ORE.get()),   RecipeCategory.MISC, Items.GOLD_INGOT,   1.0f, 100, "namekian_gold");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_COPPER_ORE.get()), RecipeCategory.MISC, Items.COPPER_INGOT, 0.7f, 200, "namekian_copper");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_COPPER_ORE.get()), RecipeCategory.MISC, Items.COPPER_INGOT, 0.7f, 100, "namekian_copper");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_COAL_ORE.get()),   RecipeCategory.MISC, Items.COAL,         0.1f, 200, "namekian_coal");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_COAL_ORE.get()),   RecipeCategory.MISC, Items.COAL,         0.1f, 100, "namekian_coal");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_LAPIS_ORE.get()),  RecipeCategory.MISC, Items.LAPIS_LAZULI, 0.2f, 200, "namekian_lapis");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_LAPIS_ORE.get()),  RecipeCategory.MISC, Items.LAPIS_LAZULI, 0.2f, 100, "namekian_lapis");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_REDSTONE_ORE.get()), RecipeCategory.MISC, Items.REDSTONE,   0.7f, 200, "namekian_redstone");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_REDSTONE_ORE.get()), RecipeCategory.MISC, Items.REDSTONE,   0.7f, 100, "namekian_redstone");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEKIAN_DIAMOND_ORE.get()),  RecipeCategory.MISC, Items.DIAMOND,    1.0f, 200, "namekian_diamond");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEKIAN_DIAMOND_ORE.get()),  RecipeCategory.MISC, Items.DIAMOND,    1.0f, 100, "namekian_diamond");
        oreSmelting(recipeOutput, List.of(ModBlocks.NAMEK_CRYSTAL_ORE.get()),  RecipeCategory.MISC, ModItems.NAMEK_CRYSTAL.get(),  1.0f, 200, "namek_crystal");
        oreBlasting(recipeOutput, List.of(ModBlocks.NAMEK_CRYSTAL_ORE.get()),  RecipeCategory.MISC, ModItems.NAMEK_CRYSTAL.get(),  1.0f, 100, "namek_crystal");
        oreSmelting(recipeOutput, List.of(ModBlocks.ENERGY_CRYSTAL_ORE.get()), RecipeCategory.MISC, ModItems.ENERGY_CRYSTAL.get(), 1.0f, 200, "energy_crystal");
        oreBlasting(recipeOutput, List.of(ModBlocks.ENERGY_CRYSTAL_ORE.get()), RecipeCategory.MISC, ModItems.ENERGY_CRYSTAL.get(), 1.0f, 100, "energy_crystal");
        oreSmelting(recipeOutput, List.of(ModBlocks.SACRED_STONE_ORE.get()),   RecipeCategory.MISC, ModItems.SACRED_STONE.get(),   0.2f, 200, "sacred_stone");
        oreBlasting(recipeOutput, List.of(ModBlocks.SACRED_STONE_ORE.get()),   RecipeCategory.MISC, ModItems.SACRED_STONE.get(),   0.2f, 100, "sacred_stone");
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_WHITE.get(),      Blocks.WHITE_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_LIGHT_GRAY.get(), Blocks.LIGHT_GRAY_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_GRAY.get(),       Blocks.GRAY_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_BLACK.get(),      Blocks.BLACK_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_BROWN.get(),      Blocks.BROWN_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_RED.get(),        Blocks.RED_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_ORANGE.get(),     Blocks.ORANGE_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_YELLOW.get(),     Blocks.YELLOW_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_GREEN.get(),      Blocks.GREEN_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_CYAN.get(),       Blocks.CYAN_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_LIGHT_BLUE.get(), Blocks.LIGHT_BLUE_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_BLUE.get(),       Blocks.BLUE_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_PURPLE.get(),     Blocks.PURPLE_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_MAGENTA.get(),    Blocks.MAGENTA_CONCRETE);
        structuralConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_PINK.get(),       Blocks.PINK_CONCRETE);
        tintedConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_DARK_GREEN.get(),
                ModBlocks.STRUCTURAL_CONCRETE_GREEN.get(), Items.BLACK_DYE);
        tintedConcrete(recipeOutput, ModBlocks.STRUCTURAL_CONCRETE_DARK_RED.get(),
                ModBlocks.STRUCTURAL_CONCRETE_RED.get(), Items.BLACK_DYE);

        for (var fam : ModBlocks.buildingFamilies()) {
            sacredFamily(recipeOutput, fam.block().get(),
                    fam.stairs().get(), fam.slab().get(), fam.wall().get());
        }

        // Escaleras/losas de lana, terracota y concreto vanilla: mesa (6 → 4, 3 → 6) y cortapiedras
        // (1 → 1, 1 → 2). La lana también va al cortapiedras aunque vanilla no la corte: pedido
        // del usuario (2026-12-04).
        for (var v : com.hmc.zenkai.registry.VanillaColoredVariants.ALL) {
            Block base = v.baseBlock();
            ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, v.stairs().get(), 4)
                    .pattern("B  ").pattern("BB ").pattern("BBB")
                    .define('B', base)
                    .unlockedBy("has_" + v.base(), has(base)).save(recipeOutput);
            ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, v.slab().get(), 6)
                    .pattern("BBB")
                    .define('B', base)
                    .unlockedBy("has_" + v.base(), has(base)).save(recipeOutput);
            stonecut(recipeOutput, base, v.stairs().get(), 1);
            stonecut(recipeOutput, base, v.slab().get(), 2);
        }
    }

    protected static void oreSmelting(@NotNull RecipeOutput recipeOutput, List<ItemLike> pIngredients, @NotNull RecipeCategory pCategory, @NotNull ItemLike pResult,
                                      float pExperience, int pCookingTIme, @NotNull String pGroup) {
        oreCooking(recipeOutput, RecipeSerializer.SMELTING_RECIPE, SmeltingRecipe::new, pIngredients, pCategory, pResult,
                pExperience, pCookingTIme, pGroup, "_from_smelting");
    }

    protected static void oreBlasting(@NotNull RecipeOutput recipeOutput, List<ItemLike> pIngredients, @NotNull RecipeCategory pCategory, @NotNull ItemLike pResult,
                                      float pExperience, int pCookingTime, @NotNull String pGroup) {
        oreCooking(recipeOutput, RecipeSerializer.BLASTING_RECIPE, BlastingRecipe::new, pIngredients, pCategory, pResult,
                pExperience, pCookingTime, pGroup, "_from_blasting");
    }

    private static TagKey<Item> itemtag(String id) {
        ResourceLocation rl = ResourceLocation.parse(id);
        return TagKey.create(Registries.ITEM, rl);
    }

    protected static <T extends AbstractCookingRecipe> void oreCooking(@NotNull RecipeOutput recipeOutput, RecipeSerializer<T> pCookingSerializer, AbstractCookingRecipe.@NotNull Factory<T> factory,
                                                                       List<ItemLike> pIngredients, @NotNull RecipeCategory pCategory, @NotNull ItemLike pResult, float pExperience, int pCookingTime, @NotNull String pGroup, String pRecipeName) {
        for(ItemLike itemlike : pIngredients) {
            net.minecraft.data.recipes.SimpleCookingRecipeBuilder.generic(Ingredient.of(itemlike), pCategory, pResult, pExperience, pCookingTime, pCookingSerializer, factory).group(pGroup).unlockedBy(getHasName(itemlike), has(itemlike))
                    .save(recipeOutput, Zenkai.MOD_ID + ":" + getItemName(pResult) + pRecipeName + "_" + getItemName(itemlike));
        }
    }

    /** Escalera, losa y muro de una variante, con la geometría de vainilla. */
    private static void sacredFamily(RecipeOutput out, Block base, Block stairs, Block slab, Block wall) {
        String baseName = BuiltInRegistries.BLOCK.getKey(base).getPath();

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, stairs, 4)
                .pattern("B  ").pattern("BB ").pattern("BBB")
                .define('B', base)
                .unlockedBy("has_" + baseName, has(base)).save(out);

        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, slab, 6)
                .pattern("BBB")
                .define('B', base)
                .unlockedBy("has_" + baseName, has(base)).save(out);

        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, wall, 6)
                .pattern("BBB").pattern("BBB")
                .define('B', base)
                .unlockedBy("has_" + baseName, has(base)).save(out);

        // Cantero: la losa sale a 2 por bloque, el resto a 1. Igual que la piedra vanilla.
        stonecut(out, base, stairs, 1);
        stonecut(out, base, slab, 2);
        stonecut(out, base, wall, 1);
    }

    /** Cadena natural → pulido → ladrillos: 2x2 → 4 en cada paso, y en el cantero cada eslabón
     *  da los siguientes y las piezas de sus familias (como la deepslate vanilla). */
    private static void riftChain(RecipeOutput out, Block raw, Block polished, Block bricks) {
        twoByTwo(out, raw, polished);
        twoByTwo(out, polished, bricks);
        stonecutWithPieces(out, raw, polished);
        stonecutWithPieces(out, raw, bricks);
        stonecutWithPieces(out, polished, bricks);
    }

    private static void twoByTwo(RecipeOutput out, Block input, Block result) {
        String in = BuiltInRegistries.BLOCK.getKey(input).getPath();
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, result, 4)
                .pattern("SS").pattern("SS")
                .define('S', input)
                .unlockedBy("has_" + in, has(input)).save(out);
    }

    /** Cantero de {@code input} al bloque {@code target} y a las tres piezas de su familia
     *  (las de la propia familia, desde {@code target}, ya las da sacredFamily). */
    private static void stonecutWithPieces(RecipeOutput out, Block input, Block target) {
        stonecut(out, input, target, 1);
        for (var fam : ModBlocks.buildingFamilies()) {
            if (fam.block().get() != target) continue;
            stonecut(out, input, fam.stairs().get(), 1);
            stonecut(out, input, fam.slab().get(), 2);
            stonecut(out, input, fam.wall().get(), 1);
        }
    }

    /** Gelatina teñida: 8 gelatinas de cualquier color alrededor de un tinte → 8 de ese color, como
     *  el cristal tintado. El color viaja en el componente BLOCK_STATE del ítem (lo aplica
     *  BlockItem al colocarlo), así que el resultado es un ItemStack con ese componente. */
    private static void janembaBubbleDyeing(RecipeOutput out) {
        Block bubble = ModBlocks.HFIL_JANEMBA_BUBBLE.get();
        for (net.minecraft.world.item.DyeColor dye : net.minecraft.world.item.DyeColor.values()) {
            var color = com.hmc.zenkai.content.block.JanembaBubbleBlock.Color.of(dye);
            net.minecraft.world.item.ItemStack result = com.hmc.zenkai.content.block.JanembaBubbleBlock.stackOf(color, 8);
            ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, result)
                    .pattern("JJJ").pattern("JDJ").pattern("JJJ")
                    .define('J', bubble)
                    .define('D', net.minecraft.world.item.DyeItem.byColor(dye))
                    .group("hfil_janemba_bubble_dyeing")
                    .unlockedBy("has_hfil_janemba_bubble", has(bubble))
                    .save(out, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                            "hfil_janemba_bubble_" + color.getSerializedName() + "_from_dyeing"));
        }
    }

    /** Un uso para cada cosa de Namek (2026-12-17): lo que se convierte en material de vainilla. */
    private static void namekUses(RecipeOutput out) {
        ShapedRecipeBuilder.shaped(RecipeCategory.TRANSPORTATION, ModItems.NAMEK_MANTA_SADDLEBAGS.get())
                .pattern("MMM").pattern("MCM")
                .define('M', ModItems.NAMEK_MANTA_SCALE.get())
                .define('C', Items.CHEST)
                .unlockedBy("has_namek_manta_scale", has(ModItems.NAMEK_MANTA_SCALE.get()))
                .save(out);
        ShapelessRecipeBuilder.shapeless(RecipeCategory.FOOD, ModItems.NAMEK_LIVER_STEW.get())
                .requires(ModItems.NAMEK_FISH_LIVER.get())
                .requires(ModItems.NAMEKIAN_HERB.get())
                .requires(ModBlocks.NAMEK_LAMP_MUSHROOM.get())
                .requires(Items.BOWL)
                .unlockedBy("has_namek_fish_liver", has(ModItems.NAMEK_FISH_LIVER.get()))
                .save(out);
        convert(out, ModBlocks.NAMEK_STAR_FLOWER.get(), 1, Items.YELLOW_DYE, 1);
        convert(out, ModBlocks.NAMEK_BELLFLOWER.get(), 1, Items.LIGHT_BLUE_DYE, 1);
        convert(out, ModBlocks.NAMEK_ROCK_LICHEN.get(), 1, Items.GREEN_DYE, 1);
        convert(out, ModBlocks.NAMEK_BLUE_RUSH.get(), 1, Items.SUGAR, 1);
        convert(out, ModBlocks.NAMEK_LAMP_MUSHROOM.get(), 4, Items.GLOWSTONE_DUST, 1);
        convert(out, ModBlocks.MIRE_ROOTS.get(), 4, Items.STICK, 4);
        convert(out, ModBlocks.NAMEK_NACRE.get(), 4, Items.QUARTZ, 1);

        net.minecraft.data.recipes.ShapelessRecipeBuilder.shapeless(RecipeCategory.BUILDING_BLOCKS, Items.MOSSY_COBBLESTONE)
                .requires(Items.COBBLESTONE).requires(ModBlocks.NAMEK_MOSS_VINES.get())
                .unlockedBy("has_namek_moss_vines", has(ModBlocks.NAMEK_MOSS_VINES.get()))
                .save(out, "zenkai:mossy_cobblestone_from_namek_moss_vines");

        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, Items.SADDLE)
                .pattern("HHH").pattern("BHB").pattern("B B")
                .define('H', ModItems.NAMEK_HIDE).define('B', ModItems.LARGE_BONE)
                .unlockedBy("has_namek_hide", has(ModItems.NAMEK_HIDE))
                .save(out, "zenkai:saddle_from_namek_hide");

        var algae = Ingredient.of(ModBlocks.NAMEK_ALGAE.get());
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smelting(algae, RecipeCategory.FOOD, Items.DRIED_KELP, 0.1f, 200)
                .unlockedBy("has_namek_algae", has(ModBlocks.NAMEK_ALGAE.get())).save(out, "zenkai:dried_kelp_from_namek_algae_smelting");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.smoking(algae, RecipeCategory.FOOD, Items.DRIED_KELP, 0.1f, 100)
                .unlockedBy("has_namek_algae", has(ModBlocks.NAMEK_ALGAE.get())).save(out, "zenkai:dried_kelp_from_namek_algae_smoking");
        net.minecraft.data.recipes.SimpleCookingRecipeBuilder.campfireCooking(algae, RecipeCategory.FOOD, Items.DRIED_KELP, 0.1f, 600)
                .unlockedBy("has_namek_algae", has(ModBlocks.NAMEK_ALGAE.get())).save(out, "zenkai:dried_kelp_from_namek_algae_campfire_cooking");

        stonecut(out, ModBlocks.NAMEK_NACRE.get(), ModBlocks.NAMEK_NACRE_RIB.get(), 1);
        stonecut(out, ModBlocks.NAMEK_NACRE_RIB.get(), ModBlocks.NAMEK_NACRE.get(), 1);
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, ModBlocks.NAMEK_POLISHED_NACRE.get(), 4)
                .pattern("NN").pattern("NN")
                .define('N', ModBlocks.NAMEK_NACRE.get())
                .unlockedBy("has_namek_nacre", has(ModBlocks.NAMEK_NACRE.get())).save(out);
        stonecut(out, ModBlocks.NAMEK_NACRE.get(), ModBlocks.NAMEK_POLISHED_NACRE.get(), 1);
        ShapedRecipeBuilder.shaped(RecipeCategory.DECORATIONS, ModBlocks.NAMEK_PEARL_LAMP.get(), 1)
                .pattern(" N ").pattern("NGN").pattern(" N ")
                .define('N', ModBlocks.NAMEK_NACRE.get()).define('G', ModItems.NAMEK_LAMP_GLAND.get())
                .unlockedBy("has_namek_lamp_gland", has(ModItems.NAMEK_LAMP_GLAND.get())).save(out);
    }

    /** {@code inputN} de una sola cosa dan {@code resultN} de otra, sin forma. */
    private static void convert(RecipeOutput out, ItemLike input, int inputN, ItemLike result, int resultN) {
        String in = BuiltInRegistries.ITEM.getKey(input.asItem()).getPath();
        String res = BuiltInRegistries.ITEM.getKey(result.asItem()).getPath();
        net.minecraft.data.recipes.ShapelessRecipeBuilder.shapeless(RecipeCategory.MISC, result, resultN)
                .requires(input, inputN)
                .unlockedBy("has_" + in, has(input))
                .save(out, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, res + "_from_" + in));
    }

    private static void stonecut(RecipeOutput out, ItemLike input, ItemLike result, int count) {
        String in  = BuiltInRegistries.ITEM.getKey(input.asItem()).getPath();
        String res = BuiltInRegistries.ITEM.getKey(result.asItem()).getPath();
        SingleItemRecipeBuilder.stonecutting(Ingredient.of(input), RecipeCategory.BUILDING_BLOCKS, result, count)
                .unlockedBy("has_" + in, has(input))
                .save(out, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, res + "_from_" + in + "_stonecutting"));
    }

    /** Hormigón armado: 8 de hormigón vainilla del mismo color rodeando 1 lingote de hierro. */
    private static void structuralConcrete(RecipeOutput out, Block result, ItemLike vanillaConcrete) {
        ShapedRecipeBuilder.shaped(RecipeCategory.BUILDING_BLOCKS, result, 8)
                .pattern("CCC").pattern("CIC").pattern("CCC")
                .define('C', vanillaConcrete)
                .define('I', Tags.Items.INGOTS_IRON)   // tag: compatible con hierro de otros mods
                .unlockedBy(getHasName(vanillaConcrete), has(vanillaConcrete))
                .save(out);
    }

    /** Tonos que no existen en vainilla: se tiñen desde el structural claro equivalente,
     *  que ya lleva el refuerzo de hierro dentro. */
    private static void tintedConcrete(RecipeOutput out, Block result, Block base, ItemLike dye) {
        ShapelessRecipeBuilder.shapeless(RecipeCategory.BUILDING_BLOCKS, result, 8)
                .requires(base, 8)
                .requires(dye)
                .unlockedBy(getHasName(base), has(base))
                .save(out);
    }

    /** Mejora de gravedad: material en el centro, la anterior debajo, redstone y hierro alrededor. */
    private static void gravityUpgrade(RecipeOutput out, Item result, Ingredient material, Ingredient previous) {
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, result, 1)
                .pattern("RIR").pattern("IMI").pattern("RPR")
                .define('R', Tags.Items.DUSTS_REDSTONE)
                .define('I', Tags.Items.INGOTS_IRON)
                .define('M', material)
                .define('P', previous)
                .unlockedBy("has_gravity_chamber", has(ModBlocks.GRAVITY_CHAMBER.get()))
                .save(out);
    }

    /**
     * Duplicado de una plantilla de atributos en la mesa, calcado del de la plantilla de mejora de netherita
     * ("#S#", "#C#", "###" con diamantes y netherrack): katchin alrededor, la plantilla arriba y el motivo en el centro.
     */
    private static void attributeTemplate(RecipeOutput out, Item template, Ingredient motif) {
        ShapedRecipeBuilder.shaped(RecipeCategory.MISC, template, 2)
                .pattern("KTK").pattern("KMK").pattern("KKK")
                .define('K', ModItems.KATCHIN_INGOT)
                .define('T', template)
                .define('M', motif)
                .unlockedBy("has_template", has(template))
                .save(out, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                        BuiltInRegistries.ITEM.getKey(template).getPath() + "_duplication"));
    }


    /** Cápsula de hierro en adelante: «ICI» / «IPI» (4 lingotes, cristal de energía y perla). */
    private static void capsuleRecipe(RecipeOutput out, net.minecraft.world.item.Item capsule,
                                      net.minecraft.tags.TagKey<net.minecraft.world.item.Item> ingot) {
        ShapedRecipeBuilder.shaped(RecipeCategory.TOOLS, capsule, 1)
                .pattern("ICI").pattern("IPI")
                .define('I', ingot)
                .define('C', itemtag("c:gems/energy_crystal"))
                .define('P', Tags.Items.ENDER_PEARLS)
                .unlockedBy("has_energy_crystal", has(ModItems.ENERGY_CRYSTAL.get())).save(out);
    }
}