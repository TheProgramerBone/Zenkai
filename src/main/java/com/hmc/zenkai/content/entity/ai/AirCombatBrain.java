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
    public static final double MAX_RANGE = 64.0;
    /** TOPE de la distancia de golpe (centro a centro). La real sale de {@link #holdDistance}: con 1,8 fijo, medido en juego
     *  con la telemetría (2026-11-27), el Saibaman aguantaba 80 ticks «pegado» sin acertar ni un golpe, porque el alcance del
     *  melee vanilla es la caja de ataque (la propia inflada 0,83 en horizontal) contra la caja del objetivo: ~1,35 bloques
     *  para él (escala 0,75) y ~1,43 para la Sombra. */
    public static final double MELEE_HOLD = 1.8;
    private static final double FAR_ENTER = 16.0, FAR_EXIT = 12.0;
    private static final double ORBIT_SPEED = 0.45, ENGAGE_SPEED = 1.1, RETREAT_SPEED = 0.8, DODGE_SPEED = 1.4;
    private static final double STEER = 0.35;
    /** Tope (bloques/tick) de la persecución de un objetivo que huye volando: el ritmo del vuelo rápido del jugador. */
    private static final double CHASE_MAX = 2.2;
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
    private int orbitJitter;
    /** Dónde estaba el objetivo el tick anterior: la velocidad de un jugador no se puede leer en el servidor. */
    private Vec3 targetLast;
    private int targetLastId = -1;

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
        boolean active = mob.canFlyNow() && !mob.isCombatLanding() && !mob.traitsBusy() && target != null && target.isAlive() && !mob.isTransforming()
                && !StunState.isStunned(mob) && !PhysicalCombatServer.isHeld(mob)
                && mob.distanceTo(target) <= MAX_RANGE;
        if (!active) {
            driving = false;
            targetLastId = -1;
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

        // Cargando o sosteniendo un haz: frena y aguanta el sitio. Antes seguía orbitando a medio bloque por tick, el haz se quedaba
        // atrás sin dueño y no podía chocar con el del jugador.
        if (mob.isPlanted()) {
            mob.setDeltaMovement(mob.getDeltaMovement().scale(0.6));
            return;
        }

        Vec3 me = center(mob);
        Vec3 to = center(target).subtract(me);
        double dist = to.length();
        Vec3 r = dist > 1.0e-3 ? to.scale(1.0 / dist) : mob.getLookAngle();
        // Velocidad de la ficha × la que le dan sus estadísticas (P2.10: la misma regla que el jugador; vale 1,0 con PL bajo).
        double s = params.speed() * com.hmc.zenkai.feature.combat.entity.NpcSpeed.flyFactor(mob);
        double orbitR = params.orbitRadius() * (1.0 + 0.6 * params.kiPreference());
        double hold = holdDistance(target);
        phaseTicks++;
        double targetSpeed = targetLastId == target.getId() ? Math.min(CHASE_MAX, target.position().distanceTo(targetLast)) : 0.0;
        targetLast = target.position();
        targetLastId = target.getId();
        // Si se te escapa mientras orbitabas o embestías, deja eso y persíguelo.
        if (dist > orbitR + 4.0 && targetSpeed > ORBIT_SPEED && phase != Phase.APPROACH) setPhase(Phase.APPROACH);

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
                if (dist < FAR_EXIT && targetSpeed <= ORBIT_SPEED) setPhase(Phase.ORBIT);
                // Persiguiendo a quien huye iguala (y supera un poco) su velocidad; si no, la de siempre.
                if (dist > orbitR + 2.0 && targetSpeed > ORBIT_SPEED) {
                    yield r.scale(Math.min(CHASE_MAX, Math.max(ENGAGE_SPEED * s, targetSpeed * 1.15)));
                }
                // Frena al acercarse al radio de órbita: nunca se pasa de largo.
                yield r.scale(ENGAGE_SPEED * s * Mth.clamp((dist - orbitR) / 4.0, 0.25, 1.0));
            }
            case ENGAGE -> {
                if (dist <= hold + 0.4) {
                    setPhase(Phase.CLOSE);
                    yield Vec3.ZERO;
                }
                if (phaseTicks > 60) setPhase(Phase.ORBIT);  // no llega (obstáculo): vuelve a orbitar
                // Velocidad PROPORCIONAL a lo que falta (ganancia 0,25), sin suelo alto: con el suelo de 0,3 × 1,1 y la inercia de STEER
                // (0,35), el NPC llegaba a la distancia de golpe a ~0,9 b/t y se metía hasta 0,3 del objetivo (el gametest lo cazó el
                // 2026-11-27: antes lo tapaba un techo de barreras bajo el que nacía el test).
                yield r.scale(Mth.clamp((dist - hold) * 0.25, 0.12, ENGAGE_SPEED * s));
            }
            case CLOSE -> {
                if (combo >= params.comboHits() || phaseTicks > CLOSE_MAX_TICKS) {
                    startRetreat();
                    yield Vec3.ZERO;
                }
                // Aguanta a distancia de golpe: corrige solo lo radial, sin chocar con el objetivo.
                yield r.scale(Mth.clamp((dist - hold) * 0.5, -0.4, 0.6) * s);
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
                // Con jitter: medido en juego, cada órbita duraba EXACTAMENTE lo mismo (41 ticks el Saibaman) y la embestida
                // se podía cronometrar.
                int orbitTime = (int) Mth.lerp(params.aggression(), 100, 25) + orbitJitter;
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
        if (com.hmc.zenkai.util.DevTelemetry.npcAir && mob.tickCount % 10 == 0) {
            com.hmc.zenkai.util.DevTelemetry.log("ZNPC", "{}#{} {} dist={} orbitR={} dy={} vel={} combo={} hc={}",
                    net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath(), mob.getId(), phase,
                    String.format(java.util.Locale.ROOT, "%.2f", dist), String.format(java.util.Locale.ROOT, "%.1f", orbitR),
                    String.format(java.util.Locale.ROOT, "%.2f", mob.getY() - target.getY()),
                    String.format(java.util.Locale.ROOT, "%.3f", mob.getDeltaMovement().length()), combo, mob.horizontalCollision);
        }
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
        if (com.hmc.zenkai.util.DevTelemetry.npcAir && driving) {
            com.hmc.zenkai.util.DevTelemetry.log("ZNPC", "{}#{} fase {} -> {} tras {} ticks (combo={})",
                    net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath(), mob.getId(),
                    phase, p, phaseTicks, combo);
        }
        phase = p;
        phaseTicks = 0;
        if (p == Phase.ORBIT) {
            nextFlip = 40 + mob.getRandom().nextInt(41);
            orbitJitter = mob.getRandom().nextInt(25);
        }
    }

    private void faceTarget(LivingEntity target) {
        double dx = target.getX() - mob.getX(), dz = target.getZ() - mob.getZ();
        if (dx * dx + dz * dz < 1.0e-4) return;
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
    }

    /** Distancia (centro a centro) a la que aguanta pegado: medias anchuras de los dos + 0,55, bien dentro del alcance del melee
     *  vanilla (medias anchuras + 0,83) y sin meterse dentro del objetivo. */
    private double holdDistance(LivingEntity target) {
        return Mth.clamp((mob.getBbWidth() + target.getBbWidth()) * 0.5 + 0.55, 1.0, MELEE_HOLD);
    }

    private static Vec3 center(LivingEntity e) {
        return e.position().add(0, e.getBbHeight() * 0.5, 0);
    }
}
