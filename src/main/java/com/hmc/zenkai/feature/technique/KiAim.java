package com.hmc.zenkai.feature.technique;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

/** A dónde apunta un ataque de ki, para jugadores y NPC: ÚNICA fuente, para que dos que se disparan de frente choquen. */
public final class KiAim {
    private KiAim() {}

    /** Parte de la altura del blanco: el pecho. A media altura, un tiro que sale de la mano iba cuesta abajo. */
    private static final double CHEST = 0.72;
    private static final double MAX_RANGE = 160.0;

    public static Vec3 chest(Entity e) {
        return new Vec3(e.getX(), e.getY() + e.getBbHeight() * CHEST, e.getZ());
    }

    /**
     * Dirección desde {@code from} (la mano) hasta lo que hay bajo la mira. La variante de getEntityHitResult que recibe el nivel no
     * vale: devuelve la posición de la entidad, o sea sus pies.
     */
    public static Vec3 from(ServerPlayer sp, Vec3 from, double range) {
        Vec3 eye = sp.getEyePosition(), look = sp.getLookAngle(), end = eye.add(look.scale(Math.min(range, MAX_RANGE)));
        end = sp.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp)).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(sp, eye, end, sp.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.0),
                e -> (e instanceof LivingEntity || e instanceof com.hmc.zenkai.content.entity.misc.PracticeTargetEntity) && e.isPickable() && !e.isSpectator(), eye.distanceToSqr(end));
        Vec3 to = (hit != null ? hit.getLocation() : end).subtract(from);
        // Algo pegado a la cara queda por detrás de la mano: ahí vale la mirada.
        return to.dot(look) < 1.0 ? look : to.normalize();
    }
}
