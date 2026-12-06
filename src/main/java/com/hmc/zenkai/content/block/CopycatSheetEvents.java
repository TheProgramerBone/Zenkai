package com.hmc.zenkai.content.block;

import com.hmc.zenkai.Zenkai;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.VanillaGameEvent;

/**
 * Pisar (o golpear, o caer sobre) una lámina imitadora con lana copiada no vibra, como la lana o una alfombra: vanilla
 * descarta la vibración si el estado afectado está en {@code DAMPENS_VIBRATIONS} ({@code VibrationSystem.User}), y un tag
 * no puede depender de la copia. Se cancela el evento de juego entero: ningún warden ni sensor de sculk lo oye.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class CopycatSheetEvents {
    private CopycatSheetEvents() {}

    @SubscribeEvent
    public static void onVanillaGameEvent(VanillaGameEvent event) {
        var affected = event.getContext().affectedState();
        if (affected != null && CopycatSheetBlock.isMuffled(affected)) event.setCanceled(true);
    }
}
