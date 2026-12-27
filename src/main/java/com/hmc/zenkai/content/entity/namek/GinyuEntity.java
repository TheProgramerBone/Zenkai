package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.content.entity.ai.NpcKiFire;
import com.hmc.zenkai.feature.combat.BodySwap;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.technique.KiAim;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniquePosition;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;

import java.util.EnumSet;

/**
 * Capitán Ginyu. Con poca vida se eleva con los brazos abiertos, grita «¡Cambio!» y lanza un rayo recto: si acierta, cambia de cuerpo con el jugador un rato
 * ({@link BodySwap}). Se esquiva moviéndose, se bloquea y se desvía con un parry. El cambio no se guarda: al recargar el mundo
 * cada uno vuelve a ser quien era.
 */
public class GinyuEntity extends FriezaForceEntity {
    private static final EntityDataAccessor<Integer> DATA_PARTNER = SynchedEntityData.defineId(GinyuEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_SHARE = SynchedEntityData.defineId(GinyuEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> DATA_GLOW = SynchedEntityData.defineId(GinyuEntity.class, EntityDataSerializers.BOOLEAN);

    private static final double AT_HEALTH = 0.35, RANGE = 20.0, MAX_APART = 64.0;
    private static final int SHOUT_TICKS = 28, COOLDOWN_TICKS = 900;
    /** Tras lanzar el rayo mantiene la pose; el brillo dura hasta que el rayo llega. */
    private static final int HOLD_TICKS = 14, GLOW_AFTER_SHOT = 22, GLOW_AFTER_SWAP = 24;
    /** Se eleva sobre el suelo mientras abre los brazos. */
    private static final int RISE_FROM = 5, RISE_TO = 20;
    private static final double RISE_SPEED = 0.07;
    private static final String POSE = "BodyChange";
    private static final int AURA_RGB = 0xFFE14A;
    private static final int BEAM_RGB = 0xFFE27A;
    private static final double BEAM_SPEED = 1.1;

    private long swapUntil, readyAt, glowUntil;

    public GinyuEntity(EntityType<? extends ZenkaiDefaultMob> type, Level level, int lens, float scouterHeight) {
        super(type, level, lens, scouterHeight);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.@NotNull Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_PARTNER, -1);
        builder.define(DATA_SHARE, 1f);
        builder.define(DATA_GLOW, false);
    }

    @Override
    protected void registerGoals() {
        // Antes que los comunes: con la misma pausa cumplida gana el que se mira primero, y el de ki, ya en marcha, no se deja
        // interrumpir. Detrás de él, el cambio casi nunca encontraba hueco.
        this.goalSelector.addGoal(0, new BodyChangeGoal());
        super.registerGoals();
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        super.registerControllers(controllers);
        // El último: manda sobre el paso, el vuelo y los demás clips.
        controllers.add(new AnimationController<>(this, POSE, 2, state -> PlayState.STOP)
                .triggerableAnim(POSE, RawAnimation.begin().thenPlay("zenkai.body_change").thenLoop("zenkai.body_change_hold")));
    }

    /** Amarilla: brillan él y, al acertar, también su víctima ({@code NpcAura}). */
    @Override
    public boolean showsAura() { return super.showsAura() || entityData.get(DATA_GLOW); }

    @Override
    public int transformAuraRgb() { return AURA_RGB; }

    private void glow(int ticks) {
        glowUntil = level().getGameTime() + ticks;
        entityData.set(DATA_GLOW, ticks > 0);
    }

    /** Id de la entidad del jugador con quien cambió el cuerpo, o -1. */
    public int swapPartner() { return entityData.get(DATA_PARTNER); }

    public float swapShare() { return entityData.get(DATA_SHARE); }

    /** Solo {@link BodySwap}. */
    public void beginSwap(ServerPlayer sp, float share, int ticks) {
        entityData.set(DATA_SHARE, share);
        entityData.set(DATA_PARTNER, sp.getId());
        swapUntil = level().getGameTime() + ticks;
        glow(GLOW_AFTER_SWAP);
    }

    public void clearSwap() {
        entityData.set(DATA_PARTNER, -1);
        entityData.set(DATA_SHARE, 1f);
    }

    @Override
    public void onSyncedDataUpdated(@NotNull EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_PARTNER.equals(key) && level().isClientSide()) BodySwap.track(this);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) return;
        if (entityData.get(DATA_GLOW) && level().getGameTime() >= glowUntil) glow(0);
        if (swapPartner() < 0) return;
        boolean gone = !(level().getEntity(swapPartner()) instanceof ServerPlayer sp) || !sp.isAlive() || sp.distanceTo(this) > MAX_APART;
        if (gone || !isAlive() || level().getGameTime() >= swapUntil) BodySwap.end(this);
    }

    @Override
    public void remove(@NotNull RemovalReason reason) {
        if (!level().isClientSide()) BodySwap.end(this);
        super.remove(reason);
    }

    /** Con el cuerpo del jugador puesto se le dibuja como a un jugador, que mueve el brazo con el gesto de vainilla. */
    @Override
    public void startMeleeSwing(LivingEntity target) {
        super.startMeleeSwing(target);
        if (swapPartner() >= 0) swing(InteractionHand.MAIN_HAND, true);
    }

    private final class BodyChangeGoal extends Goal {
        private @Nullable ServerPlayer victim;
        private int ticks;

        BodyChangeGoal() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP)); }

        @Override
        public boolean canUse() {
            var stats = ZenkaiStats.entityStats(GinyuEntity.this);
            return stats != null && stats.getBody() <= stats.getBodyMax() * AT_HEALTH && swapPartner() < 0
                    && level().getGameTime() >= readyAt && !isActionOnCooldown() && !StunState.isStunned(GinyuEntity.this)
                    && getTarget() instanceof ServerPlayer sp && distanceTo(sp) <= RANGE && hasLineOfSight(sp) && BodySwap.of(sp) == null;
        }

        @Override
        public void start() {
            victim = (ServerPlayer) getTarget();
            ticks = 0;
            readyAt = level().getGameTime() + COOLDOWN_TICKS;
            getNavigation().stop();
            plant(SHOUT_TICKS + HOLD_TICKS);
            glow(SHOUT_TICKS + GLOW_AFTER_SHOT);
            setWindingUp(true);
            triggerAnim(POSE, POSE);
            level().playSound(null, blockPosition(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.HOSTILE, 1.4f, 1.3f);
            if (victim != null) victim.displayClientMessage(Component.translatable("messages.zenkai.ginyu.change"), true);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean isInterruptable() { return false; }

        @Override
        public boolean canContinueToUse() {
            return isAlive() && ticks < SHOUT_TICKS + HOLD_TICKS && victim != null && victim.isAlive() && victim.level() == level()
                    && !StunState.isStunned(GinyuEntity.this);
        }

        @Override
        public void tick() {
            if (victim == null) return;
            getLookControl().setLookAt(victim, 30f, 30f);
            ticks++;
            // La velocidad se fija en cada tick: así no hace falta quitarle la gravedad, que además se guardaría con él.
            if (ticks >= RISE_FROM) setDeltaMovement(0, ticks <= RISE_TO ? RISE_SPEED : 0, 0);
            fallDistance = 0f;
            if (ticks != SHOUT_TICKS) return;
            var beam = NpcKiFire.fire(GinyuEntity.this, KiTechniqueType.DEATH_BEAM, 1, BEAM_RGB, -1, 0.0, 60, TechniquePosition.MOUTH,
                    KiAim.chest(victim), 1.0);
            beam.setDeltaMovement(beam.getDeltaMovement().normalize().scale(BEAM_SPEED));
            beam.markBodyChange();
        }

        @Override
        public void stop() {
            setWindingUp(false);
            stopTriggeredAnim(POSE, POSE);
            // Cortado a mitad del grito (aturdido, sin objetivo): se apaga con él.
            if (ticks < SHOUT_TICKS) glow(0);
            markActionUsed(30);
            victim = null;
        }
    }
}
