package com.hmc.zenkai.content.entity.ai;

import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.combat.entity.NpcTraitDef;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModParticles;
import com.hmc.zenkai.util.DevTelemetry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.Vec3;

/**
 * Rasgos de combate de un NPC (2026-11-27, auditoría de los cerebros de combate pedida por el usuario), uno por instancia de
 * ZenkaiDefaultMob. Las cifras vienen de su ficha ({@link NpcTraitDef}); la Sombra las toma de su dueño. Cada rasgo es canon:
 *  - KI INFUSE: a ratos (al entrar a distancia de golpe) envuelve los puños en ki unos segundos: su melee pega un % más y se ve
 *    el brillo del color de su ki en las manos. El jugador lo hace con la skill Ki Infuse/Ki Fist.
 *  - REGENERAR (namekianos): una vez por pelea, con poca vida, se queda quieto y recupera vida poco a poco. Un golpe fuerte lo
 *    interrumpe (castigar la regeneración es la respuesta del jugador).
 *  - AUTODETONARSE (Saibaman contra Yamcha): con poca vida se carga de ki con aviso (sonido y chispas, quieto), se lanza contra
 *    su objetivo, se le PEGA y explota con la técnica EXPLOSION; muere al detonar. Matarlo durante el aviso o la carrera lo corta,
 *    alejarse volando más rápido que él (0,7 b/t) lo hace explotar en el sitio; pegado, ya es invulnerable.
 *  - PARRY: ParryServer.tryMobParry lo consulta (antes solo valía tener Kiai en el kit).
 * Mientras regenera o se autodetona está OCUPADO: las metas de combate no pueden empezar (ZenkaiDefaultMob.mayStartCombatGoal)
 * y las que corrían se paran.
 */
public final class NpcTraits {

    private static final int INFUSE_TICKS = 100, INFUSE_COOLDOWN = 200;
    private static final double INFUSE_START_RANGE = 6.0;
    /** Golpe que interrumpe la regeneración: este % del body máximo de una vez. */
    private static final double REGEN_BREAK_PCT = 0.04;
    private static final int DESTRUCT_WINDUP = 20, DESTRUCT_RUSH_MAX = 60;
    private static final double DESTRUCT_RUSH_SPEED = 0.7, DESTRUCT_TRIGGER_RANGE = 20.0;

    private enum Destruct { NONE, WINDUP, RUSH, FUSE }

    private final ZenkaiDefaultMob mob;
    private int infuseTicks, infuseCooldown;
    private boolean regenUsed;
    private int regenTicks;
    private double regenPerTick, regenCarry;
    private Destruct destruct = Destruct.NONE;
    private boolean destructUsed;
    private int destructTicks, fuseTicks;
    private LivingEntity destructTarget;

    public NpcTraits(ZenkaiDefaultMob mob) {
        this.mob = mob;
    }

    /** ¿Ocupado regenerando o autodetonándose? (Sin metas de combate.) */
    public boolean busy() {
        return regenTicks > 0 || destruct != Destruct.NONE;
    }

    /** Pegado a su víctima a punto de explotar: invulnerable. */
    public boolean invulnerable() {
        return destruct == Destruct.FUSE;
    }

    public boolean infusing() {
        return infuseTicks > 0;
    }

    /** Multiplicador del daño de su melee (CombatZenkaiHooks, rama de entidad). */
    public double meleeFactor(NpcTraitDef def) {
        return infuseTicks > 0 ? 1.0 + def.kiInfuse() : 1.0;
    }

    /** Recibió daño (ya aplicado): un golpe fuerte corta la regeneración. */
    public void onHurt(float amount) {
        if (regenTicks <= 0) return;
        EntityStats st = ZenkaiStats.entityStats(mob);
        float max = st != null && st.getBodyMax() > 0 ? st.getBodyMax() : mob.getMaxHealth();
        // amount llega en la escala de la vida vanilla del espejo; se pasa a fracción para compararlo con el body.
        double frac = amount / Math.max(1.0e-3, mob.getMaxHealth());
        if (frac >= REGEN_BREAK_PCT || max <= 0) {
            regenTicks = 0;
            log("regeneración interrumpida (golpe de " + Math.round(frac * 100) + " %)");
            if (mob.level() instanceof ServerLevel lvl) {
                lvl.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.GLASS_BREAK, SoundSource.HOSTILE, 0.8f, 1.4f);
            }
        }
    }

    public void tick(NpcTraitDef def) {
        if (mob.level().isClientSide() || !(mob.level() instanceof ServerLevel lvl)) return;
        LivingEntity t = mob.getTarget();
        boolean hasTarget = t != null && t.isAlive();
        double dist = hasTarget ? mob.distanceTo(t) : Double.MAX_VALUE;

        if (destruct != Destruct.NONE) {
            tickDestruct(def, lvl);
            return;
        }
        if (regenTicks > 0) {
            tickRegen(lvl, t);
            return;
        }

        float hpFrac = healthFraction();
        if (def.selfDestructs() && !destructUsed && hasTarget && dist <= DESTRUCT_TRIGGER_RANGE && !mob.isTransforming()
                && hpFrac * 100f < def.destructAtPct()) {
            destructUsed = true;
            destruct = Destruct.WINDUP;
            destructTicks = 0;
            destructTarget = t;
            stopCombatGoals();
            mob.setWindingUp(true);
            lvl.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CREEPER_PRIMED, SoundSource.HOSTILE, 1.2f, 0.7f);
            log("AUTODETONACIÓN: carga contra " + t.getName().getString());
            return;
        }
        if (def.regenerates() && !regenUsed && hasTarget && !mob.isTransforming() && hpFrac * 100f < def.regenAtPct()) {
            regenUsed = true;
            regenTicks = def.regenTicks();
            EntityStats st = ZenkaiStats.entityStats(mob);
            double max = st != null ? st.getBodyMax() : mob.getMaxHealth();
            regenPerTick = max * def.regenHealPct() / 100.0 / def.regenTicks();
            regenCarry = 0;
            stopCombatGoals();
            lvl.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.HOSTILE, 0.8f, 1.5f);
            log("REGENERA " + def.regenHealPct() + " % en " + def.regenTicks() + " ticks");
            return;
        }

        if (def.kiInfuse() > 0.0) tickInfuse(lvl, hasTarget, dist);
    }

    // ── Ki infuse ────────────────────────────────────────────────────────────────────────────────

    private void tickInfuse(ServerLevel lvl, boolean hasTarget, double dist) {
        if (infuseTicks > 0) {
            infuseTicks--;
            if (infuseTicks % 3 == 0) handParticles(lvl, mob.infuseColor(), 2);
            return;
        }
        if (infuseCooldown > 0) {
            infuseCooldown--;
            return;
        }
        if (hasTarget && dist <= INFUSE_START_RANGE && mob.getRandom().nextFloat() < 0.08f) {
            infuseTicks = INFUSE_TICKS;
            infuseCooldown = INFUSE_COOLDOWN;
            handParticles(lvl, mob.infuseColor(), 10);
            lvl.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.HOSTILE, 0.5f, 1.6f);
            log("infunde ki en los puños");
        }
    }

    /** Chispas en las dos manos (aprox.: a los lados del torso, a media altura). */
    private void handParticles(ServerLevel lvl, int rgb, int count) {
        double yaw = Math.toRadians(mob.yBodyRot);
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        double side = mob.getBbWidth() * 0.75, h = mob.getBbHeight() * 0.5;
        for (int s = -1; s <= 1; s += 2) {
            Vec3 c = mob.position().add(right.scale(side * s)).add(fwd.scale(0.25)).add(0, h, 0);
            lvl.sendParticles(ModParticles.spark(rgb, 0.7f), c.x, c.y, c.z, count, 0.08, 0.08, 0.08, 0.02);
        }
    }

    // ── Regeneración ─────────────────────────────────────────────────────────────────────────────

    private void tickRegen(ServerLevel lvl, LivingEntity t) {
        regenTicks--;
        holdStill(t);
        EntityStats st = ZenkaiStats.entityStats(mob);
        if (st != null) {
            regenCarry += regenPerTick;
            int whole = (int) regenCarry;
            if (whole > 0) {
                regenCarry -= whole;
                st.addBody(whole);
                st.mirrorToVanilla(mob);
            }
        } else {
            mob.heal((float) regenPerTick);
        }
        if (regenTicks % 2 == 0) {
            lvl.sendParticles(ModParticles.energyMote(0x66FF77, 0.9f), mob.getX(), mob.getY() + mob.getBbHeight() * 0.5,
                    mob.getZ(), 3, mob.getBbWidth() * 0.6, mob.getBbHeight() * 0.4, mob.getBbWidth() * 0.6, 0.01);
        }
        if (regenTicks == 0) log("regeneración completa");
    }

    // ── Autodetonación ───────────────────────────────────────────────────────────────────────────

    private void tickDestruct(NpcTraitDef def, ServerLevel lvl) {
        destructTicks++;
        LivingEntity t = destructTarget;
        boolean targetOk = t != null && t.isAlive() && t.level() == mob.level();
        mob.getNavigation().stop();
        mob.setNoGravity(true);
        mob.fallDistance = 0f;
        lvl.sendParticles(ModParticles.spark(0xFFAA22, 0.9f), mob.getX(), mob.getY() + mob.getBbHeight() * 0.5, mob.getZ(),
                destruct == Destruct.WINDUP ? 3 : 2, 0.25, 0.3, 0.25, 0.05);

        switch (destruct) {
            case WINDUP -> {
                holdStill(t);
                if (destructTicks >= DESTRUCT_WINDUP) {
                    destruct = Destruct.RUSH;
                    destructTicks = 0;
                }
            }
            case RUSH -> {
                if (!targetOk) {
                    startFuse(def, lvl, null);
                    return;
                }
                Vec3 to = t.position().add(0, t.getBbHeight() * 0.5, 0).subtract(mob.position().add(0, mob.getBbHeight() * 0.5, 0));
                double d = to.length();
                if (d < (mob.getBbWidth() + t.getBbWidth()) * 0.5 + 0.5) {
                    startFuse(def, lvl, t);
                    return;
                }
                if (destructTicks > DESTRUCT_RUSH_MAX) {
                    startFuse(def, lvl, null);   // no lo alcanzó: explota donde está
                    return;
                }
                Vec3 v = to.scale(DESTRUCT_RUSH_SPEED / Math.max(1.0e-3, d));
                mob.setDeltaMovement(v);
                face(t);
            }
            case FUSE -> {
                if (targetOk && destructTarget != null) {
                    // Abrazado a la espalda de su víctima: la sigue aunque se mueva.
                    double yaw = Math.toRadians(t.getYRot());
                    Vec3 back = new Vec3(Math.sin(yaw), 0, -Math.cos(yaw)).scale((t.getBbWidth() + mob.getBbWidth()) * 0.5);
                    mob.setPos(t.getX() + back.x, t.getY() + 0.2, t.getZ() + back.z);
                }
                mob.setDeltaMovement(Vec3.ZERO);
                if (--fuseTicks <= 0) {
                    log("detona");
                    destruct = Destruct.NONE;
                    mob.setWindingUp(false);
                    mob.kill();
                }
            }
            default -> { }
        }
    }

    /** Lanza la técnica EXPLOSION pegada a sí mismo (detona al expirar, siguiéndole); muere justo después. */
    private void startFuse(NpcTraitDef def, ServerLevel lvl, LivingEntity glueTo) {
        destruct = Destruct.FUSE;
        destructTarget = glueTo;
        EntityStats st = ZenkaiStats.entityStats(mob);
        double kiPower = st == null ? 0.0 : st.computeKiPowerFinal();
        KiTechniqueType type = KiTechniqueType.EXPLOSION;
        double damage = KiCombatServer.computeDamage(kiPower, type, def.destructSize()) * def.destructDamageMult();
        KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), lvl);
        int life = Math.max(10, type.animTicks());
        proj.configure(mob, type, 0xFFAA22, def.destructSize(), damage, life, TechniqueEffect.NONE);
        Vec3 c = mob.position().add(0, mob.getBbHeight() * 0.5, 0);
        proj.setPos(c.x, c.y - proj.getBbHeight() * 0.5, c.z);
        lvl.addFreshEntity(proj);
        // Muere DESPUÉS de detonar: si el dueño desaparece antes, el proyectil pegado se descarta sin explotar.
        fuseTicks = life + 2;
        log("se pega " + (glueTo == null ? "(sin víctima: explota en el sitio)" : "a " + glueTo.getName().getString())
                + " daño=" + Math.round(damage));
    }

    // ── comunes ──────────────────────────────────────────────────────────────────────────────────

    private void holdStill(LivingEntity t) {
        mob.getNavigation().stop();
        Vec3 v = mob.getDeltaMovement();
        mob.setDeltaMovement(v.x * 0.5, mob.isNoGravity() ? 0.0 : v.y, v.z * 0.5);
        if (t != null) face(t);
    }

    private void face(LivingEntity t) {
        double dx = t.getX() - mob.getX(), dz = t.getZ() - mob.getZ();
        if (dx * dx + dz * dz < 1.0e-4) return;
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        mob.setYRot(yaw);
        mob.yBodyRot = yaw;
        mob.yHeadRot = yaw;
    }

    private float healthFraction() {
        EntityStats st = ZenkaiStats.entityStats(mob);
        if (st != null && st.getBodyMax() > 0) return st.getBody() / (float) st.getBodyMax();
        return mob.getHealth() / Math.max(1.0e-3f, mob.getMaxHealth());
    }

    /** Para las metas de combate que estuvieran corriendo (las nuevas no arrancan mientras busy()). */
    private void stopCombatGoals() {
        for (WrappedGoal g : mob.goalSelectorView().getAvailableGoals()) {
            if (g.isRunning()) g.stop();
        }
        mob.setBlocking(false);
        mob.getNavigation().stop();
    }

    private void log(String what) {
        if (DevTelemetry.npcAir) {
            DevTelemetry.log("ZNPC", "{}#{} {}", BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).getPath(), mob.getId(), what);
        }
    }
}
