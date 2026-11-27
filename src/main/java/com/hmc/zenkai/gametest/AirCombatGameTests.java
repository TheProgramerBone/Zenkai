package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ai.AirCombatBrain;
import com.hmc.zenkai.feature.combat.entity.AirCombatParams;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.Set;

/**
 * Cerebro del vuelo de combate de los NPC (P3.1 del plan de auditorías). Un NPC volador (el ángel, ficha con can_fly) contra un
 * blanco quieto flotando; el tiempo se avanza A MANO (brain.tick + move) para que sea exacto y no dependa de la carga del servidor.
 *  - El ciclo de anime: órbita → embestida → pegado → retirada → órbita.
 *  - La embestida se PARA en el radio de golpe: nunca atraviesa ni se pasa de largo.
 *  - La órbita no se abre en espiral (se queda cerca de su radio).
 *  - En la frontera de distancia no tiembla entre acercarse y orbitar (histéresis).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class AirCombatGameTests {
    private AirCombatGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void airBrainRunsTheAnimeCycleWithoutOvershooting(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(ModEntities.ANGEL.get(), new Vec3(2.5, 6.0, 2.5));
        Zombie target = floatingTarget(helper, new Vec3(2.5, 6.0, 10.5));
        mob.setTarget(target);
        AirCombatBrain brain = new AirCombatBrain(mob);
        AirCombatParams params = new AirCombatParams(6.0, 1.0, 1, 0.0, 1.0);

        Set<String> seen = new HashSet<>();
        double minDist = Double.MAX_VALUE;
        for (int i = 0; i < 400; i++) {
            brain.tick(params);
            mob.move(MoverType.SELF, mob.getDeltaMovement());
            String ph = brain.phaseName();
            seen.add(ph);
            if (ph.equals("CLOSE")) brain.onAttack();   // un golpe acertado: con combo_hits 1, se retira
            minDist = Math.min(minDist, mob.distanceTo(target));
            if (seen.contains("RETREAT") && ph.equals("ORBIT") && seen.contains("CLOSE")) break;
        }
        mob.discard();
        target.discard();
        helper.assertTrue(seen.contains("ENGAGE"), "nunca se lanzó a por el objetivo: " + seen);
        helper.assertTrue(seen.contains("CLOSE"), "la embestida nunca llegó a distancia de golpe: " + seen);
        helper.assertTrue(seen.contains("RETREAT"), "tras el combo no se retiró: " + seen);
        helper.assertTrue(minDist >= 0.9, "se metió dentro del objetivo / se pasó de largo (distancia mínima " + minDist + ")");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void orbitStaysNearItsRadius(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(ModEntities.ANGEL.get(), new Vec3(2.5, 6.0, 2.5));
        Zombie target = floatingTarget(helper, new Vec3(2.5, 6.0, 9.5));
        mob.setTarget(target);
        AirCombatBrain brain = new AirCombatBrain(mob);
        // Agresividad 0: orbita 100 ticks antes de lanzarse; se mide la órbita entre el tick 40 (asentada) y el 95.
        AirCombatParams params = new AirCombatParams(7.0, 0.0, 3, 0.0, 1.0);
        double lo = Double.MAX_VALUE, hi = 0;
        for (int i = 0; i < 95; i++) {
            brain.tick(params);
            mob.move(MoverType.SELF, mob.getDeltaMovement());
            if (i >= 40 && brain.phaseName().equals("ORBIT")) {
                double d = mob.distanceTo(target);
                lo = Math.min(lo, d);
                hi = Math.max(hi, d);
            }
        }
        mob.discard();
        target.discard();
        helper.assertTrue(lo > 4.0 && hi < 11.5, "la órbita se sale de su radio (7): entre " + lo + " y " + hi);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void distanceBandsDoNotJitter(GameTestHelper helper) {
        var mob = helper.spawnWithNoFreeWill(ModEntities.ANGEL.get(), new Vec3(2.5, 6.0, 1.5));
        // A 14 bloques: entre la salida (12) y la entrada (16) de la banda «lejos».
        Zombie target = floatingTarget(helper, new Vec3(2.5, 6.0, 15.5));
        mob.setTarget(target);
        AirCombatBrain brain = new AirCombatBrain(mob);
        AirCombatParams params = new AirCombatParams(7.0, 0.0, 3, 0.0, 1.0);
        int changes = 0;
        String last = brain.phaseName();
        for (int i = 0; i < 60; i++) {
            brain.tick(params);
            // Sin mover al NPC: la distancia se queda en la zona de histéresis y la fase no debe saltar.
            String ph = brain.phaseName();
            if (!ph.equals(last)) changes++;
            last = ph;
        }
        mob.discard();
        target.discard();
        helper.assertTrue(changes <= 1, "la fase saltó " + changes + " veces quieta en la frontera de distancia");
        helper.succeed();
    }

    private static Zombie floatingTarget(GameTestHelper helper, Vec3 rel) {
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, rel);
        z.setNoGravity(true);
        return z;
    }
}
