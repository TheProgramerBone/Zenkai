package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.util.FxStats;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Estadística del banco de VFX (P4.0, 2026-11-27): mediana, p95 y la regla «dos tandas coinciden» (±5 % o suelo absoluto) que
 * decide si el escenario fijo es repetible. La parte de GL ({@code GpuProfiler}) solo se puede ver con el cliente abierto.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FxStatsGameTests {
    private FxStatsGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void percentilesAndMeanAreRight(GameTestHelper helper) {
        FxStats.Series s = new FxStats.Series();
        for (int i = 1; i <= 1000; i++) s.add(i);   // crece más allá de la capacidad inicial (256)
        helper.assertTrue(s.size() == 1000, "1000 muestras, hay " + s.size());
        helper.assertTrue(Math.abs(s.mean() - 500.5) < 1e-9, "media 500,5: " + s.mean());
        helper.assertTrue(s.median() == 500, "mediana por rango 500: " + s.median());
        helper.assertTrue(s.p95() == 950, "p95 950: " + s.p95());
        helper.assertTrue(s.max() == 1000, "máximo 1000: " + s.max());
        helper.assertTrue(FxStats.percentile(new double[0], 50) == 0, "serie vacía = 0");
        helper.assertTrue(FxStats.percentile(new double[]{3, 1, 2}, 50) == 2, "no depende del orden de entrada");
        helper.succeed();
    }

    /** «Calidad de efectos» (P4.12): solo puede quitar. Completa y Media con bloom (Media a un cuarto), Baja sin bloom
     *  pero con efectos breves, Apagada sin nada. El enum no toca clases de cliente: se carga en el servidor de pruebas. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void effectsQualityOnlyRemoves(GameTestHelper helper) {
        com.hmc.zenkai.client.fx.EffectsQuality full = com.hmc.zenkai.client.fx.EffectsQuality.FULL,
                medium = com.hmc.zenkai.client.fx.EffectsQuality.MEDIUM,
                low = com.hmc.zenkai.client.fx.EffectsQuality.LOW,
                off = com.hmc.zenkai.client.fx.EffectsQuality.OFF;
        helper.assertTrue(full.bloom() && full.postFx() && full.bloomDivisor() == 2, "Completa: bloom a 1/2 y efectos");
        helper.assertTrue(medium.bloom() && medium.postFx() && medium.bloomDivisor() == 4, "Media: bloom a 1/4 y efectos");
        helper.assertTrue(!low.bloom() && low.postFx(), "Baja: sin bloom, con efectos breves");
        helper.assertTrue(!off.bloom() && !off.postFx(), "Apagada: nada");
        helper.succeed();
    }

    /** P4.6/P4.7 (2026-11-27): el fotograma de impacto llega SOLO a atacante y víctima (decisión del usuario); la onda, a
     *  cualquiera cerca. Y cada valor de «Destellos de impacto» va a su modo del shader. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void impactFrameOnlyForParticipants(GameTestHelper helper) {
        byte shock = com.hmc.zenkai.feature.combat.ImpactFxPacket.SHOCK, frame = com.hmc.zenkai.feature.combat.ImpactFxPacket.FRAME;
        helper.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.flagsFor(true, true, true) == (shock | frame),
                "atacante/víctima: onda y fotograma");
        helper.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.flagsFor(false, true, true) == shock,
                "un tercero: solo la onda");
        helper.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.flagsFor(false, false, true) == 0,
                "un tercero sin onda (remate): nada");
        helper.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.flagsFor(true, false, true) == frame,
                "remate: el implicado ve el fotograma sin onda");
        helper.assertTrue(com.hmc.zenkai.client.fx.ImpactFlashes.INTENSE.shaderMode() == 0
                && com.hmc.zenkai.client.fx.ImpactFlashes.SOFT.shaderMode() == 1
                && com.hmc.zenkai.client.fx.ImpactFlashes.INVERTED.shaderMode() == 2, "modos del shader");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void repeatabilityRuleUsesRelativeAndAbsoluteFloor(GameTestHelper helper) {
        helper.assertTrue(FxStats.matches(1.00, 1.04, 0.05, 0.05), "4 % coincide");
        helper.assertTrue(!FxStats.matches(1.00, 1.20, 0.05, 0.05), "20 % sobre 1 ms no coincide");
        helper.assertTrue(FxStats.matches(0.02, 0.03, 0.05, 0.05), "+50 % sobre 0,02 ms es ruido: el suelo absoluto lo acepta");
        helper.assertTrue(!FxStats.matches(4.0, 4.5, 0.05, 0.05), "12 % sobre 4 ms no coincide");
        helper.assertTrue(FxStats.matches(0, 0, 0.05, 0.0), "dos ceros coinciden");
        helper.succeed();
    }
}
