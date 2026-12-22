package com.hmc.zenkai.content.entity.ai;

import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.technique.KiFireMode;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueAnimSet;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.feature.technique.TechniquePosition;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/**
 * Disparo de ki de un NPC, común a {@link KiAttackGoal} y {@link ShadowScriptGoal} (2026-11-28). Antes cada uno lo hacía a su
 * manera, y los dos con el mismo fallo: nacía en los ojos + 0,9 bloques y se colocaba con {@code setPos} (los PIES de la
 * entidad), así que el cuerpo del proyectil quedaba media altura por ENCIMA de los ojos — en el Saibaman, sobre la cabeza.
 * Ahora sale de la {@link TechniquePosition} del ataque (mano, ambas manos, boca, frente...), escalada al tamaño del NPC, y el
 * punto es el CENTRO de la técnica, como en {@code KiFirePacket.spawnProjectile} del jugador.
 */
public final class NpcKiFire {
    private NpcKiFire() {}

    /** Empujón hacia delante desde el punto de salida, en bloques de jugador: que no nazca dentro del propio modelo. */
    private static final double FORWARD_PUSH = 0.45;

    /**
     * Gesto del disparo {@code index} de una salva, el mismo clip que el jugador. Los de toque y el chorro van en "Phys", con
     * transición de 1 tick: en "KiAttack" (5) no se veía mover el brazo entre bola y bola.
     * @return el set de la mano de la que sale esa bola
     */
    public static int gesture(ZenkaiDefaultMob mob, KiTechniqueType type, int set, int index) {
        if (type.fireMode() == KiFireMode.CHARGE) {
            mob.triggerAnim("KiAttack", ZenkaiDefaultMob.kiShootAnim(set));
            return set;
        }
        if (index == 0) mob.stopTriggeredAnim("KiAttack", null);
        if (type.fireMode() == KiFireMode.STREAM) {
            if (index == 0) mob.triggerAnim(ZenkaiDefaultMob.PHYS_CONTROLLER, ZenkaiDefaultMob.KI_STREAM);
            return 1 + index % 2;   // el clip empieza con la derecha
        }
        int other = TechniqueAnimSet.mirror(set), hand = index % 2 == 1 && other <= ZenkaiDefaultMob.KI_ANIM_SETS ? other : set;
        mob.triggerAnim(ZenkaiDefaultMob.PHYS_CONTROLLER, ZenkaiDefaultMob.kiShootAnim(hand));
        return hand;
    }

    /** Baja los brazos al acabar (o cortarse) un chorro: su clip es un bucle. */
    public static void endGesture(ZenkaiDefaultMob mob, KiTechniqueType type) {
        if (type.fireMode() == KiFireMode.STREAM) mob.stopTriggeredAnim(ZenkaiDefaultMob.PHYS_CONTROLLER, ZenkaiDefaultMob.KI_STREAM);
    }

    /** Dispara hacia {@code aim} (punto del mundo). Solo servidor. Devuelve el proyectil ya añadido al mundo. */
    public static KiProjectileEntity fire(Mob mob, KiTechniqueType type, int size, int rgb, int rgb2, double damage, int life,
                                          TechniquePosition position, Vec3 aim, double kiPower) {
        double scale = mob.getBbHeight() / 1.8;
        // Mirada horizontal hacia el objetivo para orientar mano derecha/izquierda: el cuerpo ya está encarado (lookAt).
        Vec3 flat = new Vec3(aim.x - mob.getX(), 0, aim.z - mob.getZ());
        if (flat.lengthSqr() < 1.0e-6) flat = Vec3.directionFromRotation(0f, mob.getYRot());
        Vec3 start = position.origin((LivingEntity) mob, mob.position(), flat.normalize());
        Vec3 dir = aim.subtract(start);
        if (dir.lengthSqr() < 1.0e-6) dir = flat;
        dir = dir.normalize();
        Vec3 center = start.add(dir.scale(FORWARD_PUSH * scale));

        KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), mob.level());
        proj.configure(mob, type, rgb, size, damage, life, TechniqueEffect.NONE); // los mobs no rompen terreno (por ahora)
        if (rgb2 >= 0) proj.setRgb2(rgb2);
        proj.setPowerScale(kiPower);   // mismo tamaño visual por PL que el jugador
        // setPos coloca los PIES: el centro de la técnica queda en `center`.
        proj.setPos(center.x, center.y - proj.getBbHeight() * 0.5, center.z);
        proj.setDeltaMovement(dir.scale(type.speed()));
        mob.level().addFreshEntity(proj);
        var snd = com.hmc.zenkai.feature.technique.TechniqueAssets.soundOf(
                com.hmc.zenkai.feature.technique.TechniqueAssets.npcRelease(type, size));
        if (snd != null) mob.level().playSound(null, mob, snd, net.minecraft.sounds.SoundSource.HOSTILE, 1.0f, 1.0f);
        return proj;
    }
}
