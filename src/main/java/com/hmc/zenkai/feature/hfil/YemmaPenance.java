package com.hmc.zenkai.feature.hfil;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.player.EarthVisit;
import com.hmc.zenkai.feature.player.OtherworldManager;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.List;

/**
 * Penitencia de Yemma: cómo un muerto acorta SU espera (solo con la muerte permanente apagada). Lo permanente son las
 * regiones del HFIL recorridas y las almas de mérito; lo de cada muerte, un alma. Las almas se entregan a Yemma y quedan
 * como saldo del jugador (pensado para más usos del HFIL). El descuento es un porcentaje de la espera configurada, así
 * que sigue valiendo si un servidor la cambia. El estado vive en {@link PlayerStateFlags}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class YemmaPenance {
    private YemmaPenance() {}

    public static final List<ResourceKey<Biome>> REGIONS = List.of(
            ModBiomes.HFIL_BLOOD_SHORE, ModBiomes.HFIL_NEEDLE_WASTES, ModBiomes.HFIL_CINDER_DUNES,
            ModBiomes.HFIL_FROZEN_LAKE, ModBiomes.HFIL_JANEMBA_RIFT);

    public static final int REGION_PERCENT = 4;
    public static final int MERIT_SOULS = 3;
    public static final int MERIT_PERCENT = 10;
    public static final int DEATH_PERCENT = 30;

    /** Sin muerte permanente y con espera: en cualquier otro caso no hay nada que descontar. */
    public static boolean active() {
        return !ServerConfig.PERMADEATH_ENABLED.get() && OtherworldManager.reviveDelayTicks() > 0L;
    }

    public static int regionsVisited(PlayerStateFlags f) { return Integer.bitCount(f.getHfilRegions()); }

    /** Descuento total, de 0 a 80. */
    public static int percent(PlayerStateFlags f) {
        return regionsVisited(f) * REGION_PERCENT + f.getYemmaMeritSouls() * MERIT_PERCENT
                + (f.isInOtherworld() && f.isYemmaDeathPaid() ? DEATH_PERCENT : 0);
    }

    public static long waitTicks(PlayerStateFlags f) {
        long base = OtherworldManager.reviveDelayTicks();
        return base - base * percent(f) / 100L;
    }

    /** Ticks que le faltan para que Yemma firme (≤ 0 = ya puede). */
    public static long remaining(PlayerStatsAttachment stats, long now) {
        return waitTicks(stats.flags()) - (now - stats.getOtherworldSince());
    }

    // ── Saldo ────────────────────────────────────────────────────────────────

    /** Pasa al saldo todas las almas del inventario. Devuelve cuántas. */
    public static int deposit(ServerPlayer sp) {
        int held = EarthVisit.soulsHeld(sp);
        if (held <= 0 || !EarthVisit.paySouls(sp, held)) return 0;
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        f.setSoulBalance(f.getSoulBalance() + held);
        changed(sp, Component.translatable("messages.zenkai.yemma.deposit", held));
        return held;
    }

    public static boolean canBuyMerit(PlayerStateFlags f) {
        return f.getSoulBalance() > 0 && f.getYemmaMeritSouls() < MERIT_SOULS;
    }

    /** Un alma del saldo por un descuento para siempre. */
    public static boolean buyMerit(ServerPlayer sp) {
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        if (!canBuyMerit(f)) return false;
        f.setSoulBalance(f.getSoulBalance() - 1);
        f.setYemmaMeritSouls(f.getYemmaMeritSouls() + 1);
        changed(sp, Component.translatable("messages.zenkai.yemma.discount", MERIT_PERCENT));
        return true;
    }

    /**
     * Solo con lo permanente completo (para no gastar ahí por error las almas del mérito), muerto, una vez por muerte y
     * mientras quede espera.
     */
    public static boolean canPayDeath(PlayerStatsAttachment stats, long now) {
        PlayerStateFlags f = stats.flags();
        return f.getYemmaMeritSouls() >= MERIT_SOULS && f.isInOtherworld() && !f.isYemmaDeathPaid() && f.getSoulBalance() > 0 && remaining(stats, now) > 0L;
    }

    public static boolean payDeath(ServerPlayer sp) {
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
        if (!canPayDeath(stats, sp.level().getGameTime())) return false;
        stats.flags().setSoulBalance(stats.flags().getSoulBalance() - 1);
        stats.flags().setYemmaDeathPaid(true);
        changed(sp, Component.translatable("messages.zenkai.yemma.discount", DEATH_PERCENT));
        return true;
    }

    // ── Regiones ─────────────────────────────────────────────────────────────

    /** Apunta una región del HFIL. true = era la primera vez. */
    public static boolean visit(PlayerStateFlags f, ResourceKey<Biome> biome) {
        int i = REGIONS.indexOf(biome);
        if (i < 0 || (f.getHfilRegions() & (1 << i)) != 0) return false;
        f.setHfilRegions(f.getHfilRegions() | (1 << i));
        return true;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 40 != 0 || sp.isSpectator()) return;
        if (sp.level().dimension() != ModDimensions.OTHERWORLD_LEVEL) return;
        var biome = sp.level().getBiome(sp.blockPosition()).unwrapKey().orElse(null);
        if (biome == null || !visit(PlayerStatsAttachment.get(sp).flags(), biome)) return;
        if (active()) changed(sp, Component.translatable("messages.zenkai.yemma.region", REGION_PERCENT));
        else PlayerLifeCycle.sync(sp);
    }

    /** Sincroniza y avisa arriba al centro; a un muerto le añade lo que le falta. */
    private static void changed(ServerPlayer sp, Component what) {
        PlayerLifeCycle.sync(sp);
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(sp);
        long left = stats.isInOtherworld() ? remaining(stats, sp.level().getGameTime()) : 0L;
        NoticePacket.sendGood(sp, left > 0L
                ? Component.translatable("messages.zenkai.yemma.with_left", what, ZenkaiNumbers.clock(left))
                : what);
    }
}
