package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.NamekCarvers;
import com.hmc.zenkai.worldgen.SurfaceBiomeFilter;
import com.hmc.zenkai.worldgen.terrain.NamekCavePatchesFunction;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.carver.CanyonCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.CaveCarverConfiguration;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Tipos de worldgen propios que no son features: función de densidad, modificador de colocación y carvers. */
public final class ModWorldgenTypes {
    private ModWorldgenTypes() {}

    private static final DeferredRegister<MapCodec<? extends DensityFunction>> DENSITY_FUNCTIONS =
            DeferredRegister.create(Registries.DENSITY_FUNCTION_TYPE, Zenkai.MOD_ID);
    private static final DeferredRegister<PlacementModifierType<?>> PLACEMENT_MODIFIERS =
            DeferredRegister.create(Registries.PLACEMENT_MODIFIER_TYPE, Zenkai.MOD_ID);
    private static final DeferredRegister<WorldCarver<?>> CARVERS =
            DeferredRegister.create(Registries.CARVER, Zenkai.MOD_ID);

    static {
        DENSITY_FUNCTIONS.register("namek_cave_patches", () -> NamekCavePatchesFunction.MAP_CODEC);
    }

    public static final DeferredHolder<PlacementModifierType<?>, PlacementModifierType<SurfaceBiomeFilter>> SURFACE_BIOME =
            PLACEMENT_MODIFIERS.register("surface_biome", () -> () -> SurfaceBiomeFilter.CODEC);

    public static final DeferredHolder<WorldCarver<?>, WorldCarver<CaveCarverConfiguration>> NAMEK_CAVE =
            CARVERS.register("namek_cave", NamekCarvers.Cave::new);
    public static final DeferredHolder<WorldCarver<?>, WorldCarver<CanyonCarverConfiguration>> NAMEK_CANYON =
            CARVERS.register("namek_canyon", NamekCarvers.Canyon::new);

    public static void register(IEventBus bus) {
        DENSITY_FUNCTIONS.register(bus);
        PLACEMENT_MODIFIERS.register(bus);
        CARVERS.register(bus);
    }
}
