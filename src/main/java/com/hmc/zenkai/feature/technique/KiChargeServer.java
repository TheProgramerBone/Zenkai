package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MECÁNICA de la bola de carga: sonido y difusión a los que ven al jugador. Nada más.
 * La identidad de la carga —qué slot, desde qué tick— vive en ActionState desde el paso 3.
 * Aquí quedaba un record Charging(slot, startTick) con slot siempre -1 y un startTick que ya
 * no consultaba nadie: dos campos que habían dejado de significar algo y que invitaban a
 * volver a leerlos como si fueran verdad. Reducido a marca de presencia.
 * Quién enciende y apaga: SOLO ActionResolver.
 */
public final class KiChargeServer {
    private KiChargeServer() {}

    private static final Set<UUID> ACTIVE = ConcurrentHashMap.newKeySet();

    /** Arranca la bola. NO VALIDA: lo hizo ActionResolver. */
    public static void begin(ServerPlayer sp, KiTechnique tech) {
        if (!ACTIVE.add(sp.getUUID())) return;
        broadcast(sp, tech, true);

        // Una vez al empezar, no en bucle: un sonido sostenido necesitaría instancia
        // persistente en cliente, y aquí lo que importa es que cualquiera lo oiga arrancar.
        // Atado a la ENTIDAD y no a una coordenada: sigue al jugador si se mueve.
        SoundEvent snd = TechniqueAssets.soundOf(tech.chargeSound());
        if (snd != null) {
            sp.level().playSound(null, sp, snd, SoundSource.PLAYERS, 1.0f, 1.0f);
        }
    }

    /** Apaga la bola. Idempotente: lo llaman el resolver, la muerte y la desconexión. */
    public static void end(ServerPlayer sp) {
        if (!ACTIVE.remove(sp.getUUID())) return;
        broadcastStop(sp);
    }

    private static void broadcast(ServerPlayer sp, KiTechnique tech, boolean charging) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new KiChargeStatePacket(
                sp.getId(), charging, EvilSpiritBomb.rgb(sp, tech), tech.size(),
                tech.type().ordinal(), tech.visual(), EvilSpiritBomb.rgb2(sp, tech),
                KiCombatServer.powerVisualPct(PlayerStatsAttachment.get(sp).computeKiPowerFinal())));
    }

    private static void broadcastStop(ServerPlayer sp) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp,
                new KiChargeStatePacket(sp.getId(), false, 0, 1, 0, 0, -1, 100));
    }

    /**
     * Bola de carga de un NPC (2026-12-01, pedido del usuario: que la carga de los NPC se vea como la del jugador). Antes un NPC
     * solo hacía el clip de carga. Mismo paquete que el del jugador, a los que le ven: el cliente lo dibuja con el mismo
     * renderer (KiVfxChargeRenderer). La lleva {@code KiAttackGoal}: {@code beginNpc} en start y {@code endNpc} en stop. Sin
     * marca de presencia: si el NPC muere a mitad, el cliente la olvida al no encontrar la entidad viva.
     */
    public static void beginNpc(LivingEntity mob, KiTechniqueType type, int size, int rgb, int rgb2, int animSet,
                                double kiPower) {
        PacketDistributor.sendToPlayersTrackingEntity(mob, new KiChargeStatePacket(
                mob.getId(), true, rgb, size, type.ordinal(), animSet, rgb2,
                KiCombatServer.powerVisualPct(kiPower)));
    }

    public static void endNpc(LivingEntity mob) {
        PacketDistributor.sendToPlayersTrackingEntity(mob,
                new KiChargeStatePacket(mob.getId(), false, 0, 1, 0, 0, -1, 100));
    }
}