package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.KaiokenSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.SkillTree;
import com.hmc.zenkai.feature.skilltree.SkillTreeMigration;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Humano «Disciplina» (Parte 1 de razas, fase 2): grados ×3/×6/×12, sin cuerpo nuevo, menos fatiga de Kaioken y migración de partidas. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HumanDisciplineGameTests {
    private HumanDisciplineGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "humanDiscipline")
    public static void gradesAreX3X6X12WithNoBodyChange(GameTestHelper helper) {
        double[] expected = {2.0, 5.0, 11.0};   // factor = 1 + %, dominada
        ResourceLocation[] ids = {FormIds.HUMAN_DISCIPLINE_1, FormIds.HUMAN_DISCIPLINE_2, FormIds.HUMAN_INDOMITABLE};
        int[] costs = {5000, 20000, 65000};
        for (int i = 0; i < 3; i++) {
            FormDef d = FormDef.get(ids[i]);
            helper.assertTrue(d != null, ids[i] + " no existe");
            helper.assertTrue(Math.abs(d.statPercent(Race.HUMAN, 100f) - expected[i]) < 1e-6, "Grado " + (i + 1) + ": % dominada " + d.statPercent(Race.HUMAN, 100f));
            helper.assertTrue(d.tpCost() == costs[i], "Grado " + (i + 1) + ": coste " + d.tpCost());
            helper.assertTrue(!d.tintsHair() && d.scale() == 1.0, "Grado " + (i + 1) + " no cambia el cuerpo (pelo ni tamaño)");
            helper.assertTrue(FormIds.disciplineGrade(ids[i]) == i + 1, "disciplineGrade");
        }
        helper.assertTrue(FormDef.get(ResourceLocation.fromNamespaceAndPath("zenkai", "human_flow")) == null, "Flujo debe haber desaparecido");
        FormDef god = FormDef.get(FormIds.HUMAN_GOD);
        helper.assertTrue(god != null && FormIds.HUMAN_INDOMITABLE.equals(god.parent()), "La forma divina cuelga del grado III");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "humanDiscipline")
    public static void higherGradeShortensKaiokenFatigue(GameTestHelper helper) {
        // Sin jugadores de mentira: dejarlos en el nivel alteraba otras pruebas del mismo lote (el coletazo del pez de Namek).
        PlayerFormAttachment fm = new PlayerFormAttachment();
        long base = KaiokenSystem.strainTicks(fm, KaiokenTier.values()[1]);
        helper.assertTrue(base > 0, "Base: la fatiga debe existir");
        fm.setFormId(FormIds.HUMAN_DISCIPLINE_1);
        long g1 = KaiokenSystem.strainTicks(fm, KaiokenTier.values()[1]);
        fm.setFormId(FormIds.HUMAN_INDOMITABLE);
        long g3 = KaiokenSystem.strainTicks(fm, KaiokenTier.values()[1]);
        helper.assertTrue(g1 < base && g3 < g1, "Fatiga: base=" + base + " I=" + g1 + " III=" + g3);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "humanDiscipline")
    public static void migrationRefundsOldWillAndKeepsDivine(GameTestHelper helper) {
        // Compró Voluntad al precio viejo (110.000) → recupera la diferencia con el grado III (65.000).
        PlayerStatsAttachment pa = new PlayerStatsAttachment();
        pa.setRace(Race.HUMAN);
        SkillTree.grantNode(pa, FormIds.HUMAN_INDOMITABLE, false);
        int before = pa.getTP();
        int refund = SkillTreeMigration.migrateDiscipline(pa);
        helper.assertTrue(refund == 45_000 && pa.getTP() == before + 45_000, "Reembolso 45.000 y es " + refund);

        // Regalada (despertar): sin reembolso.
        SkillTree.grantNode(pa, FormIds.HUMAN_INDOMITABLE, true);
        int before2 = pa.getTP();
        helper.assertTrue(SkillTreeMigration.migrateDiscipline(pa) == 0 && pa.getTP() == before2, "Lo regalado no se reembolsa");

        // Tenía la divina sin el grado III: lo recibe exento de MIND.
        PlayerStatsAttachment pb = new PlayerStatsAttachment();
        pb.setRace(Race.HUMAN);
        pb.skillTree().setOwned(FormIds.HUMAN_GOD, 1);
        SkillTreeMigration.migrateDiscipline(pb);
        helper.assertTrue(pb.skillTree().owns(FormIds.HUMAN_INDOMITABLE) && pb.skillTree().isMindWaived(FormIds.HUMAN_INDOMITABLE),
                "Quien tenía la divina recibe el grado III sin MIND");
        helper.succeed();
    }
}
