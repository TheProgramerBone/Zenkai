package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.hfil.YemmaPenance;
import com.hmc.zenkai.feature.player.CharacterReset;
import com.hmc.zenkai.feature.player.OtherworldManager;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Penitencia de Yemma: el saldo de almas y los topes del descuento. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class YemmaPenanceGameTests {
    private YemmaPenanceGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void yemmaPenanceSpendsSoulsUpToItsCap(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        att.setInOtherworld(true);
        att.setOtherworldSince(helper.getLevel().getGameTime());
        sp.getInventory().add(new ItemStack(ModItems.SOUL.get(), 5));

        helper.assertTrue(YemmaPenance.deposit(sp) == 5 && att.flags().getSoulBalance() == 5, "Las 5 almas no fueron al saldo");
        helper.assertTrue(YemmaPenance.deposit(sp) == 0, "Entregó almas que ya no tenía");
        helper.assertTrue(!YemmaPenance.payDeath(sp), "Gastó en esta muerte sin completar lo permanente");
        for (int i = 0; i < YemmaPenance.MERIT_SOULS; i++) helper.assertTrue(YemmaPenance.buyMerit(sp), "Falló el mérito " + i);
        helper.assertTrue(!YemmaPenance.buyMerit(sp), "El mérito pasó de su tope");
        helper.assertTrue(YemmaPenance.payDeath(sp), "No dejó pagar esta muerte");
        helper.assertTrue(!YemmaPenance.payDeath(sp), "Cobró dos veces la misma muerte");
        helper.assertTrue(att.flags().getSoulBalance() == 1, "Saldo: " + att.flags().getSoulBalance());

        for (var region : YemmaPenance.REGIONS) YemmaPenance.visit(att.flags(), region);
        helper.assertTrue(!YemmaPenance.visit(att.flags(), YemmaPenance.REGIONS.get(0)), "Una región contó dos veces");
        helper.assertTrue(YemmaPenance.percent(att.flags()) == 80, "Descuento: " + YemmaPenance.percent(att.flags()));
        long base = OtherworldManager.reviveDelayTicks();
        helper.assertTrue(YemmaPenance.waitTicks(att.flags()) == base - base * 80 / 100, "Espera mal calculada");

        var copy = new PlayerStatsAttachment();
        copy.load(att.save());
        helper.assertTrue(YemmaPenance.percent(copy.flags()) == 80 && copy.flags().getSoulBalance() == 1, "No se guarda");

        OtherworldManager.markPendingOtherworld(sp);
        helper.assertTrue(YemmaPenance.percent(att.flags()) == 50, "Otra muerte: queda " + YemmaPenance.percent(att.flags()));

        CharacterReset.resetData(sp);
        var reborn = PlayerStatsAttachment.get(sp).flags();
        helper.assertTrue(YemmaPenance.percent(reborn) == 50 && reborn.getSoulBalance() == 1, "La reencarnación perdió la penitencia");
        reborn.clearCharacterProgress();
        helper.assertTrue(YemmaPenance.percent(reborn) == 0 && reborn.getSoulBalance() == 0, "El reset completo la conservó");
        helper.succeed();
    }
}
