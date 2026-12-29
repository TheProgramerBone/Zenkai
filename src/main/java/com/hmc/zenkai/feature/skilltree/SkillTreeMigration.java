package com.hmc.zenkai.feature.skilltree;

import com.hmc.zenkai.event.tick.ArcosianPowerSystem;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerSkills;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.DivineForms;
import com.hmc.zenkai.feature.skills.EndgamePaths;
import com.hmc.zenkai.feature.skills.SkillEffects;
import net.minecraft.resources.ResourceLocation;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Regla ÚNICA que traduce las skills heredadas a nodos DERIVADOS del skill tree (espejo en vivo,
 * ver PlayerSkillTree), más la migración de guardados de versiones anteriores ({@link #migrate}).
 *
 * Solo se derivan HECHOS DE COMPRA (nivel de skill alcanzado). Lo que depende de una condición
 * que puede cambiar —alineamiento (qué hermana de Majin), maestría (golden_fifth_form), el
 * ritual de SSJ4, la furia de Beast, isDivine (Blue/Rosé)— NO es un nodo poseído: sigue siendo
 * cosa de FormAccess.unlocked(), que es la fachada que ya llama el resto del código. Oozaru y Súper
 * Oozaru son automáticos y tampoco se compran. Por eso ownedByPurchase() devuelve null para
 * esas formas ("no se decide por compra") y el comando de verificación las salta.
 */
public final class SkillTreeMigration {
    private SkillTreeMigration() {}

    /** La skill que desapareció en la v5 (un nivel por peldaño de la cadena mortal). Solo existe aquí, para migrar partidas. */
    private static final String LEGACY_SUPER_FORMS = "super_forms";

    /** Nodos con niveles que reflejan una skill heredada (ids de nodo, no de forma). */
    public static final ResourceLocation NODE_GOD_KI = node("god_ki");
    public static final ResourceLocation NODE_ARCOSIAN_POWER = node("arcosian_power");
    public static final ResourceLocation NODE_ULTRA_INSTINCT = node("ultra_instinct");
    public static final ResourceLocation NODE_ULTRA_EGO = node("ultra_ego");
    public static final ResourceLocation NODE_POTENTIAL_UNLOCK = node("potential_unlock");
    /** Gigante Namekiano: interruptor comprable (skill namek_giant), colgado de la Base. */
    public static final ResourceLocation NODE_NAMEK_GIANT = node("namek_giant");
    public static final ResourceLocation NODE_SATIETY = node("satiety");
    public static final ResourceLocation NODE_NAMEK_FUSION = node("namek_fusion");

    /** Nodo que enseña la Luna Falsa (zenkai_skill_tree/tech_false_moon.json). */
    public static final ResourceLocation NODE_FALSE_MOON = node("tech_false_moon");

    static ResourceLocation node(String path) {
        return ResourceLocation.fromNamespaceAndPath("zenkai", "node/" + path);
    }

    /**
     * ¿Esta forma se posee por COMPRA? true/false si la decide un nivel de skill; null si no la
     * decide una compra (automática, o por condición): no entra en el espejo.
     */
    public static Boolean ownedByPurchase(PlayerSkills sk, Race race, FormDef d) {
        ResourceLocation id = d.id();
        if (FormIds.POTENTIAL_UNLOCK.equals(id)) return sk.level(SkillEffects.POTENTIAL_UNLOCK) > 0;
        // Rutas universales: nodos PROPIOS desde la 0.8.0 (v9). El nivel de la doctrina abre la compra, no regala la forma.
        if (d.endgamePath()) return null;
        // Formas divinas: desde F5 son nodos PROPIOS (los compra el árbol con su tp_cost), no
        // se derivan de ninguna skill. Igual la cadena mortal desde la 0.7.0.
        if (d.divineTier()) return null;
        // Rama que cuelga por maestría: se desbloquea por condición, no se compra.
        if (!d.masteryReqs().isEmpty()) return null;
        // Peldaños de la cadena mortal: nodos PROPIOS desde la 0.7.0 (migración v5), ya no se derivan de ninguna skill.
        return null;
    }

    /** Conjunto de nodos que corresponde a este jugador según sus skills heredadas. */
    public static Map<ResourceLocation, Integer> derive(PlayerStatsAttachment att) {
        Map<ResourceLocation, Integer> out = new LinkedHashMap<>();
        if (!att.isRaceChosen()) return out;
        Race race = att.getRace();
        if (race == null) return out;
        PlayerSkills sk = att.skills();

        for (FormDef d : FormDef.all()) {
            if (!d.allows(race)) continue;
            if (Boolean.TRUE.equals(ownedByPurchase(sk, race, d))) out.put(d.id(), 1);
        }

        if (sk.level(DivineForms.SKILL) > 0) out.put(NODE_GOD_KI, 1);
        putLevel(out, NODE_ARCOSIAN_POWER, sk.level(ArcosianPowerSystem.SKILL));
        putLevel(out, NODE_ULTRA_INSTINCT, sk.level(SkillEffects.ULTRA_INSTINCT));
        putLevel(out, NODE_ULTRA_EGO, sk.level(SkillEffects.ULTRA_EGO));
        putLevel(out, NODE_POTENTIAL_UNLOCK, sk.level(SkillEffects.POTENTIAL_UNLOCK));
        putLevel(out, NODE_NAMEK_GIANT, sk.level(SkillEffects.NAMEK_GIANT));
        putLevel(out, NODE_SATIETY, sk.level(com.hmc.zenkai.feature.race.MajinSatiety.SKILL));
        return out;
    }

    private static void putLevel(Map<ResourceLocation, Integer> out, ResourceLocation id, int lvl) {
        if (lvl > 0) out.put(id, lvl);
    }

    /** Recalcula los nodos DERIVADOS (los propios no se tocan). Único escritor de esa mitad. */
    public static void refresh(PlayerStatsAttachment att) {
        att.skillTree().replaceWith(derive(att));
    }

    /** TP que costaba Voluntad Inquebrantable antes de convertirse en el grado III de Disciplina. */
    static final int OLD_INDOMITABLE_COST = 110_000;

    /** Nodos de formas Legendarias retiradas. Se compraban por el deseo, sin TP: no hay nada que devolver. */
    public static void dropRetiredLegendaries(PlayerStatsAttachment att) {
        for (String id : new String[]{"human_legendary", "namek_legendary", "arcosian_legendary", "majin_legendary"}) {
            att.skillTree().setOwned(ResourceLocation.fromNamespaceAndPath("zenkai", id), 0);
        }
    }

    /** Lo que costaban las formas mortales del Majin, que desaparecen con la Saciedad (se devuelve al TP). */
    private static final java.util.Map<String, Integer> OLD_MAJIN_COST = java.util.Map.of(
            "majin_pure_evil", 4_500, "majin_super", 11_500, "majin_harmony", 110_000, "majin_pure_chaos", 110_000);

    /** v8 del Majin: quita sus formas mortales y devuelve el TP que costaron (salvo las regaladas). Devuelve el TP reembolsado. */
    public static int migrateMajin(PlayerStatsAttachment att) {
        int refund = 0;
        for (var e : OLD_MAJIN_COST.entrySet()) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("zenkai", e.getKey());
            if (att.skillTree().owns(id) && !att.skillTree().isMindWaived(id)) refund += e.getValue();
            att.skillTree().setOwned(id, 0);
        }
        if (refund > 0) att.addTP(refund);
        return refund;
    }

    /** v7: ver {@link #migrate}. Devuelve los TP reembolsados (para las pruebas). */
    public static int migrateDiscipline(PlayerStatsAttachment att) {
        int refund = 0;
        ResourceLocation flow = ResourceLocation.fromNamespaceAndPath("zenkai", "human_flow");
        att.skillTree().setOwned(flow, 0);   // Flujo se abría por maestría, sin coste: nada que devolver
        var three = FormIds.HUMAN_INDOMITABLE;
        FormDef def = FormDef.get(three);
        if (att.skillTree().owns(three) && !att.skillTree().isMindWaived(three) && def != null) {
            refund = Math.max(0, OLD_INDOMITABLE_COST - def.tpCost());
            if (refund > 0) att.addTP(refund);
        }
        if (att.skillTree().owns(FormIds.HUMAN_GOD) && !att.skillTree().owns(three)) {
            // Se regaló sin cobrar: no recibe reembolso ni paga MIND por algo que ya tenía a cambio de su divina.
            att.skillTree().setOwned(three, 1);
            att.skillTree().setMindWaived(three, true);
        }
        return refund;
    }

    /** Lo que costaba cada escalón divino del Saiyan antes de la 0.8.0. */
    private static final int OLD_GOD = 110_000, OLD_BLUE = 160_000, OLD_EVOLUTION = 260_000;

    /**
     * v9 (0.8.0): UI, UE, Beast y Pleno pasan a pagarse en su nodo; quien ya las tenía las conserva sin pagar TP ni MIND. La divina
     * del Arcosiano cuelga ahora de Black: quien ya la tenía recibe Golden y Black. El Legendario deja las divinas del Saiyan y
     * recupera su TP. Devuelve el TP reembolsado.
     */
    public static int migrateDivineLayer(PlayerStatsAttachment att) {
        PlayerSkills sk = att.skills();
        if (att.hasBeastFury()) keep(att, FormIds.BEAST);
        if (sk.level(SkillEffects.ULTRA_EGO) >= OverlayMetersSystem.UE_FORM_LEVEL) keep(att, FormIds.ULTRA_EGO);
        for (ResourceLocation ui : new ResourceLocation[]{FormIds.ULTRA_INSTINCT_SIGN, FormIds.ULTRA_INSTINCT}) {
            if (sk.level(SkillEffects.ULTRA_INSTINCT) >= EndgamePaths.requiredUiLevel(ui)) keep(att, ui);
        }
        // El esquive sale ahora del Dominio y no del nivel: quien ya había subido la doctrina no empieza esquivando como un novato.
        int ui = sk.level(SkillEffects.ULTRA_INSTINCT);
        if (ui > 1) att.flags().setUiDominion(Math.min(50.0, (ui - 1) * 6.0));
        if (att.skillTree().owns(FormIds.SSJ_GREEN_MAX)) keep(att, FormIds.SSJ_GREEN_MAX);
        if (att.getRace() == Race.ARCOSIAN && att.skillTree().owns(FormIds.OLD_ARCOSIAN_GOD)) {
            for (ResourceLocation f : new ResourceLocation[]{FormIds.GOLDEN_FORM, FormIds.BLACK_FORM}) {
                if (!att.skillTree().owns(f)) keep(att, f);
            }
        }
        return dropLegendaryDivine(att, OLD_GOD, OLD_BLUE, OLD_EVOLUTION);
    }

    /** MIND que ocupaban antes de la v10: Golden, Black, Dorado Divino y Negro Divino. */
    private static final int[] OLD_ARCOSIAN_MIND = {22, 28, 32, 40};

    /**
     * v10 (0.8.0): Dorado Divino y Negro Divino se funden en Golden y Black, que valen lo que valían ellas. Quien tuviera cualquiera
     * de las cuatro conserva Golden y Black según lo que ya poseía, sin cobrar TP. Los nodos nuevos ocupan más MIND: quien tenía las
     * cuatro ocupa lo mismo que antes, y a los demás se les exime de Golden (y de Black si aún no basta) para que nadie ocupe más.
     * La maestría la funde {@code PlayerFormAttachment.load}.
     */
    public static void migrateArcosianPeaks(PlayerStatsAttachment att) {
        var tree = att.skillTree();
        ResourceLocation[] old = {FormIds.GOLDEN_FORM, FormIds.BLACK_FORM, FormIds.OLD_ARCOSIAN_GOD, FormIds.OLD_ARCOSIAN_GOD_EVOLUTION};
        int paid = 0;
        for (int i = 0; i < old.length; i++) if (tree.owns(old[i]) && !tree.isMindWaived(old[i])) paid += OLD_ARCOSIAN_MIND[i];
        boolean black = tree.owns(FormIds.BLACK_FORM) || tree.owns(FormIds.OLD_ARCOSIAN_GOD) || tree.owns(FormIds.OLD_ARCOSIAN_GOD_EVOLUTION);
        for (int i = 2; i < old.length; i++) {
            tree.setOwned(old[i], 0);
            tree.setMindWaived(old[i], false);
        }
        if (!black && !tree.owns(FormIds.GOLDEN_FORM)) return;
        tree.setOwned(FormIds.GOLDEN_FORM, 1);
        if (black) tree.setOwned(FormIds.BLACK_FORM, 1);
        int golden = OLD_ARCOSIAN_MIND[0] + OLD_ARCOSIAN_MIND[2], both = golden + OLD_ARCOSIAN_MIND[1] + OLD_ARCOSIAN_MIND[3];
        if (paid < (black ? both : golden)) tree.setMindWaived(FormIds.GOLDEN_FORM, true);
        if (black && paid < both - golden) tree.setMindWaived(FormIds.BLACK_FORM, true);
    }

    private static void keep(PlayerStatsAttachment att, ResourceLocation form) {
        att.skillTree().setOwned(form, 1);
        att.skillTree().setMindWaived(form, true);
    }

    /** Al volverse Legendario con divinas ya compradas (deseo): se retiran y se devuelve lo que cuestan hoy. */
    public static int dropLegendaryDivine(PlayerStatsAttachment att) {
        return dropLegendaryDivine(att, price(FormIds.SSJ_GOD), price(FormIds.SSJ_BLUE), price(FormIds.SSJ_BLUE_EVOLUTION));
    }

    private static int price(ResourceLocation form) {
        FormDef d = FormDef.get(form);
        return d == null ? 0 : d.tpCost();
    }

    private static int dropLegendaryDivine(PlayerStatsAttachment att, int god, int blue, int evolution) {
        if (!FormAccess.isLegendarySaiyan(att)) return 0;
        int refund = dropStep(att, god, FormIds.SSJ_GOD)
                + dropStep(att, blue, FormIds.SSJ_BLUE, FormIds.SSJ_ROSE)
                + dropStep(att, evolution, FormIds.SSJ_BLUE_EVOLUTION, FormIds.SSJ_ROSE_EVOLUTION);
        if (refund > 0) att.addTP(refund);
        return refund;
    }

    /** Quita un peldaño (las hermanas Blue y Rosé son uno solo) y dice cuánto se devuelve: nada si fue regalado. */
    private static int dropStep(PlayerStatsAttachment att, int cost, ResourceLocation... siblings) {
        boolean paid = false;
        for (ResourceLocation f : siblings) {
            if (!att.skillTree().owns(f)) continue;
            paid |= !att.skillTree().isMindWaived(f);
            att.skillTree().setOwned(f, 0);
        }
        return paid ? cost : 0;
    }

    /**
     * Migración de un guardado de versión anterior (la llama PlayerStatsAttachment.load).
     * v1 → v2 (F5, 2026-10-21): god_ki pasa a nivel máximo 1 y cada forma divina a nodo propio.
     *  - god_ki nivel N (N = profundidad divina comprada) → god_ki 1 + nodos propios de las formas
     *    divinas de profundidad ≤ N (las dos hermanas, Blue y Rosé, para no depender de isDivine).
     *    Un Arcosiano con el nivel placeholder recibe así Arcosian GOD: lo había pagado al precio
     *    del SSJ God.
     *  - Quien tenga UI o UE (o sea una divinidad con cargo) recibe god_ki (§2, «Migración»): desde
     *    F5 las doctrinas lo exigen y no se le quita a nadie lo que ya usaba.
     */
    public static void migrate(PlayerStatsAttachment att) {
        PlayerSkills sk = att.skills();
        int version = att.skillTree().version();
        if (version < 2 && att.isRaceChosen() && att.getRace() != null) {
            Race race = att.getRace();
            int godKi = sk.level(DivineForms.SKILL);
            if (godKi > 0) {
                for (FormDef d : FormDef.all()) {
                    if (!d.divineTier() || d.endgamePath() || !d.allows(race)) continue;
                    int depth = DivineForms.depthOf(race, d.id());
                    if (depth > 0 && depth <= godKi) att.skillTree().setOwned(d.id(), 1);
                }
            }
            boolean doctrine = sk.level(SkillEffects.ULTRA_INSTINCT) > 0 || sk.level(SkillEffects.ULTRA_EGO) > 0;
            if (godKi > 1 || ((doctrine || att.isDivine()) && godKi <= 0)) {
                sk.setLevel(DivineForms.SKILL, 1);
            }
        }
        // v2 → v3 (2026-10-21): el Gigante Namekiano deja de ser el primer peldaño de la cadena de
        // formas y pasa a ser un interruptor (skill namek_giant). Quien tenía super_forms >= 3 (Base,
        // Gigante, ...) conserva el Gigante como skill y baja un nivel: Naranja pasa a ser el nivel 2.
        if (version < 3 && att.isRaceChosen() && att.getRace() == Race.NAMEKIAN) {
            int lvl = sk.level(LEGACY_SUPER_FORMS);
            if (lvl >= 2) {
                sk.setLevel(SkillEffects.NAMEK_GIANT, 1);
                sk.setLevel(LEGACY_SUPER_FORMS, lvl - 1);
            }
        }
        // v3 → v4 (0.7.0): el Súper Namekiano pasa a ser el primer peldaño de la cadena y Naranja el segundo. Quien ya tenía
        // Naranja (super_forms >= 2) la CONSERVA y recibe el Súper Namekiano: sube un nivel. Si un nivel estaba exento de MIND
        // (deseo de potencial), la exención se corre con él para no dejar la MIND libre en negativo.
        if (version < 4 && att.isRaceChosen() && att.getRace() == Race.NAMEKIAN) {
            int lvl = sk.level(LEGACY_SUPER_FORMS);
            if (lvl >= 2) {
                int waived = sk.mindWaivedUpTo(LEGACY_SUPER_FORMS);
                if (waived >= 2) sk.grantWaived(LEGACY_SUPER_FORMS, waived + 1);
                sk.setLevel(LEGACY_SUPER_FORMS, lvl + 1);
            }
        }
        // v4 → v5 (0.7.0): la skill super_forms desaparece; cada peldaño de la cadena mortal pasa a ser un nodo PROPIO (id = id de la
        // forma). SIN reembolso ni pérdida: el nivel N concede los N−1 primeros nodos de la cadena de su raza (el nivel 1 era la
        // Base). La exención de MIND (despertares, deseos) se traslada nodo a nodo: exento hasta el nivel W = exentos los W−1 primeros.
        if (version < 5) {
            int lvl = sk.level(LEGACY_SUPER_FORMS);
            if (att.isRaceChosen() && att.getRace() != null && lvl >= 2) {
                var chain = FormAccess.purchasableChain(att.getRace());
                // Cadena vacía = el datapack de formas aún no estaba cargado: no se sella la versión y se reintenta en la
                // próxima carga, antes que borrar la skill y perder lo comprado.
                if (chain.isEmpty()) {
                    refresh(att);
                    return;
                }
                FormAccess.grantChain(att, lvl - 1, false);
                int waived = sk.mindWaivedUpTo(LEGACY_SUPER_FORMS);
                for (int i = 0; i < waived - 1 && i < chain.size(); i++) att.skillTree().setMindWaived(chain.get(i), true);
            }
            sk.revoke(LEGACY_SUPER_FORMS);
        }
        // v5 → v6 (0.7.2): la Luna Falsa pasa de enseñarla Tori-Bot a ser un nodo del árbol. Quien ya la sabía la conserva.
        if (version < 6 && att.isRaceChosen() && att.getRace() == Race.SAIYAN
                && att.techniques().isUnlocked(com.hmc.zenkai.feature.technique.PhysicalTechnique.FALSE_MOON)) {
            att.skillTree().setOwned(NODE_FALSE_MOON, 1);
        }
        // v6 → v7 (0.8.0): el Humano pasa a Disciplina I-III (×3, ×6, ×12). Flujo desaparece. Voluntad Inquebrantable (grado III) baja de
        // 110.000 a 65.000 TP y de ×20 a ×12: quien la pagó recupera la diferencia. La forma divina cuelga ahora del grado III, así que
        // quien ya tenía a Humano Trascendente recibe el III (sin cobrar MIND) para no perderla.
        if (version < 7 && att.isRaceChosen() && att.getRace() == Race.HUMAN) migrateDiscipline(att);
        // v8 (fase 4 de razas): desaparecen las formas Legendarias del Humano, el Namekiano y el Arcosiano (la del Saiyan y la del Majin siguen).
        if (version < 8) {
            dropRetiredLegendaries(att);
            if (att.isRaceChosen() && att.getRace() == Race.MAJIN) migrateMajin(att);
        }
        if (version < 9 && att.isRaceChosen() && att.getRace() != null) migrateDivineLayer(att);
        if (version < 10 && att.isRaceChosen() && att.getRace() == Race.ARCOSIAN) migrateArcosianPeaks(att);
        refresh(att);
        att.skillTree().setVersion(com.hmc.zenkai.feature.player.PlayerSkillTree.VERSION);
    }
}
