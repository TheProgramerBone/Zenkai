package com.hmc.zenkai.content.entity.ai;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.combat.entity.AirCombatParams;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Cerebro del VUELO DE COMBATE de un NPC (P3.1 del plan de auditorías, 2026-11-26). Lo lleva cualquier ZenkaiDefaultMob con
 * {@code can_fly} mientras vuela y tiene un objetivo cerca. Antes volaban con VexStyleFlightControl (empuje recto hacia el
 * punto que pedía la navegación) y las metas de ataque, que no saben que vuelan: perseguían en línea recta, se quedaban
 * pegadas cara a cara y temblaban entre acercarse y alejarse (los mismos defectos que la auditoría de ViltrumiteFlight vio
 * en su IA).
 *
 * REPARTO: las metas de ataque (KiAttackGoal, PhysicalAttackGoal, ZenkaiMeleeAttackGoal) siguen decidiendo CUÁNDO atacar y
 * con qué; el cerebro decide DÓNDE está el NPC en el aire. Mientras conduce, VexStyleFlightControl no empuja (la navegación
 * de las metas se ignora) y el NPC mira a su objetivo.
 *
 * Fases (ritmo de anime: choque, separación, choque):
 *  - ÓRBITA: rodea al objetivo a {@code orbit_radius} (más lejos con más {@code ki_preference}, a tiro de ki), cambia de
 *    sentido cada 2-4 s y se mantiene 1-3 bloques por encima o por debajo: nunca está quieto ni a tu altura.
 *  - Lejos: se ACERCA hasta el radio de órbita frenando (no se pasa).
 *  - EMBESTIDA: tras orbitar un rato ({@code aggression}), entra en línea recta rápido y SE PARA en el radio de golpe.
 *  - PEGADO: aguanta a distancia de golpe, siguiendo al objetivo, hasta encadenar {@code combo_hits} ataques (o un tope).
 *  - RETIRADA: tras el combo, o si el remate lo lanzó lejos, se aleja 4-8 bloques y vuelve a orbitar.
 *  - ESQUIVA: si el jugador empieza a cargar una técnica de ki o el objetivo está armando un golpe, dash lateral (con
 *    enfriamiento).
 * Bandas de distancia CON HISTÉRESIS (márgenes distintos para entrar y salir): se acabó el temblor entre dos estados.
 * Las velocidades son las del vuelo de combate del jugador (órbita ≈ su crucero de combate, embestida y dash ≈ su dash), así
 * que un NPC no hace nada que un jugador no pueda. Recibir un golpe suelta el control unos ticks (el empuje se nota), igual
 * que al jugador.
 */
public final class AirCombatBrain {

    private enum Phase { ORBIT, APPROACH, ENGAGE, CLOSE, RETREAT, DODGE }

    /** Por encima de esta distancia el cerebro no conduce (las metas y la navegación de siempre se encargan). */
    public static final double MAX_RANGE = 32.0;
    /** Distancia de golpe a la que la embestida se para y el NPC aguanta pegado (centro a centro). */
    public static final double MELEE_HOLD = 1.8;
    private static final double FAR_ENTER = 16.0, FAR_EXIT = 12.0;
    private static final double ORBIT_SPEED = 0.45, ENGAGE_SPEED = 1.1, RETREAT_SPEED = 0.8, DODGE_SPEED = 1.4;
    private static final double STEER = 0.35;
    private static final int STAGGER_TICKS = 8, CLOSE_MAX_TICKS = 80, RETREAT_MAX_TICKS = 30, DODGE_TICKS = 6,
            DODGE_COOLDOWN = 60;

    private final ZenkaiDefaultMob mob;
    private Phase phase = Phase.ORBIT;
    private int phaseTicks;
    private int orbitSign = 1;
    private int nextFlip;
    private double altitudeOffset = 2.0;
    private int combo;
    private double retreatDist = 6.0;
    private int stagger;
    private Vec3 hurtPos;
    private int dodgeCooldown;
    private Vec3 dodgeDir = Vec3.ZERO;
    private boolean targetWasCharging;
    private boolean driving;

    public AirCombatBrain(ZenkaiDefaultMob mob) {
        this.mob = mob;
    }

    /** ¿Conduce el cerebro este tick? (VexStyleFlightControl no empuja mientras tanto.) */
    public boolean driving() { return driving; }

    /** Fase actual, para el gametest. */
    public String phaseName() { return phase.name(); }

    /** Un ataque del NPC (golpe de melee que acertó o técnica disparada). */
    public void onAttack() {
        if (phase == Phase.CLOSE || phase == Phase.ENGAGE) combo++;
    }

    /** El NPC recibió daño: suelta el control unos ticks para que el empuje se note. */
    public void onHurt() {
        stagger = STAGGER_TICKS;
        hurtPos = mob.position();
    }

    public void tick(AirCombatParams params) {
        LivingEntity target = mob.getTarget();
        boolean active = mob.canFlyNow() && target != null && target.isAlive() && !mob.isTransforming()
                && !StunState.isStunned(mob) && !PhysicalCombatServer.isHeld(mob)
                && mob.distanceTo(target) <= MAX_RANGE;
        if (!active) {
            driving = false;
            setPhase(Phase.ORBIT);
            combo = 0;
            stagger = 0;
            return;
        }
        driving = true;
        if (dodgeCooldown > 0) dodgeCooldown--;
        mob.getLookControl().setLookAt(target, 30f, 30f);
        faceTarget(target);

        if (stagger > 0) {
            // La física se lleva el golpe. Si al acabar lo han lanzado lejos (el remate), se retira antes de volver.
            if (--stagger == 0 && hurtPos != null && mob.position().distanceTo(hurtPos) > 3.0) startRetreat();
            return;
        }

        Vec3 me = center(mob);
        Vec3 to = center(target).subtract(me);
        double dist = to.length();
        Vec3 r = dist > 1.0e-3 ? to.scale(1.0 / dist) : mob.getLookAngle();
        double s = params.speed();
        double orbitR = params.orbitRadius() * (1.0 + 0.6 * params.kiPreference());
        phaseTicks++;

        // Esquiva: el jugador empieza a cargar una técnica de ki, o el objetivo arma un golpe.
        boolean charging = target instanceof ServerPlayer sp && ActionStateServer.get(sp).chargingSlot() >= 0;
        boolean telegraph = target instanceof AttackTelegraph at && at.isWindingUp();
        boolean newThreat = (charging && !targetWasCharging) || telegraph;
        targetWasCharging = charging;
        if (newThreat && dodgeCooldown == 0 && phase != Phase.DODGE && phase != Phase.CLOSE) {
            Vec3 side = new Vec3(-r.z, 0, r.x).normalize().scale(mob.getRandom().nextBoolean() ? 1 : -1);
            dodgeDir = side.add(0, 0.25, 0).normalize();
            dodgeCooldown = DODGE_COOLDOWN;
            setPhase(Phase.DODGE);
        }

        Vec3 desired = switch (phase) {
            case DODGE -> {
                if (phaseTicks >= DODGE_TICKS) setPhase(Phase.ORBIT);
                yield dodgeDir.scale(DODGE_SPEED * s);
            }
            case APPROACH -> {
                if (dist < FAR_EXIT) setPhase(Phase.ORBIT);
                // Frena al acercarse al radio de órbita: nunca se pasa de largo.
                yield r.scale(ENGAGE_SPEED * s * Mth.clamp((dist - orbitR) / 4.0, 0.25, 1.0));
            }
            case ENGAGE -> {
                if (dist <= MELEE_HOLD + 0.4) {
                    setPhase(Phase.CLOSE);
                    yield Vec3.ZERO;
                }
                if (phaseTicks > 60) setPhase(Phase.ORBIT);  // no llega (obstáculo): vuelve a orbitar
                yield r.scale(ENGAGE_SPEED * s * Mth.clamp((dist - MELEE_HOLD) / 2.0, 0.3, 1.0));
            }
            case CLOSE -> {
                if (combo >= params.comboHits() || phaseTicks > CLOSE_MAX_TICKS) {
                    startRetreat();
                    yield Vec3.ZERO;
                }
                // Aguanta a distancia de golpe: corrige solo lo radial, sin chocar con el objetivo.
                yield r.scale(Mth.clamp((dist - MELEE_HOLD) * 0.5, -0.4, 0.6) * s);
            }
            case RETREAT -> {
                if (dist >= retreatDist || phaseTicks > RETREAT_MAX_TICKS) setPhase(Phase.ORBIT);
                yield r.scale(-RETREAT_SPEED * s).add(0, 0.15, 0);
            }
            case ORBIT -> {
                if (dist > FAR_ENTER) {
                    setPhase(Phase.APPROACH);
                    yield Vec3.ZERO;
                }
                int orbitTime = (int) Mth.lerp(params.aggression(), 100, 25);
                if (phaseTicks > orbitTime) {
                    combo = 0;
                    setPhase(Phase.ENGAGE);
                    yield Vec3.ZERO;
                }
                if (phaseTicks >= nextFlip) rerollOrbit(mob.getRandom());
                yield orbit(target, r, dist, orbitR, ORBIT_SPEED * s);
            }
        };

        Vec3 v = mob.getDeltaMovement();
        mob.setDeltaMovement(Mth.lerp(STEER, v.x, desired.x), Mth.lerp(STEER, v.y, desired.y), Mth.lerp(STEER, v.z, desired.z));
    }

    /** Tangente horizontal + corrección radial hacia el radio + corrección vertical hacia el desfase de altura. */
    private Vec3 orbit(LivingEntity target, Vec3 r, double dist, double orbitR, double speed) {
        Vec3 rh = new Vec3(r.x, 0, r.z);
        if (rh.lengthSqr() < 1.0e-6) rh = new Vec3(1, 0, 0);
        rh = rh.normalize();
        Vec3 tangent = new Vec3(-rh.z, 0, rh.x).scale(orbitSign);
        double radial = Mth.clamp((dist - orbitR) * 0.4, -1.0, 1.0);
        double wantY = target.getY() + altitudeOffset;
        double vertical = Mth.clamp((wantY - mob.getY()) * 0.3, -0.6, 0.6);
        Vec3 dir = tangent.add(rh.scale(radial)).add(0, vertical, 0);
        return dir.lengthSqr() < 1.0e-6 ? Vec3.ZERO : dir.normalize().scale(speed);
    }

    private void rerollOrbit(RandomSource rnd) {
        orbitSign = -orbitSign;
        double mag = 1.0 + rnd.nextDouble() * 2.0;
        altitudeOffset = rnd.nextBoolean() ? mag : -mag;
        nextFlip = phaseTicks + 40 + rnd.nextInt(41);
    }

    private void startRetreat() {
        retreatDist = 4.0 + mob.getRandom().nextDouble() * 4.0;
        combo = 0;
        setPhase(Phase.RETREAT);
    }

    private void setPhase(Phase p) {
        if (phase == p) return;
        phase = p;
        phaseTicks = 0;
        if (p == Phase.ORBIT) {
            nextFlip = 40 + mob.getRandom().nextInt(41);
        }
    }

    private void faceTarget(LivingEntity target) {
        double dx = target.getX() - mob.getX(), dz = target.getZ() - mob.getZ();
        if (dx * dx + dz * dz < 1.0e-4) return;
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
    }

    private static Vec3 center(LivingEntity e) {
        return e.position().add(0, e.getBbHeight() * 0.5, 0);
    }
}
