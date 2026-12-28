package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.combat.ParryServer;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Dominio del Ultra Instinto: cuánto esquiva, cuánto aguanta el ojo y el parry automático. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class UltraInstinctGameTests {
    private UltraInstinctGameTests() {}

    private static void form(ServerPlayer sp, net.minecraft.resources.ResourceLocation id) {
        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).setFormId(id);
    }

    private static boolean near(double a, double b) { return Math.abs(a - b) < 0.01; }

    /** Esquive de 40 a 90 % y ojo de cuatro veces más aguante con el Dominio lleno; con solo el interruptor, techo de 60 %. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dominionSetsDodgeAndEye(GameTestHelper helper) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(ZenkaiGameTestHelpers.raceChosenPlayer(helper));
        PlayerStateFlags f = att.flags();
        f.setUiDominion(0);
        helper.assertTrue(near(OverlayMetersSystem.dodgeChance(att, true), 40) && near(OverlayMetersSystem.eyeRelief(att), 1)
                && OverlayMetersSystem.counterChance(att) == 0, "Sin Dominio: 40 %, ojo normal y sin contraataque");
        f.setUiDominion(50);
        helper.assertTrue(near(OverlayMetersSystem.dodgeChance(att, true), 65) && near(OverlayMetersSystem.counterChance(att), 10), "Con 50");
        f.setUiDominion(100);
        helper.assertTrue(near(OverlayMetersSystem.dodgeChance(att, true), 90) && near(OverlayMetersSystem.dodgeChance(att, false), 60)
                && near(OverlayMetersSystem.counterChance(att), 35) && near(OverlayMetersSystem.eyeRelief(att), 0.25), "Con 100");
        PlayerStateFlags copy = new PlayerStateFlags();
        copy.load(f.save());
        helper.assertTrue(near(copy.getUiDominion(), 100), "El Dominio no se guarda");
        helper.succeed();
    }

    /** Solo enseñan los golpes pesados de quien pelea de verdad, y la Señal se queda en la mitad. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dominionGrowsOnlyAgainstRealFighters(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        var fighter = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(1, 2, 1));
        var dummy = helper.spawnWithNoFreeWill(ModEntities.TRAINING_DUMMY.get(), new BlockPos(2, 2, 1));
        form(sp, FormIds.ULTRA_INSTINCT_SIGN);
        f.setUiDominion(10);
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, dummy, 3) == 0, "El muñeco no enseña");
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 0.9) == 0, "Un golpe flojo no enseña");
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 2) > 0, "Un golpe pesado enseña");
        f.setUiDominion(50);
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 3) == 0, "La Señal llega hasta 50");
        form(sp, FormIds.ULTRA_INSTINCT);
        helper.assertTrue(OverlayMetersSystem.gainDominion(sp, fighter, 3) > 0, "El Dominado sigue subiendo");
        helper.succeed();
    }

    /** Abre al rival y arma el golpe sin devolver daño; contra un contraataque ya armado o un muñeco, nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void autoParryOpensTheRivalWithoutLoops(GameTestHelper helper) {
        ServerPlayer a = ZenkaiGameTestHelpers.raceChosenPlayer(helper), b = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var fighter = helper.spawnWithNoFreeWill(ModEntities.SAIBAMAN.get(), new BlockPos(1, 2, 1));
        var dummy = helper.spawnWithNoFreeWill(ModEntities.TRAINING_DUMMY.get(), new BlockPos(2, 2, 1));
        var sources = helper.getLevel().damageSources();
        helper.assertTrue(!ParryServer.autoParry(a, sources.mobAttack(dummy)), "Un muñeco no se abre");
        helper.assertTrue(!ParryServer.autoParry(a, sources.explosion(null, fighter)), "Una explosión no se contraataca");
        float before = fighter.getHealth();
        helper.assertTrue(ParryServer.autoParry(a, sources.mobAttack(fighter)), "Debe abrir al rival");
        helper.assertTrue(StunState.isStunned(fighter) && fighter.getHealth() == before, "Aturdido y sin daño devuelto");
        helper.assertTrue(ParryServer.counterReady(a), "El contraataque queda armado");
        helper.assertTrue(!ParryServer.autoParry(b, sources.playerAttack(a)), "A un contraataque no se le contesta con otro");
        helper.assertTrue(ParryServer.consumeCounter(a).mult() > 1f && !ParryServer.counterReady(a), "Vale para un solo golpe");
        helper.succeed();
    }
}
