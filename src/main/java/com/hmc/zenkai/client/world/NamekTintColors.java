package com.hmc.zenkai.client.world;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.worldgen.NamekPalette;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/**
 * Tinte por bioma de la hierba, la tierra y las hojas de ajisa de Namek (2026-12-15). Las texturas son GRISES y el modelo
 * lleva tintindex; el color sale de {@link NamekPalette}, con la mezcla de biomas de vanilla (los resolvedores se registran
 * aquí, porque {@code ClientLevel} solo lleva caché para los suyos). Bloque de hierba: tintindex 0 = hierba, 1 = tierra;
 * tierra y camino: 0 = tierra; hojas de ajisa: 0 = follaje. Los ítems llevan la paleta de llanura.
 *
 * <p>Eventos de MOD BUS, solo cliente (mismo patrón que JanembaBubbleColors). Color ARGB: sin el alpha FF el ítem sale invisible.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class NamekTintColors {
    private NamekTintColors() {}

    @SubscribeEvent
    public static void onRegisterResolvers(RegisterColorHandlersEvent.ColorResolvers event) {
        event.register(NamekPalette.GRASS);
        event.register(NamekPalette.FOLIAGE);
        event.register(NamekPalette.DIRT);
        event.register(NamekPalette.FERN);
    }

    @SubscribeEvent
    public static void onRegisterBlockColors(RegisterColorHandlersEvent.Block event) {
        event.register((state, level, pos, index) -> {
            boolean grass = index == 0;
            if (level == null || pos == null) return 0xFF000000 | NamekPalette.tint(grass ? NamekPalette.PLAINS.grass() : NamekPalette.PLAINS.dirt());
            return 0xFF000000 | level.getBlockTint(pos, grass ? NamekPalette.GRASS : NamekPalette.DIRT);
        }, ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        event.register((state, level, pos, index) -> level == null || pos == null
                        ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.dirt())
                        : 0xFF000000 | level.getBlockTint(pos, NamekPalette.DIRT),
                ModBlocks.NAMEKIAN_DIRT.get(), ModBlocks.NAMEKIAN_DIRT_PATH.get());
        event.register((state, level, pos, index) -> level == null || pos == null
                        ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.foliage())
                        : 0xFF000000 | level.getBlockTint(pos, NamekPalette.FOLIAGE),
                ModBlocks.AJISA_LEAVES.get());
        // Plantas bajas: el color de la hierba del bioma.
        event.register((state, level, pos, index) -> level == null || pos == null
                        ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.grass())
                        : 0xFF000000 | level.getBlockTint(pos, NamekPalette.GRASS),
                ModBlocks.NAMEK_DEW_TUFT.get(),
                ModBlocks.NAMEK_CYAN_STALK.get(), ModBlocks.NAMEK_BLUE_RUSH.get(), ModBlocks.NAMEK_BERRY_BUSH.get(),
                pot(ModBlocks.NAMEK_CYAN_STALK.get()));
        // Helecho espiral: como la hierba, menos en el pantano (NamekPalette.FERN).
        event.register((state, level, pos, index) -> level == null || pos == null
                        ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.grass())
                        : 0xFF000000 | level.getBlockTint(pos, NamekPalette.FERN),
                ModBlocks.NAMEK_SPIRAL_FERN.get(), pot(ModBlocks.NAMEK_SPIRAL_FERN.get()));
        // Moho colgante: el follaje del bioma (las hojas de mire no se tiñen, pero la hebra sí: así sigue al pantano).
        event.register((state, level, pos, index) -> level == null || pos == null
                        ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.foliage())
                        : 0xFF000000 | level.getBlockTint(pos, NamekPalette.FOLIAGE),
                ModBlocks.NAMEK_MOSS_VINES.get(), ModBlocks.NAMEK_MOSS_VINES_PLANT.get());
    }

    /** La maceta llena de {@code plant}: se tiñe igual que la planta. */
    private static net.minecraft.world.level.block.Block pot(net.minecraft.world.level.block.Block plant) {
        return ModBlocks.POTTED_PLANTS.stream().map(p -> p.get())
                .filter(p -> ((net.minecraft.world.level.block.FlowerPotBlock) p).getPotted() == plant)
                .findFirst().orElseThrow();
    }

    @SubscribeEvent
    public static void onRegisterItemColors(RegisterColorHandlersEvent.Item event) {
        event.register((stack, index) -> 0xFF000000 | NamekPalette.tint(index == 0 ? NamekPalette.PLAINS.grass() : NamekPalette.PLAINS.dirt()),
                ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        event.register((stack, index) -> 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.dirt()),
                ModBlocks.NAMEKIAN_DIRT.get(), ModBlocks.NAMEKIAN_DIRT_PATH.get());
        event.register((stack, index) -> 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.foliage()),
                ModBlocks.AJISA_LEAVES.get());
        // Solo la capa 0 se tiñe; la capa 1 (`_overlay`, color fijo) se queda tal cual.
        event.register((stack, index) -> index == 0 ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.grass()) : 0xFFFFFFFF,
                ModBlocks.NAMEK_DEW_TUFT.get(), ModBlocks.NAMEK_SPIRAL_FERN.get(),
                ModBlocks.NAMEK_CYAN_STALK.get(), ModBlocks.NAMEK_BLUE_RUSH.get());
        event.register((stack, index) -> index == 0 ? 0xFF000000 | NamekPalette.tint(NamekPalette.PLAINS.foliage()) : 0xFFFFFFFF,
                ModBlocks.NAMEK_MOSS_VINES.get());
    }
}
