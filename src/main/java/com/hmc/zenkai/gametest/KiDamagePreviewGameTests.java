package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.combat.DefenseCurve;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Paridad del daño que PROMETE la UI con el que hace el servidor. Cliente (HUD de carga, pantallas de
 * técnicas) y {@code KiFirePacket.execute} salen de las mismas funciones de {@link KiCombatServer}
 * ({@code shotDamage}, {@code volleyDamage}, {@code explosionBodySpent}); este test fija su contrato
 * para que nadie vuelva a repetir la fórmula a mano en un lado.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiDamagePreviewGameTests {
    private KiDamagePreviewGameTests() {}

    private static final double[] RATIOS = {0.25, 0.5, 1.0, 1.5, 2.0};

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void shotDamageIsLinearInChargeAndMatchesServerFormula(GameTestHelper h) {
        for (KiTechniqueType type : KiTechniqueType.values()) {
            for (int size = 1; size <= 5; size++) {
                for (double kiPower : new double[]{10, 1_000, 250_000}) {
                    double full = KiCombatServer.computeDamage(kiPower, type, size);
                    for (double r : RATIOS) {
                        double got = KiCombatServer.shotDamage(kiPower, type, size, r);
                        h.assertTrue(Math.abs(got - full * r) <= 1e-9 * Math.max(1, full),
                                type + " size " + size + " ratio " + r + ": " + got + " != " + full * r);
                    }
                    double volley = KiCombatServer.volleyDamage(kiPower, type, size);
                    h.assertTrue(Math.abs(volley - full * KiCombatServer.previewShots(type)) <= 1e-9 * Math.max(1, full),
                            type + ": la salva debe ser daño por proyectil × cuenta");
                }
            }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void explosionBodySpentIsCappedByBody(GameTestHelper h) {
        h.assertTrue(KiCombatServer.explosionBodySpent(1000, 1000, 2.0) == 1000,
                "al 200 % se gasta el cuerpo entero");
        h.assertTrue(KiCombatServer.explosionBodySpent(30, 1000, 2.0) == 30,
                "nunca más cuerpo del que hay");
        int low = KiCombatServer.explosionBodySpent(1000, 1000, KiTechniqueType.MIN_CHARGE);
        h.assertTrue(low == 100, "a la carga mínima se paga el 10 %, salió " + low);
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void powerVisualScaleIsBoundedAndMonotonic(GameTestHelper h) {
        h.assertTrue(KiCombatServer.powerVisualScale(0) == 1.0 && KiCombatServer.powerVisualScale(-5) == 1.0,
                "PL <= 0 no escala");
        h.assertTrue(Math.abs(KiCombatServer.powerVisualScale(1e12) - KiCombatServer.PL_VISUAL_MAX) < 1e-9,
                "PL enorme topa en el máximo");
        double prev = 1.0;
        for (double pl = 1; pl < 1e9; pl *= 3) {
            double s = KiCombatServer.powerVisualScale(pl);
            h.assertTrue(s >= prev - 1e-12 && s >= 1.0 && s <= KiCombatServer.PL_VISUAL_MAX,
                    "escala fuera de rango o decreciente en PL " + pl + ": " + s);
            prev = s;
        }
        h.assertTrue(KiCombatServer.powerHitboxScale(1.0) == 1.0, "sin escala visual el hitbox no cambia");
        h.assertTrue(Math.abs(KiCombatServer.powerHitboxScale(KiCombatServer.PL_VISUAL_MAX) - 1.5) < 1e-9, "a ×2,0 visual el hitbox va a ×1,5");
        for (KiTechniqueType type : KiTechniqueType.values()) {
            double base = type.explosionRadius(3), fx = type.effectRadius(3, KiCombatServer.PL_VISUAL_MAX);
            double cap = com.hmc.zenkai.config.ServerConfig.techniqueExplosionRadiusCap();
            h.assertTrue(fx >= base - 1e-9 && (cap <= 0.0 || fx <= cap + 1e-9),
                    type + ": el radio de efectos no baja del del área ni pasa del techo global (" + base + " / " + fx + ")");
        }
        int pct = KiCombatServer.powerVisualPct(1e12);
        h.assertTrue(pct == 200, "el entero de red del tope es 200, salió " + pct);
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void shockwaveHasRadiusAndPowerGates(GameTestHelper h) {
        long pl = com.hmc.zenkai.feature.combat.ImpactFx.SHOCK_MIN_PL;
        h.assertTrue(!com.hmc.zenkai.feature.combat.ImpactFx.hasShock(5.0, pl - 1), "poco PL: sin onda por grande que sea el ki");
        h.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.hasShock(2.4, pl), "con el PL del umbral: onda");
        h.assertTrue(!com.hmc.zenkai.feature.combat.ImpactFx.hasShock(1.2, pl * 100), "radio diminuto: nunca, por mucho PL");
        h.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.FRAME_MIN_PL > pl, "el fotograma pide más poder que la onda");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kiDamageVsTargetFollowsDefenseFormula(GameTestHelper h) {
        double shot = 1000, ki = 2000;
        double none = KiCombatServer.kiDamageVsTarget(shot, ki, 0, false);
        h.assertTrue(Math.abs(none - shot) < 1e-9, "sin defensa llega el daño entero, salió " + none);
        double low = KiCombatServer.kiDamageVsTarget(shot, ki, 500, false);
        double high = KiCombatServer.kiDamageVsTarget(shot, ki, 50_000, false);
        h.assertTrue(low < shot && high < low, "más defensa, menos daño: " + low + " / " + high);
        h.assertTrue(high >= shot * com.hmc.zenkai.config.ServerConfig.minDamagePercent() - 1e-9, "respeta el suelo de daño mínimo");
        h.assertTrue(Math.abs(DefenseCurve.afterDefense(100, 100, false) - 50) < 1e-9
                && Math.abs(DefenseCurve.afterDefense(100, 100, true) - 50) < 1e-9, "d = dmg deja la mitad en las dos curvas");
        h.assertTrue(DefenseCurve.afterDefense(100, 50, true) == DefenseCurve.afterDefense(100, 50, false),
                "con la defensa por debajo del golpe el jugador y el NPC reciben igual");
        h.assertTrue(Math.abs(DefenseCurve.afterDefense(1000, 5000, true) - 1000.0 / 26) < 1e-9, "jugador con ×5: 1/(1+25)");
        h.assertTrue(Math.abs(DefenseCurve.afterDefense(1000, 5000, false) - 1000.0 / 6) < 1e-9, "NPC con ×5: 1/(1+5)");
        h.assertTrue(DefenseCurve.formDivisor(16, 16) == 16 && DefenseCurve.formDivisor(16, 3) == 3
                && DefenseCurve.formDivisor(3, 16) == 3 && DefenseCurve.formDivisor(1, 16) == 1
                && DefenseCurve.formDivisor(0.7, 16) == 1, "divide el menor de los dos; un castigo no aumenta el daño");
        h.assertTrue(DefenseCurve.Verdict.of(0.6) == DefenseCurve.Verdict.STRONG
                && DefenseCurve.Verdict.of(0.5) == DefenseCurve.Verdict.EVEN
                && DefenseCurve.Verdict.of(0.2) == DefenseCurve.Verdict.WEAK
                && DefenseCurve.Verdict.of(0.02) == DefenseCurve.Verdict.MINIMAL, "cortes del veredicto de fijado");
        h.assertTrue(com.hmc.zenkai.event.CombatZenkaiHooks.staminaPower(5, 10) == 0.5
                && com.hmc.zenkai.event.CombatZenkaiHooks.staminaPower(30, 10) == 1.0, "el golpe rinde segun la estamina");
        var lowDex = com.hmc.zenkai.feature.player.PlayerRaceStats.pools(
                com.hmc.zenkai.feature.Race.SAIYAN, com.hmc.zenkai.feature.Style.WARRIOR, 500, 10, 10);
        var highDex = com.hmc.zenkai.feature.player.PlayerRaceStats.pools(
                com.hmc.zenkai.feature.Race.SAIYAN, com.hmc.zenkai.feature.Style.WARRIOR, 10, 500, 10);
        h.assertTrue(highDex.staminaMax() > lowDex.staminaMax(), "la estamina sale sobre todo de DEX, con ayuda de CON");
        h.assertTrue(com.hmc.zenkai.feature.StatSynergy.kiRegenFactor(100) == 1.1
                && com.hmc.zenkai.feature.StatSynergy.kiRegenFactor(9000) == 1.5, "MND acelera la regeneracion de ki, con tope");
        h.assertTrue(KiCombatServer.kiDamageVsTarget(0, ki, 500, false) == 0.0, "sin daño no hay nada que mitigar");
        h.succeed();
    }
}
