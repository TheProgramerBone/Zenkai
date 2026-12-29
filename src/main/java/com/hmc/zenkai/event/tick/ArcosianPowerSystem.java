package com.hmc.zenkai.event.tick;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillDef;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.Set;

/**
 * Power Points (PP) del Arcosiano: fuerza bruta contenida que se libera de golpe. Rediseñado el 2026-10-26 tras una auditoría
 * (el tamaño del tanque no daba poder) siguiendo a Dragon Block C (JRMCore: ArcRsrvGrowth / ArcRsrvPowCst / ArcosianPPDamMulti):
 * - CARGA en las formas BAJAS con el poder por debajo del 50 %, y más rápido cuanto más baja. Es un PORCENTAJE del tanque: se llena
 *   en 45 s en Base, 60 s en Segunda y 90 s en Tercera sea cual sea su tamaño (usuario, 2026-12-29). Antes eran 4 PP/s fijos y el
 *   tanque de nivel 4 con Golden tardaba 6 min en Base y 25 en Tercera. Ese ritmo fijo queda de mínimo, para que los tanques
 *   pequeños no salgan perdiendo. Los niveles 1-4 de la skill "arcosian_power" agrandan el tanque.
 * - GASTO en PP ABSOLUTOS por segundo ({@code arcosian.pp_cost_per_second}) con el poder en 100 % O MÁS (el overdrive
 *   también cuenta) y desde la Forma Final: Final x1, Golden/Black x1,5, 5th x2, Golden 5th x2,75, Black 5th x0. Como el gasto es
 *   absoluto, un tanque grande DURA MÁS (antes era un % del tanque y subir de nivel solo alargaba la carga).
 * - BONO de stats ENTERO mientras quede algún PP, se pierde de golpe al llegar a 0 ({@link #statBonus}; decisión del usuario
 *   2026-12-20), con un multiplicador por forma (5th x1,5, 5th Golden x1,75, 5th Black x0,5). EXCEPCIÓN: en Golden y Black baja a
 *   la par que el tanque (decisión del usuario, 2026-12-29: Black pica en ×26 y cae despacio a ×24; la 5ª Black se queda fija en
 *   ×25 porque no los gasta).
 * Mecánicas propias de las formas (lo que la propuesta B de la auditoría dejó en manos de cada forma):
 *  - Segunda y Tercera forma (contención): GANAN PP también peleando, por golpe dado y por golpe recibido (también en % del tanque), mientras el poder
 *    está por debajo del 100 % ({@link #onCombatHit}).
 *  - Golden y Black: tener Golden agranda el tanque (x{@code ServerConfig.arcosianPeakPpCapacityMult}) y cada golpe dado con
 *    cualquiera de las dos lo REPONE. Lo heredaron de Dorado Divino y Negro Divino al fundirse (v10).
 * Los números de balance viven en ServerConfig y en la curva pp_max de la skill.
 */
public final class ArcosianPowerSystem {
    private ArcosianPowerSystem() {}

    public static final String SKILL = "arcosian_power";

    private static final Set<ResourceLocation> FINAL_OR_HIGHER = Set.of(
            FormIds.FINAL_FORM, FormIds.FIFTH_FORM, FormIds.GOLDEN_FORM, FormIds.BLACK_FORM,
            FormIds.GOLDEN_FIFTH_FORM, FormIds.BLACK_FIFTH_FORM);

    /** Capacidad del tanque según el nivel de la skill (0 sin la skill). */
    public static double ppMax(Player p) {
        int lvl = SkillEffects.level(p, SKILL);
        if (lvl <= 0) return 0.0;
        SkillDef def = SkillDef.get(SKILL);
        double max = def == null ? 0.0 : def.value("pp_max", lvl, 0.0);
        // Tener Golden DESBLOQUEADA agranda el tanque (se carga en formas bajas, así que no basta con llevarla puesta).
        if (max > 0.0 && com.hmc.zenkai.feature.skilltree.FormAccess.unlocked(p, FormIds.GOLDEN_FORM)) {
            max *= ServerConfig.arcosianPeakPpCapacityMult();
        }
        return max;
    }

    /** Poder liberado del 100 % en adelante (el overdrive, más del 100 %, también cuenta) con una forma Final o superior. */
    private static boolean applying(PlayerStatsAttachment att, ResourceLocation formId) {
        return att.getPowerPercent() >= 100 && FINAL_OR_HIGHER.contains(formId);
    }

    /** ¿Se está GASTANDO el tanque ahora mismo? Lo lee la HUD para avisar de poco tanque. */
    public static boolean draining(PlayerStatsAttachment att, ResourceLocation formId) {
        return applying(att, formId);
    }

    /** ¿Se está CARGANDO el tanque ahora mismo? (forma baja con el poder bajo el 50 %). La HUD apaga el rayo si no carga ni gasta. */
    public static boolean charging(PlayerStatsAttachment att, ResourceLocation formId) {
        return att.getPowerPercent() < 50 && chargePerSecond(formId, 1.0) > 0.0;
    }

    /** PP por segundo que se CARGAN en esta forma con el poder bajo el 50 % y un tanque de {@code max} (0 en las formas altas). */
    public static double chargePerSecond(ResourceLocation formId, double max) {
        double speed = FormIds.BASE.equals(formId) ? 1.0 : FormIds.SECOND_FORM.equals(formId) ? 0.75
                : FormIds.THIRD_FORM.equals(formId) ? 0.5 : 0.0;
        return speed * Math.max(ServerConfig.arcPpGain(), max / ServerConfig.arcPpFillSeconds());
    }

    /** Multiplicador del GASTO de cada forma sobre {@code arcosian.pp_cost_per_second}. La 5ª Black conserva sus PP: no gasta. */
    private static double costMult(ResourceLocation formId) {
        if (FormIds.isArcosianPeak(formId)) return 1.5;
        if (FormIds.FIFTH_FORM.equals(formId)) return 2.0;
        if (FormIds.GOLDEN_FIFTH_FORM.equals(formId)) return 2.75;
        if (FormIds.BLACK_FIFTH_FORM.equals(formId)) return 0.0;
        return 1.0;
    }

    /** Multiplicador del BONO de stats de cada forma con el tanque lleno. */
    private static double bonusMult(ResourceLocation formId) {
        if (FormIds.FIFTH_FORM.equals(formId)) return 1.5;
        if (FormIds.GOLDEN_FIFTH_FORM.equals(formId)) return 1.75;
        if (FormIds.BLACK_FIFTH_FORM.equals(formId)) return 0.5;
        return 1.0;
    }

    /** Bono ADITIVO de stats por PP, sumado en MasteryEffects.formStatFactor. 0 si no aplica. */
    public static double statBonus(Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        if (att.getRace() != Race.ARCOSIAN) return 0.0;
        double max = ppMax(p);
        if (max <= 0.0 || att.getArcosianPp() <= 0.0) return 0.0;
        ResourceLocation form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        if (!applying(att, form)) return 0.0;
        double fill = FormIds.isArcosianPeak(form) ? Math.min(1.0, att.getArcosianPp() / max) : 1.0;
        return ServerConfig.arcPpStat() * bonusMult(form) * fill;
    }

    public static void tick(TickCtx c) {
        PlayerStatsAttachment att = c.att();
        if (att.getRace() != Race.ARCOSIAN) return;
        double max = ppMax(c.p());
        double pp = att.getArcosianPp();
        if (max <= 0.0) {
            if (pp != 0.0) att.setArcosianPp(0.0);
            return;
        }
        ResourceLocation form = c.form().getFormId();
        if (applying(att, form)) {
            if (pp > 0.0) pp -= ServerConfig.arcPpDrain() * costMult(form) / 20.0;
        } else if (att.getPowerPercent() < 50) {
            pp += chargePerSecond(form, max) / 20.0;
        }
        pp = Math.max(0.0, Math.min(max, pp));
        if (pp != att.getArcosianPp()) att.setArcosianPp(pp);
    }

    /**
     * Un golpe en combate (servidor), llamado desde CombatZenkaiHooks cuando de verdad quita cuerpo. Segunda y Tercera forma
     * ganan PP por golpe dado y por golpe recibido con el poder bajo el 100 %; Golden y Black reponen PP con cada golpe dado,
     * a cualquier poder.
     */
    public static void onCombatHit(net.minecraft.server.level.ServerPlayer p, boolean dealt) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        if (att.getRace() != Race.ARCOSIAN) return;
        double max = ppMax(p);
        if (max <= 0.0) return;
        ResourceLocation form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        double gain = 0.0;
        if ((FormIds.SECOND_FORM.equals(form) || FormIds.THIRD_FORM.equals(form)) && att.getPowerPercent() < 100) {
            gain = max / 100.0 * (dealt ? ServerConfig.arcPpCombatDealt() : ServerConfig.arcPpCombatTaken());
        } else if (FormIds.isArcosianPeak(form) && dealt) {
            // En unidades, como su gasto: en % un tanque grande se repondría más deprisa de lo que gasta y Black no bajaría nunca.
            gain = ServerConfig.arcosianPeakPpRefillPerHit();
        }
        if (gain <= 0.0) return;
        att.setArcosianPp(Math.min(max, att.getArcosianPp() + gain));
    }
}
