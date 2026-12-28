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
 * {@code PlayerStateFlags.satiety}) que llenan los TIPOS NUEVOS de presa que se tragan, un poco los repetidos, y el entrenamiento;
 * y tres grados que se COMPRAN con TP (skill {@code satiety}) cuando se quiera: la barra solo ABARATA el siguiente
 * ({@link #priceFactor}, de ×2 sin comer nada a ×1 con la barra en su umbral; decisión del usuario, 2026-12-25). Los grados:
 *  - I Despierto ×2,5 (abre el Rayo de caramelo), II Voraz ×4, III Pleno ×7 (y Reforma).
 * Sin transformar ni drenar: es un estado del cuerpo. Escala calibrada contra SSJ1/2/3 (mismos TP: 5k/17-20k/45k).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MajinSatiety {
    private MajinSatiety() {}

    public static final String SKILL = "satiety";
    /** Barra con la que el grado 1, 2 y 3 cuestan su precio normal. */
    static final double[] THRESHOLD = {20.0, 50.0, 100.0};
    /** Bono de stats aditivo por grado (factor ×2,5, ×4, ×7 = 1 + bono; simulado con tools/majin_satiety_sim.py). */
    static final double[] BONUS = {1.5, 3.0, 6.0};
    /** Cuánto llena la barra un punto de TP ganado entrenando: 10.000, 25.000 y 50.000 TP para cada umbral, cerca de lo que cuestan los grados. */
    static final double PER_TRAINING_TP = 0.002;
    /** Parte que da repetir especie. */
    static final double REPEAT_FRACTION = 0.10;
    /** Barra que da cada punto de atributo del catálogo de un tipo NUEVO (un zombi, 2 CON = 3). */
    static final double PER_CATALOG_POINT = 1.5;

    /** Grado COMPRADO (precio, árbol, barra). */
    public static int grade(Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.getRace() == Race.MAJIN ? Math.min(3, att.skills().level(SKILL)) : 0;
    }

    /** El grado que CUENTA ahora: el comprado, o 0 si el Majin lo tiene escondido (interruptor de la rueda). */
    public static int activeGrade(Player p) {
        return com.hmc.zenkai.feature.skills.SkillToggles.isOn(p, SKILL) ? grade(p) : 0;
    }

    /** Con UI, UE o Beast puestas no suma: sustituyen al cuerpo del Majin, no se apilan con él (razas-y-divino, §1.1). */
    public static double bonus(Player p) {
        if (com.hmc.zenkai.feature.forms.FormIds.isEndgame(p.getData(
                com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId())) return 0.0;
        int g = activeGrade(p);
        return g <= 0 ? 0.0 : BONUS[g - 1];
    }

    /** Bono del grado COMPRADO, aunque lo tenga escondido: el cuerpo del que sale su Potencial Desatado. */
    public static double ownedBonus(Player p) {
        int g = grade(p);
        return g <= 0 ? 0.0 : BONUS[g - 1];
    }

    public static double gauge(Player p) {
        return PlayerStatsAttachment.get(p).flags().getSatiety();
    }

    /** Umbral de la barra para el siguiente grado (100 en el último). */
    public static double nextThreshold(Player p) {
        return THRESHOLD[Math.min(grade(p), 2)];
    }

    /** Cuánto del tramo hacia el siguiente grado está lleno (0-1). */
    public static double progress(Player p) {
        int g = Math.min(grade(p), 2);
        double from = g == 0 ? 0.0 : THRESHOLD[g - 1];
        return Math.max(0.0, Math.min(1.0, (gauge(p) - from) / (THRESHOLD[g] - from)));
    }

    /** Por cuánto se multiplica el TP del siguiente grado: ×2 con el tramo vacío, ×1 lleno. */
    public static double priceFactor(Player p) {
        return 2.0 - progress(p);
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

    /** Entrenar también llena la barra. Prioridad baja: que los demás oyentes ya hayan ajustado el TP. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onTp(TPGainedEvent e) {
        if (e.isCanceled() || e.amount() <= 0) return;
        if ("zenkai".equals(e.category()) || "namek_fusion".equals(e.category())
                || com.hmc.zenkai.feature.master.MasterGifts.CATEGORY.equals(e.category())) return;
        add(PlayerStatsAttachment.get(e.player()), e.amount() * PER_TRAINING_TP);
    }
}
