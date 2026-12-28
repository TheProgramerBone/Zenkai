package com.hmc.zenkai.feature.pose;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Postura puesta de cada jugador, para reenviarla a quien lo ve. Cuándo se deja lo decide su cliente. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class PoseServerState {
    private PoseServerState() {}

    private static final Map<UUID, Integer> ACTIVE = new ConcurrentHashMap<>();

    public static void set(ServerPlayer sp, int pose) {
        CombatPose chosen = CombatPose.byOrdinal(pose);
        boolean valid = chosen != null && chosen.allows(PlayerStatsAttachment.get(sp).getRace()) && PoseLessons.knows(sp, chosen);
        Integer previous = valid ? ACTIVE.put(sp.getUUID(), pose) : ACTIVE.remove(sp.getUUID());
        int now = valid ? pose : -1;
        if (now == (previous == null ? -1 : previous)) return; // sin cambio: no hay nada que difundir
        PacketDistributor.sendToPlayersTrackingEntity(sp, new PoseSyncPacket(sp.getId(), now));
        if (valid) PoseLessons.join(sp, chosen);
    }

    /** Pone la postura desde el servidor (una lección), también en el cliente del propio jugador. */
    static void force(ServerPlayer sp, CombatPose pose) {
        ACTIVE.put(sp.getUUID(), pose.ordinal());
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new PoseSyncPacket(sp.getId(), pose.ordinal()));
    }

    @SubscribeEvent
    public static void onStartTracking(PlayerEvent.StartTracking e) {
        if (!(e.getTarget() instanceof ServerPlayer target) || !(e.getEntity() instanceof ServerPlayer tracker)) return;
        // Se manda también el -1: quien dejó la postura fuera de su vista no debe seguir posando al volver.
        PacketDistributor.sendToPlayer(tracker,
                new PoseSyncPacket(target.getId(), ACTIVE.getOrDefault(target.getUUID(), -1)));
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) set(sp, -1);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) ACTIVE.remove(sp.getUUID());
    }
}
