package com.hmc.zenkai.client.teleport;

import com.hmc.zenkai.feature.beacon.BeaconListPacket;

import java.util.List;

/** Espejo de cliente de las balizas que ve el jugador (0.7.2): lo llena BeaconListPacket al abrir el menú de Transmisión. */
public final class ClientBeacons {
    private ClientBeacons() {}

    private static List<BeaconListPacket.Row> rows = List.of();

    public static void set(List<BeaconListPacket.Row> r) { rows = List.copyOf(r); }
    public static List<BeaconListPacket.Row> rows() { return rows; }
}
