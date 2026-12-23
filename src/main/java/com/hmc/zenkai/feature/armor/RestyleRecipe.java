package com.hmc.zenkai.feature.armor;

import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModRecipes;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.jetbrains.annotations.NotNull;

/**
 * Receta sin forma que CAMBIA el estilo de una pieza en vez de crear otra: sale la misma pieza de la mesa (con su desgaste, lo
 * infundido y lo imbuido) con el {@code zenkai:armor_style} de {@code result}. Con la receta vanilla, teñir una
 * pechera imbuida la devolvía nueva y vacía. Mismo JSON que {@code minecraft:crafting_shapeless}.
 */
public class RestyleRecipe extends ShapelessRecipe {
    private RestyleRecipe(ShapelessRecipe base) {
        super(base.getGroup(), base.category(), base.getResultItem(RegistryAccess.EMPTY), base.getIngredients());
    }

    @Override
    public @NotNull ItemStack assemble(@NotNull CraftingInput in, @NotNull HolderLookup.Provider regs) {
        ItemStack result = getResultItem(regs);
        for (int i = 0; i < in.size(); i++) {
            if (!in.getItem(i).is(result.getItem())) continue;
            ItemStack out = in.getItem(i).copyWithCount(1);
            // sin estilo en el resultado = el de fábrica: se quita, y así la pieza vuelve a ser idéntica a una recién hecha
            out.set(ModDataComponents.ARMOR_STYLE.get(), result.get(ModDataComponents.ARMOR_STYLE.get()));
            return out;
        }
        return result.copy();
    }

    @Override public @NotNull RecipeSerializer<?> getSerializer() { return ModRecipes.RESTYLE_SERIALIZER.get(); }

    public static final class Serializer implements RecipeSerializer<RestyleRecipe> {
        private static final MapCodec<RestyleRecipe> CODEC =
                RecipeSerializer.SHAPELESS_RECIPE.codec().xmap(RestyleRecipe::new, r -> r);
        private static final StreamCodec<RegistryFriendlyByteBuf, RestyleRecipe> STREAM_CODEC =
                RecipeSerializer.SHAPELESS_RECIPE.streamCodec().map(RestyleRecipe::new, r -> r);

        @Override public @NotNull MapCodec<RestyleRecipe> codec() { return CODEC; }
        @Override public @NotNull StreamCodec<RegistryFriendlyByteBuf, RestyleRecipe> streamCodec() { return STREAM_CODEC; }
    }
}
