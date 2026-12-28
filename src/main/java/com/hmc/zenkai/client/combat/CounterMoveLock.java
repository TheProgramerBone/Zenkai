package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.ParryServer;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;

/**
 * Mientras dura el contraataque del Ultra Instinto, el clic de ataque no hace nada en este cliente: sin esto el golpe básico
 * pisaba la animación aunque el servidor ya lo rechazara. Va antes que los demás oyentes del clic.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CounterMoveLock {
    private CounterMoveLock() {}

    private static long until;

    public static void start() {
        var level = Minecraft.getInstance().level;
        if (level != null) until = level.getGameTime() + ParryServer.COUNTER_MOVE_TICKS;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onAttackClick(InputEvent.InteractionKeyMappingTriggered e) {
        var level = Minecraft.getInstance().level;
        if (!e.isAttack() || level == null) return;
        long left = until - level.getGameTime();
        if (left > 0 && left <= ParryServer.COUNTER_MOVE_TICKS) {
            e.setSwingHand(false);
            e.setCanceled(true);
        }
    }
}
