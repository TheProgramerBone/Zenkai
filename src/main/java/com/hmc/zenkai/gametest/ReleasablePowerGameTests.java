package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.forms.DivineLayer;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinSatiety;
import com.hmc.zenkai.feature.skills.DivineForms;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.feature.skilltree.GodKi;
import com.hmc.zenkai.feature.training.MasterSparring;
import com.hmc.zenkai.feature.training.ShadowTrainingManager;
import com.hmc.zenkai.feature.training.ShadowWaves;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Los rivales de entrenamiento se miden contra lo que el jugador puede LIBERAR (techo de Ki Control), no contra su 100 %; y lo que
 * rodea al ki divino en uso: quién lo irradia, cuánto ki pide y qué necesita el Majin para la audiencia.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ReleasablePowerGameTests {
    private ReleasablePowerGameTests() {}

    private static ServerPlayer fighter(GameTestHelper helper, Race race, int kiControl) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setNoGravity(true);
        sp.setPos(helper.absoluteVec(new Vec3(1.5, 30, 1.5)));
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(race);
        for (var a : ZenkaiAttributes.values()) att.setAttribute(a, 1000);
        att.skills().setLevel(SkillEffects.KI_CONTROL, kiControl);
        att.setBody(att.getBodyMax());
        return sp;
    }

    private static PlayerFormAttachment forms(ServerPlayer sp) { return sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()); }

    private static ShadowCloneEntity shadow(GameTestHelper helper, ServerPlayer sp) {
        ShadowCloneEntity[] out = new ShadowCloneEntity[1];
        ZenkaiGameTestHelpers.invokeHandler(() -> out[0] = ShadowTrainingManager.start(sp, 1f, FormIds.BASE));
        helper.assertTrue(out[0] != null, "La Sombra no apareció");
        return out[0];
    }

    private static double personal(GameTestHelper helper, int kiControl) {
        ShadowCloneEntity s = shadow(helper, fighter(helper, Race.HUMAN, kiControl));
        double pl = ZenkaiStats.of(s).getPowerLevel();
        s.discard();
        return pl;
    }

    private static double wave(GameTestHelper helper, int kiControl) {
        ServerPlayer sp = fighter(helper, Race.HUMAN, kiControl);
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.begin(sp, ShadowWaves.Level.HARD, sp.position(), -1));
        for (int i = 0; i < 120; i++) ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.tick(sp));
        var found = helper.getLevel().getEntitiesOfClass(ShadowCloneEntity.class, AABB.ofSize(sp.position(), 96, 96, 96), s -> s.getTarget() == sp);
        helper.assertTrue(!found.isEmpty(), "La oleada no apareció");
        double pl = ZenkaiStats.of(found.get(0)).getPowerLevel();
        ZenkaiGameTestHelpers.invokeHandler(() -> ShadowWaves.finish(sp, ShadowWaves.Outcome.LEFT));
        return pl;
    }

    private static double sparring(GameTestHelper helper, int kiControl) {
        ServerPlayer sp = fighter(helper, Race.HUMAN, kiControl);
        PlayerStatsAttachment.get(sp).setGodKiAudience(true);
        var bills = ModEntities.BILLS.get().create(helper.getLevel());
        bills.setNoGravity(true);
        bills.setPos(sp.position().add(1, 0, 0));
        helper.getLevel().addFreshEntity(bills);
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.start(sp, bills));
        var rival = MasterSparring.rival(sp);
        helper.assertTrue(rival != null, "El sparring no empezó");
        double pl = ZenkaiStats.of(rival).getPowerLevel();
        ZenkaiGameTestHelpers.invokeHandler(() -> MasterSparring.finish(sp, MasterSparring.Outcome.LEFT));
        bills.discard();
        return pl;
    }

    /** Con un techo del 60 % los tres rivales bajan lo mismo que tu fuerza liberable (la vida no baja, así que no es un 0,6 exacto). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void rivalsMatchWhatYouCanRelease(GameTestHelper helper) {
        double[] ratio = {personal(helper, 2) / personal(helper, 10), wave(helper, 2) / wave(helper, 10), sparring(helper, 2) / sparring(helper, 10)};
        double expected = BossFight.currentStrength(fighter(helper, Race.HUMAN, 2)) / BossFight.currentStrength(fighter(helper, Race.HUMAN, 10));
        helper.assertTrue(expected < 0.8, "El techo debe notarse: " + expected);
        String[] who = {"Sombra", "Oleada", "Sparring"};
        for (int i = 0; i < 3; i++) helper.assertTrue(Math.abs(ratio[i] - expected) < 0.03, who[i] + ": sale al " + ratio[i] + " en vez de al " + expected);
        helper.succeed();
    }

    /** Pelea a lo liberable, pero su TP se paga como al 100 %. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void shadowPaysFullPower(GameTestHelper helper) {
        ShadowCloneEntity low = shadow(helper, fighter(helper, Race.HUMAN, 2)), high = shadow(helper, fighter(helper, Race.HUMAN, 10));
        double a = ZenkaiStats.of(low).getPowerLevel() * low.trainingPay(), b = ZenkaiStats.of(high).getPowerLevel() * high.trainingPay();
        low.discard();
        high.discard();
        helper.assertTrue(Math.abs(a / b - 1.0) < 0.03, "Paga " + a + " con techo del 60 % y " + b + " con el 100 %");
        helper.succeed();
    }

    /** La Sombra del Majin cuenta su Saciedad, y la audiencia de God Ki pide el grado III. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void majinNeedsAndMirrorsSatiety(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper, Race.MAJIN, 10);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setLevel(MajinSatiety.SKILL, 0);
        helper.assertTrue(!GodKi.mortalChainReady(sp), "Un Majin recién creado no opta a God Ki");
        ShadowCloneEntity plain = shadow(helper, sp);
        double before = ZenkaiStats.of(plain).getPowerLevel();
        plain.discard();
        att.skills().setLevel(MajinSatiety.SKILL, 2);
        helper.assertTrue(!GodKi.mortalChainReady(sp), "Con Saciedad II tampoco");
        att.skills().setLevel(MajinSatiety.SKILL, 3);
        helper.assertTrue(GodKi.mortalChainReady(sp), "Con Saciedad III sí");
        ServerPlayer full = fighter(helper, Race.MAJIN, 10);
        PlayerStatsAttachment.get(full).skills().setLevel(MajinSatiety.SKILL, 3);
        double bonus = MajinSatiety.bonusWith(full, FormIds.BASE);
        PlayerStatsAttachment.get(full).setStatMultiplier(1.0 + bonus);   // lo pone el tick del jugador, que aquí no corre
        ShadowCloneEntity fed = shadow(helper, full);
        double after = ZenkaiStats.of(fed).getPowerLevel();
        fed.discard();
        helper.assertTrue(bonus > 1.0 && Math.abs(after / BossFight.currentStrength(full) - 1.0) < 0.03, "Con +" + bonus + " la Sombra pasa de " + before + " a " + after);
        helper.succeed();
    }

    /** Tener God Ki no esconde a nadie: el ki divino se irradia solo con una forma divina puesta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void divineKiSleepsInBase(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper, Race.SAIYAN, 10);
        PlayerStatsAttachment.get(sp).skills().setLevel(DivineForms.SKILL, 1);
        helper.assertTrue(!DivineLayer.radiates(sp), "En Base duerme");
        forms(sp).setFormId(FormIds.SSJ1);
        helper.assertTrue(!DivineLayer.radiates(sp), "Una forma mortal no lo enciende");
        forms(sp).setFormId(FormIds.SSJ_BLUE);
        helper.assertTrue(DivineLayer.radiates(sp), "Blue sí");
        helper.assertTrue(DivineLayer.radiates(ModEntities.WHIS.get().create(helper.getLevel())), "Y un dios siempre");
        helper.succeed();
    }

    /** Sin ki para sostenerla no se carga una forma divina, pero dentro de la capa se puede seguir subiendo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void divineFormNeedsKiToEnter(GameTestHelper helper) {
        ServerPlayer sp = fighter(helper, Race.SAIYAN, 10);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setLegendary(false);
        att.setAlignment(50);
        att.skills().setLevel(DivineForms.SKILL, 1);
        FormAccess.grantChain(att, Integer.MAX_VALUE, false);
        com.hmc.zenkai.feature.skilltree.SkillTree.grantNode(att, FormIds.SSJ_GOD, false);
        PlayerFormAttachment fm = forms(sp);
        fm.setFormId(FormIds.SSJ3);
        fm.setSelectedForm(FormIds.SSJ_GOD);
        att.addKi(att.getEnergyMax());
        helper.assertTrue(fm.canAdvance(sp, Race.SAIYAN), "Con el ki lleno debe poder");
        att.addKi((int) (att.getEnergyMax() * 0.2) - att.getKiCurrent());
        helper.assertTrue(!fm.canAdvance(sp, Race.SAIYAN) && FormIds.SSJ_GOD.equals(fm.divineFormLacksKi(sp, Race.SAIYAN)), "Al 20 % no se carga, y se sabe por qué");
        fm.setSelectedForm(FormIds.SSJ1);
        helper.assertTrue(fm.divineFormLacksKi(sp, Race.SAIYAN) == null, "Una forma mortal no lo pide");
        fm.setFormId(FormIds.SSJ_GOD);
        fm.setSelectedForm(FormIds.SSJ_BLUE);
        helper.assertTrue(fm.divineFormLacksKi(sp, Race.SAIYAN) == null, "Ya en la capa se puede cambiar de escalón");
        helper.succeed();
    }
}
