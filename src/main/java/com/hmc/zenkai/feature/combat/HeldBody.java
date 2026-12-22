package com.hmc.zenkai.feature.combat;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Dónde queda un agarrado cada tick, SIN atravesar bloques. Antes se le colocaba en un punto fijo delante de la mirada: contra
 * una pared o mirando al suelo acababa dentro del bloque (asfixia, y sacar a alguien de una base cerrada). Ahora un muelle
 * tira de él hacia la mano y el recorrido se corta con las colisiones, así que choca con la pared y se balancea al girar.
 */
public final class HeldBody {
    /** Muelle firme (un brazo, no telequinesis): fracción de la distancia que corrige por tick y de velocidad que conserva. */
    private static final double PULL = 0.5, KEEP = 0.3;

    private Vec3 swing = Vec3.ZERO;
    private Vec3 lastCarrier;

    /** Siguiente posición (pies) del agarrado con muelle. Lo que avanza el agarrador se suma entero: al volar no se queda atrás. */
    public Vec3 follow(LivingEntity held, Entity carrier, Vec3 target) {
        Vec3 moved = lastCarrier == null ? Vec3.ZERO : carrier.position().subtract(lastCarrier);
        lastCarrier = carrier.position();
        Vec3 from = held.position();
        swing = swing.scale(KEEP).add(target.subtract(from.add(moved)).scale(PULL));
        Vec3 to = sweep(held, from.add(moved).add(swing));
        // Lo que frenó la pared no se acumula: si no, saldría disparado al apartarse de ella.
        swing = to.subtract(from).subtract(moved);
        return to;
    }

    /** Lleva el cuerpo hacia {@code target} en línea recta y se queda en el último sitio libre. */
    public static Vec3 sweep(LivingEntity held, Vec3 target) {
        Vec3 from = held.position();
        AABB box = held.getBoundingBox();
        return from.add(Entity.collideBoundingBox(held, target.subtract(from), box, held.level(), List.of()));
    }
}
