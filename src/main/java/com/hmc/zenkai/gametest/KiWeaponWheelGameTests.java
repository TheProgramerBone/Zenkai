package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skills.SkillTogglePacket;
import com.hmc.zenkai.feature.skills.SkillToggles;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Armas de ki en la rueda (2026-12-01, pedido del usuario): el árbol elige QUÉ armas salen en la rueda (hasta
 * {@link SkillToggles#MAX_WHEEL_MAIN} de mano principal más el escudo) y la rueda las ENCIENDE y APAGA sin sacarlas de ella.
 * Antes, apagar desde la rueda la hacía desaparecer y había que volver al árbol. Todo por los packets reales.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiWeaponWheelGameTests {
    private KiWeaponWheelGameTests() {}

    private static ServerPlayer withWeapons(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setLevel(SkillEffects.KI_FIST, 1);
        att.skills().setLevel(SkillEffects.KI_INFUSE, 1);
        for (String w : SkillToggles.KI_MAIN_WEAPONS) att.skills().setLevel(w, 1);
        att.skills().setLevel(SkillEffects.KI_SHIELD, 1);
        return sp;
    }

    /** Clic en el árbol (meter/sacar de la rueda). */
    private static void treeClick(ServerPlayer sp, String id) {
        ZenkaiGameTestHelpers.invokeHandler(() -> SkillTogglePacket.handle(
                new SkillTogglePacket(SkillToggles.WHEEL_PREFIX + id), ZenkaiGameTestHelpers.fakeCtx(sp)));
    }

    /** Clic en la rueda (encender/apagar): la rueda y las teclas acaban en SkillToggles.flip. */
    private static void wheelClick(ServerPlayer sp, String id) {
        ZenkaiGameTestHelpers.invokeHandler(() -> SkillToggles.flip(sp, id));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void turningOffFromWheelKeepsItInWheel(GameTestHelper helper) {
        ServerPlayer sp = withWeapons(helper);
        String sword = SkillEffects.KI_SWORD;
        helper.assertFalse(SkillToggles.inWheel(sp, sword), "Recién comprada no debería estar en la rueda");
        treeClick(sp, sword);
        helper.assertTrue(SkillToggles.inWheel(sp, sword), "Tras el clic en el árbol no sale en la rueda");
        helper.assertFalse(SkillToggles.isOn(sp, sword), "Meterla en la rueda no debe encenderla");
        wheelClick(sp, sword);
        helper.assertTrue(SkillToggles.isOn(sp, sword), "La rueda no la enciende");
        wheelClick(sp, sword);
        helper.assertFalse(SkillToggles.isOn(sp, sword), "La rueda no la apaga");
        helper.assertTrue(SkillToggles.inWheel(sp, sword), "Apagarla desde la rueda la sacó de la rueda (el fallo de antes)");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void wheelHoldsTwoMainWeaponsPlusShield(GameTestHelper helper) {
        ServerPlayer sp = withWeapons(helper);
        treeClick(sp, SkillEffects.KI_SWORD);
        treeClick(sp, SkillEffects.KI_AXE);
        treeClick(sp, SkillEffects.KI_HAMMER);   // tercera: no cabe
        treeClick(sp, SkillEffects.KI_SHIELD);   // el escudo va aparte
        helper.assertTrue(SkillToggles.inWheel(sp, SkillEffects.KI_SWORD) && SkillToggles.inWheel(sp, SkillEffects.KI_AXE),
                "Las dos primeras armas no quedaron en la rueda");
        helper.assertFalse(SkillToggles.inWheel(sp, SkillEffects.KI_HAMMER), "Entró una tercera arma de mano principal");
        helper.assertTrue(SkillToggles.inWheel(sp, SkillEffects.KI_SHIELD), "El escudo no entra con dos armas en la rueda");
        // Encender una apaga la otra (misma mano), pero las dos siguen en la rueda.
        wheelClick(sp, SkillEffects.KI_SWORD);
        wheelClick(sp, SkillEffects.KI_AXE);
        helper.assertTrue(SkillToggles.isOn(sp, SkillEffects.KI_AXE) && !SkillToggles.isOn(sp, SkillEffects.KI_SWORD),
                "Las armas de mano principal dejaron de ser excluyentes");
        helper.assertTrue(SkillToggles.inWheel(sp, SkillEffects.KI_SWORD), "La que se apagó por conflicto salió de la rueda");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void hidingFromTreeTurnsItOffAndForgettingClears(GameTestHelper helper) {
        ServerPlayer sp = withWeapons(helper);
        String mace = SkillEffects.KI_MACE;
        treeClick(sp, mace);
        wheelClick(sp, mace);
        treeClick(sp, mace);   // ocultarla
        helper.assertFalse(SkillToggles.inWheel(sp, mace), "No se ocultó");
        helper.assertFalse(SkillToggles.isOn(sp, mace), "Oculta pero encendida: no habría forma de apagarla");
        // Olvidar la habilidad borra también su marca de la rueda.
        treeClick(sp, mace);
        PlayerStatsAttachment.get(sp).skills().revoke(mace);
        helper.assertFalse(PlayerStatsAttachment.get(sp).skills().isToggleOn(SkillToggles.WHEEL_PREFIX + mace),
                "Al olvidarla quedó la marca de la rueda");
        helper.succeed();
    }

    /** Guardados de antes del 2026-12-01: un arma ENCENDIDA sin marca sigue saliendo, y al apagarla queda en la rueda. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void legacyOnWeaponStaysAfterTurningOff(GameTestHelper helper) {
        ServerPlayer sp = withWeapons(helper);
        String scythe = SkillEffects.KI_SCYTHE;
        PlayerStatsAttachment.get(sp).skills().setToggle(scythe, true);   // como un guardado viejo: interruptor sin marca
        helper.assertTrue(SkillToggles.inWheel(sp, scythe), "Un arma encendida de un guardado viejo no sale en la rueda");
        wheelClick(sp, scythe);
        helper.assertFalse(SkillToggles.isOn(sp, scythe), "No se apagó");
        helper.assertTrue(SkillToggles.inWheel(sp, scythe), "Al apagarla desapareció de la rueda (guardado viejo)");
        helper.succeed();
    }
}
