package com.hmc.zenkai.feature.kichamber;

import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.animal.Animal;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/**
 * Un animal con «Genes rebrotando» (se lo deja la cámara de contención tras sacarle ki, ver
 * KiContainmentChamberBlockEntity#MOB_REBOUND_TICKS) no puede criar mientras dure el efecto:
 *  - no se le puede dar de comer para ponerlo en celo (si es adulto: los bebés siguen creciendo con comida);
 *  - si aun así dos padres llegaran a cruzarse (celo previo, otro mod), la cría no nace.
 * Sin config: es la consecuencia natural del efecto, igual que la del jugador es no poder cargar.
 */
@EventBusSubscriber(modid = com.hmc.zenkai.Zenkai.MOD_ID)
public final class KiChamberBreeding {
    private KiChamberBreeding() {}

    @SubscribeEvent
    public static void onFeed(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof Animal a) || a.isBaby()) return;
        if (!a.hasEffect(ModEffects.GENES_REBROTANDO) || !a.isFood(e.getItemStack())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.FAIL);
    }

    @SubscribeEvent
    public static void onBaby(BabyEntitySpawnEvent e) {
        if (e.getParentA().hasEffect(ModEffects.GENES_REBROTANDO) || e.getParentB().hasEffect(ModEffects.GENES_REBROTANDO)) {
            e.setCanceled(true);
        }
    }
}
