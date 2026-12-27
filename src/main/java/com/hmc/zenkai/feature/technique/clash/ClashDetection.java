package com.hmc.zenkai.feature.technique.clash;

import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Geometría de la detección del choque de haces: cuándo se tocan dos ataques de ki. Sin estado; decide ClashManager. */
public final class ClashDetection {
    private ClashDetection() {}

    /** Cuánto pueden separarse DE LADO, al cruzarse, dos ataques enfrentados y dirigidos al rival: haces y esferas. */
    private static final double BEAM_MARGIN = 3.5, BALL_MARGIN = 2.0;
    /** Coseno a partir del cual cuentan como enfrentados (menos de ~45 grados de desvío). */
    private static final double OPPOSED_COS = -0.7;
    /** A cuánto del cuerpo del rival puede pasar la línea de un haz para contar como dirigido a él. */
    private static final double AIM_SLACK = 5.0;

    /** Haces anclados (los que se dibujan como un chorro desde las manos), no esferas. */
    public static boolean isBeam(KiTechniqueType t) {
        return switch (t) {
            case WAVE, LAZER, SPIRAL, KAMEHAMEHA, FINAL_FLASH, GALICK_GUN, DEATH_BEAM, MAKANKOSAPPO, MASENKO -> true;
            default -> false;
        };
    }

    /** Moverse esto desde donde disparó nunca suelta el haz; más allá de DRIFT_MAX, siempre. */
    private static final double DRIFT_FREE = 4.0, DRIFT_MAX = 16.0;
    /** Distancia entre los dos luchadores por debajo de la cual, si se movió, ya está en el cuerpo a cuerpo. */
    private static final double MELEE = 5.0;

    /**
     * ¿Sigue {@code owner} sosteniendo su haz frente a {@code rival}? Un choque no puede dejar inmóvil en pleno cuerpo a cuerpo a
     * quien disparó y se lanzó detrás. Antes bastaba con alejarse 4 bloques del punto de disparo, así que volando (tú, o un NPC,
     * que siempre se mueve) casi ningún haz podía chocar. Ahora se suelta si está encima del rival, adelantó a su haz o se fue lejos.
     */
    public static boolean sustains(KiProjectileEntity k, LivingEntity owner, LivingEntity rival) {
        double drift = k.ownerDrift();
        if (drift <= DRIFT_FREE) return true;
        return drift <= DRIFT_MAX && owner.distanceTo(rival) >= MELEE
                && center(k).subtract(owner.getBoundingBox().getCenter()).dot(k.getDeltaMovement()) > 0.0;
    }

    public static Vec3 center(KiProjectileEntity k) { return k.getBoundingBox().getCenter(); }

    /**
     * ¿Se tocan durante este tick? Distancia mínima entre los dos CENTROS DEL CUERPO con movimiento relativo: con
     * position() (los pies) una esfera grande quedaba varios bloques por encima y el haz pasaba sin chocar.
     */
    public static boolean touch(KiProjectileEntity a, LivingEntity ownerA, KiProjectileEntity b, LivingEntity ownerB) {
        if (!sustains(a, ownerA, ownerB) || !sustains(b, ownerB, ownerA)) return false;
        Vec3 va = a.getDeltaMovement(), vb = b.getDeltaMovement();
        double la = va.length(), lb = vb.length();
        // Dos haces que van más o menos en el mismo sentido no «chocan», se persiguen.
        if (la > 1.0e-6 && lb > 1.0e-6 && va.dot(vb) > 0.2 * la * lb) return false;

        Vec3 ca = center(a), cb = center(b);
        Vec3 r0 = ca.subtract(cb), rv = va.subtract(vb);
        double rvSq = rv.lengthSqr();
        double t = rvSq < 1.0e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, -r0.dot(rv) / rvSq));
        double dist = r0.add(rv.scale(t)).length();
        // Contacto de superficies: suma de radios más un pequeño margen.
        double reach = (a.getBbWidth() + b.getBbWidth()) * 0.55 + 0.4;
        // Solo se comparan las cabezas, y peleando nadie está quieto: cada uno apunta a donde ve al otro y los ejes no coinciden
        // (medido: con un rival que se mueve de lado, un Wave a 14 bloques solo chocaba respondiendo en 6 de sus 17 ticks). Por
        // eso cuenta CRUZARSE cerca. Se exige que se crucen en este tick (t < 1): si no, chocarían con varios bloques de aire.
        if (dist > reach && t < 1.0 && opposed(va, vb) && aimedAt(ca, va, ownerB) && aimedAt(cb, vb, ownerA)) {
            reach += isBeam(a.techniqueType()) && isBeam(b.techniqueType()) ? BEAM_MARGIN : BALL_MARGIN;
        }
        // Un muro entre medias los separa: sin esto dos esferas grandes chocaban a través de él.
        return dist <= reach && clear(a.level(), ca, cb, a);
    }

    /** Cuánto pueden separarse de lado dos bolas enfrentadas para anularse (sin minijuego que lo justifique, tiene que verse). */
    private static final double CANCEL_MARGIN = 1.0;

    /** Contacto de una bola pequeña con otro ataque: sin mirar si alguien sostiene nada, porque no congela a nadie. */
    public static boolean grazes(KiProjectileEntity a, KiProjectileEntity b) {
        Vec3 va = a.getDeltaMovement(), vb = b.getDeltaMovement();
        if (va.dot(vb) > 0.2 * va.length() * vb.length()) return false;
        Vec3 r0 = center(a).subtract(center(b)), rv = va.subtract(vb);
        double sq = rv.lengthSqr(), t = sq < 1.0e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, -r0.dot(rv) / sq));
        double reach = (a.getBbWidth() + b.getBbWidth()) * 0.55 + 0.4 + (t < 1.0 && opposed(va, vb) ? CANCEL_MARGIN : 0.0);
        return r0.add(rv.scale(t)).length() <= reach && clear(a.level(), center(a), center(b), a);
    }

    public static boolean opposed(Vec3 va, Vec3 vb) {
        double l = va.length() * vb.length();
        return l > 1.0e-9 && va.dot(vb) <= OPPOSED_COS * l;
    }

    /** ¿Pasa la línea de vuelo cerca del cuerpo de {@code target}, y por delante? */
    public static boolean aimedAt(Vec3 from, Vec3 velocity, LivingEntity target) {
        if (velocity.lengthSqr() < 1.0e-9) return false;
        Vec3 dir = velocity.normalize(), to = com.hmc.zenkai.feature.technique.KiAim.chest(target).subtract(from);
        double along = to.dot(dir);
        return along > 0.0 && to.subtract(dir.scale(along)).length() <= AIM_SLACK;
    }

    /** ¿No hay ningún bloque con colisión entre los dos puntos? */
    public static boolean clear(Level level, Vec3 from, Vec3 to, KiProjectileEntity ctx) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, ctx))
                .getType() == HitResult.Type.MISS;
    }

    /** ¿Alcanza este haz, en este tick, una esfera de radio {@code radius} centrada en {@code orb}? */
    public static boolean reachesOrb(KiProjectileEntity k, Vec3 orb, double radius) {
        Vec3 from = center(k), v = k.getDeltaMovement(), to = orb.subtract(from);
        double sq = v.lengthSqr();
        double t = sq < 1.0e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, to.dot(v) / sq));
        return v.dot(to) > 0.0 && from.add(v.scale(t)).distanceTo(orb) <= radius + k.getBbWidth() * 0.5
                && clear(k.level(), from, orb, k);
    }
}
