package com.hmc.zenkai.feature.barrier;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.feature.machine.HostileTargets;
import com.hmc.zenkai.feature.notice.NoticePacket;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.ContainerEntity;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.LivingDestroyBlockEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;

/**
 * Antigrifeo de las cúpulas de barrera (petición del usuario, 2026-12-20). Solo servidor. El dueño, su party y el modo
 * creativo pueden todo; una cúpula sin dueño (puesta por comando o estructura) no restringe a jugadores. Con cúpulas
 * solapadas manda la MÁS ANTIGUA: si mandara cualquiera que te deje pasar, bastaría plantar una propia junto a una base
 * ajena para entrar en ella; si mandara cualquiera que te niegue, para dejar fuera de su casa al dueño.
 * <p>
 * No cubre fluidos que fluyan desde fuera ni fuego que se propague.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class BarrierGuard {
    private BarrierGuard() {}

    /** El generador que decide en {@code p}: la cúpula activa más antigua que lo contiene, o null. */
    private static BarrierGeneratorBlockEntity ruling(Level level, Vec3 p) {
        BarrierGeneratorBlockEntity best = null;
        for (BlockPos pos : BarrierFields.domesAt(level, p)) {
            if (level.getBlockEntity(pos) instanceof BarrierGeneratorBlockEntity be
                    && (best == null || be.placedAt() < best.placedAt()
                    || (be.placedAt() == best.placedAt() && pos.asLong() < best.getBlockPos().asLong()))) {
                best = be;
            }
        }
        return best;
    }

    private static boolean guards(Level level, BlockPos pos, Protection what) {
        BarrierGeneratorBlockEntity be = ruling(level, Vec3.atCenterOf(pos));
        return be != null && be.protects(what);
    }

    /** ¿Se le niega {@code what} a este jugador en {@code pos}? Avisa en pantalla. */
    public static boolean denies(Player player, BlockPos pos, Protection what) {
        if (!(player.level() instanceof ServerLevel level) || player.isCreative()) return false;
        BarrierGeneratorBlockEntity be = ruling(level, Vec3.atCenterOf(pos));
        if (be == null || !be.protects(what) || !be.machineLock().hasOwner() || be.letsThrough(player)) return false;
        if (player instanceof FakePlayer) {
            // Máquina de otro mod: si está DENTRO de la cúpula es de la base; desde fuera se trata como un ajeno.
            return ruling(level, player.position()) != be;
        }
        if (player instanceof ServerPlayer sp) {
            NoticePacket.send(sp, Component.translatable("message.zenkai.barrier.protected"));
        }
        return true;
    }

    /** ¿Frena la cúpula que un mob hostil (o un ataque sin jugador) cambie el bloque {@code pos}? */
    public static boolean blocksMobGrief(Level level, BlockPos pos) {
        return !level.isClientSide() && guards(level, pos, Protection.MOBS);
    }

    @SubscribeEvent
    public static void onExplosion(ExplosionEvent.Detonate event) {
        Level level = event.getLevel();
        if (level.isClientSide()) return;
        event.getAffectedBlocks().removeIf(pos -> guards(level, pos, Protection.EXPLOSIONS));
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (denies(event.getPlayer(), event.getPos(), Protection.BUILD)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.getEntity() instanceof Player p && denies(p, event.getPos(), Protection.BUILD)) event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onUse(PlayerInteractEvent.RightClickBlock event) {
        Player p = event.getEntity();
        if (p.level().isClientSide()) return;
        BlockPos pos = event.getPos();
        if (denies(p, pos, Protection.USE)) event.setUseBlock(TriState.FALSE);
        // El ítem puede actuar sobre el bloque o sobre el de al lado (mechero, semillas, huevo de mob).
        if (!event.getItemStack().isEmpty() && event.getFace() != null
                && (denies(p, pos, Protection.BUILD) || denies(p, pos.relative(event.getFace()), Protection.BUILD))) {
            event.setUseItem(TriState.FALSE);
        }
    }

    /** Los cubos no pasan por EntityPlaceEvent: actúan sobre lo que se está mirando, fluidos incluidos. */
    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onBucket(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getItemStack().getItem() instanceof BucketItem) || event.getLevel().isClientSide()) return;
        Player p = event.getEntity();
        if (p.pick(p.blockInteractionRange(), 1f, true) instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                && (denies(p, hit.getBlockPos(), Protection.BUILD)
                || denies(p, hit.getBlockPos().relative(hit.getDirection()), Protection.BUILD))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityUse(PlayerInteractEvent.EntityInteract event) {
        if (isFixture(event.getTarget()) && denies(event.getEntity(), event.getTarget().blockPosition(), Protection.USE)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityUseAt(PlayerInteractEvent.EntityInteractSpecific event) {
        if (isFixture(event.getTarget()) && denies(event.getEntity(), event.getTarget().blockPosition(), Protection.USE)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEntityAttack(AttackEntityEvent event) {
        if (isFixture(event.getTarget()) && denies(event.getEntity(), event.getTarget().blockPosition(), Protection.BUILD)) {
            event.setCanceled(true);
        }
    }

    /** Lo que es parte de la construcción aunque sea una entidad. */
    private static boolean isFixture(Entity e) {
        return e instanceof HangingEntity || e instanceof ArmorStand || e instanceof ContainerEntity;
    }

    @SubscribeEvent
    public static void onPiston(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        // Solo un pistón de FUERA de las cúpulas: los de la base funcionan como siempre.
        if (ruling(level, Vec3.atCenterOf(event.getPos())) != null) return;
        var structure = event.getStructureHelper();
        if (structure == null || !structure.resolve()) return;
        for (BlockPos from : structure.getToPush()) {
            if (guards(level, from, Protection.BUILD) || guards(level, from.relative(structure.getPushDirection()), Protection.BUILD)) {
                event.setCanceled(true);
                return;
            }
        }
    }

    @SubscribeEvent
    public static void onMobGriefing(EntityMobGriefingEvent event) {
        Entity e = event.getEntity();
        // Solo hostiles: este evento también rige la siembra de los aldeanos y el recoger objetos de otros animales.
        if (e != null && !e.level().isClientSide() && HostileTargets.isHostile(e)
                && blocksMobGrief(e.level(), e.blockPosition())) {
            event.setCanGrief(false);
        }
    }

    @SubscribeEvent
    public static void onMobDestroy(LivingDestroyBlockEvent event) {
        if (HostileTargets.isHostile(event.getEntity()) && blocksMobGrief(event.getEntity().level(), event.getPos())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onTrample(BlockEvent.FarmlandTrampleEvent event) {
        Entity e = event.getEntity();
        if (e.level().isClientSide()) return;
        if (e instanceof Player p ? denies(p, event.getPos(), Protection.BUILD)
                : HostileTargets.isHostile(e) && blocksMobGrief(e.level(), event.getPos())) {
            event.setCanceled(true);
        }
    }
}
