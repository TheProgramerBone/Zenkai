package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.forms.DivineLayer;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.mastery.MasteryEffects;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.DivineForms;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.feature.skilltree.FormGlimpse;
import com.hmc.zenkai.feature.skilltree.GodKi;
import com.hmc.zenkai.feature.skilltree.SkillTree;
import com.hmc.zenkai.feature.skilltree.SkillTreeBuyPacket;
import com.hmc.zenkai.feature.skilltree.SkillTreeMigration;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Lo divino y las cimas universales de la 0.8.0: techo común de ×24, precios de verdad, el sitio del Kaioken, a dónde se cae
 * sin ki, el camino propio del Legendario y la migración v9.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DivineLayerGameTests {
    private DivineLayerGameTests() {}

    private static ResourceLocation id(String p) { return ResourceLocation.fromNamespaceAndPath("zenkai", p); }

    private static ServerPlayer player(GameTestHelper helper, Race race) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(race);
        att.setLegendary(false);
        att.setAlignment(50);
        att.skillTree().clear();
        att.setAttribute(ZenkaiAttributes.MIND, 2000);
        FormAccess.grantChain(att, Integer.MAX_VALUE, false);
        if (race == Race.MAJIN) att.skills().setLevel(com.hmc.zenkai.feature.race.MajinSatiety.SKILL, 3);
        return sp;
    }

    private static PlayerFormAttachment forms(ServerPlayer sp) { return sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()); }

    private static double sum(ServerPlayer sp, MasteryEffects.Source s) {
        return MasteryEffects.formBonuses(sp).stream().filter(b -> b.source() == s).mapToDouble(MasteryEffects.StatBonus::value).sum();
    }

    private static boolean buy(ServerPlayer sp, ResourceLocation form) {
        ZenkaiGameTestHelpers.invokeHandler(() -> SkillTreeBuyPacket.handle(new SkillTreeBuyPacket(form), ZenkaiGameTestHelpers.fakeCtx(sp)));
        return PlayerStatsAttachment.get(sp).skillTree().owns(form);
    }

    /** Las razas con divinas acaban en ×24 dominado (el Majin, contando su Saciedad) y el escalón nuevo nunca empieza por debajo del anterior. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyRaceSharesTheSameCeiling(GameTestHelper helper) {
        for (Race race : Race.values()) {
            if (race == Race.ARCOSIAN) continue;   // sin divinas: su cima mortal se mira en arcosianPeaksMatchTheDivine
            double raw = race == Race.MAJIN ? 8.1 : 0.0, full = race == Race.MAJIN ? 11.0 : 0.0;
            double top = 0.0, prev = 0.0;
            int steps = 0;
            for (int depth = 1; depth <= DivineForms.maxLevel(race); depth++) {
                for (FormDef d : FormDef.all()) {
                    if (!"zenkai".equals(d.id().getNamespace()) || !d.divineTier() || !d.allows(race) || DivineForms.depthOf(race, d.id()) != depth) continue;
                    helper.assertTrue(DivineLayer.isLayered(d) && DivineLayer.stepOf(d.id()) == depth, d.id() + ": sin divine_layer o con otro escalón");
                    double from = 1 + raw + d.statPercent(race, 0), to = 1 + full + d.statPercentMastered(race);
                    helper.assertTrue(from >= prev - 0.05, d.id() + " sin dominar (" + from + ") rinde menos que el escalón anterior (" + prev + ")");
                    top = to;
                }
                prev = top;
                steps++;
            }
            helper.assertTrue(steps >= 2 && Math.abs(top - 24.0) < 0.1, race + ": techo ×" + top + " en " + steps + " escalones");
        }
        helper.succeed();
    }

    /** Sin ki la capa se apaga y queda la cima mortal; en el Majin, la Base con su Saciedad. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void withoutKiYouKeepYourMortalPeak(GameTestHelper helper) {
        Object[][] cases = {{Race.SAIYAN, "ssj_blue", "ssj3"}, {Race.HUMAN, "human_god", "human_indomitable_spirit"},
                {Race.NAMEKIAN, "namek_god_evolution", "namek_orange"}, {Race.MAJIN, "majin_god", "base"}};
        for (Object[] c : cases) {
            ServerPlayer sp = player(helper, (Race) c[0]);
            FormDef d = FormDef.get(id((String) c[1]));
            helper.assertTrue(DivineLayer.mortalForm(sp, d).equals(id((String) c[2])), c[1] + " cae a " + DivineLayer.mortalForm(sp, d));
        }
        ServerPlayer sp = player(helper, Race.SAIYAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        FormDef blue = FormDef.get(FormIds.SSJ_BLUE);
        att.addKi(att.getEnergyMax() * DivineLayer.RESERVE - att.getKiCurrent() - 1);
        helper.assertTrue(DivineLayer.exhausted(blue, att), "Con el ki en la reserva la capa debe apagarse");
        att.addKi(att.getEnergyMax());
        helper.assertTrue(!DivineLayer.exhausted(blue, att), "Con el ki lleno no se apaga");
        helper.succeed();
    }

    /** El Kaioken no convive con UI, UE ni Beast, y comparte hueco con el extra de la raza. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kaiokenSharesTheSlotWithTheRaceExtra(GameTestHelper helper) {
        ServerPlayer sp = player(helper, Race.ARCOSIAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        PlayerFormAttachment fm = forms(sp);
        att.skills().setLevel(com.hmc.zenkai.event.tick.ArcosianPowerSystem.SKILL, 4);
        att.skills().setLevel(SkillEffects.KI_CONTROL, 10);
        att.skills().setLevel("kaioken", 10);
        fm.setFormId(FormIds.BLACK_FORM);
        att.setPowerPercent(100, 100);
        att.setArcosianPp(com.hmc.zenkai.event.tick.ArcosianPowerSystem.ppMax(sp));
        double extra = sum(sp, MasteryEffects.Source.ARCOSIAN_PP);
        helper.assertTrue(Math.abs(extra - 2.0) < 0.01, "Con el tanque lleno los PP deben sumar 2 a Black y suman " + extra);

        fm.setKaioken(KaiokenTier.X2);
        helper.assertTrue(sum(sp, MasteryEffects.Source.KAIOKEN) == 0.0 && sum(sp, MasteryEffects.Source.ARCOSIAN_PP) == extra,
                "x2 suma menos que los PP: cuenta el extra");
        fm.setKaioken(KaiokenTier.X20);
        double kaio = sum(sp, MasteryEffects.Source.KAIOKEN);
        helper.assertTrue(kaio > extra && sum(sp, MasteryEffects.Source.ARCOSIAN_PP) == 0.0, "x20 sustituye a los PP: kaioken=" + kaio);
        helper.assertTrue(Math.abs(kaio - KaiokenTier.X20.bonus(sum(sp, MasteryEffects.Source.FORM))) < 1e-6, "El Kaioken amplificó los PP");
        helper.assertTrue(MasteryEffects.shareWithoutKaioken(sp) < 1.0, "Sin Kaioken el poder debe ser menor");

        att.setRace(Race.SAIYAN);
        for (ResourceLocation f : new ResourceLocation[]{FormIds.BEAST, FormIds.ULTRA_EGO, FormIds.ULTRA_INSTINCT}) {
            fm.setFormId(f);
            fm.setKaioken(KaiokenTier.OFF);
            fm.setKaiokenSwitch(true);
            helper.assertTrue(!fm.canAdvance(sp, Race.SAIYAN), f + ": la tecla ofrece Kaioken");
            helper.assertTrue(MasteryEffects.kaiokenBonus(sp, KaiokenTier.X20) == 0.0, f + ": el menú promete Kaioken");
        }
        helper.succeed();
    }

    /** UI y UE: el nivel de la doctrina abre la compra; la forma se paga en su nodo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void doctrineFormsAreBoughtInTheTree(GameTestHelper helper) {
        ServerPlayer sp = player(helper, Race.HUMAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        SkillTree.grant(sp, SkillTreeMigration.NODE_GOD_KI, 1, SkillTree.Via.MASTER_TRIAL);
        att.addTP(5_000_000);
        helper.assertTrue(!buy(sp, FormIds.ULTRA_EGO), "Sin la doctrina no se compra Ultra Ego");
        att.skills().setLevel(SkillEffects.ULTRA_EGO, OverlayMetersSystem.UE_FORM_LEVEL);
        att.skills().setLevel(SkillEffects.ULTRA_INSTINCT, 9);
        helper.assertTrue(!FormAccess.unlocked(sp, FormIds.ULTRA_EGO) && !FormAccess.unlocked(sp, FormIds.ULTRA_INSTINCT),
                "El nivel de la doctrina ya no regala la forma");
        int before = att.getTP();
        helper.assertTrue(buy(sp, FormIds.ULTRA_EGO) && FormAccess.usable(sp, FormIds.ULTRA_EGO), "Ultra Ego no se compró");
        helper.assertTrue(before - att.getTP() == FormDef.get(FormIds.ULTRA_EGO).tpCost(), "Se cobró " + (before - att.getTP()));
        helper.assertTrue(!buy(sp, FormIds.ULTRA_INSTINCT), "El Dominado exige la Señal");
        helper.assertTrue(buy(sp, FormIds.ULTRA_INSTINCT_SIGN) && buy(sp, FormIds.ULTRA_INSTINCT), "La Señal y el Dominado no se compraron");
        helper.assertTrue(FormAccess.usable(sp, FormIds.ULTRA_INSTINCT), "El Dominado comprado no se puede usar");
        helper.succeed();
    }

    /** Beast: la furia la presta y abre la compra con descuento; vencido el préstamo, sin pagar no la tienes. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void rageLendsBeastAndThenItIsPaid(GameTestHelper helper) {
        ServerPlayer sp = player(helper, Race.HUMAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setLevel(SkillEffects.POTENTIAL_UNLOCK, 1);
        att.refreshSkillTree();
        att.addTP(5_000_000);
        helper.assertTrue(!buy(sp, FormIds.BEAST), "Sin sentir la furia no se compra Beast");
        att.setBeastFury(true);
        helper.assertTrue(FormGlimpse.grant(sp, FormIds.BEAST, true), "La furia debe prestarla");
        helper.assertTrue(FormAccess.usable(sp, FormIds.BEAST), "Prestada, se puede usar");
        helper.assertTrue(!SkillTreeNodes.owned(sp, SkillTreeNodes.find(Race.HUMAN, FormIds.BEAST)), "Prestada no es poseída");
        att.flags().setGlimpse("", 0L);
        helper.assertTrue(!FormAccess.unlocked(sp, FormIds.BEAST), "Vencido el préstamo se pierde");
        int before = att.getTP();
        helper.assertTrue(buy(sp, FormIds.BEAST) && FormAccess.usable(sp, FormIds.BEAST), "Tras la furia se puede comprar");
        helper.assertTrue(before - att.getTP() == 72_000, "Beast con el descuento de la furia cuesta " + (before - att.getTP()));
        helper.succeed();
    }

    /** El Legendario no usa divinas, llega a God Ki por Pleno, y al volverse Legendario recupera lo pagado. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void legendaryHasItsOwnPath(GameTestHelper helper) {
        ServerPlayer sp = player(helper, Race.SAIYAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        SkillTree.grantNode(att, FormIds.SSJ_GOD, false);
        SkillTree.grantNode(att, FormIds.SSJ_BLUE, false);
        att.setLegendary(true);
        int tp = att.getTP();
        int refund = SkillTreeMigration.dropLegendaryDivine(att);
        int expected = FormDef.get(FormIds.SSJ_GOD).tpCost() + FormDef.get(FormIds.SSJ_BLUE).tpCost();
        helper.assertTrue(refund == expected && att.getTP() - tp == expected, "Devolvió " + refund + " de " + expected);
        helper.assertTrue(!att.skillTree().owns(FormIds.SSJ_GOD) && FormAccess.legendaryBlocked(sp, FormIds.SSJ_GOD), "Las divinas siguen ahí");
        helper.assertTrue(!GodKi.mortalChainReady(sp), "Con SSJ3 pero sin Pleno, el Legendario no opta a God Ki");

        SkillTree.grantNode(att, id("ikari"), true);
        SkillTree.grantNode(att, FormIds.SSJ_GREEN, true);
        forms(sp).addFormMasteryPoints(FormIds.SSJ_GREEN, 100f);
        att.addTP(5_000_000);
        helper.assertTrue(!buy(sp, FormIds.SSJ_GREEN_MAX), "Pleno sin furia no se compra");
        helper.assertTrue(FormGlimpse.grant(sp, FormIds.SSJ_GREEN_MAX, true) && FormAccess.usable(sp, FormIds.SSJ_GREEN_MAX), "La furia presta Pleno");
        forms(sp).addFormMasteryPoints(FormIds.SSJ_GREEN_MAX, 5f);
        att.flags().setGlimpse("", 0L);
        helper.assertTrue(!FormAccess.unlocked(sp, FormIds.SSJ_GREEN_MAX), "Llevarla prestada (con maestría) no la regala");
        int before = att.getTP();
        helper.assertTrue(buy(sp, FormIds.SSJ_GREEN_MAX), "Pleno no se compró tras la furia");
        helper.assertTrue(before - att.getTP() == 90_000, "Pleno cuesta " + (before - att.getTP()));
        helper.assertTrue(GodKi.mortalChainReady(sp), "Con Pleno sí opta a God Ki");
        ZenkaiGameTestHelpers.invokeHandler(() -> GodKi.debugCompleteRitual(sp));
        helper.assertTrue(SkillTree.hasGodKi(sp) && !att.skillTree().owns(FormIds.SSJ_GOD), "El ritual le da God Ki y ninguna forma");
        helper.succeed();
    }

    /** El tanque se llena en el mismo tiempo sea cual sea su tamaño, y los pequeños no cargan más despacio que antes. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void powerPointsRefillByPercent(GameTestHelper helper) {
        for (double tank : new double[]{250, 500, 1000, 1500}) {
            double base = tank / com.hmc.zenkai.event.tick.ArcosianPowerSystem.chargePerSecond(FormIds.BASE, tank);
            double third = tank / com.hmc.zenkai.event.tick.ArcosianPowerSystem.chargePerSecond(FormIds.THIRD_FORM, tank);
            helper.assertTrue(Math.abs(base - 45) < 0.01 && Math.abs(third - 90) < 0.01, tank + " PP: " + base + " s y " + third + " s");
        }
        helper.assertTrue(com.hmc.zenkai.event.tick.ArcosianPowerSystem.chargePerSecond(FormIds.BASE, 100) == 4.0, "Un tanque de 100 no debe cargar menos de 4/s");
        helper.assertTrue(com.hmc.zenkai.event.tick.ArcosianPowerSystem.chargePerSecond(FormIds.FINAL_FORM, 1500) == 0.0, "La Final no carga");
        helper.succeed();
    }

    /** Sin ki, Golden y Black caen a la Forma Final; un Saiyan, a Base. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void arcosianOutOfKiReturnsToFinalForm(GameTestHelper helper) {
        ResourceLocation[][] cases = {{FormIds.GOLDEN_FORM, FormIds.FINAL_FORM}, {FormIds.BLACK_FORM, FormIds.FINAL_FORM}, {FormIds.SSJ2, FormIds.BASE}};
        for (ResourceLocation[] c : cases) {
            ServerPlayer sp = player(helper, FormIds.SSJ2.equals(c[0]) ? Race.SAIYAN : Race.ARCOSIAN);
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            PlayerFormAttachment fm = forms(sp);
            fm.setFormId(c[0]);
            att.addKi(-att.getKiCurrent() + 1);
            var ctx = new com.hmc.zenkai.event.tick.TickCtx(sp, att, fm, com.hmc.zenkai.feature.player.PlayerVisualAttachment.get(sp));
            for (int i = 0; i < 40 && c[0].equals(fm.getFormId()); i++) com.hmc.zenkai.event.tick.FormSystem.tick(ctx);
            helper.assertTrue(c[1].equals(fm.getFormId()), c[0] + " sin ki acaba en " + fm.getFormId());
        }
        helper.succeed();
    }

    /** Golden empata con Blue y Black con la cima, sin God Ki; el pico de los PP baja con el tanque y la 5ª Black no los gasta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void arcosianPeaksMatchTheDivine(GameTestHelper helper) {
        FormDef golden = FormDef.get(FormIds.GOLDEN_FORM), black = FormDef.get(FormIds.BLACK_FORM);
        helper.assertTrue(golden.statPercentMastered(Race.ARCOSIAN) == FormDef.get(FormIds.SSJ_BLUE).statPercentMastered(Race.SAIYAN), "Golden no empata con Blue");
        helper.assertTrue(black.statPercentMastered(Race.ARCOSIAN) == FormDef.get(FormIds.SSJ_BLUE_EVOLUTION).statPercentMastered(Race.SAIYAN), "Black no empata con Evolution");
        helper.assertTrue(golden.statPercent(Race.ARCOSIAN, 0) < 7.5 && black.statPercent(Race.ARCOSIAN, 0) >= golden.statPercentMastered(Race.ARCOSIAN), "Escalones sin dominar");
        helper.assertTrue(SkillTreeNodes.find(Race.ARCOSIAN, SkillTreeMigration.NODE_GOD_KI).parent().equals(FormIds.GOLDEN_FORM), "God Ki no cuelga de Golden");
        helper.assertTrue(FormDef.get(FormIds.OLD_ARCOSIAN_GOD) == null && DivineForms.maxLevel(Race.ARCOSIAN) == 0, "Siguen las divinas");

        ServerPlayer sp = player(helper, Race.ARCOSIAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setLevel(com.hmc.zenkai.event.tick.ArcosianPowerSystem.SKILL, 4);
        att.skills().setLevel(SkillEffects.KI_CONTROL, 10);
        att.setPowerPercent(100, 100);
        double tank = com.hmc.zenkai.event.tick.ArcosianPowerSystem.ppMax(sp);
        helper.assertTrue(tank == 1500.0, "Golden agranda el tanque: " + tank);
        double[][] cases = {{1.0, 2.0, 1.0}, {0.5, 1.0, 1.0}, {0.0, 0.0, 0.0}};   // tanque, bono de Black, bono de la 5ª Black
        for (double[] c : cases) {
            att.setArcosianPp(tank * c[0]);
            forms(sp).setFormId(FormIds.BLACK_FORM);
            double b = com.hmc.zenkai.event.tick.ArcosianPowerSystem.statBonus(sp);
            forms(sp).setFormId(FormIds.BLACK_FIFTH_FORM);
            double f = com.hmc.zenkai.event.tick.ArcosianPowerSystem.statBonus(sp);
            helper.assertTrue(Math.abs(b - c[1]) < 1e-6 && Math.abs(f - c[2]) < 1e-6, "Tanque al " + c[0] + ": Black +" + b + ", 5ª Black +" + f);
        }
        forms(sp).setFormId(FormIds.BLACK_FORM);
        helper.assertTrue(!DivineLayer.radiates(sp), "Black sin God Ki es ki mortal");
        att.setAlignment(0);
        att.setAlignment(50);
        ZenkaiGameTestHelpers.invokeHandler(() -> GodKi.debugCompleteRitual(sp));
        helper.assertTrue(SkillTree.hasGodKi(sp) && FormIds.BLACK_FORM.equals(forms(sp).getFormId()), "El ritual le da God Ki sin cambiarle la forma");
        helper.assertTrue(DivineLayer.radiates(sp), "Con God Ki, Black irradia ki divino");
        helper.succeed();
    }

    /** v10: lo que se tenía antes de fundir las divinas -> Golden, Black, TP intacto y nunca menos MIND libre. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void arcosianDivinesMergeIntoGoldenAndBlack(GameTestHelper helper) {
        String[] steps = {"golden_form", "black_form", "arcosian_god", "arcosian_god_evolution"};
        int[] oldMind = {22, 28, 32, 40};
        for (int owned = 0; owned <= 4; owned++) {
            ServerPlayer sp = player(helper, Race.ARCOSIAN);
            PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
            att.skillTree().clear();
            att.skillTree().setVersion(9);
            int base = att.mindFree(), spent = 0;
            for (int i = 0; i < owned; i++) {
                SkillTree.grantNode(att, id(steps[i]), false);
                spent += oldMind[i];
            }
            int tp = att.getTP();
            SkillTreeMigration.migrate(att);
            helper.assertTrue(att.skillTree().owns(FormIds.GOLDEN_FORM) == owned >= 1 && att.skillTree().owns(FormIds.BLACK_FORM) == owned >= 2, "Con " + owned + " formas, mal repartidas");
            helper.assertTrue(!att.skillTree().owns(FormIds.OLD_ARCOSIAN_GOD) && !att.skillTree().owns(FormIds.OLD_ARCOSIAN_GOD_EVOLUTION), "Quedan nodos retirados");
            helper.assertTrue(att.getTP() == tp && att.mindFree() >= base - spent, "Con " + owned + " formas: TP " + (att.getTP() - tp) + ", MIND libre " + att.mindFree() + " y tenía " + (base - spent));
        }
        PlayerFormAttachment fm = forms(player(helper, Race.ARCOSIAN));
        fm.addFormMasteryPoints(FormIds.GOLDEN_FORM, 40f);
        net.minecraft.nbt.CompoundTag tag = fm.save();
        tag.putString("formId", "zenkai:arcosian_god_evolution");
        tag.putString("selectedForm", "zenkai:arcosian_god");
        tag.getCompound("formMastery").putFloat("zenkai:arcosian_god", 90f);
        tag.getCompound("formMastery").putFloat("zenkai:arcosian_god_evolution", 30f);
        fm.load(tag);
        helper.assertTrue(fm.getFormMastery(FormIds.GOLDEN_FORM) == 90 && fm.getFormMastery(FormIds.BLACK_FORM) == 30, "Maestría: Golden " + fm.getFormMastery(FormIds.GOLDEN_FORM) + ", Black " + fm.getFormMastery(FormIds.BLACK_FORM));
        helper.assertTrue(FormIds.BLACK_FORM.equals(fm.getFormId()) && FormIds.GOLDEN_FORM.equals(fm.getSelectedForm()), "Forma puesta y elegida");
        helper.succeed();
    }

    /** v9: quien ya tenía una cima la conserva sin pagar TP ni MIND; Golden y Black para quien ya era dios. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void migrationKeepsWhatYouHad(GameTestHelper helper) {
        ServerPlayer sp = player(helper, Race.ARCOSIAN);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skillTree().clear();
        att.skillTree().setVersion(8);
        for (String f : new String[]{"second_form", "third_form", "final_form", "arcosian_god"}) SkillTree.grantNode(att, id(f), false);
        att.skills().setLevel(DivineForms.SKILL, 1);
        att.skills().setLevel(SkillEffects.ULTRA_EGO, 5);
        att.skills().setLevel(SkillEffects.ULTRA_INSTINCT, 5);
        att.skills().setLevel(SkillEffects.POTENTIAL_UNLOCK, 1);
        att.setBeastFury(true);
        int tp = att.getTP(), mind = att.mindFree();
        SkillTreeMigration.migrate(att);
        for (ResourceLocation f : new ResourceLocation[]{FormIds.GOLDEN_FORM, FormIds.BLACK_FORM, FormIds.BEAST,
                FormIds.ULTRA_EGO, FormIds.ULTRA_INSTINCT_SIGN}) {
            helper.assertTrue(FormAccess.usable(sp, f), "Perdió " + f);
        }
        helper.assertTrue(!att.skillTree().owns(FormIds.ULTRA_INSTINCT), "El Dominado no lo tenía: no se regala");
        helper.assertTrue(att.getTP() == tp && att.mindFree() >= mind, "La migración cobró algo: TP " + (att.getTP() - tp) + " MIND " + (att.mindFree() - mind));

        ServerPlayer leg = player(helper, Race.SAIYAN);
        PlayerStatsAttachment la = PlayerStatsAttachment.get(leg);
        la.setLegendary(true);
        la.skillTree().setVersion(8);
        SkillTree.grantNode(la, FormIds.SSJ_GOD, false);
        SkillTree.grantNode(la, FormIds.SSJ_BLUE, false);
        SkillTree.grantNode(la, FormIds.SSJ_ROSE, false);
        int lt = la.getTP();
        SkillTreeMigration.migrate(la);
        helper.assertTrue(la.getTP() - lt == 270_000, "Al Legendario se le devuelven 110.000 + 160.000 y fueron " + (la.getTP() - lt));
        helper.succeed();
    }

    /** El Potencial Desatado del Majin sale de su grado de Saciedad y con él puesto la Saciedad no suma aparte. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void majinMysticComesFromSatiety(GameTestHelper helper) {
        ServerPlayer sp = player(helper, Race.MAJIN);
        helper.assertTrue(Math.abs(com.hmc.zenkai.feature.forms.PotentialUnlock.referenceCeiling(sp) * 1.10 - 12.1) < 1e-6,
                "Con Saciedad III, x13,1 dominado: " + com.hmc.zenkai.feature.forms.PotentialUnlock.referenceCeiling(sp));
        sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(com.hmc.zenkai.feature.forms.FormIds.POTENTIAL_UNLOCK);
        helper.assertTrue(com.hmc.zenkai.feature.race.MajinSatiety.bonus(sp) == 0.0, "Con el Potencial Desatado la Saciedad no suma");
        helper.succeed();
    }
}
