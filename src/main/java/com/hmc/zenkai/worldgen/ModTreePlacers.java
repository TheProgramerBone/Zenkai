package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacerType;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacerType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Tipos de tronco propios (los árboles de Namek). Un tipo nuevo que se usa en datagen debe estar aquí o el JSON no carga. */
public final class ModTreePlacers {
    private ModTreePlacers() {}

    private static final DeferredRegister<TrunkPlacerType<?>> TRUNKS =
            DeferredRegister.create(Registries.TRUNK_PLACER_TYPE, Zenkai.MOD_ID);

    public static final DeferredHolder<TrunkPlacerType<?>, TrunkPlacerType<AjisaTrunkPlacer>> AJISA_TRUNK =
            TRUNKS.register("ajisa_trunk", () -> new TrunkPlacerType<>(AjisaTrunkPlacer.CODEC));

    private static final DeferredRegister<FoliagePlacerType<?>> FOLIAGES =
            DeferredRegister.create(Registries.FOLIAGE_PLACER_TYPE, Zenkai.MOD_ID);

    public static final DeferredHolder<FoliagePlacerType<?>, FoliagePlacerType<AjisaFoliagePlacer>> AJISA_FOLIAGE =
            FOLIAGES.register("ajisa_foliage", () -> new FoliagePlacerType<>(AjisaFoliagePlacer.CODEC));

    private static final DeferredRegister<net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<?>> DECORATORS =
            DeferredRegister.create(Registries.TREE_DECORATOR_TYPE, Zenkai.MOD_ID);

    public static final DeferredHolder<net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<?>,
            net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<FarLeavesDecorator>> FAR_LEAVES =
            DECORATORS.register("far_leaves", () -> new net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<>(FarLeavesDecorator.CODEC));

    public static final DeferredHolder<net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<?>,
            net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<MossVinesDecorator>> MOSS_VINES =
            DECORATORS.register("moss_vines", () -> new net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<>(MossVinesDecorator.CODEC));

    public static final DeferredHolder<net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<?>,
            net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<MireRootsDecorator>> MIRE_ROOTS =
            DECORATORS.register("mire_roots", () -> new net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType<>(MireRootsDecorator.CODEC));

    public static void register(IEventBus bus) {
        TRUNKS.register(bus);
        FOLIAGES.register(bus);
        DECORATORS.register(bus);
    }
}
