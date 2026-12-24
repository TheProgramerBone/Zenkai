package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.api.event.TPGainedEvent;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

/**
 * Saciedad del Majin (Parte 1 de razas, fase 5): su progresión PERMANENTE, en lugar de las formas. Es una barra (0-100, en
 * {@code PlayerStateFlags.satiety}) que llenan los TIPOS NUEVOS de presa que se tragan y, a la mitad de ritmo, el entrenamiento;
 * y tres grados que se COMPRAN con TP (skill {@code satiety}) cuando la barra llega al umbral del siguiente:
 *  - I Despierto ×2,5 (abre el Rayo de caramelo), II Voraz ×4, III Pleno ×7 (y Reforma).
 * Sin transformar ni drenar: es un estado del cuerpo. Escala calibrada contra SSJ1/2/3 (mismos TP: 5k/17-20k/45k).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MajinSatiety {
    private MajinSatiety() {}

    public static final String SKILL = "satiety";
    /** Barra necesaria para comprar el grado 1, 2 y 3. */
    static final double[] THRESHOLD = {20.0, 50.0, 100.0};
    /** Bono de stats aditivo por grado (factor ×2,5, ×4, ×7 = 1 + bono; simulado con tools/majin_satiety_sim.py). */
    static final double[] BONUS = {1.5, 3.0, 6.0};
    /** Cuánto llena la barra un punto de TP ganado entrenando (la mitad de lo que daría una presa de su talla). */
    static final double PER_TRAINING_TP = 0.0005;
    /** Barra que da cada punto de atributo del catálogo de un tipo NUEVO (un zombi, 2 CON = 3). Repetir tipo no llena nada. */
    static final double PER_CATALOG_POINT = 1.5;

    public static int grade(Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.getRace() == Race.MAJIN ? Math.min(3, att.skills().level(SKILL)) : 0;
    }

    public static double bonus(Player p) {
        int g = grade(p);
        return g <= 0 ? 0.0 : BONUS[g - 1];
    }

    public static double gauge(Player p) {
        return PlayerStatsAttachment.get(p).flags().getSatiety();
    }

    /** ¿La barra ya da para comprar el siguiente grado? (requisito {@code satiety_next} del árbol) */
    public static boolean ready(Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        if (att.getRace() != Race.MAJIN) return false;
        int g = grade(p);
        return g < 3 && att.flags().getSatiety() >= THRESHOLD[g];
    }

    public static double nextThreshold(Player p) {
        int g = grade(p);
        return g >= 3 ? 100.0 : THRESHOLD[g];
    }

    /** Lo que llena la barra tragar por primera vez un tipo que da {@code points} puntos de atributo. */
    public static double fillForPoints(int points) {
        return PER_CATALOG_POINT * Math.max(0, points);
    }

    public static void add(PlayerStatsAttachment att, double amount) {
        if (amount <= 0 || att.getRace() != Race.MAJIN) return;
        PlayerStateFlags f = att.flags();
        f.setSatiety(Math.min(100.0, f.getSatiety() + amount));
    }

    /** Entrenar llena la barra a la mitad de ritmo que cazar. Prioridad baja: que los demás oyentes ya hayan ajustado el TP. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTp(TPGainedEvent e) {
        if (e.isCanceled() || e.amount() <= 0) return;
        if ("zenkai".equals(e.category()) || "namek_fusion".equals(e.category())
                || com.hmc.zenkai.feature.master.MasterGifts.CATEGORY.equals(e.category())) return;
        add(PlayerStatsAttachment.get(e.player()), e.amount() * PER_TRAINING_TP);
    }
}
