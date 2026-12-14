package com.hmc.zenkai.feature.kirefine;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.datareport.DataLoadReport;
import com.hmc.zenkai.registry.ModRecipes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Las recetas de refinado las carga vanilla, así que la invariante de FE se comprueba DESPUÉS: al arrancar y tras cada
 * {@code /reload}. Las que la rompen se cargan igual (es el datapack del op) pero salen en el informe de errores de datos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class KiRefiningChecks {
    private KiRefiningChecks() {}

    private static final Logger LOGGER = LoggerFactory.getLogger("zenkai");
    private static final String SRC = "ki_refining";

    @SubscribeEvent
    public static void onStarted(ServerStartedEvent event) { check(event.getServer()); }

    /** HIGH: antes de que el informe mire su huella (él va en LOWEST). */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() == null) check(event.getPlayerList().getServer());
    }

    public static void check(MinecraftServer server) {
        DataLoadReport.begin(SRC);
        for (RecipeHolder<KiRefiningRecipe> h : server.getRecipeManager().getAllRecipesFor(ModRecipes.KI_REFINING.get())) {
            if (!h.value().keepsFeInvariant()) {
                DataLoadReport.warn(LOGGER, SRC, h.id(), Component.translatable("datareport.zenkai.ki_refining_free_fe"));
            }
        }
    }
}
