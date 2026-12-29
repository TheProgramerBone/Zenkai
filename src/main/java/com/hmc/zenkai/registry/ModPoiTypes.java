package com.hmc.zenkai.registry;

import com.google.common.collect.ImmutableSet;
import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.stream.Stream;

/** Puntos de interés propios: los indexa el juego por sección, así que buscarlos no recorre bloques. */
public final class ModPoiTypes {
    private ModPoiTypes() {}

    private static final DeferredRegister<PoiType> POI_TYPES =
            DeferredRegister.create(Registries.POINT_OF_INTEREST_TYPE, Zenkai.MOD_ID);

    /** Cualquiera de las siete esferas de Namek; cuál está en un altar lo decide {@code VillageCenter}. */
    public static final DeferredHolder<PoiType, PoiType> NAMEK_DRAGON_BALL = POI_TYPES.register("namek_dragon_ball",
            () -> new PoiType(Stream.of(ModBlocks.NAMEK_DRAGON_BALL_1, ModBlocks.NAMEK_DRAGON_BALL_2, ModBlocks.NAMEK_DRAGON_BALL_3,
                            ModBlocks.NAMEK_DRAGON_BALL_4, ModBlocks.NAMEK_DRAGON_BALL_5, ModBlocks.NAMEK_DRAGON_BALL_6,
                            ModBlocks.NAMEK_DRAGON_BALL_7)
                    .<BlockState>flatMap(b -> b.get().getStateDefinition().getPossibleStates().stream())
                    .collect(ImmutableSet.toImmutableSet()), 0, 1));

    public static void register(IEventBus bus) {
        POI_TYPES.register(bus);
    }
}
