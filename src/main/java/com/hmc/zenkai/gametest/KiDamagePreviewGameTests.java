package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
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
                    h.assertTrue(Math.abs(volley - full * Math.max(1, type.count())) <= 1e-9 * Math.max(1, full),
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
        double hi = KiCombatServer.powerVisualScale(KiCombatServer.PL_SHOCK_KI_POWER);
        h.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.hasShock(3.5, 1.0), "radio grande: onda sin PL");
        h.assertTrue(!com.hmc.zenkai.feature.combat.ImpactFx.hasShock(2.4, 1.0), "radio medio y poco PL: sin onda");
        h.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.hasShock(2.4, hi), "radio medio con el PL del umbral: onda");
        h.assertTrue(!com.hmc.zenkai.feature.combat.ImpactFx.hasShock(1.2, KiCombatServer.PL_VISUAL_MAX), "radio diminuto: nunca, por mucho PL");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kiDamageVsTargetFollowsDefenseFormula(GameTestHelper h) {
        double shot = 1000, ki = 2000;
        double none = KiCombatServer.kiDamageVsTarget(shot, ki, 0);
        h.assertTrue(Math.abs(none - shot) < 1e-9, "sin defensa llega el daño entero, salió " + none);
        double low = KiCombatServer.kiDamageVsTarget(shot, ki, 500);
        double high = KiCombatServer.kiDamageVsTarget(shot, ki, 50_000);
        h.assertTrue(low < shot && high < low, "más defensa, menos daño: " + low + " / " + high);
        h.assertTrue(high >= shot * com.hmc.zenkai.config.ServerConfig.minDamagePercent() - 1e-9, "respeta el suelo de daño mínimo");
        h.assertTrue(Math.abs(KiCombatServer.afterDefense(100, 100) - 50) < 1e-9, "d = dmg deja la mitad");
        h.assertTrue(KiCombatServer.kiDamageVsTarget(0, ki, 500) == 0.0, "sin daño no hay nada que mitigar");
        h.succeed();
    }
}
