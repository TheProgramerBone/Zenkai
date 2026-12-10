package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.mastery.MasteryTicker;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Ritmo de maestría por % de poder (2026-12-09): al 0 % ni la forma ni el Kaioken entrenan (antes subían enteros sin
 * coste), al techo de Ki Control suben a ritmo completo y a medio techo a la mitad; por encima del techo no rinde más.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MasteryReleaseGameTests {
    private MasteryReleaseGameTests() {}

    private static ServerPlayer saiyanInSsj1(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment.get(sp).setRace(Race.SAIYAN);
        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(FormIds.SSJ1);
        return sp;
    }

    private static PlayerFormAttachment forms(ServerPlayer sp) { return sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()); }

    /** Maestría de SSJ1 tras {@code seconds} segundos con el poder en {@code pct}. */
    private static float formMasteryAfter(GameTestHelper helper, int pct, int seconds) {
        ServerPlayer sp = saiyanInSsj1(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setPowerPercent(pct, 1000);
        for (int i = 0; i < seconds; i++) MasteryTicker.accrueOneSecond(sp);
        return forms(sp).getFormMastery(FormIds.SSJ1);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void zeroPowerTrainsNothing(GameTestHelper helper) {
        helper.assertTrue(formMasteryAfter(helper, 0, 120) == 0f, "Al 0 % la forma no debe ganar maestría");

        ServerPlayer sp = saiyanInSsj1(helper);
        PlayerStatsAttachment.get(sp).setPowerPercent(0, 1000);
        forms(sp).setKaioken(KaiokenTier.values()[KaiokenTier.values().length - 1]);
        for (int i = 0; i < 120; i++) MasteryTicker.accrueOneSecond(sp);
        helper.assertTrue(forms(sp).getKaiokenMastery() == 0f, "Al 0 % el Kaioken no debe ganar maestría");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void rateIsRelativeToKiControlCeiling(GameTestHelper helper) {
        ServerPlayer probe = saiyanInSsj1(helper);
        int ceiling = SkillEffects.maxPowerPercent(PlayerStatsAttachment.get(probe));

        float atCeiling = formMasteryAfter(helper, ceiling, 600);
        float atHalf = formMasteryAfter(helper, ceiling / 2, 600);
        float over = formMasteryAfter(helper, ceiling + 50, 600);

        helper.assertTrue(atCeiling > 0f, "Al techo la forma debe ganar maestría");
        helper.assertTrue(Math.abs(atHalf - atCeiling * (ceiling / 2) / (float) ceiling) < 1e-3f,
                "A medio techo debe ir a mitad de ritmo: " + atHalf + " frente a " + atCeiling);
        helper.assertTrue(Math.abs(over - atCeiling) < 1e-4f, "Por encima del techo no rinde más: " + over);
        helper.succeed();
    }
}
