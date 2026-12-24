package com.hmc.zenkai.compat.jei;

import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Puente de desarrollo para las capturas automáticas (ScreenShots modo «fabricator»): abre una categoría de JEI.
 * Solo se toca si JEI está cargado (quien llama lo comprueba con ModList); el runtime lo deja JeiCompat.
 */
public final class JeiDev {
    private JeiDev() {}

    @Nullable public static IJeiRuntime runtime;

    /** Las recetas del soporte que dan una poción de este mod, «entrada + ingrediente -> salida», y si la poción está en la lista. */
    public static List<String> brewing() {
        if (runtime == null) return List.of("JEI no está listo");
        List<String> out = new java.util.ArrayList<>();
        runtime.getRecipeManager().createRecipeLookup(mezz.jei.api.constants.RecipeTypes.BREWING).get().forEach(r -> {
            String res = potion(r.getPotionOutput());
            if (res.startsWith("zenkai:")) out.add(potion(r.getPotionInputs().getFirst()) + " + " + r.getIngredients() + " -> " + res + " " + r.getPotionOutput());
        });
        runtime.getIngredientManager().getAllItemStacks().stream().filter(s -> potion(s).startsWith("zenkai:"))
                .forEach(s -> out.add("en la lista: " + s + " " + potion(s)));
        return out;
    }

    private static String potion(net.minecraft.world.item.ItemStack s) {
        return s.getOrDefault(net.minecraft.core.component.DataComponents.POTION_CONTENTS, net.minecraft.world.item.alchemy.PotionContents.EMPTY)
                .potion().map(net.minecraft.core.Holder::getRegisteredName).orElse("");
    }

    public static void showRecipesFor(net.minecraft.world.item.ItemStack stack) {
        runtime.getRecipesGui().show(runtime.getJeiHelpers().getFocusFactory().createFocus(
                mezz.jei.api.recipe.RecipeIngredientRole.OUTPUT, mezz.jei.api.constants.VanillaTypes.ITEM_STACK, stack));
    }

    /** 0 = fabricación, 1 = imbuir, 2 = sangre, 3 = infusión de Ki, 4 = triturador. Devuelve false si JEI aún no está listo. */
    public static boolean show(int category) {
        if (runtime == null) return false;
        RecipeType<?> type = switch (category) {
            case 0 -> ArmorFabricationCategory.TYPE;
            case 1 -> ArmorImbuingCategory.TYPE;
            case 3 -> KiInfusionCategory.TYPE;
            case 4 -> CrushingCategory.TYPE;
            default -> BloodDropsCategory.TYPE;
        };
        runtime.getRecipesGui().showTypes(List.of(type));
        return true;
    }
}
