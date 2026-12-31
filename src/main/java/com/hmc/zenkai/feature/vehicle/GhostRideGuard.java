package com.hmc.zenkai.feature.vehicle;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * «Montado fantasma» en multijugador: el servidor ya bajó al jugador de una nube o una nave, pero su cliente sigue montado.
 * Vanilla avisa de la bajada una sola vez y el cliente no se baja solo (mientras se cree montado anula su propio Shift), así
 * que la única salida era que otro destruyera el vehículo.
 * <p>
 * La señal: un cliente solo manda el paquete de entrada de montura mientras se cree montado. Si sigue llegando de alguien que
 * aquí no va montado, más allá de lo que explica la latencia, se reenvían los pasajeros reales del vehículo a quienes lo ven,
 * y a él además su posición. Es inocuo
 * repetirlo, y el cliente no decide nada: solo recibe lo que el servidor ya da por cierto.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class GhostRideGuard {
    private GhostRideGuard() {}

    /** Cuánto tiene que durar la contradicción. Holgado sobre la latencia normal entre la bajada y su aviso. */
    public static final int GRACE_TICKS = 40;
    /** Un hueco mayor entre paquetes empieza la cuenta de cero. */
    private static final int MAX_GAP_TICKS = 10;

    private static final class Ride {
        final Entity vehicle;
        long since = -1;
        long last = -1;

        Ride(Entity vehicle) {
            this.vehicle = vehicle;
        }
    }

    /** El último vehículo del mod del que bajó cada jugador. */
    private static final Map<UUID, Ride> LAST = new HashMap<>();

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onMount(EntityMountEvent e) {
        if (e.getLevel().isClientSide() || !(e.getEntityMounting() instanceof ServerPlayer sp)) return;
        Entity vehicle = e.getEntityBeingMounted();
        if (vehicle == null) return;
        boolean ours = BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).getNamespace().equals(Zenkai.MOD_ID);
        if (e.isDismounting() && ours) LAST.put(sp.getUUID(), new Ride(vehicle));
        else LAST.remove(sp.getUUID());
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        LAST.remove(e.getEntity().getUUID());
    }

    /**
     * Llega un paquete de entrada de montura (ver {@code GhostRideMixin}).
     *
     * @return si se acaba de resincronizar al cliente
     */
    public static boolean onRiderInput(ServerPlayer sp, long now) {
        Ride ride = LAST.get(sp.getUUID());
        if (ride == null || sp.isPassenger()) return false;
        if (ride.since < 0 || now - ride.last > MAX_GAP_TICKS) ride.since = now;
        ride.last = now;
        if (now - ride.since < GRACE_TICKS) return false;
        ride.since = now;

        Entity vehicle = ride.vehicle;
        if (vehicle.isRemoved()) {
            sp.connection.send(new ClientboundRemoveEntitiesPacket(vehicle.getId()));
        } else if (vehicle.level() instanceof ServerLevel level) {
            // A cuantos tienen el vehículo a la vista: otro cliente también podía seguir viéndolo sentado. Es un paquete
            // diminuto y como mucho uno cada GRACE_TICKS por jugador atascado.
            level.getChunkSource().broadcast(vehicle, new ClientboundSetPassengersPacket(vehicle));
        }
        sp.connection.teleport(sp.getX(), sp.getY(), sp.getZ(), sp.getYRot(), sp.getXRot());
        return true;
    }
}
