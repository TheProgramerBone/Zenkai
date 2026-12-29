package com.hmc.zenkai.feature.sense;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.party.PartyManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Servidor del radar de aliados del scouter (0.7.2, mejora ALLY_RADAR; diseño §3.8 de pendientes-0.7.0, decisión del
 * usuario 2026-12-07): el modo ALIADOS lista a los compañeros de party EN LA MISMA DIMENSIÓN y dentro del alcance del
 * nivel, y el RASTREO deja marcado 60 s al más fuerte hallado con el modo «Más fuerte».
 *
 * Autoridad, como en PartyVitalsServer: cada respuesta vuelve a leer la party actual (expulsado = deja de salir al
 * momento) y solo viaja lo que se dibuja (nombre y posición). Tope de {@link #MAX_ALLIES} = constante de rendimiento.
 * El rastreo vive aquí y no en el cliente para que la flecha siga al objetivo de verdad y no a donde estaba.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class ScouterAllyRadar {
    private ScouterAllyRadar() {}

    /** Flechas a la vez como máximo (las más cercanas): más tapan la pantalla. */
    public static final int MAX_ALLIES = 8;
    /** Cuánto dura marcado el objetivo rastreado. */
    public static final int TRACK_TICKS = 60 * 20;

    private record Track(UUID target, long until) {}
    private static final Map<UUID, Track> TRACKED = new ConcurrentHashMap<>();

    /** Marca (o renueva) el objetivo rastreado de un jugador. */
    public static void track(ServerPlayer viewer, LivingEntity target) {
        TRACKED.put(viewer.getUUID(), new Track(target.getUUID(), viewer.serverLevel().getGameTime() + TRACK_TICKS));
    }

    /** Aliados visibles para el radar, los más cercanos primero. Pública para los gametests. */
    public static List<ServerPlayer> alliesOf(ServerPlayer viewer, double range) {
        List<ServerPlayer> out = new ArrayList<>();
        if (viewer.getServer() == null || range <= 0) return out;
        PartyManager.Party party = PartyManager.get(viewer.getServer()).partyOf(viewer.getUUID());
        if (party == null) return out;
        double r2 = range * range;
        for (UUID id : party.members) {
            if (id.equals(viewer.getUUID())) continue;
            ServerPlayer p = viewer.getServer().getPlayerList().getPlayer(id);
            if (p == null) p = viewer.serverLevel().getPlayerByUUID(id) instanceof ServerPlayer sp ? sp : null;
            if (p == null || !p.isAlive() || p.isSpectator() || p.level() != viewer.level()) continue;
            if (p.distanceToSqr(viewer) > r2) continue;
            out.add(p);
        }
        out.sort(Comparator.comparingDouble(p -> p.distanceToSqr(viewer)));
        return out.size() > MAX_ALLIES ? new ArrayList<>(out.subList(0, MAX_ALLIES)) : out;
    }

    /** Objetivo rastreado vivo y en la misma dimensión, o null (y se olvida si caducó, murió o entró en Calma). */
    @Nullable
    public static Entity trackedOf(ServerPlayer viewer) {
        Track t = TRACKED.get(viewer.getUUID());
        if (t == null) return null;
        Entity e = viewer.serverLevel().getEntity(t.target());
        if (viewer.serverLevel().getGameTime() > t.until() || e == null || !e.isAlive()
                || com.hmc.zenkai.feature.forms.DivineDominion.hiddenFrom(e, viewer)) {
            TRACKED.remove(viewer.getUUID());
            return null;
        }
        return e;
    }

    static void handle(ServerPlayer sp, ItemStack scouter) {
        int lvl = ScouterStacks.upgrades(scouter).level(ScouterUpgrade.ALLY_RADAR);
        if (lvl <= 0) {
            PacketDistributor.sendToPlayer(sp, new ScouterAllyDataPacket(false, List.of(), null, 0));
            return;
        }
        List<ScouterAllyDataPacket.Mark> marks = new ArrayList<>();
        for (ServerPlayer p : alliesOf(sp, ScouterUpgrade.allyRangeFor(lvl))) {
            marks.add(new ScouterAllyDataPacket.Mark(p.getGameProfile().getName(),
                    p.getX(), p.getY() + p.getBbHeight() + 0.4, p.getZ()));
        }
        Entity t = trackedOf(sp);
        ScouterAllyDataPacket.Mark tracked = t == null ? null : new ScouterAllyDataPacket.Mark(
                t.getName().getString(), t.getX(), t.getY() + t.getBbHeight() + 0.4, t.getZ());
        int secondsLeft = 0;
        if (t != null) {
            Track tr = TRACKED.get(sp.getUUID());
            if (tr != null) secondsLeft = (int) Math.max(0, (tr.until() - sp.serverLevel().getGameTime() + 19) / 20);
        }
        PacketDistributor.sendToPlayer(sp, new ScouterAllyDataPacket(true, marks, tracked, secondsLeft));
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        TRACKED.remove(e.getEntity().getUUID());
    }
}
