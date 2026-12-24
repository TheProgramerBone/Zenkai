package com.hmc.zenkai.event;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModPotions;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;

/** Pociones con ingredientes de Namek: la glándula saltarina hace de pata de conejo (poción de Salto) y la
 *  Flor de Ajisa da la de la cosecha. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekBrewingRecipes {
    private NamekBrewingRecipes() {}

    @SubscribeEvent
    public static void register(RegisterBrewingRecipesEvent event) {
        event.getBuilder().addMix(Potions.AWKWARD, ModItems.JUMPING_GLAND.get(), Potions.LEAPING);
        event.getBuilder().addMix(Potions.AWKWARD, ModItems.NAMEK_SWIM_BLADDER.get(), Potions.WATER_BREATHING);
        // La de Gurú (GURU_HARVEST) no tiene receta a propósito.
        event.getBuilder().addMix(Potions.AWKWARD, ModBlocks.AJISA_FLOWER.get().asItem(), ModPotions.HARVEST);
        event.getBuilder().addMix(ModPotions.HARVEST, Items.REDSTONE, ModPotions.LONG_HARVEST);
        event.getBuilder().addMix(ModPotions.HARVEST, Items.GLOWSTONE_DUST, ModPotions.STRONG_HARVEST);
    }
}
