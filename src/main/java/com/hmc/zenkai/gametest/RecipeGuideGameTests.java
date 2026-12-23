package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.fluidreact.FluidReactions.Family;
import com.hmc.zenkai.feature.guide.FluidReactionCatalog;
import com.hmc.zenkai.feature.guide.RecipeChains;
import com.hmc.zenkai.feature.guide.RecipeChains.Chain;
import com.hmc.zenkai.feature.guide.RecipeChains.Raw;
import com.hmc.zenkai.feature.guide.RecipeChains.Station;
import com.hmc.zenkai.feature.guide.RecipeChains.Step;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * P6.7, «Manual técnico» (compat opcional con Patchouli): la cadena hacia atrás sale de las recetas reales y sin bucles, una
 * receta distinta cambia la cadena (lo que hace un datapack tras {@code /reload}), las tablas de fluidos salen del código, y
 * sin Patchouli no se registra nada del libro (ni su receta ni la pestaña de logros).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecipeGuideGameTests {
    private RecipeGuideGameTests() {}

    /** Las armaduras se registran por set (ArmorSets): se buscan por id. */
    private static Item chest() {
        return net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "frieza_force_armor_chestplate"));
    }

    private static boolean has(Chain c, Station st) {
        for (Step s : c.steps()) if (s.station() == st) return true;
        return false;
    }

    private static int raw(Chain c, Item item) {
        for (Raw r : c.raw()) if (r.stack().is(item)) return r.count();
        return 0;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void imbuedArmorChainUsesRealRecipes(GameTestHelper helper) {
        Chain c = RecipeChains.resolve(helper.getLevel(), new ItemStack(chest()), true);
        helper.assertTrue(!c.steps().isEmpty(), "La armadura imbuida debe tener pasos");
        helper.assertTrue(c.steps().get(c.steps().size() - 1).station() == Station.IMBUING, "El último paso es imbuir");
        helper.assertTrue(has(c, Station.FABRICATOR), "Debe pasar por la máquina de fabricación");
        helper.assertTrue(has(c, Station.BLASTING), "El lingote de katchin sale del alto horno (no del bloque ni del polvo)");
        helper.assertTrue(raw(c, ModItems.RAW_KATCHIN.get()) == 8, "8 lingotes → 8 de katchin crudo, salió " + raw(c, ModItems.RAW_KATCHIN.get()));
        helper.assertTrue(raw(c, ModItems.KATCHIN_INGOT.get()) == 0, "El lingote no es materia prima: se fabrica");
        helper.assertTrue(c.totalEnergy() >= 40_000, "La fabricación del peto cuesta 40 000 FE, total " + c.totalEnergy());
        helper.assertTrue(c.perPointStep() != null && c.perPointStep().ki() != null, "Imbuir pide un tipo de Ki por punto");
        helper.succeed();
    }

    /** Sin bucles: el reciclaje del triturador (armadura → hilos) y lingote ↔ bloque nunca entran en la cadena. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chainHasNoCycles(GameTestHelper helper) {
        Chain c = RecipeChains.resolve(helper.getLevel(), new ItemStack(chest()), false);
        for (Step s : c.steps()) {
            helper.assertTrue(s.station() != Station.CRUSHER, "El reciclaje no debe aparecer en la cadena");
            for (RecipeChains.Input in : s.inputs()) {
                helper.assertFalse(in.shown().is(chest()) && s.station() != Station.IMBUING,
                        "La meta no puede ser entrada de su propia cadena");
            }
        }
        helper.succeed();
    }

    /** Un datapack que cambia la receta: la misma resolución con otra lista de recetas da otra cadena. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void changedRecipeChangesChain(GameTestHelper helper) {
        Item capsule = ModItems.CAPSULE_NETHERITE.get();
        List<RecipeHolder<?>> recipes = new ArrayList<>();
        for (RecipeHolder<?> h : helper.getLevel().getRecipeManager().getRecipes()) {
            if (!h.value().getResultItem(helper.getLevel().registryAccess()).is(capsule)) recipes.add(h);
        }
        ShapelessRecipe fake = new ShapelessRecipe("", CraftingBookCategory.MISC, new ItemStack(capsule),
                NonNullList.of(Ingredient.EMPTY, Ingredient.of(Items.DIRT)));
        recipes.add(new RecipeHolder<>(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "test_fake_capsule"), fake));
        Chain c = RecipeChains.resolve(recipes, helper.getLevel(), new ItemStack(capsule), false);
        helper.assertTrue(c.steps().size() == 1, "Con la receta cambiada solo queda un paso, hay " + c.steps().size());
        helper.assertTrue(raw(c, Items.DIRT) == 1, "La materia prima pasa a ser tierra");
        helper.assertTrue(raw(c, Items.NETHERITE_INGOT) == 0, "La netherita de la receta original ya no aparece");
        Chain real = RecipeChains.resolve(helper.getLevel(), new ItemStack(capsule), false);
        helper.assertTrue(raw(real, Items.NETHERITE_INGOT) == 4, "Con la receta de serie hacen falta 4 de netherita");
        helper.succeed();
    }

    /** Duplicar plantillas: la receta que multiplica su entrada vale para la meta y la plantilla cuenta como materia prima. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void templateDuplicationIsAStep(GameTestHelper helper) {
        Item tpl = ModItems.AUGMENT_TEMPLATE.get();
        Chain c = RecipeChains.resolve(helper.getLevel(), new ItemStack(tpl), false);
        helper.assertTrue(has(c, Station.FABRICATOR), "La plantilla se duplica en la máquina de fabricación");
        helper.assertTrue(raw(c, tpl) == 1, "Hace falta una plantilla de partida");
        helper.succeed();
    }

    /** Las filas del libro salen de las tablas del juego (y las variantes de color se juntan en una fila). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fluidCatalogReadsGameTables(GameTestHelper helper) {
        var pairs = FluidReactionCatalog.fluidPairs(Family.KI_SUPER);
        helper.assertTrue(pairs.get(0).result() == Blocks.GLASS, "Ki + agua → cristal");
        helper.assertTrue(pairs.get(1).result() == Blocks.ANDESITE, "Ki Súper + lava → andesita");
        boolean cobble = false;
        for (var r : FluidReactionCatalog.blockRows(Family.KI_SUPER)) {
            if (r.from().get(0) == Blocks.COBBLESTONE && r.to().get(0) == Blocks.GRAVEL && r.seconds() == 4) cobble = true;
        }
        helper.assertTrue(cobble, "Ki Súper: adoquín → grava en 4 s");
        boolean concrete = false;
        for (var r : FluidReactionCatalog.blockRows(Family.HEALING)) {
            if (r.from().size() == 16 && r.seconds() == 0) concrete = true;
        }
        helper.assertTrue(concrete, "Los 16 hormigones en polvo van en una sola fila");
        helper.succeed();
    }

    /** Sin Patchouli: ni la receta del libro ni la pestaña de logros existen (condición mod_loaded). Con él, las dos. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bookDataOnlyWithPatchouli(GameTestHelper helper) {
        boolean loaded = ModList.get().isLoaded("patchouli");
        var server = helper.getLevel().getServer();
        boolean recipe = server.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "tecnologia_book")).isPresent();
        boolean adv = server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "guide/root")) != null;
        helper.assertTrue(recipe == loaded, "Receta del libro: " + recipe + " con Patchouli " + loaded);
        helper.assertTrue(adv == loaded, "Pestaña de logros del libro: " + adv + " con Patchouli " + loaded);
        helper.succeed();
    }
}
