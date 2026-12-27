package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Los tiempos de la «Reforma»: mientras el Majin es un charco y se vuelve a formar no se le puede herir, y al recargarse se le
 * avisa. No guarda nada propio: el momento en que ocurrió sale de cuándo vuelve a estar lista, que ya viaja a cada cliente.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MajinReform {
    private MajinReform() {}

    /** Lo que tarda en deshacerse y volver a formarse. */
    public static final int TICKS = 30;

    /** Ticks desde que empezó a recomponerse, o -1 si no está en ello. Vale en los dos lados. */
    public static float age(Player p, float partial) {
        long readyAt = PlayerStatsAttachment.get(p).flags().getMajinReformReadyAt();
        if (readyAt <= 0L) return -1f;
        float age = p.level().getGameTime() - (readyAt - ServerConfig.majinReformCooldownSeconds() * 20L) + partial;
        return age >= 0f && age < TICKS ? age : -1f;
    }

    /** Ticks que faltan para que vuelva a estar lista (0 = ya lo está). */
    public static long cooldownLeft(Player p) {
        return Math.max(0L, PlayerStatsAttachment.get(p).flags().getMajinReformReadyAt() - p.level().getGameTime());
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onIncomingDamage(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && age(sp, 0f) >= 0f) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        long readyAt = PlayerStatsAttachment.get(sp).flags().getMajinReformReadyAt();
        if (readyAt > 0L && readyAt == sp.level().getGameTime()) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.absorb.reform_ready"), true);
        }
    }
}
