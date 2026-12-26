package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/**
 * Lo que paga un minijuego (Meditación, Tiro al blanco), con UNA fórmula: fuerza × tarifa por minuto × minutos × dificultad ×
 * lo bien que se jugó. La usan el pago y el «potencial» de la pantalla, así que lo prometido es lo que se puede ganar. Antes
 * eran cifras fijas por nota y se quedaban en nada en cuanto el jugador subía. Fatiga, pesas, HTC y raza las pone después
 * {@link TrainingHooks}.
 */
public final class MinigameRewards {
    private MinigameRewards() {}

    /** Por debajo se cobra como si se tuviera esta fuerza: al empezar, un minijuego tiene que notarse. */
    private static final double MIN_STRENGTH = 200.0;
    public static final double MIN_DIFFICULTY = 0.25, MAX_DIFFICULTY = 2.0;
    /** Plus de una sesión sin un solo fallo. */
    public static final double FLAWLESS = 1.1;

    /** Hitos de Mente: una vez por jugador (decisión del usuario, 2026-12-26). */
    public static final String GOOD = "_good", GREAT = "_great";
    public static final int GOOD_MIND = 3, GREAT_MIND = 5;
    private static final double GOOD_SCORE = 0.90, GREAT_SCORE = 0.95, GREAT_DIFFICULTY = 1.5;
    private static final int GOOD_TICKS = 25 * 20, GREAT_TICKS = 50 * 20;

    /** @param score 0..1; {@code flawless} = sin un fallo. */
    public static double rawTp(ServerPlayer sp, int ticks, double difficulty, double score, boolean flawless) {
        double strength = Math.max(MIN_STRENGTH, PlayerStatsAttachment.get(sp).getPowerLevelWithStatMultiplier(1.0));
        return strength * ServerConfig.minigameTpPerMinute() * (ticks / 1200.0)
                * Mth.clamp(difficulty, MIN_DIFFICULTY, MAX_DIFFICULTY) * Mth.clamp(score, 0.0, 1.0) * (flawless ? FLAWLESS : 1.0);
    }

    /** Lo mismo jugando perfecto. */
    public static double bestRawTp(ServerPlayer sp, int ticks, double difficulty) {
        return rawTp(sp, ticks, difficulty, 1.0, true);
    }

    /** Mente ganada por los hitos que acaba de cumplir esta sesión (0 si ninguno es nuevo). */
    public static int milestones(ServerPlayer sp, String game, int ticks, double difficulty, double score) {
        int mind = 0;
        // Margen del 3 %: a dificultad 150 % la densidad medida de una sesión puede quedarse justo debajo.
        if (ticks >= GOOD_TICKS && difficulty >= 0.97 && score >= GOOD_SCORE) mind += once(sp, game + GOOD, GOOD_MIND);
        if (ticks >= GREAT_TICKS && difficulty >= GREAT_DIFFICULTY * 0.97 && score >= GREAT_SCORE) mind += once(sp, game + GREAT, GREAT_MIND);
        return mind;
    }

    /** Da {@code mind} de MIND permanente la primera vez que se cumple {@code key}; 0 si ya se cobró. */
    public static int once(ServerPlayer sp, String key, int mind) {
        if (!sp.getData(ZenkaiDataAttachments.TRAINING.get()).addMilestone(key)) return 0;
        PlayerStatsAttachment.get(sp).flags().addEarnedMind(mind);
        PlayerLifeCycle.syncIfServer(sp);
        return mind;
    }
}
