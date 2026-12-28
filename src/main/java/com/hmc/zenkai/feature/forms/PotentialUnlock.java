package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Potential Unlock: el potencial propio del jugador, sacado por entero. No es un escalón más de la cadena: es un estado paralelo
 * que bloquea las demás transformaciones y no consume ki.
 * EL MULTIPLICADOR VA ACOPLADO, no fijado en el JSON: sale de la mejor forma MORTAL que el jugador haya comprado (a su tope
 * teórico) y, dominado, queda un poco por encima de ella, como en el canon (decisión del usuario, 2026-12-28). Beast, las
 * doctrinas y el ki divino no cuentan: son otro camino.
 * HAY UN SUELO (el stat_percent_mastered del JSON) para quien no tiene ninguna forma; el Majin va por su grado de Saciedad (que con
 * esta forma puesta no suma aparte) y el Legendario un tope para no acercarse a Beast.
 * La maestría interpola entre el 60 % y el 110 % de esa cima.
 */
public final class PotentialUnlock {
    private PotentialUnlock() {}

    /** Fracción de la cima mortal con maestría 0. */
    public static final double MASTERY_FLOOR_FACTOR = 0.60;
    /** Fracción de la cima mortal con maestría 100. */
    public static final double MASTERY_CEIL_FACTOR  = 1.10;
    /** Lo máximo que da dominado a un Legendario (×21): desde Pleno se acercaba demasiado a Beast. */
    public static final double LEGENDARY_MAX_MASTERED = 20.0;

    /**
     * Techo de referencia de este jugador: la mejor forma COMPRADA de su raza, a maestría
     * 100, o el suelo del JSON si no tiene ninguna.
     *
     * Se miran los nodos que el jugador POSEE de la cadena mortal, no la cadena entera.
     */
    public static double referenceCeiling(Player p) {
        FormDef pu = FormDef.get(FormIds.POTENTIAL_UNLOCK);
        double floor = (pu == null) ? 0.0 : pu.statPercentMastered();
        if (p == null) return floor;

        Race race = FormAccess.raceOf(p);
        if (race == null) return floor;
        // Escala universal de la raza (skill tree F8, §3.2): el suelo y el tope son cifras de la
        // escala Saiyan; el techo acoplado ya sale de las formas de la propia raza.
        double scale = com.hmc.zenkai.feature.RaceStatTable.universalFormScale(race);
        floor *= scale;

        double best = 0.0;
        for (ResourceLocation id : FormAccess.purchasableChain(race)) {
            if (!FormAccess.ownsStep(p, id)) continue;
            FormDef d = FormDef.get(id);
            if (d != null) best = Math.max(best, d.statPercentMastered());
        }
        // La línea del Legendario cuelga fuera de la cadena comprable.
        for (ResourceLocation id : List.of(FormIds.SSJ_GREEN, FormIds.SSJ_GREEN_MAX)) {
            FormDef d = FormDef.get(id);
            if (d != null && com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(p).skillTree().owns(id)) best = Math.max(best, d.statPercentMastered());
        }
        best = Math.max(best, floor);
        // El Majin no tiene cadena: su cima mortal comprada es el grado de Saciedad, dominado.
        int grade = com.hmc.zenkai.feature.race.MajinSatiety.grade(p);
        if (grade > 0) best = Math.max(best, com.hmc.zenkai.feature.race.MajinSatiety.bonusAt(grade, 100));
        if (PlayerStatsAttachment.get(p).isLegendary()) best = Math.min(best, LEGENDARY_MAX_MASTERED / MASTERY_CEIL_FACTOR);
        return best;
    }

    /**
     * Fracción que suma la forma, a partir del techo ya resuelto y de SU maestría.
     * Recibe el techo en vez de calcularlo para que el cliente pueda usar el valor
     * sincronizado y no tenga que rehacer la cuenta con datos que quizá no tenga.
     */
    public static double statPercent(double ceiling, float mastery0to100) {
        double t = Math.max(0f, Math.min(100f, mastery0to100)) / 100.0;
        return ceiling * (MASTERY_FLOOR_FACTOR
                + (MASTERY_CEIL_FACTOR - MASTERY_FLOOR_FACTOR) * t);
    }

    /**
     * Gate de COMPRA por alineamiento. Se comprueba al comprar y no al usar: si se mirase al
     * usar, matar a un aldeano sin querer te desactivaría la forma en mitad de una pelea, y
     * un requisito que se pierde solo no es un requisito, es una trampa.
     */
    public static boolean canPurchase(Player p) {
        if (p == null) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.getAlignment() >= ServerConfig.potentialUnlockAlignmentReq();
    }

    /**
    * ¿Sigue siendo legítimo estar en esta forma? Solo opina sobre Potential Unlock; para
    * cualquier otra devuelve true y manda quien corresponda. Existe porque la cadena mortal ya no
    * guarda las formas de fuera de la cadena: alguien tiene que hacerlo, y es esta clase.
    * Mira solo la HABILIDAD, no el interruptor. Apagar el interruptor estando transformado
    * cambia a qué apunta la tecla, no te expulsa de la forma; para salir está el toque corto.
    */
    public static boolean canRemain(Player p, ResourceLocation formId) {
        if (!FormIds.POTENTIAL_UNLOCK.equals(formId)) return true;
    return p != null && SkillEffects.level(p, SkillEffects.POTENTIAL_UNLOCK) > 0;
    }
}