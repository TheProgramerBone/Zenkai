package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.TrainingDummyEntity;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Muñeco de entrenamiento: acumulación del conteo, DPS (ventana mínima y desde el primer golpe), reinicio, DEF y que el daño
 * real nunca le quita vida. La receta vanilla carga.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TrainingDummyGameTests {
    private TrainingDummyGameTests() {}

    private static TrainingDummyEntity dummy(GameTestHelper helper) {
        return helper.spawnWithNoFreeWill(ModEntities.TRAINING_DUMMY.get(), new Vec3(2.5, 2.0, 2.5));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 20)
    public static void hitsAccumulateAndDpsUsesAtLeastOneSecond(GameTestHelper helper) {
        TrainingDummyEntity d = dummy(helper);
        d.recordHit(100);
        helper.assertTrue(d.hits() == 1 && d.lastHit() == 100 && d.total() == 100, "primer golpe mal anotado");
        // Un solo golpe: la ventana mínima es 1 s, así que el DPS es el propio golpe (no se divide entre 0).
        helper.assertTrue(Math.abs(d.dps() - 100f) < 0.01f, "DPS de un golpe = " + d.dps());
        d.recordHit(50);
        helper.assertTrue(d.hits() == 2 && d.lastHit() == 50 && d.total() == 150, "acumulado mal: " + d.total());
        d.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 20)
    public static void resetClearsEverything(GameTestHelper helper) {
        TrainingDummyEntity d = dummy(helper);
        d.recordHit(75);
        d.resetCount();
        helper.assertTrue(d.hits() == 0 && d.total() == 0L && d.lastHit() == 0 && d.dps() == 0f, "no se reinició");
        d.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = TrainingDummyEntity.RESET_TICKS + 40)
    public static void countResetsByItselfAfterFiveSecondsWithoutHits(GameTestHelper helper) {
        TrainingDummyEntity d = dummy(helper);
        d.recordHit(75);
        helper.runAfterDelay(TrainingDummyEntity.RESET_TICKS - 10, () ->
                helper.assertTrue(d.hits() == 1, "se reinició antes de tiempo"));
        helper.runAfterDelay(TrainingDummyEntity.RESET_TICKS + 20, () -> {
            helper.assertTrue(d.hits() == 0 && d.total() == 0L, "no se reinició solo");
            d.discard();
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 20)
    public static void realDamageNeverHurtsAndDefReducesTheMeasuredHit(GameTestHelper helper) {
        TrainingDummyEntity d = dummy(helper);
        float hp = d.getHealth();
        d.setDefenseStep(0);
        d.invulnerableTime = 0;
        d.hurt(helper.getLevel().damageSources().generic(), 40f);
        helper.assertTrue(d.getHealth() == hp, "el muñeco perdió vida: " + d.getHealth());
        long raw = d.total();
        helper.assertTrue(d.hits() == 1 && raw > 0, "el golpe no se midió (raw=" + raw + ")");
        // Cada golpe cuenta aunque vaya pegado al anterior: sin invulnerabilidad entre golpes.
        d.hurt(helper.getLevel().damageSources().generic(), 40f);
        helper.assertTrue(d.hits() == 2, "el segundo golpe seguido no contó: " + d.hits());
        d.setDefenseStep(TrainingDummyEntity.DEF_STEPS.length - 1);
        d.hurt(helper.getLevel().damageSources().generic(), 40f);
        helper.assertTrue(d.hits() == 1 && d.lastHit() < raw / 2, "la DEF alta no redujo el daño: " + d.lastHit() + " vs " + raw);
        d.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 20)
    public static void recipeIsHayOverArmorStand(GameTestHelper helper) {
        var h = helper.getLevel().getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "training_dummy"));
        helper.assertTrue(h.isPresent(), "la receta zenkai:training_dummy no carga");
        helper.succeed();
    }

    /** El muñeco espejo de «/zenkai debug dummy» cuenta como jugador y conserva el cuerpo exacto que copia. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void debugMirrorCountsAsPlayer(GameTestHelper helper) {
        var shadow = helper.spawnWithNoFreeWill(ModEntities.SHADOW_CLONE.get(), new Vec3(2.5, 2.0, 2.5));
        helper.assertTrue(!com.hmc.zenkai.feature.combat.DefenseCurve.countsAsPlayer(shadow), "una Sombra normal es un NPC");
        shadow.setPlayerForm(2.0);
        helper.assertTrue(com.hmc.zenkai.feature.combat.DefenseCurve.countsAsPlayer(shadow)
                && com.hmc.zenkai.feature.combat.DefenseCurve.statMultiplierOf(shadow) == 2.0, "espejo ×2");
        var stats = shadow.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.ENTITY_STATS.get());
        stats.mirrorPlayer(1000, 500, 800, 5620, shadow);
        helper.assertTrue(stats.getBodyMax() == 5620 && stats.getBody() == 5620 && stats.computeMeleeFinal() == 1000,
                "cuerpo y ataque exactos, salió " + stats.getBodyMax() + " / " + stats.computeMeleeFinal());
        helper.succeed();
    }
}
