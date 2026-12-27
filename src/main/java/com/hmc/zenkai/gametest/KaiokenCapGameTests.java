package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.wheel.WheelSelectPacket;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Tope del Kaioken y su sitio en la rueda, elegidos desde «Mis habilidades» (2026-12-09). Por el packet real
 * (WheelSelectPacket KAIOKEN_CAP / KAIOKEN_WHEEL), que es lo que manda el popup.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KaiokenCapGameTests {
    private KaiokenCapGameTests() {}

    private static ServerPlayer withKaioken(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment.get(sp).skills().setLevel("kaioken", 1);
        return sp;
    }

    private static void send(ServerPlayer sp, String kind, String value) {
        ZenkaiGameTestHelpers.invokeHandler(() -> WheelSelectPacket.handle(
                new WheelSelectPacket(kind, value), ZenkaiGameTestHelpers.fakeCtx(sp)));
    }

    private static PlayerFormAttachment form(ServerPlayer sp) {
        return sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void capStopsTheLadder(GameTestHelper helper) {
        ServerPlayer sp = withKaioken(helper);
        PlayerStatsAttachment.get(sp).skills().setLevel("kaioken", 5);   // x3 pide nivel 3; con 5 queda un escalón por encima del tope
        var race = PlayerStatsAttachment.get(sp).getRace();
        send(sp, "KAIOKEN", "");
        send(sp, "KAIOKEN_CAP", Integer.toString(KaiokenTier.X3.ordinal()));
        helper.assertTrue(form(sp).getKaiokenCap() == KaiokenTier.X3, "El tope no se guardó");
        form(sp).setKaioken(KaiokenTier.X2);
        helper.assertTrue(form(sp).canAdvance(sp, race), "Por debajo del tope debería poder subir");
        form(sp).setKaioken(KaiokenTier.X3);
        helper.assertFalse(form(sp).canAdvance(sp, race), "En el tope la tecla sigue subiendo");
        send(sp, "KAIOKEN_CAP", Integer.toString(KaiokenTier.OFF.ordinal()));
        helper.assertTrue(form(sp).canAdvance(sp, race), "Con «Máx.» debería seguir hasta lo que deje el nivel");
        send(sp, "KAIOKEN_CAP", "99");
        helper.assertTrue(form(sp).getKaiokenCap() == KaiokenTier.OFF, "Un ordinal inválido cambió el tope");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void wheelVisibilityTogglesAndNeedsTheSkill(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        send(sp, "KAIOKEN_WHEEL", "");
        helper.assertFalse(form(sp).isKaiokenHiddenInWheel(), "Sin la habilidad se pudo sacar de la rueda");
        PlayerStatsAttachment.get(sp).skills().setLevel("kaioken", 1);
        send(sp, "KAIOKEN_WHEEL", "");
        helper.assertTrue(form(sp).isKaiokenHiddenInWheel(), "No se sacó de la rueda");
        send(sp, "KAIOKEN_WHEEL", "");
        helper.assertFalse(form(sp).isKaiokenHiddenInWheel(), "No volvió a la rueda");
        helper.succeed();
    }
}
