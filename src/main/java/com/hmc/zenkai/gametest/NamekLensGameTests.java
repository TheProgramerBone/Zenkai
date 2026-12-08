package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.KiInfuserBlockEntity;
import com.hmc.zenkai.content.item.NamekLensItem;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Lente de cristal de Namek (0.7.2, tanda de base y supervivencia): receta de mesa de la lente en blanco, una infusión por
 * tipo de ki (recetas de datapack de tools/gen_ki_infusion_recipes.py) y lectura del tier con {@link NamekLensItem#tierOf}.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekLensGameTests {
    private NamekLensGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void infuserMakesEachLensType(GameTestHelper helper) {
        BlockPos abs = helper.absolutePos(POS);
        for (KiEnergyType t : KiEnergyType.values()) {
            helper.setBlock(POS, ModBlocks.KI_INFUSER.get());
            KiInfuserBlockEntity be = (KiInfuserBlockEntity) helper.getBlockEntity(POS);
            be.fillEnergyForTests(50_000);
            be.items().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_TOLERANCE,
                    new ItemStack(ModItems.KI_TOLERANCE_LEGENDARY.get()));
            be.items().setStackInSlot(KiInfuserBlockEntity.SLOT_INPUT, new ItemStack(ModItems.NAMEK_LENS_BLANK.get()));
            be.tank().fill(new FluidStack(t.fluid().source().get(), 1000), IFluidHandler.FluidAction.EXECUTE);
            for (int i = 0; i < 200; i++) {
                KiInfuserBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
            }
            ItemStack out = be.items().getStackInSlot(KiInfuserBlockEntity.SLOT_OUTPUT);
            helper.assertTrue(out.is(ModItems.NAMEK_LENSES.get(t).get()), "Lente en blanco + " + t + " debe dar su lente, sale " + out);
            helper.assertTrue(NamekLensItem.tierOf(out) == t, "tierOf de la lente " + t);
            helper.assertTrue(be.tank().getFluidAmount() == 750, "La lente gasta 250 mB, quedan " + be.tank().getFluidAmount());
            helper.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void blankLensRecipeAndTiers(GameTestHelper helper) {
        var holder = helper.getLevel().getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_lens_blank")).orElseThrow();
        ItemStack result = ((CraftingRecipe) holder.value()).getResultItem(helper.getLevel().registryAccess());
        helper.assertTrue(result.is(ModItems.NAMEK_LENS_BLANK.get()), "La receta de mesa da la lente en blanco");
        helper.assertTrue(NamekLensItem.tierOf(new ItemStack(ModItems.NAMEK_LENS_BLANK.get())) == null, "La lente en blanco no tiene tier");
        helper.assertTrue(NamekLensItem.tierOf(new ItemStack(Items.GLASS)) == null, "Otro ítem no tiene tier");
        helper.assertTrue(NamekLensItem.tierOf(ItemStack.EMPTY) == null, "Vacío no tiene tier");
        helper.succeed();
    }
}
