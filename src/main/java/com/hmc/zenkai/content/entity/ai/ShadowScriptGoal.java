package com.hmc.zenkai.content.entity.ai;

import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.content.entity.misc.ShadowDebugMode;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiFireMode;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Ejecuta el guion de debug de la Sombra ("/zenkai debug dummy"): quedarse quieta, spamear una
 * técnica de ki, mantener la guardia, seguir al dueño o huir de él. Prioridad 0 con MOVE y LOOK,
 * por delante de toda la IA normal; el cuerpo a cuerpo y las físicas NO pasan por aquí (se
 * dejan a sus goals de siempre y se apagan los demás con combatGoalAllowed).
 *
 * El objetivo es siempre el dueño (quien creó el muñeco), esté o no a la vista, y el disparo
 * ignora los cooldowns del kit: solo manda el intervalo pedido. Es una herramienta de pruebas,
 * no una IA: no persiste entre reinicios (la Sombra vuelve a ser la neutral de siempre).
 */
public class ShadowScriptGoal extends Goal {

    private static final double FOLLOW_DISTANCE = 4.0;
    private static final double FLEE_TRIGGER = 12.0;

    private final ShadowCloneEntity mob;
    private int ticks;

    public ShadowScriptGoal(ShadowCloneEntity mob) {
        this.mob = mob;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        ShadowDebugMode m = mob.debugMode();
        return m != null && m.scripted();
    }

    @Override
    public boolean canContinueToUse() { return canUse(); }

    @Override
    public void start() { ticks = 0; }

    @Override
    public void stop() {
        mob.setBlocking(false);
        if (volley > 0) NpcKiFire.endGesture(mob, mob.debugKiType());
        volley = 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        ShadowDebugMode mode = mob.debugMode();
        LivingEntity target = mob.debugTarget();
        if (mode == null || target == null) return;

        mob.getLookControl().setLookAt(target, 30f, 30f);
        double dist = mob.distanceTo(target);

        // La guardia solo se mantiene en BLOCK; en cualquier otro modo se suelta.
        mob.setBlocking(mode == ShadowDebugMode.BLOCK);

        switch (mode) {
            case FOLLOW -> {
                if (dist > FOLLOW_DISTANCE) mob.getNavigation().moveTo(target, 1.2);
                else mob.getNavigation().stop();
            }
            case FLEE -> {
                if (dist < FLEE_TRIGGER) {
                    Vec3 away = DefaultRandomPos.getPosAway(mob, 16, 7, target.position());
                    if (away != null) mob.getNavigation().moveTo(away.x, away.y, away.z, 1.3);
                } else {
                    mob.getNavigation().stop();
                }
            }
            case SPAM_KI -> {
                mob.getNavigation().stop();
                // Intervalo 0 = el cooldown real de la técnica (el mismo que tendría un jugador).
                int interval = mob.debugKiInterval() > 0 ? mob.debugKiInterval()
                        // Ciclo completo de un jugador: el enfriamiento + la carga (desde
                        // 2026-11-29 cooldownTicksFor ya no descuenta la carga, ver su javadoc).
                        : Math.max(1, KiCombatServer.cooldownTicksFor(mob.debugKiType(), mob.debugKiSize())
                                + KiCombatServer.chargeTicksFor(mob.debugKiType(), mob.debugKiSize()));
                KiTechniqueType type = mob.debugKiType();
                if (volley > 0) {
                    if (--wait > 0) return;
                    fireKi(target, volleySize(type) - volley);
                    wait = type.fireMode() == KiFireMode.STREAM ? KiFireMode.STREAM_TICKS : KiFireMode.TAP_TICKS;
                    if (--volley == 0) NpcKiFire.endGesture(mob, type);
                    return;
                }
                if (++ticks == Math.max(1, interval - CHARGE_POSE_TICKS)) {
                    mob.triggerAnim("KiAttack", com.hmc.zenkai.content.entity.ZenkaiDefaultMob.kiChargeAnim(animSet(type)));
                }
                if (ticks >= interval) {
                    ticks = 0;
                    wait = 0;
                    volley = volleySize(type);
                }
            }
            default -> mob.getNavigation().stop();
        }
    }

    /** Dispara como lo haría un jugador: el MISMO KiProjectileEntity, con el daño de la fórmula
     *  normal a partir del WIL de la Sombra. Se apunta al centro del objetivo. */
    private void fireKi(LivingEntity target, int index) {
        if (mob.level().isClientSide()) return;
        KiTechniqueType type = mob.debugKiType();
        int size = mob.debugKiSize();

        EntityStats stats = ZenkaiStats.entityStats(mob);
        double kiPower = stats == null ? 0.0 : stats.computeKiPowerFinal();
        double damage = KiCombatServer.computeDamage(kiPower, type, size);

        mob.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
        int set = NpcKiFire.gesture(mob, type, animSet(type), index);
        NpcKiFire.fire(mob, type, size, type.defaultRgb(), type.defaultRgb2(), damage, 100,
                com.hmc.zenkai.feature.technique.TechniqueAnimSet.positionOf(set), com.hmc.zenkai.feature.technique.KiAim.chest(target), kiPower);
    }

    /** Ticks antes del disparo en que arma los brazos. */
    private static final int CHARGE_POSE_TICKS = 18;
    /** Bolas que quedan de la salva en curso (Blast y Ráfaga), y ticks hasta la siguiente. */
    private int volley, wait;

    private static int volleySize(KiTechniqueType type) {
        return switch (type.fireMode()) {
            case CHARGE -> 1;
            case TAP -> type.charges();
            case STREAM -> KiFireMode.NPC_STREAM_SHOTS;
        };
    }

    private static int animSet(KiTechniqueType type) {
        int sig = type.signatureAnimSet();
        return sig > 0 ? com.hmc.zenkai.feature.technique.TechniqueAnimSet.clamp(sig)
                : com.hmc.zenkai.feature.combat.entity.EntityKiAttack.defaultAnimSet(type);
    }
}
