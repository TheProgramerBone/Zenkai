package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.SaibamanNestBlockEntity;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import com.hmc.zenkai.feature.combat.HumanMeteor;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModGameRules;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Meteorito humano (P5.1) y Nido de Saibaman. Los cráteres se prueban con un NPC como atacante (cerdo contra cerdo); la
 * gamerule se cambia y se restaura dentro de cada prueba, así que van en lotes propios. Las zonas protegidas se prueban en
 * juego: dependen de estructuras generadas.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HumanMeteorGameTests {
    private HumanMeteorGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_dirt")
    public static void meteorGoesThroughSoftBlocksWithoutDrops(GameTestHelper helper) {
        throwAt(helper, Blocks.DIRT, true, (wallLeft, gap) -> {
            helper.assertTrue(wallLeft < 9, "no atravesó nada de la pared de tierra");
            AABB area = new AABB(helper.absolutePos(BlockPos.ZERO)).inflate(10);
            helper.assertTrue(helper.getLevel().getEntitiesOfClass(ItemEntity.class, area).isEmpty(), "soltó objetos");
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_obsidian")
    public static void meteorStopsAtHardBlocks(GameTestHelper helper) {
        throwAt(helper, Blocks.OBSIDIAN, true, (wallLeft, gap) -> {
            helper.assertTrue(wallLeft == 9, "rompió obsidiana");
            helper.assertTrue(!Double.isNaN(gap), "no cobró el choque contra la pared");
            helper.assertTrue(gap < 0.4, "se frenó en el aire, a " + gap + " bloques de la pared");
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_no_griefing")
    public static void meteorWithoutGriefingTouchesNoBlocks(GameTestHelper helper) {
        throwAt(helper, Blocks.DIRT, false, (wallLeft, gap) -> {
            helper.assertTrue(wallLeft == 9, "con la gamerule apagada se rompieron bloques");
            helper.assertTrue(!Double.isNaN(gap), "no cobró el choque contra la pared");
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_forget")
    public static void meteorForgetsAVictimThatLeaves(GameTestHelper helper) {
        Pig attacker = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(0.5, 2.0, 0.5));
        Pig victim = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(2.5, 2.0, 2.5));
        HumanMeteor.launch(victim, attacker, new Vec3(0, 1, 0), 8, (v, o, f) -> {});
        var id = victim.getUUID();
        victim.discard();   // descargada o llevada a otra dimensión: ya no está en este nivel
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(!HumanMeteor.isFlying(id), "el vuelo se quedó vigilado para siempre");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_floor")
    public static void craterOnTheFloorStaysOpen(GameTestHelper helper) {
        for (int x = 0; x < 6; x++) {
            for (int z = 0; z < 6; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.BEDROCK);
                helper.setBlock(new BlockPos(x, 2, z), Blocks.DIRT);
            }
        }
        Pig attacker = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(0.5, 3.0, 0.5));
        HumanMeteor.strike(helper.getLevel(), attacker, helper.absoluteVec(new Vec3(3, 2.7, 3)), 2.2);
        // Pasado el vuelo de los escombros: ninguno puede haberse vuelto a colocar.
        helper.runAfterDelay(50, () -> {
            int holes = 0;
            for (int x = 0; x < 6; x++) {
                for (int z = 0; z < 6; z++) if (helper.getBlockState(new BlockPos(x, 2, z)).isAir()) holes++;
            }
            attacker.discard();
            helper.assertTrue(holes >= 8, "el cráter apenas se nota: " + holes + " huecos");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "stunned_mob")
    public static void stunnedMobCannotHit(GameTestHelper helper) {
        var zombie = ZenkaiGameTestHelpers.prepare(helper.spawn(EntityType.ZOMBIE, new Vec3(2.5, 2.0, 2.5)));
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(3.0, 2.0, 2.5));
        com.hmc.zenkai.feature.combat.StunState.hold(zombie, 100);
        float before = pig.getHealth();
        zombie.doHurtTarget(pig);
        float after = pig.getHealth();
        zombie.discard();
        pig.discard();
        helper.assertTrue(after == before, "un mob sujeto hizo daño: " + before + " -> " + after);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "meteor_distance")
    public static void launchDistanceGrowsWithPowerRatio(GameTestHelper helper) {
        double[][] table = {{0.5, 4}, {1, 8}, {2, 16}, {5, 32}, {10, 48}, {1000, 48}};
        for (double[] row : table) {
            double got = HumanMeteor.distanceFor(row[0]);
            helper.assertTrue(Math.abs(got - row[1]) < 1.0e-6, "razón " + row[0] + ": " + got + " en vez de " + row[1]);
        }
        helper.assertTrue(com.hmc.zenkai.feature.combat.ImpactFx.hasSmoke(2.5)
                && !com.hmc.zenkai.feature.combat.ImpactFx.hasSmoke(2.4), "el humo no sigue el radio");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "saibaman_nest")
    public static void saibamanNestHatchesTaggedSaibamen(GameTestHelper helper) {
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        BlockPos nest = new BlockPos(2, 2, 2);
        helper.setBlock(nest, ModBlocks.SAIBAMAN_NEST.get());
        SaibamanNestBlockEntity be = helper.getBlockEntity(nest);
        helper.assertTrue(be.hatch(helper.getLevel()), "no brotó con sitio de sobra");
        var born = helper.getLevel().getEntitiesOfClass(SaibamanEntity.class,
                new AABB(helper.absolutePos(nest)).inflate(6));
        helper.assertTrue(!born.isEmpty(), "no hay Saibaman junto al nido");
        helper.assertTrue(born.stream().allMatch(s -> s.getTags().contains(SaibamanNestBlockEntity.NEST_BORN_TAG)),
                "el nacido no lleva la etiqueta que le quita las semillas");
        born.forEach(net.minecraft.world.entity.Entity::discard);
        helper.succeed();
    }

    private interface Check {
        /** {@code gap}: hueco entre el lanzado y la cara de la pared al estrellarse; NaN = no se estrelló. */
        void run(int wallLeft, double gap);
    }

    /** Pared de 3 × 3 en x = 3 y un cerdo lanzado contra ella desde x = 1. */
    private static void throwAt(GameTestHelper helper, Block wall, boolean griefing, Check check) {
        var rules = helper.getLevel().getGameRules();
        boolean before = rules.getBoolean(ModGameRules.ENABLE_KI_GRIEFING);
        rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(griefing, helper.getLevel().getServer());
        for (int y = 2; y <= 4; y++) {
            for (int z = 1; z <= 3; z++) helper.setBlock(new BlockPos(3, y, z), wall);
        }
        Pig attacker = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(0.5, 2.0, 0.5));
        attacker.setNoGravity(true);
        Pig victim = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(1.5, 2.5, 2.5));
        Vec3 v = helper.absoluteVec(new Vec3(1, 0, 0)).subtract(helper.absoluteVec(Vec3.ZERO)).scale(1.4).add(0, 0.2, 0);
        double wallX = helper.absolutePos(new BlockPos(3, 2, 2)).getX();
        double[] gap = {Double.NaN};
        HumanMeteor.launch(victim, attacker, v, 8, (hit, other, force) -> gap[0] = wallX - hit.getBoundingBox().maxX);
        helper.runAfterDelay(30, () -> {
            int left = 0;
            for (int y = 2; y <= 4; y++) {
                for (int z = 1; z <= 3; z++) {
                    if (helper.getBlockState(new BlockPos(3, y, z)).is(wall)) left++;
                }
            }
            rules.getRule(ModGameRules.ENABLE_KI_GRIEFING).set(before, helper.getLevel().getServer());
            attacker.discard();
            victim.discard();
            check.run(left, gap[0]);
            helper.succeed();
        });
    }
}
