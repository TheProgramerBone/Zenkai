package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.technique.clash.ClashManager;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Guldo. Su poder es aguantar la respiración: avisa durante un segundo y, si nada lo corta, deja inmóvil a su rival como mucho
 * dos. Siempre hay salida (decisión del usuario, 2026-12-27): pegarle lo corta, taparse de su vista lo evita, y mientras dura
 * NADIE puede dañar al inmovilizado, así que sirve para recolocarse y no para matar sin respuesta.
 */
public class GuldoEntity extends FriezaForceEntity {
    static final int BREATH_TICKS = 20, FREEZE_TICKS = 40, COOLDOWN_TICKS = 400;
    private static final double RANGE = 14.0;
    private static final int POSE_SET = 7;

    /** A quién tiene inmóvil cada Guldo: víctima → tick en que acaba. */
    private static final Map<UUID, Long> FROZEN = new ConcurrentHashMap<>();

    private long readyAt;
    private boolean cut;

    public GuldoEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level) { super(type, level); }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        this.goalSelector.addGoal(0, new HoldBreathGoal());
    }

    @Override
    public boolean hurt(@NotNull DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt) cut = true;
        return hurt;
    }

    public static boolean isFrozen(LivingEntity e) {
        Long until = FROZEN.get(e.getUUID());
        if (until == null) return false;
        if (until > e.level().getGameTime()) return true;
        FROZEN.remove(e.getUUID());
        return false;
    }

    /** Público para el gametest. */
    public void freeze(LivingEntity victim) {
        FROZEN.put(victim.getUUID(), level().getGameTime() + FREEZE_TICKS);
        StunState.hold(victim, FREEZE_TICKS);
    }

    public static void thaw(LivingEntity victim) {
        if (FROZEN.remove(victim.getUUID()) != null) StunState.release(victim, true);
    }

    @EventBusSubscriber(modid = Zenkai.MOD_ID)
    public static final class NoDamageWhileFrozen {
        private NoDamageWhileFrozen() {}

        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void onDamage(LivingIncomingDamageEvent e) {
            if (FROZEN.isEmpty() || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
            if (isFrozen(e.getEntity())) e.setCanceled(true);
        }
    }

    private final class HoldBreathGoal extends Goal {
        private @Nullable LivingEntity victim;
        private int ticks;
        private boolean holding;

        HoldBreathGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return t != null && level().getGameTime() >= readyAt && !isActionOnCooldown() && !StunState.isStunned(GuldoEntity.this)
                    && distanceTo(t) <= RANGE && hasLineOfSight(t) && !StunState.isStunned(t) && !ClashManager.isLocked(t.getUUID());
        }

        @Override
        public void start() {
            victim = getTarget();
            ticks = 0;
            holding = cut = false;
            readyAt = level().getGameTime() + COOLDOWN_TICKS;
            getNavigation().stop();
            plant(BREATH_TICKS + FREEZE_TICKS);
            setWindingUp(true);
            triggerAnim("KiAttack", kiChargeAnim(POSE_SET));
            level().playSound(null, blockPosition(), SoundEvents.PLAYER_BREATH, SoundSource.HOSTILE, 1.4f, 0.7f);
            if (victim instanceof ServerPlayer sp) {
                sp.displayClientMessage(Component.translatable("messages.zenkai.guldo.breath"), true);
            }
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean canContinueToUse() {
            return isAlive() && !cut && victim != null && victim.isAlive() && victim.level() == level() && !StunState.isStunned(GuldoEntity.this)
                    && (holding ? isFrozen(victim) : ticks < BREATH_TICKS || hasLineOfSight(victim));
        }

        @Override
        public void tick() {
            if (victim == null) return;
            getLookControl().setLookAt(victim, 30f, 30f);
            if (level() instanceof ServerLevel sl && ticks % 4 == 0) {
                sl.sendParticles(ParticleTypes.BUBBLE_POP, getX(), getEyeY(), getZ(), 3, 0.3, 0.2, 0.3, 0.02);
            }
            if (++ticks == BREATH_TICKS && hasLineOfSight(victim)) {
                holding = true;
                freeze(victim);
            }
        }

        @Override
        public void stop() {
            if (holding && victim != null) thaw(victim);
            setWindingUp(false);
            stopTriggeredAnim("KiAttack", null);
            level().playSound(null, blockPosition(), SoundEvents.PLAYER_BREATH, SoundSource.HOSTILE, 1.2f, 1.2f);
            markActionUsed(30);
            victim = null;
        }
    }
}
