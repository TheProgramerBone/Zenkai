package com.hmc.zenkai.gametest;

import com.hmc.zenkai.feature.skilltree.SkillTreeData;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.technique.AbsorbMassEntity;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import com.hmc.zenkai.feature.race.MajinCandyBeam;
import com.hmc.zenkai.feature.race.MajinMarks;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes;
import com.hmc.zenkai.feature.technique.InnateTechniques;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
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
        helper.assertTrue(att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY) == 2, "el catálogo paga AL INSTANTE, sin digerir");
        MajinAbsorption.reward(sp, spider);
        helper.assertTrue(att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY) == 2,
                "una araña da +2 DEX una sola vez: " + att.getAbsorbBonus(ZenkaiAttributes.DEXTERITY));
        helper.assertTrue(att.getAttributeWithArmor(ZenkaiAttributes.DEXTERITY) == 502, "entra en la capa de atributos");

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

    /** Sin tope de poder: lo que manda es la vida (30 %, jefes 25 %). Y tragar mata también a un jefe, y alimenta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void weakenedStrongerPreyCanBeSwallowed(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        for (ZenkaiAttributes a : ZenkaiAttributes.values()) PlayerStatsAttachment.get(sp).setAttribute(a, 1);
        LivingEntity boss = helper.spawn(EntityType.WARDEN, 1, 2, 1);
        long mine = PlayerStatsAttachment.get(sp).getPowerLevel();
        helper.assertTrue(MajinAbsorption.powerLevelOf(boss) > mine * 1.5, "la prueba pide una presa mucho más fuerte");
        boss.setHealth(boss.getMaxHealth() * 0.28f);
        helper.assertTrue(MajinAbsorption.refusal(sp, boss) != null, "un jefe al 28 % aún no");
        boss.setHealth(boss.getMaxHealth() * 0.24f);
        helper.assertTrue(MajinAbsorption.refusal(sp, boss) == null, "un jefe al 24 % sí, por fuerte que sea");
        MajinAbsorption.Prey prey = MajinAbsorption.consume(sp, boss);
        helper.assertTrue(prey != null && !boss.isAlive(), "tragarlo debe matarlo");
        sp.getFoodData().setFoodLevel(2);
        MajinAbsorption.reward(sp, prey);
        helper.assertTrue(sp.getFoodData().getFoodLevel() == 2, "el premio solo no alimenta (el dulce ya trae su comida)");
        MajinAbsorption.feed(sp, prey);
        helper.assertTrue(sp.getFoodData().getFoodLevel() == 20, "un jefe llena la barra de comida: " + sp.getFoodData().getFoodLevel());
        sp.discard();
        helper.succeed();
    }

    /** A los jugadores se les cuenta por raza: cada una paga una vez. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void playersPayOncePerRace(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        for (Race race : new Race[] {Race.SAIYAN, Race.SAIYAN, Race.HUMAN}) {
            MajinAbsorption.reward(sp, new MajinAbsorption.Prey(EntityType.PLAYER, Component.literal("a"), 1L, race));
        }
        helper.assertTrue(att.getAbsorbBonus(ZenkaiAttributes.WILLPOWER) == 10,
                "dos razas, dos bonos: " + att.getAbsorbBonus(ZenkaiAttributes.WILLPOWER));
        sp.discard();
        helper.succeed();
    }

    /** Las marcas sobre la presa: se puede tragar y aún debe su bono; la segunda se apaga al cobrarlo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void preyMarksFollowRuleAndCatalog(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        LivingEntity zombie = helper.spawn(EntityType.ZOMBIE, 1, 2, 1);
        sp.setPos(zombie.position());
        int both = MajinMarks.CATCHABLE | MajinMarks.BONUS;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.consumeEnergy(att.getEnergy());
        helper.assertTrue(MajinMarks.marks(sp, zombie, PhysicalTechnique.ABSORB) == MajinMarks.BONUS, "sin ki no hay gota");
        att.addEnergy(att.getEnergyMax());
        att.addStamina(att.getStaminaMax());
        helper.assertTrue(MajinMarks.marks(sp, zombie, PhysicalTechnique.ABSORB) == both, "zombi nuevo y dominado: las dos");
        MajinCatalog.record(sp, EntityType.ZOMBIE);
        helper.assertTrue(MajinMarks.marks(sp, zombie, PhysicalTechnique.ABSORB) == MajinMarks.CATCHABLE,
                "cobrado el bono solo queda la gota");
        double tap = PhysicalTechnique.ABSORB.range();
        sp.setPos(zombie.position().add(tap - 1, 0, 0));
        helper.assertTrue(MajinMarks.marks(sp, zombie, PhysicalTechnique.ABSORB) == MajinMarks.CATCHABLE,
                "dentro del alcance de un toque la gota va llena");
        sp.setPos(zombie.position().add(tap + 3, 0, 0));
        helper.assertTrue(MajinMarks.marks(sp, zombie, PhysicalTechnique.ABSORB) == (MajinMarks.CATCHABLE | MajinMarks.FAR),
                "más allá de un toque la gota va apagada");
        sp.setPos(zombie.position());
        LivingEntity wither = helper.spawn(EntityType.WITHER, 1, 2, 1);
        helper.assertTrue(MajinMarks.marks(sp, wither, PhysicalTechnique.CANDY_BEAM) == MajinMarks.BONUS,
                "a un jefe sano no se le puede tragar, pero sigue debiendo el bono");
        LivingEntity stand = helper.spawn(EntityType.ARMOR_STAND, 1, 2, 1);
        helper.assertTrue(MajinMarks.marks(sp, stand, PhysicalTechnique.ABSORB) == 0, "lo intocable no lleva marcas");
        zombie.discard();
        wither.discard();
        stand.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void barFillsOnlyWithNewTypes(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.flags().setSatiety(0);
        var zombie = new MajinAbsorption.Prey(EntityType.ZOMBIE, Component.literal("a"), 1L);
        MajinAbsorption.reward(sp, zombie);
        double first = att.flags().getSatiety();
        helper.assertTrue(first > 0, "un tipo nuevo llena la barra: " + first);
        MajinAbsorption.reward(sp, zombie);
        helper.assertTrue(Math.abs(att.flags().getSatiety() - first * 1.1) < 1e-9, "repetir el tipo da una décima parte");
        att.flags().setSatiety(0);
        sp.discard();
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

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void cloudsShadowsAndBodiesAreImmune(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        refused(helper, sp, ModEntities.KINTOUN.get());
        refused(helper, sp, ModEntities.SHADOW_KINTOUN.get());
        refused(helper, sp, ModEntities.SHADOW_CLONE.get());
        helper.assertTrue(ModEntities.PLAYER_BODY.get().is(ModTags.EntityTypes.ABSORB_IMMUNE),
                "los cuerpos de jugador están vetados");
        sp.discard();
        helper.succeed();
    }

    /** El rayo paraliza, convierte y deja el dulce según el PL; a un jefe solo le hace daño. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void candyBeamTurnsPreyIntoSweetsButNotBosses(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        var wither = helper.spawnWithNoFreeWill(EntityType.WITHER, 1, 2, 1);
        wither.setHealth(1);
        helper.assertTrue(!MajinCandyBeam.strike(sp, wither, 0) && !MajinCandyBeam.isTurning(wither), "un jefe no se convierte");
        wither.discard();
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        var box = zombie.getBoundingBox().inflate(2);
        helper.assertTrue(MajinCandyBeam.strike(sp, zombie, 0), "el zombi sí");
        helper.assertTrue(zombie.isAlive() && MajinCandyBeam.isTurning(zombie) && StunState.isStunned(zombie),
                "primero queda paralizado");
        helper.runAfterDelay(MajinCandyBeam.TURN_TICKS + 5, () -> {
            helper.assertTrue(!zombie.isAlive() && zombie.isRemoved(), "convertido, sin cadáver");
            var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, box,
                    i -> i.getItem().is(ModItems.MAJIN_CANDY.get()));
            helper.assertTrue(drops.size() == 1, "presa flaca: caramelo: " + drops.size());
            helper.assertTrue(PlayerStatsAttachment.get(sp).flags().getAbsorbedTypes().isEmpty(), "el rayo no suma al catálogo");
            // El dulce lleva la presa: otro Majin solo saca masa; quien lo hizo cobra la especie.
            ItemStack sweet = drops.getFirst().getItem();
            helper.assertTrue(sweet.has(ModDataComponents.PREY_SWEET.get()), "especie sin cobrar: el dulce la guarda");
            ServerPlayer other = strongMajin(helper);
            sweet.copy().getItem().finishUsingItem(sweet.copy(), helper.getLevel(), other);
            helper.assertTrue(PlayerStatsAttachment.get(other).flags().getAbsorbedTypes().isEmpty(), "a otro Majin no le da la presa");
            ItemStack given = sweet.copy();
            given.getItem().inventoryTick(given, helper.getLevel(), other, 0, false);
            helper.assertTrue(ItemStack.isSameItemSameComponents(given, new ItemStack(ModItems.MAJIN_CANDY.get())),
                    "en manos de otro se apila con los corrientes");
            sweet.getItem().finishUsingItem(sweet.copy(), helper.getLevel(), sp);
            helper.assertTrue(PlayerStatsAttachment.get(sp).flags().getAbsorbedTypes().contains("minecraft:zombie"),
                    "quien lo hizo cobra la presa");
            sweet.getItem().inventoryTick(sweet, helper.getLevel(), sp, 0, false);
            helper.assertTrue(!sweet.has(ModDataComponents.PREY_SWEET.get()), "cobrada la especie, el otro igual ya es corriente");
            drops.getFirst().discard();
            other.discard();
            sp.discard();
            helper.succeed();
        });
    }

    /** Golpear al Majin durante la conversión la corta: la presa queda viva y libre. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void hittingTheMajinBreaksTheCandyBeam(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody(att.getBodyMax());
        var zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 2, 2, 2);
        helper.assertTrue(MajinCandyBeam.strike(sp, zombie, 0), "empieza");
        helper.runAfterDelay(5, () -> att.setBody(att.getBodyMax() / 2));
        helper.runAfterDelay(MajinCandyBeam.TURN_TICKS + 5, () -> {
            helper.assertTrue(zombie.isAlive() && !MajinCandyBeam.isTurning(zombie) && !StunState.isStunned(zombie), "libre");
            zombie.discard();
            sp.discard();
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void candyPaysPreyOnlyToItsMaker(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var candy = ModItems.MAJIN_CANDY.get();
        att.flags().clearAbsorbedTypes();
        candy.finishUsingItem(new ItemStack(candy), helper.getLevel(), sp);
        helper.assertTrue(att.flags().getAbsorbedTypes().isEmpty(), "un dulce corriente no da presa");
        att.setRace(Race.HUMAN);
        sp.getFoodData().setFoodLevel(10);
        var stack = new ItemStack(candy, 2);
        candy.finishUsingItem(stack, helper.getLevel(), sp);
        helper.assertTrue(sp.getFoodData().getFoodLevel() == 14 && stack.getCount() == 1, "pero la alimenta");
        sp.discard();
        helper.succeed();
    }

    /** Absorción y rayo se aprenden en el árbol (el rayo detrás de la Absorción) y se olvidan al perder el nodo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void majinTechniquesComeFromTreeNodes(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var absorb = PhysicalTechnique.ABSORB;
        var beam = PhysicalTechnique.CANDY_BEAM;
        InnateTechniques.ensure(sp, att);
        helper.assertTrue(!att.techniques().isUnlocked(absorb) && !att.techniques().isUnlocked(beam), "no se regalan");
        var absorbNode = SkillTreeNodes.find(Race.MAJIN, SkillTreeData.forTechnique("absorb").node());
        var beamNode = SkillTreeNodes.find(Race.MAJIN, SkillTreeData.forTechnique("candy_beam").node());
        helper.assertTrue(absorbNode != null && beamNode != null, "los dos nodos están en el árbol Majin");
        att.addTP(100_000);
        helper.assertTrue(SkillTreeNodes.evaluate(sp, beamNode).state() == SkillTreeNodes.State.LOCKED, "el rayo pide la Absorción");
        helper.assertTrue(SkillTreeNodes.evaluate(sp, absorbNode).purchasable(), "la Absorción se puede comprar");
        att.skillTree().setOwned(absorbNode.id(), 1);
        helper.assertTrue(SkillTreeNodes.evaluate(sp, beamNode).purchasable(), "y con ella basta para el rayo");
        helper.assertTrue(MajinCandyBeam.sweetsFrom(EntityType.CHICKEN) == 1 && MajinCandyBeam.sweetsFrom(EntityType.COW) == 2
                && MajinCandyBeam.sweetsFrom(EntityType.RAVAGER) == 4, "dulces por tamaño");
        helper.assertTrue(MajinCandyBeam.isChocolate(EntityType.ENDERMAN) && !MajinCandyBeam.isChocolate(EntityType.COW), "chocolate por especie");
        att.skillTree().setOwned(beamNode.id(), 1);
        InnateTechniques.ensure(sp, att);
        helper.assertTrue(att.techniques().isUnlocked(absorb) && att.techniques().isUnlocked(beam), "comprados, se tienen");
        att.skillTree().clear();
        InnateTechniques.ensure(sp, att);
        helper.assertTrue(!att.techniques().isUnlocked(absorb) && !att.techniques().isUnlocked(beam), "sin nodo, se olvidan");
        sp.discard();
        helper.succeed();
    }

    /** Un jugador sano tragado muere de verdad (no queda derribado) y hay premio. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void swallowedPlayerDiesOutright(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        ServerPlayer victim = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        // Recién entrado un jugador es invulnerable unos segundos.
        helper.runAfterDelay(80, () -> {
            var prey = MajinAbsorption.consume(sp, victim);
            helper.assertTrue(prey != null, "hay premio");
            helper.assertTrue(!victim.isAlive(), "muerto");
            helper.assertTrue(!PlayerStatsAttachment.get(victim).flags().isDowned(), "sin derribado");
            victim.discard();
            sp.discard();
            helper.succeed();
        });
    }

    /** Un slime o un cubo de magma grande, tragado o vuelto dulce, desaparece entero: sin crías. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void swallowedSlimesDoNotSplit(GameTestHelper helper) {
        ServerPlayer sp = strongMajin(helper);
        var slime = helper.spawnWithNoFreeWill(EntityType.SLIME, 1, 2, 1);
        slime.setSize(4, true);
        var cube = helper.spawnWithNoFreeWill(EntityType.MAGMA_CUBE, 3, 2, 3);
        cube.setSize(4, true);
        var box = slime.getBoundingBox().minmax(cube.getBoundingBox()).inflate(4);
        helper.assertTrue(MajinCandyBeam.strike(sp, cube, 0), "el cubo se deja convertir");
        helper.assertTrue(MajinAbsorption.consume(sp, slime) != null, "el slime se traga");
        helper.runAfterDelay(MajinCandyBeam.TURN_TICKS + 30, () -> {
            var left = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.monster.Slime.class, box,
                    x -> x.isAlive());
            helper.assertTrue(left.isEmpty(), "no quedan crías: " + left.size());
            helper.getLevel().getEntitiesOfClass(ItemEntity.class, box).forEach(ItemEntity::discard);
            sp.discard();
            helper.succeed();
        });
    }
}
