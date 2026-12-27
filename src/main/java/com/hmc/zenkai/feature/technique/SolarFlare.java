package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ai.CombatAiUtil;
import com.hmc.zenkai.event.CombatZenkaiHooks;
import com.hmc.zenkai.feature.combat.SenseServerState;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.sense.LockOnAlertPacket;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * DESTELLO SOLAR ({@code PhysicalTechnique.SOLAR_FLARE}): deja sin vista a quien esté mirando al lanzador. No hace daño: compra
 * unos segundos para huir o cargar algo. A un jugador le vela la pantalla y le quita el fijado; un NPC se aturde un momento, pierde su objetivo y no
 * vuelve a elegir ninguno hasta que recupera la vista. Se libra quien esté de espaldas, detrás de una pared o con la guardia arriba.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class SolarFlare {
    private SolarFlare() {}

    public static final int BLIND_TICKS = 50;
    /** Los jefes parpadean, no se quedan indefensos. */
    public static final int BOSS_TICKS = 24;
    /** Los NPC, además, se quedan aturdidos al principio de la ceguera (usuario, 2026-12-27). Un jugador no: ya pierde la vista. */
    public static final int STUN_TICKS = 30, BOSS_STUN_TICKS = 12;
    /** Mirada mínima hacia el lanzador (coseno): unos 72 grados, lo que cabe en la pantalla con margen. */
    private static final double SEE_COS = 0.3;

    private static final Map<UUID, Long> BLIND_UNTIL = new ConcurrentHashMap<>();

    /** Destello desde {@code caster}. Devuelve a cuántos cegó. */
    public static int cast(ServerPlayer caster, double range) {
        Vec3 at = caster.getEyePosition();
        caster.serverLevel().sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 40, 0.15, 0.15, 0.15, 0.35);
        caster.serverLevel().playSound(null, at.x, at.y, at.z, ModSounds.TRANSFORM_BURST_DIVINE.get(), SoundSource.PLAYERS, 0.8f, 1.6f);
        java.util.List<Integer> blinded = new java.util.ArrayList<>();
        for (LivingEntity e : caster.serverLevel().getEntitiesOfClass(LivingEntity.class, caster.getBoundingBox().inflate(range),
                x -> x != caster && x.isAlive() && x.distanceTo(caster) <= range)) {
            if (!sees(e, caster)) continue;
            blind(e, caster);
            blinded.add(e.getId());
        }
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, new SolarFlarePacket(caster.getId(), blinded));
        return blinded.size();
    }

    private static boolean sees(LivingEntity e, ServerPlayer caster) {
        if (e.isSpectator() || CombatZenkaiHooks.isBlockingNow(e)) return false;
        Vec3 to = caster.getEyePosition().subtract(e.getEyePosition());
        // Un NPC que ya pelea contigo te está mirando aunque su cabeza vaya un tick por detrás.
        boolean facing = e instanceof Mob mob && mob.getTarget() == caster
                || e.getLookAngle().dot(to.normalize()) >= SEE_COS;
        return facing && e.level().clip(new ClipContext(e.getEyePosition(), caster.getEyePosition(), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, e)).getType() == HitResult.Type.MISS;
    }

    /** Cuánto dura ciego. Vale en los dos lados. */
    public static int ticksFor(LivingEntity e) {
        return e.getType().is(ModTags.EntityTypes.BOSSES) ? BOSS_TICKS : BLIND_TICKS;
    }

    private static void blind(LivingEntity e, ServerPlayer caster) {
        if (e instanceof ServerPlayer sp) {
            if (sp.serverLevel().getEntity(SenseServerState.lockOf(sp)) instanceof ServerPlayer watched) {
                PacketDistributor.sendToPlayer(watched, new LockOnAlertPacket(sp.getId(), false));
            }
            SenseServerState.clearLock(sp);
        } else if (e instanceof Mob mob) {
            BLIND_UNTIL.put(mob.getUUID(), mob.level().getGameTime() + ticksFor(mob));
            mob.setTarget(null);
            mob.setLastHurtByMob(null);
            mob.getNavigation().stop();
            if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)) mob.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            // Una transformación no se corta: el jefe se quedaría a medias entre dos fases.
            if (!CombatAiUtil.isTransforming(mob)) StunState.apply(mob, ticksFor(mob) == BOSS_TICKS ? BOSS_STUN_TICKS : STUN_TICKS);
        }
    }

    public static boolean isBlind(LivingEntity e) {
        Long until = BLIND_UNTIL.get(e.getUUID());
        if (until == null) return false;
        if (until > e.level().getGameTime()) return true;
        BLIND_UNTIL.remove(e.getUUID());
        return false;
    }

    @SubscribeEvent
    public static void onChangeTarget(LivingChangeTargetEvent e) {
        if (e.getNewAboutToBeSetTarget() != null && !BLIND_UNTIL.isEmpty() && isBlind(e.getEntity())) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent e) {
        if (!e.getLevel().isClientSide()) BLIND_UNTIL.remove(e.getEntity().getUUID());
    }
}
