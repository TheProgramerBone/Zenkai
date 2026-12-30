package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/**
 * Apunta las esferas que se recogen y las que se colocan. Romper una que puso un jugador NO marca la zona como recogida: antes sí,
 * y quien desmontaba su colección escondía del radar una esfera natural a menos de 32 bloques.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class DragonBallLootHandler {
    private DragonBallLootHandler() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()) return;
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (!event.getState().is(ModTags.Blocks.DRAGON_BALLS_BLOCK)) return;
        LootedDragonBalls registry = LootedDragonBalls.get(level);
        if (!registry.forgetPlaced(event.getPos())) registry.markLooted(event.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        // La séptima ya se fundió cuando llega el evento: se mira el mundo, no el bloque que se quiso poner.
        if (!level.getBlockState(event.getPos()).is(ModTags.Blocks.DRAGON_BALLS_BLOCK)) return;
        LootedDragonBalls.get(level).markPlaced(event.getPos());
    }
}