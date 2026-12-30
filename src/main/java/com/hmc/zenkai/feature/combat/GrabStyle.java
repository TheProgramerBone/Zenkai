package com.hmc.zenkai.feature.combat;

import net.minecraft.world.entity.LivingEntity;

/**
 * CÓMO sujeta un agarrador, para que el agarrado reaccione acorde. Cada estilo nombra los dos clips PAL del jugador (bucle y
 * tirón de cada intento de zafarse).
 * <p>
 * Un agarre especial nuevo (cola, magia, telequinesis…) no toca el código del agarre:
 * <ol>
 *   <li>una constante aquí con sus dos clips, escritos en {@code tools/gen_dive_grab_animations.py};</li>
 *   <li>que quien agarra implemente {@link Grabber}. Si es un jugador, que la técnica sincronice su estado y
 *       {@link #of} lo consulte junto a las entidades.</li>
 * </ol>
 */
public enum GrabStyle {
    /** El de siempre: una mano al cuello o al pecho. */
    CHOKE("phys_grabbed", "phys_grabbed_tug"),
    /** Un bicho abrazado al tronco (el nautilo): se le empuja hacia abajo para quitárselo. */
    CLING("phys_clung", "phys_clung_tug");

    /** Quien sujeta a su manera. Lo que devuelve debe estar sincronizado al cliente. */
    public interface Grabber {
        GrabStyle grabStyle();

        boolean isHolding(LivingEntity victim);
    }

    /** Hasta dónde se busca al agarrador alrededor del agarrado. */
    private static final double REACH = 6.0;

    private final String loop, tug;

    GrabStyle(String loop, String tug) {
        this.loop = loop;
        this.tug = tug;
    }

    public String loopClip() { return loop; }

    public String tugClip() { return tug; }

    /** El estilo con el que sujetan a esta víctima. */
    public static GrabStyle of(LivingEntity victim) {
        for (var entity : victim.level().getEntities(victim, victim.getBoundingBox().inflate(REACH))) {
            if (entity instanceof Grabber grabber && grabber.isHolding(victim)) return grabber.grabStyle();
        }
        return CHOKE;
    }
}
