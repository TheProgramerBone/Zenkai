package com.hmc.zenkai.feature.alignment;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.player.Player;

/**
 * Fábrica única de la IA de miedo por alineamiento: tanto {@code NamekianEntity} (goal propia)
 * como {@code VillagerFearHook} (Villager vainilla, vía evento) usan EXACTAMENTE la misma
 * condición y los mismos números. Sin esta fábrica compartida, un ajuste de distancia/velocidad
 * o del umbral EVIL divergiría entre las dos razas sin que nadie se diera cuenta.
 *
 * Pura evasión de movimiento: NO toca precios de trade ni ningún otro comportamiento — el
 * "miedo" pedido es que huyan de verdad, no una penalización económica.
 */
public final class AlignmentFearGoals {
    private AlignmentFearGoals() {}

    private static final float  MAX_DIST     = 10.0F;
    private static final double WALK_SPEED   = 1.0D;
    private static final double SPRINT_SPEED = 1.4D;

    public static AvoidEntityGoal<Player> avoidingEvilPlayers(PathfinderMob mob) {
        // avoidPredicate filtra QUÉ jugadores cuentan como amenaza (los EVIL); el último
        // predicado (predicateOnAvoidEntity) es el mismo filtro creativo/espectador que usa
        // por defecto el overload corto de vainilla (EntitySelector.NO_CREATIVE_OR_SPECTATOR).
        return new AvoidEntityGoal<>(mob, Player.class, AlignmentFearGoals::isEvilPlayer,
                MAX_DIST, WALK_SPEED, SPRINT_SPEED, EntitySelector.NO_CREATIVE_OR_SPECTATOR::test);
    }

    /** Jugador de alineamiento EVIL (< -20). Público: lo usan también los guerreros namekianos
     *  (lo atacan sin esperar a que haga nada) y el namekiano (no comercia con él). */
    public static boolean isEvilPlayer(LivingEntity le) {
        return le instanceof Player p
                && AlignmentTier.of(PlayerStatsAttachment.get(p).getAlignment()) == AlignmentTier.EVIL;
    }

    /**
     * A quién temen los namekianos y atacan sus guerreros: los jugadores malvados y cualquiera que haya jurado lealtad a
     * Freezer, sea cual sea su alineamiento (es el precio de entrar en la armada). Solo para namekianos: el aldeano de
     * vainilla sigue mirando únicamente el alineamiento.
     */
    public static boolean isNamekEnemy(LivingEntity le) {
        return isEvilPlayer(le) || (le instanceof Player p && PlayerStatsAttachment.get(p).isFriezaForce());
    }

    /** La huida del namekiano, con el mismo radio y velocidad que la del aldeano. */
    public static AvoidEntityGoal<Player> avoidingNamekEnemies(PathfinderMob mob) {
        return new AvoidEntityGoal<>(mob, Player.class, AlignmentFearGoals::isNamekEnemy,
                MAX_DIST, WALK_SPEED, SPRINT_SPEED, EntitySelector.NO_CREATIVE_OR_SPECTATOR::test);
    }

    /** Jugador de alineamiento GOOD (> 20): los namekianos le saludan. */
    public static boolean isGoodPlayer(LivingEntity le) {
        return le instanceof Player p
                && AlignmentTier.of(PlayerStatsAttachment.get(p).getAlignment()) == AlignmentTier.GOOD;
    }
}
