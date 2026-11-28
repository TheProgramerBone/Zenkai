package com.hmc.zenkai.feature.technique;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/**
 * Desde DÓNDE sale la técnica. Es lo que separa un Kamehameha (dos manos a la altura del
 * costado) de un Masenko (frente) o un Makankosappo (dedos, casi a la altura de los ojos).
 *
 * Los offsets son RELATIVOS al jugador, no absolutos: lateral (derecha +), vertical respecto
 * a los ojos y adelante. Así el punto de salida acompaña a la mirada y a la escala de la
 * forma sin cuentas extra en el sitio del disparo.
 *
 * Añadir una posición es añadir una constante aquí y su clave de lang. El ordinal viaja en
 * el packet, así que las nuevas van AL FINAL: insertarlas en medio recolocaría las ya
 * guardadas por los jugadores.
 */
public enum TechniquePosition {
    RIGHT_HAND ( 0.32, -0.22, 0.15),
    LEFT_HAND  (-0.32, -0.22, 0.15),
    BOTH_HANDS ( 0.00, -0.18, 0.28),
    MOUTH      ( 0.00, -0.06, 0.12),
    FOREHEAD   ( 0.00,  0.14, 0.10),
    EYES       ( 0.00,  0.02, 0.10);

    private final double side;
    private final double up;
    private final double forward;

    TechniquePosition(double side, double up, double forward) {
        this.side = side;
        this.up = up;
        this.forward = forward;
    }

    /** Clave de lang: technique.zenkai.position.right_hand, etc. */
    public String langKey() {
        return "technique.zenkai.position." + name().toLowerCase(java.util.Locale.ROOT);
    }

    /** Nunca falla: un ordinal fuera de rango (datos viejos, packet manipulado) cae a la mano
     *  derecha, que es el comportamiento que había antes de que esto existiera. */
    public static TechniquePosition byOrdinal(int i) {
        TechniquePosition[] all = values();
        return (i < 0 || i >= all.length) ? RIGHT_HAND : all[i];
    }

    /** Punto de salida en el mundo, ya orientado según hacia dónde mira el jugador. */
    public Vec3 origin(Player p) {
        return origin(p, p.position());
    }

    /**
     * Igual, pero partiendo de una posición de pies dada. El render la necesita interpolada
     * (p.getPosition(partialTick)): con la cruda del tick, la bola de carga vibra al andar.
     */
    public Vec3 origin(Player p, Vec3 feet) {
        return origin(p, feet, p.getLookAngle());
    }

    /**
     * Igual, pero con un vector de mirada EXPLÍCITO en vez del real (getLookAngle) del
     * jugador. Para qué hace falta: el real lleva el pitch de la cámara, y KiChargeRenderer
     * necesita desactivarlo en su respaldo de primera persona — mirar hacia abajo pitchaba
     * también el offset "forward" de aquí (además del propio de la cámara), así que la esfera
     * se desplazaba dos veces con el mismo gesto. Pasando un `look` puramente horizontal
     * (derivado del yaw del CUERPO, no de la cabeza) ese offset deja de moverse con la mirada.
     */
    public Vec3 origin(Player p, Vec3 feet, Vec3 look) {
        return origin((net.minecraft.world.entity.LivingEntity) p, feet, look);
    }

    /** Por nombre del JSON ({@code right_hand}, {@code mouth}...), sin distinguir mayúsculas; null si no existe. */
    @org.jetbrains.annotations.Nullable
    public static TechniquePosition byName(String name) {
        for (TechniquePosition t : values()) if (t.name().equalsIgnoreCase(name)) return t;
        return null;
    }

    /**
     * Para cualquier entidad (NPC incluidos, 2026-11-28). Los desplazamientos están medidos sobre el jugador (1,8 de alto): un
     * jugador escala con su forma ({@code getScale}); cualquier otra con su ALTURA respecto a la del jugador. Antes los NPC no
     * pasaban por aquí y disparaban desde los ojos: en un Saibaman, desde la cabeza.
     */
    public Vec3 origin(net.minecraft.world.entity.LivingEntity p, Vec3 feet, Vec3 look) {
        Vec3 eye = feet.add(0.0, p.getEyeHeight(), 0.0);
        Vec3 lookN = look.normalize();
        Vec3 right = new Vec3(-lookN.z, 0.0, lookN.x);
        right = right.lengthSqr() < 1.0e-8 ? new Vec3(1, 0, 0) : right.normalize();
        // Jugador: acompaña a la escala de la forma. Resto: su altura frente a la del jugador.
        double scale = p instanceof Player ? p.getScale() : p.getBbHeight() / 1.8;

        return eye.add(right.scale(side * scale))
                .add(0.0, up * scale, 0.0)
                .add(lookN.scale(forward * scale));
    }
}