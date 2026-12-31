package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;

/** Qué mobs puede llevar la nube de pasajero y cómo se les busca sitio. */
public final class KintounPassengers {
    private KintounPassengers() {}

    /** A qué distancia del invitado vale una nube. */
    private static final double INVITE_RANGE = 6;
    /** A qué distancia del jugador vale un animal atado. */
    private static final double LEASH_RANGE = 10;
    private static final float MAX_WIDTH = 1.5f;
    private static final float MAX_HEIGHT = 2.5f;

    private static boolean fits(Mob mob) {
        return mob.isAlive() && !mob.isPassenger() && !mob.isVehicle()
                && !(mob instanceof Enemy) && !(mob instanceof ZenkaiMasterEntity)
                && !(mob instanceof AbstractKintounEntity) && !(mob instanceof SpacePodEntity)
                && mob.getBbWidth() <= MAX_WIDTH && mob.getBbHeight() <= MAX_HEIGHT;
    }

    /** Gente a la que se invita con la rienda en la mano: aldeanos, comerciantes y NPC pacíficos. */
    public static boolean canInvite(Entity target) {
        return target instanceof Mob mob && (mob instanceof AbstractVillager || mob instanceof ZenkaiDefaultNPC)
                && fits(mob);
    }

    /** La nube o manta más cercana al invitado con el asiento de atrás libre para este jugador, o null. */
    @Nullable
    public static GuestCarrier carrierFor(Player player, Entity guest) {
        return (GuestCarrier) guest.level().getEntities(guest, guest.getBoundingBox().inflate(INVITE_RANGE),
                        e -> e instanceof GuestCarrier c && c.hasRoomForMob() && c.acceptsGuestsFrom(player)).stream()
                .min(Comparator.comparingDouble(guest::distanceToSqr))
                .orElse(null);
    }

    /** El animal que este jugador lleva atado y que cabe en la nube, o null. */
    @Nullable
    public static Mob leashedBy(Player player) {
        return player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LEASH_RANGE),
                        m -> m.getLeashHolder() == player && fits(m)).stream()
                .min(Comparator.comparingDouble(player::distanceToSqr))
                .orElse(null);
    }
}
