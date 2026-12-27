package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.CombatZenkaiHooks;
import com.hmc.zenkai.feature.combat.DefenseCurve;
import com.hmc.zenkai.feature.combat.SenseServerState;
import com.hmc.zenkai.feature.combat.UnracedBaseline;
import com.hmc.zenkai.feature.combat.ZenkaiCombatStats;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mantiene al cliente al día con la DEF del objetivo que tiene fijado (ver {@link LockTargetInfoPacket}). Cada 5 ticks mira el lock
 * VÁLIDO ({@code SenseServerState.lockedTarget}) y manda el paquete solo si algo cambió (objetivo nuevo, otra DEF por una forma, o
 * empieza/deja de bloquear): en un combate normal son unos pocos paquetes por pelea, no uno por tick.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class LockTargetInfoSync {
    private LockTargetInfoSync() {}

    private record Last(int id, float defense, boolean blocking, float formDivisor, boolean playerRules,
                        com.hmc.zenkai.feature.combat.KiResistance resistance) {}
    private static final Map<UUID, Last> LAST = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 5 != 0) return;
        LivingEntity t = SenseServerState.lockedTarget(sp);
        if (t == null) { LAST.remove(sp.getUUID()); return; }
        // Mismos stats que el pipeline de daño; un mob vanilla sin stats no tiene DEF (solo su armadura, que el HUD no cuenta).
        ZenkaiCombatStats st = UnracedBaseline.combatStatsOf(t);
        float def = st == null ? 0f : (float) st.computeDefenseFinal();
        boolean blocking = CombatZenkaiHooks.isBlockingNow(t);
        float divisor = (float) Math.max(1.0, DefenseCurve.statMultiplierOf(t));
        boolean playerRules = DefenseCurve.countsAsPlayer(t);
        Last now = new Last(t.getId(), def, blocking, divisor, playerRules, com.hmc.zenkai.feature.combat.KiResistance.of(t));
        if (now.equals(LAST.put(sp.getUUID(), now))) return;
        PacketDistributor.sendToPlayer(sp, new LockTargetInfoPacket(now.id(), def, blocking, divisor, playerRules, now.resistance()));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        LAST.remove(e.getEntity().getUUID());
    }
}
