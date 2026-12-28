package com.hmc.zenkai.feature.mastery;

import java.util.ArrayList;
import java.util.List;
import com.hmc.zenkai.content.effect.MajinEffect;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.event.tick.ArcosianPowerSystem;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.world.entity.player.Player;

/**
 * Efectos de la maestría (curvas LINEALES; el "at 100%" viene de StatsConfig):
 *  - Forma:   el bonus de stats y el drenaje interpolan POR FORMA entre sus valores "untrained" y
 *    "mastered" del datapack (FormDef.statPercent/kiDrainPerTick, vía PlayerFormAttachment).
 *    El drenaje real sale de FormDef.effectiveKiDrainPerTick; por eso se BORRARON (2026-10-02)
 *    formDrainFactor y su config mastery.form_drain_reduction, que no leía nadie: tener dos
 *    sitios que "reducen el drenaje por maestría" invitaba a conectar el segundo y aplicar la
 *    reducción dos veces. Ultra Instinct/Ultra Ego suman además efectos propios de maestría
 *    (esquive, calor, perforación) en OverlayMetersSystem.
 *  - Técnica: daño  x (1 + dmgBonus  * m/100)  ·  costo   x (1 - costRed  * m/100)
 *             cast  x (1 - castRed   * m/100)  (solo ki: reduce los ticks de carga requeridos)
 * Cada factor devuelve 1.0 en base/maestría 0, así que aplicarlos siempre es seguro.
 */
public final class MasteryEffects {
    private MasteryEffects() {}

    /** ¿Lleva Beast puesta Y está forzando (powerPercent > 100)? Lo consulta también el cliente
     *  (powerPercent y formId ya viajan sincronizados) para la animación idle agresiva. */
    public static boolean isBeastOverdrive(Player p) {
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return com.hmc.zenkai.feature.forms.FormIds.BEAST.equals(form.getFormId())
                && PlayerStatsAttachment.get(p).getPowerPercent() > 100;
    }

    /** ¿Lleva el Legendario Pleno puesto Y está forzando (powerPercent > 100)? Su overdrive es el hermano barato
     *  del de Beast: techo más bajo, coste menor y un bono de stats propio. También lo lee el cliente (iris blanco). */
    public static boolean isLegendaryOverdrive(Player p) {
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return com.hmc.zenkai.feature.forms.FormIds.SSJ_GREEN_MAX.equals(form.getFormId())
                && PlayerStatsAttachment.get(p).getPowerPercent() > 100;
    }

    private static double beastOverdriveBonus(Player p, PlayerFormAttachment form) {
        if (isLegendaryOverdrive(p)) return ServerConfig.legendaryOverdriveStatBonus();
        return isBeastOverdrive(p) ? ServerConfig.beastOverdriveStatBonus() : 0.0;
    }

    /** Multiplicador de daño de una técnica (clave = nombre del tipo). */
    public static double techDamageFactor(PlayerStatsAttachment att, String key) {
        double m = att.getTechniqueMastery(key) / 100.0;
        return 1.0 + ServerConfig.masteryTechDamageBonus() * m;
    }

    /** Multiplicador del costo (ki o stamina) de una técnica. */
    public static double techCostFactor(PlayerStatsAttachment att, String key) {
        double m = att.getTechniqueMastery(key) / 100.0;
        return Math.max(0.0, 1.0 - ServerConfig.masteryTechCostReduction() * m);
    }

    /** Multiplicador de los ticks de carga requeridos (solo ki; <1 = carga más rápido). */
    public static double techCastFactor(PlayerStatsAttachment att, String key) {
        double m = att.getTechniqueMastery(key) / 100.0;
        return Math.max(0.05, 1.0 - ServerConfig.masteryTechCastReduction() * m);
    }

    /**
     * Multiplicador total de stats. ADITIVO entre capas: 1 + %forma + %kaioken (que crece con la forma, ver KaiokenTier.bonus)
     * + PP arcosiano + overdrive de
     * Beast + barra de daño de Ultra Ego, con el bonus de Majin multiplicando encima.
     * YA NO se llama desde los sitios de combate: lo consume TickHandlers.tickForms, que lo
     * guarda en PlayerStatsAttachment.setStatMultiplier(). Así el PL, la pantalla de stats se actualiza sola.
     */
    /** Gigante Namekiano (interruptor): bonus de stats aditivo mientras está encendido. */
    private static double namekGiantBonus(Player p) {
        return com.hmc.zenkai.feature.skills.SkillToggles.isOn(p, com.hmc.zenkai.feature.skills.SkillEffects.NAMEK_GIANT)
                ? ServerConfig.namekGiantStatBonus() : 0.0;
    }

    /** Qué es cada aporte al multiplicador de stats; el nombre en minúsculas es su clave de lang. */
    public enum Source {
        FORM, KAIOKEN, ARCOSIAN_PP, OVERDRIVE, ULTRA_EGO, NAMEK_GIANT, SATIETY, WILL,
        MAJIN, LEGENDARY, PRIDE, STRAIN, BODY_SWAP
    }

    /**
     * Un aporte al multiplicador. Los que no multiplican se SUMAN a la base 1 ({@code value} es la fracción); los que
     * multiplican llevan en {@code value} el factor entero (1,2 = +20 %).
     */
    public record StatBonus(Source source, double value, boolean multiplies) {}

    /**
     * Cada cosa que ahora mismo mueve el multiplicador de stats, (forma, kaioken, pasivas y estados).
     * Es la ÚNICA lista: {@link #formStatFactor} sale de aquí y la pantalla de stats la enseña tal cual, así que no
     * pueden contar cosas distintas. La forma va siempre primero, aunque valga 0.
     */
    public static List<StatBonus> formBonuses(Player p) { return formBonuses(p, true); }

    private static List<StatBonus> formBonuses(Player p, boolean withKaioken) {
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        List<StatBonus> out = new ArrayList<>();
        out.add(new StatBonus(Source.FORM, form.formStatPercent(att.getRace()), false));
        add(out, Source.ARCOSIAN_PP, ArcosianPowerSystem.statBonus(p));
        add(out, Source.OVERDRIVE, beastOverdriveBonus(p, form));
        add(out, Source.ULTRA_EGO, OverlayMetersSystem.ueStatBonus(p));
        add(out, Source.NAMEK_GIANT, namekGiantBonus(p));
        add(out, Source.SATIETY, com.hmc.zenkai.feature.race.MajinSatiety.bonus(p));
        add(out, Source.WILL, com.hmc.zenkai.feature.forms.HumanWill.bonus(p));
        // Detrás de los demás sumandos porque amplifica una parte de ellos; en la lista va justo tras la forma.
        double kaioken = withKaioken ? form.getKaioken().bonus(additive(out)) : 0.0;
        if (kaioken > 1.0e-9) {
            // El Kaioken y el extra de la raza (Power Points, Voluntad) no se apilan: cuenta solo el mayor de los dos.
            double extra = 0.0;
            for (StatBonus b : out) if (isRaceExtra(b.source())) extra += b.value();
            if (kaioken > extra) {
                out.removeIf(b -> isRaceExtra(b.source()));
                out.add(1, new StatBonus(Source.KAIOKEN, kaioken, false));
            }
        }
        if (MajinEffect.isActive(p)) {
            out.add(new StatBonus(Source.MAJIN, 1.0 + ServerConfig.majinStatBonus(), true));
        }
        // Estado Legendario (el deseo): bono propio, menor que el Majin porque abre más caminos.
        if (att.isLegendary()) {
            out.add(new StatBonus(Source.LEGENDARY, 1.0 + ServerConfig.legendaryStateStatBonus(), true));
        }
        // Frasco de Orgullo de Vegeta: aquí y no en el golpe, para que se vea en la pantalla de stats y en el PL.
        if (com.hmc.zenkai.content.effect.SaiyanPrideEffect.active(p)) {
            out.add(new StatBonus(Source.PRIDE, com.hmc.zenkai.content.effect.SaiyanPrideEffect.STAT_MULT, true));
        }
        // Fatiga por agotar el kaioken. Va aquí porque FormSystem vuelca este valor en
        // setStatMultiplier cada tick: así el castigo se propaga solo al PL, al daño y a la GUI.
        if (form.isStrained(p.level().getGameTime())) out.add(new StatBonus(Source.STRAIN, 0.9, true));
        // Ginyu te cambió el cuerpo: peleas con el suyo a medio gas.
        double swap = com.hmc.zenkai.feature.combat.BodySwap.factor(p);
        if (swap < 1.0) out.add(new StatBonus(Source.BODY_SWAP, swap, true));
        return out;
    }

    /** El extra propio de una raza, que comparte hueco con el Kaioken. */
    private static boolean isRaceExtra(Source s) { return s == Source.ARCOSIAN_PP || s == Source.WILL; }

    /** Lo que el Kaioken amplifica: los sumandos menos él mismo y el extra de raza, al que sustituye. */
    private static double additive(List<StatBonus> bonuses) {
        double sum = 0.0;
        for (StatBonus b : bonuses) if (!b.multiplies() && b.source() != Source.KAIOKEN && !isRaceExtra(b.source())) sum += b.value();
        return sum;
    }

    /** Lo que sumaría ese escalón del Kaioken con lo que el jugador lleva puesto ahora (0 con UI, UE o Beast, que no lo admiten). */
    public static double kaiokenBonus(Player p, com.hmc.zenkai.feature.forms.KaiokenTier tier) {
        if (com.hmc.zenkai.feature.forms.FormIds.isEndgame(p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId())) return 0.0;
        return tier.bonus(additive(formBonuses(p, false)));
    }

    private static void add(List<StatBonus> out, Source source, double fraction) {
        if (fraction > 1.0e-9) out.add(new StatBonus(source, fraction, false));
    }

    /** (1 + lo que suma) por cada factor. */
    public static double formStatFactor(Player p) { return statFactor(p, true); }

    /** Parte del multiplicador que queda al quitar el Kaioken (1 si no lo lleva). La usa el escalado de los jefes. */
    public static double shareWithoutKaioken(Player p) {
        // Sin él vuelve a contar el extra de raza que tapaba, así que se recalcula la lista en vez de quitarle una línea.
        return Math.min(1.0, statFactor(p, false) / Math.max(1.0e-6, statFactor(p, true)));
    }

    private static double statFactor(Player p, boolean withKaioken) {
        double sum = 1.0, mult = 1.0;
        for (StatBonus b : formBonuses(p, withKaioken)) {
            if (b.multiplies()) mult *= b.value();
            else sum += b.value();
        }
        return sum * mult;
    }
}
