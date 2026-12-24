package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.Potion;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Pociones propias. Sus recetas de soporte están en NamekBrewingRecipes. */
public final class ModPotions {
    private ModPotions() {}

    public static final DeferredRegister<Potion> POTIONS = DeferredRegister.create(Registries.POTION, Zenkai.MOD_ID);

    /** Cosecha: poción rara + Flor de Ajisa; se alarga con redstone y sube con piedra luminosa. */
    public static final DeferredHolder<Potion, Potion> HARVEST = harvest("harvest", "zenkai_harvest", 3600, 0);
    public static final DeferredHolder<Potion, Potion> LONG_HARVEST = harvest("long_harvest", "zenkai_harvest", 9600, 0);
    public static final DeferredHolder<Potion, Potion> STRONG_HARVEST = harvest("strong_harvest", "zenkai_harvest", 1800, 1);
    /** La bendición de Gurú: nivel V durante 20 minutos y SIN receta; solo la da él. */
    public static final DeferredHolder<Potion, Potion> GURU_HARVEST = harvest("guru_harvest", "zenkai_guru_harvest", 24000, 4);

    private static DeferredHolder<Potion, Potion> harvest(String id, String name, int ticks, int amplifier) {
        return POTIONS.register(id, () -> new Potion(name, new MobEffectInstance(ModEffects.HARVEST, ticks, amplifier)));
    }

    public static void register(IEventBus bus) { POTIONS.register(bus); }
}
