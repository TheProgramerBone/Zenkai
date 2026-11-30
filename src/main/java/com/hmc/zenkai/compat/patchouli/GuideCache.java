package com.hmc.zenkai.compat.patchouli;

import com.hmc.zenkai.feature.guide.RecipeChains;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/**
 * Caché de cliente de las cadenas del Manual técnico y de la hoja abierta de cada página con paginación propia.
 *
 * Por qué hace falta (comprobado en el bytecode de Patchouli, ver su AUDITORIA-zenkai.md): Patchouli monta las páginas al
 * recargar los RECURSOS del cliente, no al llegar recetas nuevas; una página que resolviera la receta en {@code build} quedaría
 * con la vieja tras un {@code /reload} del servidor. Aquí la cadena se calcula al pintar y se tira en cuanto llegan recetas o
 * tags nuevos (los tags cambian lo que vale en cada ingrediente) y al salir del mundo.
 */
final class GuideCache {
    private GuideCache() {}

    private static final Map<String, RecipeChains.Chain> CHAINS = new HashMap<>();
    private static final Map<String, Integer> PAGES = new HashMap<>();
    /** Sube cada vez que se vacía: los componentes rehacen su maquetación al verlo cambiar. */
    private static int generation;

    static void registerListeners() {
        NeoForge.EVENT_BUS.addListener(RecipesUpdatedEvent.class, e -> clear());
        NeoForge.EVENT_BUS.addListener(TagsUpdatedEvent.class, e -> clear());
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> { clear(); PAGES.clear(); });
    }

    static void clear() {
        CHAINS.clear();
        generation++;
    }

    static int generation() {
        return generation;
    }

    static @Nullable RecipeChains.Chain chain(ItemStack target, boolean imbue) {
        var level = Minecraft.getInstance().level;
        if (level == null || target.isEmpty()) return null;
        String key = target.getItem() + (imbue ? "#imbue" : "");
        return CHAINS.computeIfAbsent(key, k -> RecipeChains.resolve(level, target, imbue));
    }

    static int page(String key) {
        return PAGES.getOrDefault(key, 0);
    }

    static void setPage(String key, int page) {
        PAGES.put(key, page);
    }
}
