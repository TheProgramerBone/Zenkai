package com.hmc.zenkai.feature.kichamber;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.SleepFinishedTimeEvent;

/**
 * Descanso y rebote de genes: COMPLETAR el sueño (pasar la noche) quita «Genes rebrotando». Con el ciclo de día apagado
 * no hay noche que completar y este beneficio no existe.
 */
@EventBusSubscriber(modid = com.hmc.zenkai.Zenkai.MOD_ID)
public final class KiChamberRest {
    private KiChamberRest() {}

    @SubscribeEvent
    public static void onSleepFinished(SleepFinishedTimeEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSleepingLongEnough()) finishRest(p);
        }
    }

    public static void finishRest(ServerPlayer p) {
        if (p.removeEffect(ModEffects.GENES_REBROTANDO)) PlayerStatsAttachment.get(p).pools().setRebound(false);
    }
}
