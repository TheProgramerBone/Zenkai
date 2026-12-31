package com.hmc.zenkai.content.entity.misc;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/** Montura que lleva a un mob de pasajero además de quien pilota (nube y manta). */
public interface GuestCarrier {
    boolean hasRoomForMob();

    /** ¿Puede este jugador subir invitados a esta montura? */
    default boolean acceptsGuestsFrom(Player player) { return true; }

    /** ¿No deja subir a este invitado? Quien lo implementa avisa al jugador. */
    default boolean refusesGuest(Player player, Mob guest) { return false; }

    void boardMob(Mob mob);

    void unloadMobs(Player by);
}
