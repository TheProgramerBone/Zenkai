package com.hmc.zenkai.feature.capsuleship;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** A bordo no se ataca, no se usa nada y no se recibe daño; en vuelo no se baja, y desconectarse no deja a nadie atrás. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class CapsuleShipEvents {
    private CapsuleShipEvents() {}

    private static final String DELIVER = "zenkai_capsule_ship_arrival";

    @SubscribeEvent
    public static void onDismount(EntityMountEvent e) {
        if (e.isDismounting() && !e.getLevel().isClientSide()
                && e.getEntityBeingMounted() instanceof CapsuleShipEntity ship && ship.isFlying() && !ship.isReleasing()
                && e.getEntityMounting() instanceof Player p && p.isAlive() && p.isShiftKeyDown()) {
            e.setCanceled(true);
        }
    }

    /**
     * Antes de que se guarde el jugador: con un solo pasajero, vanilla se llevaría la nave entera en su archivo. Si ya
     * iba volando, se apunta el destino y aparece allí al volver.
     */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || !(sp.getVehicle() instanceof CapsuleShipEntity ship)) return;
        BlockPos landing = ship.landing();
        ServerLevel there = ship.isFlying() && ship.destination() != null ? sp.server.getLevel(ship.destination().dimension()) : null;
        if (there != null && landing != null) {
            CompoundTag tag = new CompoundTag();
            tag.putString("dim", there.dimension().location().toString());
            tag.putLong("pos", landing.asLong());
            sp.getPersistentData().put(DELIVER, tag);
        }
        sp.setShiftKeyDown(false);
        sp.stopRiding();
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || !sp.getPersistentData().contains(DELIVER)) return;
        CompoundTag tag = sp.getPersistentData().getCompound(DELIVER);
        sp.getPersistentData().remove(DELIVER);
        ResourceKey<Level> key = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(tag.getString("dim")));
        ServerLevel there = sp.server.getLevel(key);
        if (there == null) return;
        BlockPos pos = BlockPos.of(tag.getLong("pos"));
        // A un lado de la nave, fuera de su planta.
        there.getChunkAt(pos.offset(9, 0, 0));
        int y = there.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX() + 9, pos.getZ());
        sp.teleportTo(there, pos.getX() + 9.5, y, pos.getZ() + 0.5, sp.getYRot(), sp.getXRot());
    }

    @SubscribeEvent
    public static void onDamage(LivingIncomingDamageEvent e) {
        boolean fromCargo = e.getSource().getEntity() instanceof net.minecraft.world.entity.Mob mob && CapsuleShipEntity.aboard(mob);
        if ((fromCargo || CapsuleShipEntity.aboard(e.getEntity())) && !e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            e.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onAttack(AttackEntityEvent e) {
        if (CapsuleShipEntity.aboard(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onUseItem(PlayerInteractEvent.RightClickItem e) { block(e, e.getEntity()); }

    @SubscribeEvent
    public static void onUseBlock(PlayerInteractEvent.RightClickBlock e) { block(e, e.getEntity()); }

    @SubscribeEvent
    public static void onHitBlock(PlayerInteractEvent.LeftClickBlock e) { block(e, e.getEntity()); }

    @SubscribeEvent
    public static void onUseEntity(PlayerInteractEvent.EntityInteract e) {
        // Desde dentro se apunta a cualquiera de sus partes: is() las reconoce como la propia nave.
        Entity ship = e.getEntity().getVehicle();
        if (ship == null || !e.getTarget().is(ship)) block(e, e.getEntity());
        // La carga va dentro del casco: desde fuera no se toca (esquilar, comerciar, atar).
        if (CapsuleShipEntity.aboard(e.getTarget())) e.setCanceled(true);
    }

    private static void block(ICancellableEvent e, Player player) {
        if (CapsuleShipEntity.aboard(player)) e.setCanceled(true);
    }
}
