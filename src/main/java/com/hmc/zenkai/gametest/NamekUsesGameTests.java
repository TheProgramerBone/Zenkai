package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps;

/** Que cada cosa de Namek conserve su uso (2026-12-17). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekUsesGameTests {
    private NamekUsesGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekConversionRecipesLoad(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (String id : new String[]{"yellow_dye_from_namek_star_flower", "light_blue_dye_from_namek_bellflower",
                "green_dye_from_namek_rock_lichen", "sugar_from_namek_blue_rush", "glowstone_dust_from_namek_lamp_mushroom",
                "stick_from_mire_roots", "quartz_from_namek_nacre", "mossy_cobblestone_from_namek_moss_vines",
                "saddle_from_namek_hide", "dried_kelp_from_namek_algae_smelting",
                "namek_nacre_rib_from_namek_nacre_stonecutting", "namek_nacre_from_namek_nacre_rib_stonecutting",
                "crushing/namek_crab_shell", "crushing/namek_shell_stone"}) {
            helper.assertTrue(recipes.byKey(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, id)).isPresent(), "Falta la receta " + id);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekItemsHaveTheirUse(GameTestHelper helper) {
        helper.assertTrue(new ItemStack(ModItems.NAMEK_FISH.get()).is(ItemTags.CAT_FOOD), "El pescado namek no es comida de gato");
        helper.assertTrue(ModBlocks.NAMEK_STAR_FLOWER.get().asItem().builtInRegistryHolder()
                .getData(NeoForgeDataMaps.COMPOSTABLES) != null, "La flora namek no se composta");

        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        double reach = player.getAttributeValue(Attributes.BLOCK_INTERACTION_RANGE);
        var claw = new ItemStack(ModItems.NAMEK_GIANT_CLAW.get());
        double[] added = {0, 0};
        claw.forEachModifier(EquipmentSlot.OFFHAND, (attr, mod) -> added[0] += mod.amount());
        claw.forEachModifier(EquipmentSlot.MAINHAND, (attr, mod) -> added[1] += mod.amount());
        helper.assertTrue(added[0] == 2.0 && added[1] == 0.0 && reach > 0, "La pinza da " + added[0] + " en la secundaria y " + added[1] + " en la principal");
        helper.assertTrue(!claw.isDamageableItem(), "La pinza no debe gastarse");

        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        var cracked = ModBlocks.NAMEK_CRACKED_STONE.get().defaultBlockState();
        helper.assertTrue(cracked.getDestroySpeed(level, at) < 0, "La piedra agrietada se puede picar");

        var spawn = ModBlocks.NAMEK_FROGSPAWN.get().defaultBlockState();
        var silk = new ItemStack(Items.SHEARS);
        silk.enchant(level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH), 1);
        helper.assertTrue(Block.getDrops(spawn, level, at, null, null, ItemStack.EMPTY).isEmpty(), "Los huevos caen sin toque de seda");
        var drops = Block.getDrops(spawn, level, at, null, null, silk);
        helper.assertTrue(drops.size() == 1 && drops.getFirst().is(ModItems.NAMEK_FROGSPAWN.get()), "Con toque de seda no caen los huevos");
        helper.succeed();
    }

    /** Harina de hueso en el césped de Namek: gasta una, da flora de Namek y no actúa con el bloque tapado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void boneMealGrowsNamekGrass(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        var grass = ModBlocks.NAMEKIAN_GRASS_BLOCK.get().defaultBlockState();
        level.setBlockAndUpdate(at, grass);

        level.setBlockAndUpdate(at.above(), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        var meal = new ItemStack(Items.BONE_MEAL, 2);
        helper.assertTrue(!net.minecraft.world.item.BoneMealItem.applyBonemeal(meal, level, at, null) && meal.getCount() == 2,
                "Con un bloque encima no debe gastarse");

        level.setBlockAndUpdate(at.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        helper.assertTrue(net.minecraft.world.item.BoneMealItem.applyBonemeal(meal, level, at, null) && meal.getCount() == 1,
                "La harina de hueso no actúa sobre el césped de Namek");
        var plant = level.getBlockState(at.above());
        helper.assertTrue(plant.is(ModBlocks.NAMEK_DEW_TUFT.get()) || plant.is(ModBlocks.NAMEK_CYAN_STALK.get())
                || plant.is(net.minecraft.world.level.block.Blocks.SHORT_GRASS)
                || plant.is(net.minecraft.world.level.block.Blocks.TALL_GRASS)
                || plant.is(net.minecraft.tags.BlockTags.FLOWERS), "No creció nada: " + plant);
        helper.succeed();
    }
}
