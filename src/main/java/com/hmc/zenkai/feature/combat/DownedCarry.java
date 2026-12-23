package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.death.PlayerBodyCarry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * Llevar en brazos a un aliado DERRIBADO (vivo): mientras va cargado su cuenta atrás NO corre, y sigue donde estaba al
 * dejarlo. El derribado va montado como pasajero del que lo lleva (la posición y la sincronización las pone vanilla).
 * <p>
 * Shift + clic derecho con la mano vacía lo levanta; Shift + clic derecho en un bloque lo deja. Solo entre miembros de la
 * party: sin ese límite un desconocido podría retenerte indefinidamente, sin poder moverte ni morir.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class DownedCarry {
    private DownedCarry() {}

    /** El derribado que {@code carrier} lleva encima, o null. Vale en los dos lados (los pasajeros se sincronizan). */
    public static Player carriedBy(Player carrier) {
        for (var e : carrier.getPassengers()) {
            if (e instanceof Player p && PlayerStatsAttachment.get(p).flags().isDowned()) return p;
        }
        return null;
    }

    public static boolean isCarried(Player p) {
        return p.getVehicle() instanceof Player && PlayerStatsAttachment.get(p).flags().isDowned();
    }

    /** ¿Puede {@code carrier} levantar a {@code target}? No comprueba las manos: eso lo decide quien pregunta. */
    public static boolean canCarry(Player carrier, Player target) {
        if (!(carrier instanceof ServerPlayer sp) || carrier == target) return false;
        var a = PlayerStatsAttachment.get(carrier);
        var b = PlayerStatsAttachment.get(target);
        if (a.flags().isDowned() || !b.flags().isDowned() || carrier.isPassenger() || target.isPassenger()) return false;
        if (!carrier.getPassengers().isEmpty() || !PlayerBodyCarry.carried(sp).isNone()) return false;
        PartyManager.Party party = PartyManager.get(sp.server).partyOf(target.getUUID());
        return party != null && party.members.contains(carrier.getUUID());
    }

    public static boolean pickUp(ServerPlayer carrier, ServerPlayer target) {
        if (!canCarry(carrier, target) || !target.startRiding(carrier, true)) return false;
        syncPassengers(carrier);
        carrier.displayClientMessage(Component.translatable("zenkai.downed.picked_up", target.getDisplayName()), true);
        return true;
    }

    /** Deja al derribado en {@code at} (o a los pies del que lo lleva). La cuenta atrás vuelve a correr sola. */
    public static void release(Player carrier, Vec3 at) {
        for (var e : java.util.List.copyOf(carrier.getPassengers())) {
            if (!(e instanceof ServerPlayer p)) continue;
            p.stopRiding();
            Vec3 to = at != null ? at : carrier.position();
            p.teleportTo(to.x, to.y, to.z);
        }
        if (carrier instanceof ServerPlayer sp) {
            syncPassengers(sp);
            sp.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        }
    }

    /** El seguimiento de entidades avisa a los DEMÁS del cambio de pasajeros, pero no al propio jugador que los lleva. */
    private static void syncPassengers(ServerPlayer carrier) {
        if (carrier.connection != null && carrier.connection.getConnection().isConnected()) {
            carrier.connection.send(new ClientboundSetPassengersPacket(carrier));
        }
    }

    /**
     * Lo llama el tick del derribado. Si va en brazos de alguien que sigue en pie, empuja el final de la ventana un tick (la
     * cuenta queda parada); si el que lo lleva ya no puede llevarlo, lo suelta.
     */
    public static void tickCarried(Player downed) {
        if (!(downed.getVehicle() instanceof Player carrier)) return;
        if (!carrier.isAlive() || PlayerStatsAttachment.get(carrier).flags().isDowned()) {
            release(carrier, null);
            return;
        }
        var flags = PlayerStatsAttachment.get(downed).flags();
        flags.setDownedUntil(flags.getDownedUntil() + 1);
    }

    @SubscribeEvent
    public static void onPickUp(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getEntity() instanceof ServerPlayer carrier) || e.getHand() != InteractionHand.MAIN_HAND) return;
        if (!carrier.isShiftKeyDown() || !carrier.getMainHandItem().isEmpty()) return;
        if (e.getTarget() instanceof ServerPlayer target && pickUp(carrier, target)) {
            e.setCanceled(true);
            e.setCancellationResult(InteractionResult.SUCCESS);
        }
    }

    @SubscribeEvent
    public static void onSetDown(PlayerInteractEvent.RightClickBlock e) {
        Player p = e.getEntity();
        if (carriedBy(p) == null || !p.isShiftKeyDown() || e.getHand() != InteractionHand.MAIN_HAND) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        if (p instanceof ServerPlayer sp) release(sp, Vec3.atBottomCenterOf(e.getPos().relative(e.getFace())));
    }

    /** Un derribado no se baja solo con Shift. */
    @SubscribeEvent
    public static void onDismount(EntityMountEvent e) {
        if (e.isMounting() || !(e.getEntityMounting() instanceof ServerPlayer p) || !p.isShiftKeyDown()) return;
        if (e.getEntityBeingMounted() instanceof Player carrier && carrier.isAlive()
                && PlayerStatsAttachment.get(p).flags().isDowned()) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 20 != 0 || carriedBy(sp) == null) return;
        sp.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 30, 1, true, false, false));
    }

    @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent e) {
        if (!e.isCanceled() && e.getEntity() instanceof ServerPlayer sp && carriedBy(sp) != null) release(sp, null);
    }

    /**
     * Al desconectarse cualquiera de los dos se desmonta ANTES de que vanilla guarde: con un único pasajero jugador,
     * {@code PlayerList.remove} descarga el vehículo entero, que aquí es OTRO jugador.
     */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        Player p = e.getEntity();
        if (p.getVehicle() instanceof Player carrier) release(carrier, null);
        if (!p.getPassengers().isEmpty()) release(p, null);
    }
}
