package com.hmc.zenkai.content.entity.misc;

import com.hmc.zenkai.Zenkai;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class KintounEvents {
    private KintounEvents() {}

    /** Clic con la rienda sobre un aldeano o NPC pacífico: se sube a la nube libre más cercana, sin gastar la rienda. */
    @SubscribeEvent
    public static void onInvite(PlayerInteractEvent.EntityInteract e) {
        if (!e.getItemStack().is(Items.LEAD)) return;
        // Clic sobre quien ya va en la nube: se baja (sin esto se abría el comercio).
        if (e.getTarget() instanceof Mob && e.getTarget().getVehicle() instanceof AbstractKintounEntity ride) {
            ride.unloadMobs(e.getEntity());
            e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide()));
            e.setCanceled(true);
            return;
        }
        if (!KintounPassengers.canInvite(e.getTarget())) return;
        AbstractKintounEntity cloud = KintounPassengers.cloudFor(e.getTarget());
        if (cloud == null) return; // sin nube a mano, el clic hace lo de siempre (comerciar)
        Mob guest = (Mob) e.getTarget();
        if (!e.getLevel().isClientSide() && !cloud.refusesGuest(e.getEntity(), guest)) cloud.boardMob(guest);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide()));
        e.setCanceled(true);
    }

    /** Altura sobre la base desde la que un jugador que cae se posa encima; más abajo, la atraviesa. */
    private static final double CATCH_HEIGHT = 0.3;

    /**
     * La nube como plataforma: sujeta los pies de quien cae o camina sobre ella y no estorba por los lados ni por debajo.
     * El movimiento del jugador lo decide su cliente, así que solo se mueve al jugador local.
     */
    @SubscribeEvent
    public static void onStand(PlayerTickEvent.Post e) {
        Player p = e.getEntity();
        if (!p.level().isClientSide() || !p.isLocalPlayer() || p.isPassenger() || p.isSpectator()
                || p.getAbilities().flying || p.getDeltaMovement().y > 0) return;
        AbstractKintounEntity cloud = cloudUnder(p, Math.max(p.yo, p.getY()));
        if (cloud == null) return;
        p.setPos(p.getX(), cloud.getBoundingBox().maxY, p.getZ());
        p.setDeltaMovement(p.getDeltaMovement().multiply(1, 0, 1));
        p.setOnGround(true);
        p.resetFallDistance();
    }

    /** Caer sobre la nube no hace daño. */
    @SubscribeEvent
    public static void onFall(LivingFallEvent e) {
        if (e.getEntity() instanceof Player p && cloudUnder(p, p.getY() + CATCH_HEIGHT) != null) e.setCanceled(true);
    }

    /** La nube en la que se posan los pies: ya están por debajo de su cara de arriba y venían de la parte alta. */
    private static AbstractKintounEntity cloudUnder(Player p, double cameFrom) {
        AABB feet = p.getBoundingBox();
        for (AbstractKintounEntity cloud : p.level().getEntitiesOfClass(AbstractKintounEntity.class,
                feet.inflate(0, 1, 0))) {
            AABB box = cloud.getBoundingBox();
            if (box.maxX > feet.minX && box.minX < feet.maxX && box.maxZ > feet.minZ && box.minZ < feet.maxZ
                    && p.getY() <= box.maxY + 0.01 && cameFrom >= box.minY + CATCH_HEIGHT) return cloud;
        }
        return null;
    }

    /** En altura, agacharse una vez no tira de la nube. Solo decide el servidor. */
    @SubscribeEvent
    public static void onDismount(EntityMountEvent e) {
        if (e.isDismounting() && !e.getLevel().isClientSide()
                && e.getEntityBeingMounted() instanceof AbstractKintounEntity cloud && cloud.isAlive()
                && e.getEntityMounting() instanceof Player p && p.isAlive() && p.isShiftKeyDown()
                && !cloud.allowDismount(p)) {
            e.setCanceled(true);
        }
    }
}
