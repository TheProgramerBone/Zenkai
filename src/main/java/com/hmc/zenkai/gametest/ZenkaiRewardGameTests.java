package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.RacePassiveSystem;
import com.hmc.zenkai.event.tick.TickCtx;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.feature.stats.TpCurve;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Zenkai permanente: al recuperarse de un apuro da el TP que cuestan hoy N puntos de atributo, una vez por enfriamiento,
 * y no se cobra por morir y reaparecer con el body lleno.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ZenkaiRewardGameTests {
    private ZenkaiRewardGameTests() {}

    private static ServerPlayer saiyan(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment.get(sp).setRace(Race.SAIYAN);
        return sp;
    }

    private static void tickAt(ServerPlayer sp, double frac) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody((int) Math.round(att.getBodyMax() * frac));
        RacePassiveSystem.tick(new TickCtx(sp, att, sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()),
                sp.getData(ZenkaiDataAttachments.PLAYER_VISUAL.get())));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void givesThePriceOfSomePointsOncePerCooldown(GameTestHelper helper) {
        ServerPlayer sp = saiyan(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int before = att.getTP();
        int expected = TpCurve.cost(att.raceStats().totalInvested(), RacePassives.zenkaiPoints(sp));

        tickAt(sp, 0.15);
        tickAt(sp, 0.5);
        helper.assertTrue(att.getTP() == before, "al 50 % todavía no");
        tickAt(sp, 0.65);
        helper.assertTrue(expected > 0 && att.getTP() - before == expected, "TP=" + (att.getTP() - before) + ", esperado " + expected);

        tickAt(sp, 0.15);
        tickAt(sp, 0.9);
        helper.assertTrue(att.getTP() - before == expected, "en enfriamiento no vuelve a dar");
        RacePassiveSystem.forget(sp.getUUID());
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dyingDoesNotCashIt(GameTestHelper helper) {
        ServerPlayer sp = saiyan(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int before = att.getTP();
        tickAt(sp, 0.15);
        RacePassiveSystem.disarm(sp.getUUID()); // lo que hace el respawn
        tickAt(sp, 1.0);
        helper.assertTrue(att.getTP() == before, "reaparecer no es recuperarse");
        RacePassiveSystem.forget(sp.getUUID());
        helper.succeed();
    }
}
