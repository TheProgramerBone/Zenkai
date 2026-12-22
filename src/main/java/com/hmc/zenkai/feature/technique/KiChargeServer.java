package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.feature.combat.GuardHands;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;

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

    /** Quién carga y con qué manos empezó (GuardHands.KiHands). */
    private static final Map<UUID, GuardHands.KiHands> ACTIVE = new ConcurrentHashMap<>();

    /** Manos con las que empezó la carga en curso; FREE si no hay ninguna. */
    public static GuardHands.KiHands handsOf(ServerPlayer sp) {
        return ACTIVE.getOrDefault(sp.getUUID(), GuardHands.KiHands.FREE);
    }

    /** Ticks que la carga espera a que se guarde lo que se lleva. */
    public static int delayOf(GuardHands.KiHands hands) {
        return hands == GuardHands.KiHands.STOW ? GuardHands.STOW_TICKS : 0;
    }

    /** Arranca la bola. NO VALIDA: lo hizo ActionResolver. */
    public static void begin(ServerPlayer sp, KiTechnique tech, GuardHands.KiHands hands) {
        if (ACTIVE.putIfAbsent(sp.getUUID(), hands) != null) return;
        // El sonido viaja en el paquete y lo lleva el cliente (KiSounds): tiene arranque, bucle y aviso de lleno, y se corta al soltar.
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new KiChargeStatePacket(
                sp.getId(), true, EvilSpiritBomb.rgb(sp, tech), tech.size(),
                tech.type().ordinal(), tech.visual(hands), EvilSpiritBomb.rgb2(sp, tech),
                KiCombatServer.powerVisualPct(PlayerStatsAttachment.get(sp).computeKiPowerFinal()),
                idOf(tech.chargeSound()), delayOf(hands)));
    }

    private static String idOf(ResourceLocation id) { return id == null ? "" : id.toString(); }

    /** Apaga la bola. Idempotente: lo llaman el resolver, la muerte y la desconexión. */
    public static void end(ServerPlayer sp) {
        if (ACTIVE.remove(sp.getUUID()) == null) return;
        broadcastStop(sp);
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
                KiCombatServer.powerVisualPct(kiPower), idOf(TechniqueAssets.npcCharge(type)), 0));
    }

    public static void endNpc(LivingEntity mob) {
        PacketDistributor.sendToPlayersTrackingEntity(mob,
                new KiChargeStatePacket(mob.getId(), false, 0, 1, 0, 0, -1, 100));
    }
}