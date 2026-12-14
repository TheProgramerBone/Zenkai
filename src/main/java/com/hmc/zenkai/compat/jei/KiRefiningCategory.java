package com.hmc.zenkai.compat.jei;

import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kirefine.KiRefiningRecipe;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.util.ZenkaiNumbers;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawableStatic;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Locale;

/**
 * JEI: refinador de Ki (0.7.2 §3.8; recetas por datapack {@code zenkai:ki_refining}). Ki de entrada, catalizador y siembra
 * (que no se gasta) → Ki de salida; a la derecha, la lente que hace falta, la FE y el tiempo.
 */
public class KiRefiningCategory extends AbstractRecipeCategory<RecipeHolder<KiRefiningRecipe>> {

    @SuppressWarnings("unchecked")
    public static final RecipeType<RecipeHolder<KiRefiningRecipe>> TYPE = RecipeType.create(com.hmc.zenkai.Zenkai.MOD_ID,
            "ki_refining", (Class<RecipeHolder<KiRefiningRecipe>>) (Class<?>) RecipeHolder.class);

    private static final int W = 170, H = 58, TEXT_X = 84;
    private final IDrawableStatic arrow;

    public KiRefiningCategory(IGuiHelper gui) {
        super(TYPE, Component.translatable("jei.zenkai.ki_refining"), gui.createDrawableItemLike(ModBlocks.KI_REFINER.get()), W, H);
        this.arrow = gui.getRecipeArrow();
    }

    @Override
    public void setRecipe(@NotNull IRecipeLayoutBuilder b, @NotNull RecipeHolder<KiRefiningRecipe> h, @NotNull IFocusGroup focuses) {
        KiRefiningRecipe r = h.value();
        b.addSlot(RecipeIngredientRole.INPUT, 1, 1).setStandardSlotBackground()
                .setFluidRenderer(r.inputAmount(), false, 16, 16)
                .addFluidStack(r.inputKi().fluid().source().get(), r.inputAmount());
        r.catalyst().ifPresent(c -> b.addSlot(RecipeIngredientRole.INPUT, 1, 21).setStandardSlotBackground()
                .addItemStacks(Arrays.asList(c.getItems()))
                .addRichTooltipCallback((slot, tip) -> tip.add(Component.translatable("jei.zenkai.ki_refining.catalyst_batches",
                        ZenkaiNumbers.screen((long) r.catalystBatches())))));
        // La siembra es una llave: CATALYST para JEI (hace falta, no se consume).
        r.seed().ifPresent(s -> b.addSlot(RecipeIngredientRole.CATALYST, 1, 41).setStandardSlotBackground()
                .setFluidRenderer(s.amount(), false, 16, 16)
                .addFluidStack(s.ki().fluid().source().get(), s.amount()));
        b.addSlot(RecipeIngredientRole.OUTPUT, 56, 21).setOutputSlotBackground()
                .setFluidRenderer(r.outputAmount(), false, 16, 16)
                .addFluidStack(r.outputKi().fluid().source().get(), r.outputAmount());
    }

    @Override
    public void draw(@NotNull RecipeHolder<KiRefiningRecipe> h, @NotNull IRecipeSlotsView view, @NotNull GuiGraphics g,
                     double mouseX, double mouseY) {
        KiRefiningRecipe r = h.value();
        arrow.draw(g, 24, 21);
        line(g, mb(r.inputAmount(), r.inputKi()), 0);
        line(g, mb(r.outputAmount(), r.outputKi()), 10);
        line(g, lens(r.minLens()), 22);
        line(g, Component.literal(ZenkaiNumbers.screen((long) r.energy()) + " FE · "
                + ZenkaiNumbers.screen(r.ticks() / 20.0) + " s"), 32);
        r.seed().ifPresent(s -> line(g, Component.translatable("jei.zenkai.ki_refining.seed",
                ZenkaiNumbers.screen((long) s.amount())), 44));
    }

    private static Component mb(int amount, KiEnergyType t) {
        return Component.literal(ZenkaiNumbers.screen((long) amount) + " mB ").append(Component.translatable(
                "screen.zenkai.ki_refiner.ki." + t.name().toLowerCase(Locale.ROOT)));
    }

    /** Qué lente pide: la de bajar (cualquiera), Súper o mejor, o exactamente la Divina o la Legendaria. */
    private static Component lens(KiEnergyType min) {
        if (min == KiEnergyType.BASE) return Component.translatable("jei.zenkai.ki_refining.lens.any");
        Component name = Component.translatable("screen.zenkai.ki_condenser.lens." + min.name().toLowerCase(Locale.ROOT));
        return min == KiEnergyType.SUPER ? Component.translatable("jei.zenkai.ki_refining.lens.or_better", name) : name;
    }

    /** Una línea de la columna derecha; si una traducción no cabe, se encoge en vez de salirse. */
    private static void line(GuiGraphics g, Component text, int y) {
        var font = Minecraft.getInstance().font;
        int room = W - TEXT_X, w = font.width(text);
        g.pose().pushPose();
        float k = w <= room ? 1f : room / (float) w;
        g.pose().translate(TEXT_X, y + (1 - k) * font.lineHeight / 2f, 0);
        g.pose().scale(k, k, 1f);
        g.drawString(font, text, 0, 0, 0xFF404040, false);
        g.pose().popPose();
    }
}
