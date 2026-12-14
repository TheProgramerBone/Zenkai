package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.technique.AbsorbMassEntity;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import com.hmc.zenkai.feature.race.MajinCatalog;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** La Absorción del Majin: a quién no se puede tragar, el catálogo de presas y la masa. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MajinAbsorptionGameTests {
    private MajinAbsorptionGameTests() {}

    private static ServerPlayer strongMajin(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.MAJIN);
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) att.setAttribute(a, 500);
        return sp;
    }

    private static void refused(GameTestHelper helper, ServerPlayer sp, EntityType<? extends LivingEntity> type) {
        LivingEntity e = helper.spawn(type, 1, 2, 1);
        helper.assertTrue(MajinAbsorption.refusal(sp, e) != null, "no se debe poder absorber: " + type);
        e.discard();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mastersStandsAndDragonAreNeverPrey(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        refused(helper, sp, ModEntities.KAMI.get());
        refused(helper, sp, ModEntities.KORIN.get());
        refused(helper, sp, ModEntities.YEMMA.get());
        refused(helper, sp, EntityType.ARMOR_STAND);
        refused(helper, sp, EntityType.ENDER_DRAGON);
        refused(helper, sp, EntityType.WITHER);   // jefe sano: ni con dominio
        LivingEntity zombie = helper.spawn(EntityType.ZOMBIE, 1, 2, 1);
        helper.assertTrue(MajinAbsorption.refusal(sp, zombie) == null, "un zombi dominado sí se absorbe");
        zombie.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void catalogPaysOncePerType(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        MajinAbsorption.Prey spider = new MajinAbsorption.Prey(EntityType.SPIDER, Component.literal("a"), 1L);
        MajinAbsorption.reward(sp, spider);
        MajinAbsorption.reward(sp, spider);
        helper.assertTrue(att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY) == 2,
                "una araña da +2 DEX una sola vez: " + att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY));
        helper.assertTrue(att.getAttributeWithArmor(ZenkaiAttributes.DEXTERITY) == 502, "entra en la capa de atributos");
        helper.assertTrue(att.flags().getAbsorbMass() == 0, "una presa diminuta no da masa");

        att.setRace(Race.HUMAN);
        helper.assertTrue(MajinCatalog.compute(att).isEmpty(), "solo cuenta siendo Majin");
        att.setRace(Race.MAJIN);
        MajinCatalog.refresh(sp);
        MajinCatalog.forgetCreatures(sp);
        helper.assertTrue(att.flags().getAbsorbedTypes().isEmpty() && att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY) == 2,
                "olvidar las criaturas conserva los puntos");
        MajinAbsorption.reward(sp, spider);
        helper.assertTrue(att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY) == 4, "la araña vuelve a ser nueva y suma otra vez");
        var reloaded = new com.hmc.zenkai.feature.player.PlayerStateFlags();
        reloaded.load(att.flags().save());
        helper.assertTrue(reloaded.getAbsorbedPoints().get(ZenkaiAttributes.DEXTERITY) == 4, "los puntos se guardan");
        MajinCatalog.forget(sp);
        helper.assertTrue(att.flags().getAbsorbedPoints().isEmpty() && att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY) == 0,
                "el borrón entero quita también los puntos");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void worthyPreyGivesMass(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        MajinAbsorption.reward(sp, new MajinAbsorption.Prey(EntityType.ZOMBIE, Component.literal("a"), att.getPowerLevel()));
        helper.assertTrue(att.flags().getAbsorbMass() == 1, "una presa digna da una pila");
        helper.succeed();
    }

    /** El recorrido entero: la masa vuela, envuelve (la presa encoge), se la lleva viva y muere al llegar al Majin. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void massWrapsEatsAndReturns(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 2, 1.5)));
        net.minecraft.world.entity.monster.Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        float height = zombie.getBbHeight();
        AbsorbMassEntity mass = new AbsorbMassEntity(ModEntities.ABSORB_MASS.get(), helper.getLevel());
        // Nace encima de la presa y sin velocidad: el área del test tiene barreras alrededor y el vuelo chocaría.
        mass.configure(sp, 20, net.minecraft.world.phys.Vec3.ZERO, 0xF2A0C4);
        mass.setPos(zombie.position().add(0, 0.8, 0));
        helper.getLevel().addFreshEntity(mass);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(zombie.isAlive() && AbsorbMassEntity.isCocooned(zombie), "a media absorción: vivo y envuelto");
            helper.assertTrue(zombie.getBbHeight() < height, "la presa encoge");
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(!zombie.isAlive(), "absorbido");
            helper.assertTrue(mass.isRemoved(), "la masa ya volvió");
            helper.assertTrue(PlayerStatsAttachment.get(sp).flags().getAbsorbedTypes().contains("minecraft:zombie"),
                    "el zombi entra en el catálogo al volver la masa");
            sp.discard();
            helper.succeed();
        });
    }

    /** Cortada ya de camino, la presa vuelve viva a donde estaba: como si no la hubiera absorbido. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void interruptedCarryReturnsThePrey(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 2, 30.5)));   // lejos: el viaje dura
        net.minecraft.world.entity.monster.Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        net.minecraft.world.phys.Vec3 origin = zombie.position();
        AbsorbMassEntity mass = new AbsorbMassEntity(ModEntities.ABSORB_MASS.get(), helper.getLevel());
        mass.configure(sp, 20, net.minecraft.world.phys.Vec3.ZERO, 0xF2A0C4);
        mass.setPos(zombie.position().add(0, 0.8, 0));
        sp.setPos(origin.add(0, 0, 20));
        helper.getLevel().addFreshEntity(mass);
        helper.runAfterDelay(55, () -> {
            helper.assertTrue(zombie.isAlive() && mass.phase() == AbsorbMassEntity.RETURNING,
                    "de camino sigue viva: fase=" + mass.phase());
            helper.assertTrue(zombie.position().distanceTo(origin) > 2, "viaja con la masa: " + zombie.position());
            mass.discard();
            helper.assertTrue(zombie.isAlive() && zombie.position().distanceTo(origin) < 0.1, "vuelve a su sitio");
            helper.assertTrue(!zombie.noPhysics && !AbsorbMassEntity.isCocooned(zombie), "libre");
            helper.assertTrue(PlayerStatsAttachment.get(sp).flags().getAbsorbedTypes().isEmpty(), "sin premio");
            sp.discard();
            helper.succeed();
        });
    }

    /** Si la masa se pierde a medias (golpe fuerte, dueño fuera), la presa recupera su tamaño. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void droppedCocoonFreesThePrey(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 2, 1.5)));
        net.minecraft.world.entity.monster.Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 1);
        float height = zombie.getBbHeight();
        AbsorbMassEntity mass = new AbsorbMassEntity(ModEntities.ABSORB_MASS.get(), helper.getLevel());
        // Nace encima de la presa y sin velocidad: el área del test tiene barreras alrededor y el vuelo chocaría.
        mass.configure(sp, 20, net.minecraft.world.phys.Vec3.ZERO, 0xF2A0C4);
        mass.setPos(zombie.position().add(0, 0.8, 0));
        helper.getLevel().addFreshEntity(mass);
        helper.runAfterDelay(20, mass::discard);
        helper.runAfterDelay(22, () -> {
            helper.assertTrue(zombie.isAlive() && !AbsorbMassEntity.isCocooned(zombie), "libre");
            helper.assertTrue(Math.abs(zombie.getBbHeight() - height) < 0.01f, "tamaño normal");
            sp.discard();
            helper.succeed();
        });
    }

    /** Una masa que no acierta a nadie se queda en el suelo, se acerca a la presa y la envuelve. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void missedMassCrawlsToPrey(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(0.5, 2, 0.5)));
        for (int x = 0; x < 5; x++) {
            for (int z = 0; z < 5; z++) helper.setBlock(x, 1, z, net.minecraft.world.level.block.Blocks.STONE);
        }
        net.minecraft.world.entity.monster.Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 3, 2, 3);
        AbsorbMassEntity mass = new AbsorbMassEntity(ModEntities.ABSORB_MASS.get(), helper.getLevel());
        mass.configure(sp, 0, net.minecraft.world.phys.Vec3.ZERO, 0xF2A0C4);   // alcance agotado: cae ya
        mass.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.0, 2, 1.0)));
        helper.getLevel().addFreshEntity(mass);
        helper.succeedWhen(() -> {
            helper.assertTrue(!zombie.isAlive(), "fase=" + mass.phase() + " pos=" + mass.position() + " zombi=" + zombie.position());
            sp.discard();
        });
    }

    /** Sin entrada en el data map, los puntos salen de las estadísticas base de la criatura. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void unlistedPreyYieldsByItsStats(GameTestHelper helper) {
        var tank = MajinCatalog.derive(100, 3, 0.2, false, true);
        helper.assertTrue(tank.get(ZenkaiAttributes.CONSTITUTION) == 4 && tank.get(ZenkaiAttributes.STRENGTH) == 2, "tanque: " + tank);
        var flier = MajinCatalog.derive(10, 0, 0.2, true, false);
        helper.assertTrue(flier.equals(java.util.Map.of(ZenkaiAttributes.DEXTERITY, 1)), "volador pacífico: " + flier);
        var plain = MajinCatalog.derive(10, 0, 0.2, false, false);
        helper.assertTrue(plain.equals(java.util.Map.of(ZenkaiAttributes.CONSTITUTION, 1)), "sin nada destacable: " + plain);
        // Vanilla sin entrada en la lista: se leen sus atributos de verdad.
        var rabbit = MajinCatalog.yieldFor(EntityType.RABBIT);
        helper.assertTrue(rabbit.containsKey(ZenkaiAttributes.DEXTERITY), "el conejo corre: " + rabbit);
        var zoglin = MajinCatalog.yieldFor(EntityType.ZOGLIN);
        helper.assertTrue(zoglin.containsKey(ZenkaiAttributes.STRENGTH) && zoglin.containsKey(ZenkaiAttributes.CONSTITUTION),
                "el zoglin pega y aguanta: " + zoglin);
        helper.succeed();
    }
}
