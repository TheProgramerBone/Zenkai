package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Saciedad del Majin: su progresión PERMANENTE mortal, en lugar de las formas. Tres grados que se COMPRAN con TP
 * (skill {@code satiety}) y una barra (0-100, {@code PlayerStateFlags.satiety}) que solo llena COMER: tipos nuevos de presa,
 * un poco los repetidos. La barra abarata el siguiente grado ({@link #priceFactor}, de ×1,5 vacía a ×1 en su umbral) y la
 * Reforma la gasta.
 *
 * Cada grado tiene además su «maestría de cuerpo» (usuario, 2026-12-28): sin dominar ×2,33 / ×4,69 / ×9,1 y dominado
 * ×3 / ×6 / ×12, las mismas cifras que la Disciplina del Humano. Sube peleando y en el sparring de Whis y Bills; se guarda
 * con las maestrías de forma bajo ids propios ({@link #bodyId}). Sin transformar ni drenar: es un estado del cuerpo.
 */
public final class MajinSatiety {
    private MajinSatiety() {}

    public static final String SKILL = "satiety";
    /** Barra con la que el grado 1, 2 y 3 cuestan su precio normal. */
    static final double[] THRESHOLD = {20.0, 50.0, 100.0};
    /** Bono de stats aditivo por grado con el cuerpo sin dominar y dominado (factor = 1 + bono). */
    static final double[] UNTRAINED = {1.33, 3.69, 8.1};
    static final double[] MASTERED = {2.0, 5.0, 11.0};
    /** Ritmo de maestría de cada grado: el de la Disciplina equivalente del Humano. */
    private static final double[] MASTERY_GAIN = {1.0, 0.75, 0.4};
    /** Parte que da repetir especie antes del último grado. */
    static final double REPEAT_FRACTION = 0.10;
    /** Con el último grado, lo mínimo que llena cualquier presa: la barra ya solo sirve para la Reforma. */
    static final double FULL_GRADE_FILL = 5.0;
    /** Barra que gasta una Reforma. */
    public static final double REFORM_COST = 50.0;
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

    /** Id bajo el que se guarda la maestría de cuerpo de un grado (1-3), junto a las de forma. */
    public static ResourceLocation bodyId(int grade) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "satiety_" + grade);
    }

    public static float bodyMastery(Player p, int grade) {
        return p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormMastery(bodyId(grade));
    }

    /** Bono del grado {@code grade} (1-3) con esa maestría de cuerpo (0-100). */
    public static double bonusAt(int grade, double mastery) {
        double m = Math.max(0.0, Math.min(100.0, mastery)) / 100.0;
        return UNTRAINED[grade - 1] + (MASTERED[grade - 1] - UNTRAINED[grade - 1]) * m;
    }

    /**
     * Con UI, UE o Beast puestas no suma: sustituyen al cuerpo del Majin, no se apilan con él. Con el
     * Potencial Desatado tampoco: ya la lleva dentro según el grado comprado (usuario, 2026-12-28).
     */
    private static boolean replaced(Player p) {
        return replacedBy(p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
    }

    private static boolean replacedBy(ResourceLocation form) {
        return com.hmc.zenkai.feature.forms.FormIds.isEndgame(form)
                || com.hmc.zenkai.feature.forms.FormIds.POTENTIAL_UNLOCK.equals(form);
    }

    public static double bonus(Player p) {
        return bonusWith(p, p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
    }

    /** Lo que sumaría llevando esa forma puesta (la Sombra simula formas sin transformar al jugador). */
    public static double bonusWith(Player p, ResourceLocation form) {
        int g = activeGrade(p);
        return g <= 0 || replacedBy(form) ? 0.0 : bonusAt(g, bodyMastery(p, g));
    }

    /** ¿Está usando el cuerpo ahora, o sea, puede dominarlo? Escondida o sustituida no entrena. */
    public static boolean trainsBody(Player p) {
        return activeGrade(p) > 0 && !replaced(p);
    }

    /** Suma maestría (en puntos de %) al grado que lleva puesto, con su ritmo. */
    public static void addBodyMastery(Player p, double points) {
        int g = activeGrade(p);
        if (g <= 0) return;
        p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).addFormMastery(bodyId(g), (float) (points * MASTERY_GAIN[g - 1]));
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

    /** Por cuánto se multiplica el TP del siguiente grado: ×1,5 con el tramo vacío, ×1 lleno. */
    public static double priceFactor(Player p) {
        return 1.5 - 0.5 * progress(p);
    }

    /** Lo que llena la barra tragar por primera vez un tipo que da {@code points} puntos de atributo. */
    public static double fillForPoints(int points) {
        return PER_CATALOG_POINT * Math.max(0, points);
    }

    /** Lo que llena tragar una presa que da {@code points} puntos, según sea nueva y el grado comprado. */
    public static double fillFor(int grade, int points, boolean isNew) {
        double fill = fillForPoints(points);
        if (grade >= 3) return isNew ? Math.max(fill, FULL_GRADE_FILL) : FULL_GRADE_FILL;
        return isNew ? fill : fill * REPEAT_FRACTION;
    }

    public static void add(PlayerStatsAttachment att, double amount) {
        if (amount <= 0 || att.getRace() != Race.MAJIN) return;
        PlayerStateFlags f = att.flags();
        f.setSatiety(Math.min(100.0, f.getSatiety() + amount));
    }
}
