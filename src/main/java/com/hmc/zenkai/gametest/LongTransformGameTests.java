package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.longtransform.AwakeningCurves;
import com.hmc.zenkai.feature.longtransform.LongTransformState;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Rage Forms, fase 3: el aviso de «primera transformación = secuencia larga» ({@link LongTransformState}). Se gasta una sola vez, es
 * por jugador y no queda armado para una transformación posterior. (El resto de la secuencia es presentación de cliente y se comprueba
 * con las capturas del arnés: SkillTreeShots modo {@code longtransform}.)
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LongTransformGameTests {
    private LongTransformGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void warningIsPerPlayerAndSingleUse(GameTestHelper helper) {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        try {
            helper.assertTrue(!LongTransformState.pending(a) && !LongTransformState.consume(a), "Sin aviso no hay nada pendiente");
            LongTransformState.mark(a);
            helper.assertTrue(LongTransformState.pending(a), "Marcado: pendiente");
            helper.assertTrue(!LongTransformState.pending(b), "El aviso es de ese jugador, no de otro");
            helper.assertTrue(LongTransformState.pending(a), "Mirar no lo gasta");
            helper.assertTrue(LongTransformState.consume(a), "Se consume una vez");
            helper.assertTrue(!LongTransformState.pending(a) && !LongTransformState.consume(a),
                    "Gastado: no queda armado para una transformación posterior");
        } finally {
            LongTransformState.clear();
        }
        helper.succeed();
    }

    /** Despertar: el pelo sube y se suelta en el estallido, el respiro no se pasa de él y el sonido vuelve entero al acabar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void awakeningCurvesReleaseAtTheBurst(GameTestHelper helper) {
        int burst = AwakeningCurves.BURST, end = AwakeningCurves.END;
        helper.assertTrue(AwakeningCurves.hairLift(0) == 0f && AwakeningCurves.hairLift(burst - 1) > 0.95f, "El pelo llega arriba en el estallido");
        helper.assertTrue(AwakeningCurves.hairLift(burst) < 0f && Math.abs(AwakeningCurves.hairLift(end)) < 0.01f, "Y se suelta de golpe");
        helper.assertTrue(AwakeningCurves.speed(AwakeningCurves.BREATH - 1) == 1f && AwakeningCurves.speed(burst - 1) < 0.1f
                && AwakeningCurves.speed(burst) == 1f, "El respiro acaba en el estallido");
        helper.assertTrue(AwakeningCurves.surroundings(0) == 1f && Math.abs(AwakeningCurves.surroundings(40) - 0.25f) < 0.01f
                && AwakeningCurves.surroundings(burst - 1) < 0.01f && AwakeningCurves.surroundings(end) == 1f, "Entorno: 25 %, silencio y vuelta");
        helper.assertTrue(AwakeningCurves.breathVolume(burst) == 1f && AwakeningCurves.weather(burst) == 1f, "El estallido y el trueno se oyen");
        for (float t = 0; t <= end; t += 0.5f) {
            float s = AwakeningCurves.speed(t), v = AwakeningCurves.surroundings(t);
            helper.assertTrue(s > 0f && s <= 1f && v >= 0f && v <= 1f, "Fuera de rango en " + t);
        }
        helper.succeed();
    }
}
