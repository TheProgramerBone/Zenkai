package com.hmc.zenkai.event;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.world.item.alchemy.Potions;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.brewing.RegisterBrewingRecipesEvent;

/** Pociones con ingredientes de Namek: la glándula saltarina hace de pata de conejo (poción de Salto). */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekBrewingRecipes {
    private NamekBrewingRecipes() {}

    @SubscribeEvent
    public static void register(RegisterBrewingRecipesEvent event) {
        event.getBuilder().addMix(Potions.AWKWARD, ModItems.JUMPING_GLAND.get(), Potions.LEAPING);
        event.getBuilder().addMix(Potions.AWKWARD, ModItems.NAMEK_SWIM_BLADDER.get(), Potions.WATER_BREATHING);
    }
}
