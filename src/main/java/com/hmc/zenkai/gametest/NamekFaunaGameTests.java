package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock;
import com.hmc.zenkai.content.entity.TRexEntity;
import com.hmc.zenkai.content.entity.namek.NamekFrogEntity;
import com.hmc.zenkai.content.entity.namek.NamekFishEntity;
import com.hmc.zenkai.content.entity.namek.NamekFishVariant;
import com.hmc.zenkai.feature.namekfish.NamekFishing;
import com.hmc.zenkai.content.entity.namek.NamekFrogVariant;
import com.hmc.zenkai.content.entity.namek.NamekSauropodEntity;
import com.hmc.zenkai.content.entity.namek.NamekTadpoleEntity;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;

/** Fauna de Namek y el T-Rex: saurópodo (baya, cría, defensa de la cría) y rana (huevos, renacuajo, cubeta), con sus drops y en qué biomas salen. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekFaunaGameTests {
    private NamekFaunaGameTests() {}

    private static BlockState ripe() {
        return ModBlocks.NAMEK_BERRY_BUSH.get().defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3);
    }

    private static NamekSauropodEntity still(GameTestHelper helper, BlockPos at, boolean baby) {
        NamekSauropodEntity e = helper.spawn(ModEntities.NAMEK_SAUROPOD.get(), at);
        e.setNoAi(true);
        e.setBaby(baby);
        return e;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSauropodEatingLeavesTheBushAndShortensTheBreedWait(GameTestHelper helper) {
        BlockPos bush = new BlockPos(3, 2, 3);
        helper.setBlock(bush.below(), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        helper.setBlock(bush, ripe());
        NamekSauropodEntity animal = still(helper, new BlockPos(6, 2, 6), false);
        try {
            animal.setAge(6000);
            helper.assertTrue(animal.eatBerriesAt(helper.absolutePos(bush)), "No se comió un arbusto con fruto");
            BlockState after = helper.getBlockState(bush);
            helper.assertTrue(after.is(ModBlocks.NAMEK_BERRY_BUSH.get()) && after.getValue(SweetBerryBushBlock.AGE) == 1,
                    "El arbusto debía quedar en la etapa 1 y quedó " + after);
            helper.assertTrue(animal.getAge() == 6000 - NamekSauropodEntity.EAT_BREED_BONUS, "Comer no acortó la espera para criar: " + animal.getAge());
            helper.assertTrue(!animal.eatBerriesAt(helper.absolutePos(bush)), "Se comió un arbusto sin fruto");

            helper.setBlock(bush, ripe());
            animal.setAge(-24000);
            animal.eatBerriesAt(helper.absolutePos(bush));
            helper.assertTrue(animal.getAge() > -24000, "Comer no adelantó el crecimiento de la cría");
        } finally {
            animal.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namek_fauna_griefing")
    public static void namekSauropodLeavesBushesAloneWithoutMobGriefing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos bush = new BlockPos(3, 2, 3);
        helper.setBlock(bush.below(), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        helper.setBlock(bush, ripe());
        NamekSauropodEntity animal = still(helper, new BlockPos(6, 2, 6), false);
        GameRules.BooleanValue rule = level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
        boolean before = rule.get();
        rule.set(false, level.getServer());
        try {
            helper.assertTrue(!animal.eatBerriesAt(helper.absolutePos(bush)), "Comió con mobGriefing apagado");
            helper.assertTrue(helper.getBlockState(bush).getValue(SweetBerryBushBlock.AGE) == 3, "Tocó el arbusto con mobGriefing apagado");
        } finally {
            rule.set(before, level.getServer());
            animal.discard();
        }
        helper.succeed();
    }

    /** Con la IA encendida: encuentra el arbusto, llega y se lo come. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 800, batch = "namek_fauna_ai_bush")
    public static void namekSauropodWalksToARipeBush(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        }
        BlockPos bush = new BlockPos(4, 2, 1);
        helper.setBlock(bush, ripe());
        NamekSauropodEntity animal = helper.spawn(ModEntities.NAMEK_SAUROPOD.get(), new BlockPos(4, 2, 7));
        animal.setBaby(false);
        animal.makeHungry(0);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(helper.getBlockState(bush).getValue(SweetBerryBushBlock.AGE) == 1, "Todavía no se lo ha comido"))
                .thenExecute(animal::discard)
                .thenSucceed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSauropodBreedsWithNamekBerries(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NamekSauropodEntity a = still(helper, new BlockPos(3, 2, 3), false);
        NamekSauropodEntity b = still(helper, new BlockPos(5, 2, 5), false);
        List<NamekSauropodEntity> calves = List.of();
        try {
            helper.assertTrue(a.isFood(new ItemStack(ModItems.NAMEK_BERRY.get())), "La baya namek no es su comida");
            helper.assertTrue(a.isFood(new ItemStack(ModBlocks.AJISA_POD.get())), "La vaina de ajisa no es su comida");
            helper.assertTrue(!a.isFood(new ItemStack(net.minecraft.world.item.Items.WHEAT)), "Se cría con trigo");
            a.spawnChildFromBreeding(level, b);
            calves = level.getEntitiesOfClass(NamekSauropodEntity.class, a.getBoundingBox().inflate(4), NamekSauropodEntity::isBaby);
            helper.assertTrue(calves.size() == 1, "De dos adultos debía salir una cría y salieron " + calves.size());
        } finally {
            calves.forEach(NamekSauropodEntity::discard);
            a.discard();
            b.discard();
        }
        helper.succeed();
    }

    /** El camino entero del jugador: clic con la baya a cada adulto y, con la IA encendida, se buscan y nace la cría. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 800, batch = "namek_fauna_ai_breed")
    public static void namekSauropodFedByAPlayerHaveACalf(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        }
        NamekSauropodEntity a = helper.spawn(ModEntities.NAMEK_SAUROPOD.get(), new BlockPos(2, 2, 2));
        NamekSauropodEntity b = helper.spawn(ModEntities.NAMEK_SAUROPOD.get(), new BlockPos(6, 2, 6));
        a.setBaby(false);
        b.setBaby(false);
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "SauropodFeeder"));
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        for (NamekSauropodEntity e : List.of(a, b)) {
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.NAMEK_BERRY.get(), 2));
            var result = player.interactOn(e, net.minecraft.world.InteractionHand.MAIN_HAND);
            helper.assertTrue(e.isInLove(), "El clic con la baya no lo puso en celo (resultado " + result + ")");
        }
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        var area = a.getBoundingBox().inflate(16);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(
                        !level.getEntitiesOfClass(NamekSauropodEntity.class, area, NamekSauropodEntity::isBaby).isEmpty(),
                        "Los dos en celo no tuvieron cría: distancia " + a.distanceTo(b) + ", celo " + a.isInLove() + "/" + b.isInLove()))
                .thenExecute(() -> level.getEntitiesOfClass(NamekSauropodEntity.class, area).forEach(NamekSauropodEntity::discard))
                .thenSucceed();
    }

    /** Se le da de comer (y se le pega) apuntando a la cabeza, que queda muy por delante del torso. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSauropodCanBeFedByTheHead(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NamekSauropodEntity animal = still(helper, new BlockPos(4, 2, 2), false);
        animal.setYRot(0F);
        animal.setYBodyRot(0F);
        animal.setYHeadRot(0F);
        helper.runAfterDelay(5, () -> {
            var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                    new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "SauropodHead"));
            try {
                var head = animal.position().add(0, 3.3, 2.45);
                var eye = animal.position().add(0, 1.62, 4.2);
                var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level, player, eye, head,
                        new net.minecraft.world.phys.AABB(eye, head).inflate(2), e -> e.isPickable());
                helper.assertTrue(hit != null, "Apuntándole a la cabeza el clic no le da a nada");
                player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.NAMEK_BERRY.get()));
                player.interactOn(hit.getEntity(), net.minecraft.world.InteractionHand.MAIN_HAND);
                helper.assertTrue(animal.isInLove(), "Le dio a " + hit.getEntity() + " pero no se puso en celo");
                float before = animal.getHealth();
                hit.getEntity().hurt(level.damageSources().generic(), 5F);
                helper.assertTrue(animal.getHealth() < before, "Pegarle en la cabeza no le hizo daño");
            } finally {
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                animal.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSauropodAdultsOnlyChargeForACalf(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NamekSauropodEntity adult = still(helper, new BlockPos(3, 2, 3), false);
        NamekSauropodEntity calf = still(helper, new BlockPos(6, 2, 6), true);
        LivingEntity culprit = helper.spawn(EntityType.HUSK, new BlockPos(5, 2, 2));
        ((net.minecraft.world.entity.Mob) culprit).setNoAi(true);
        Runnable clean = () -> {
            adult.discard();
            calf.discard();
            culprit.discard();
        };
        float before = culprit.getHealth();
        try {
            adult.hurt(level.damageSources().mobAttack(culprit), 1F);
            helper.assertTrue(adult.getTarget() == null, "Un adulto contraatacó sin que tocaran a la cría");
            calf.hurt(level.damageSources().mobAttack(culprit), 1F);
            helper.assertTrue(adult.getTarget() == culprit, "Pegarle a la cría no hizo cargar al adulto");
            adult.doHurtTarget(culprit);
            helper.assertTrue(culprit.getHealth() == before, "El daño llegó antes de que la cabeza se moviera");
        } catch (RuntimeException ex) {
            clean.run();
            throw ex;
        }
        helper.runAfterDelay(NamekSauropodEntity.STRIKE_TICKS + 4, () -> {
            boolean hurt = culprit.getHealth() < before || !culprit.isAlive();
            clean.run();
            helper.assertTrue(hurt, "El testarazo no hizo daño");
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSauropodPaysTpByHealthAndDropsItsThreeItems(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NamekSauropodEntity animal = still(helper, new BlockPos(3, 2, 3), false);
        try {
            var stats = animal.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
            helper.assertTrue(stats.isInitialized(), "No recibió sus stats de la ficha");
            // 40 de vida x 0,25: por PL (800) serían unos 200, y se puede criar.
            helper.assertTrue(stats.getTpReward() == 10, "Debía dar 10 TP (por vida, no por PL) y da " + stats.getTpReward());
            var table = level.getServer().reloadableRegistries().getLootTable(animal.getLootTable());
            var params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, animal)
                    .withParameter(LootContextParams.ORIGIN, animal.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            List<ItemStack> drops = table.getRandomItems(params);
            for (Item wanted : List.of(ModItems.DINOSAUR_MEAT.get(), ModItems.NAMEK_HIDE.get(), ModItems.LARGE_BONE.get())) {
                helper.assertTrue(drops.stream().anyMatch(s -> s.is(wanted)), "No soltó " + wanted + ": " + drops);
            }
        } finally {
            animal.discard();
        }
        helper.succeed();
    }

    // ── Rana namek ──────────────────────────────────────────────────────────

    /** Suelo de hierba namek con un estanque de 3x3 dentro del área de la prueba; el agua queda en y = 1. */
    private static void pond(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                helper.setBlock(new BlockPos(x, 0, z), ModBlocks.NAMEKIAN_DIRT.get());
                boolean water = x >= 3 && x <= 5 && z >= 3 && z <= 5;
                helper.setBlock(new BlockPos(x, 1, z), water ? Blocks.WATER : ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
            }
        }
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFrogBreedingLeavesEggsWithBothSkins(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        pond(helper);
        var a = helper.spawn(ModEntities.NAMEK_FROG.get(), new BlockPos(1, 2, 1));
        var b = helper.spawn(ModEntities.NAMEK_FROG.get(), new BlockPos(2, 2, 1));
        a.setNoAi(true);
        b.setNoAi(true);
        try {
            a.setVariant(NamekFrogVariant.LAGOON);
            b.setVariant(NamekFrogVariant.FIREFLY);
            helper.assertTrue(a.isFood(new ItemStack(ModBlocks.NAMEK_LAMP_MUSHROOM.get())), "El hongo lámpara no es su comida");
            a.spawnChildFromBreeding(level, b);
            helper.assertTrue(a.isCarryingEggs(), "Después de criar no lleva huevos");
            a.setAge(0);
            helper.assertTrue(!a.canFallInLove(), "Se puso en celo otra vez llevando huevos sin poner");
            helper.assertTrue(a.layEggsOn(helper.absolutePos(new BlockPos(4, 1, 4))), "No puso los huevos sobre el agua");
            BlockState eggs = helper.getBlockState(new BlockPos(4, 2, 4));
            helper.assertTrue(eggs.is(ModBlocks.NAMEK_FROGSPAWN.get()), "Sobre el agua no hay huevos: " + eggs);
            helper.assertTrue(eggs.getValue(NamekFrogspawnBlock.PARENT_A) == NamekFrogVariant.LAGOON
                    && eggs.getValue(NamekFrogspawnBlock.PARENT_B) == NamekFrogVariant.FIREFLY, "Los huevos no llevan las pieles de sus padres: " + eggs);
            helper.assertTrue(!a.isCarryingEggs(), "Sigue cargada después de ponerlos");
        } finally {
            a.discard();
            b.discard();
            helper.setBlock(new BlockPos(4, 2, 4), Blocks.AIR);
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFrogspawnHatchesIntoTadpolesOfItsParents(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        pond(helper);
        BlockPos at = new BlockPos(4, 2, 4);
        BlockState eggs = ModBlocks.NAMEK_FROGSPAWN.get().defaultBlockState()
                .setValue(NamekFrogspawnBlock.PARENT_A, NamekFrogVariant.LAGOON)
                .setValue(NamekFrogspawnBlock.PARENT_B, NamekFrogVariant.FIREFLY);
        helper.setBlock(at, eggs);
        ModBlocks.NAMEK_FROGSPAWN.get().hatch(eggs, level, helper.absolutePos(at), level.getRandom());
        var area = new net.minecraft.world.phys.AABB(helper.absolutePos(at)).inflate(2);
        var tadpoles = level.getEntitiesOfClass(NamekTadpoleEntity.class, area);
        int count = tadpoles.size();
        boolean skins = tadpoles.stream().allMatch(t -> t.getVariant() != NamekFrogVariant.POND);
        tadpoles.forEach(NamekTadpoleEntity::discard);
        helper.assertTrue(count >= 2 && count <= 5, "Debían salir de 2 a 5 renacuajos y salieron " + count);
        helper.assertTrue(skins, "Salió un renacuajo con una piel que no era de ninguno de sus padres");
        helper.assertTrue(helper.getBlockState(at).isAir(), "Los huevos no desaparecieron al eclosionar");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekTadpoleGrowsIntoAFrogWithItsSkin(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        pond(helper);
        var tadpole = helper.spawn(ModEntities.NAMEK_TADPOLE.get(), new BlockPos(4, 1, 4));
        tadpole.setVariant(NamekFrogVariant.FIREFLY);
        tadpole.setGrowth(NamekTadpoleEntity.TICKS_TO_FROG - 2);
        var area = new net.minecraft.world.phys.AABB(helper.absolutePos(new BlockPos(4, 1, 4))).inflate(4);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    helper.assertTrue(tadpole.isRemoved(), "Sigue siendo renacuajo");
                    helper.assertTrue(level.getEntitiesOfClass(NamekFrogEntity.class, area).stream()
                            .anyMatch(f -> f.getVariant() == NamekFrogVariant.FIREFLY), "No apareció una rana con su piel");
                })
                .thenExecute(() -> level.getEntitiesOfClass(NamekFrogEntity.class, area).forEach(NamekFrogEntity::discard))
                .thenSucceed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishBucketKeepsSizeAndSkin(GameTestHelper helper) {
        var from = ModEntities.NAMEK_FISH.get().create(helper.getLevel());
        var to = ModEntities.NAMEK_FISH.get().create(helper.getLevel());
        from.setUpFor(true);
        from.setVariant(com.hmc.zenkai.content.entity.namek.NamekFishVariant.CORAL);
        from.setHealth(7f);
        to.setUpFor(false);
        ItemStack bucket = from.getBucketItemStack();
        helper.assertTrue(bucket.is(ModItems.NAMEK_FISH_BUCKET.get()), "Su cubeta no es la suya: " + bucket);
        from.saveToBucketTag(bucket);
        to.loadFromBucketTag(bucket.getOrDefault(net.minecraft.core.component.DataComponents.BUCKET_ENTITY_DATA,
                net.minecraft.world.item.component.CustomData.EMPTY).copyTag());
        helper.assertTrue(to.getVariant() == from.getVariant() && to.getMaxHealth() == from.getMaxHealth()
                && to.getHealth() == 7f, "La cubeta no conservó piel, talla y vida");
        helper.assertTrue(!to.removeWhenFarAway(1000), "El de cubeta no desaparece");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekTadpoleBucketKeepsAgeAndSkin(GameTestHelper helper) {
        var from = helper.spawn(ModEntities.NAMEK_TADPOLE.get(), new BlockPos(3, 2, 3));
        var to = helper.spawn(ModEntities.NAMEK_TADPOLE.get(), new BlockPos(5, 2, 5));
        try {
            from.setVariant(NamekFrogVariant.LAGOON);
            from.setGrowth(12345);
            ItemStack bucket = from.getBucketItemStack();
            helper.assertTrue(bucket.is(ModItems.NAMEK_TADPOLE_BUCKET.get()), "Su cubeta no es la suya: " + bucket);
            from.saveToBucketTag(bucket);
            to.loadFromBucketTag(bucket.getOrDefault(net.minecraft.core.component.DataComponents.BUCKET_ENTITY_DATA,
                    net.minecraft.world.item.component.CustomData.EMPTY).copyTag());
            helper.assertTrue(to.getVariant() == NamekFrogVariant.LAGOON && to.getGrowth() == 12345,
                    "La cubeta no conservó piel y edad: " + to.getVariant() + " " + to.getGrowth());
        } finally {
            from.discard();
            to.discard();
        }
        helper.succeed();
    }

    /** Con la IA encendida: cargada de huevos, va sola hasta el agua y los pone. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 800, batch = "namek_fauna_ai_frog")
    public static void namekFrogWalksToWaterToLay(GameTestHelper helper) {
        pond(helper);
        var frog = helper.spawn(ModEntities.NAMEK_FROG.get(), new BlockPos(1, 2, 7));
        frog.spawnChildFromBreeding(helper.getLevel(), frog);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!frog.isCarryingEggs(), "Todavía no ha puesto los huevos"))
                .thenExecute(() -> {
                    frog.discard();
                    for (int x = 0; x < 9; x++) {
                        for (int z = 0; z < 9; z++) {
                            BlockPos p = new BlockPos(x, 2, z);
                            if (helper.getBlockState(p).is(ModBlocks.NAMEK_FROGSPAWN.get())) helper.setBlock(p, Blocks.AIR);
                        }
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFrogPaysTpByHealthAndDropsLegs(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var frog = helper.spawn(ModEntities.NAMEK_FROG.get(), new BlockPos(3, 2, 3));
        frog.setNoAi(true);
        try {
            var stats = frog.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
            helper.assertTrue(stats.isInitialized(), "No recibió sus stats de la ficha");
            helper.assertTrue(stats.getTpReward() == 3, "Con 10 de vida debía dar 3 TP y da " + stats.getTpReward());
            var table = level.getServer().reloadableRegistries().getLootTable(frog.getLootTable());
            var params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, frog)
                    .withParameter(LootContextParams.ORIGIN, frog.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            List<ItemStack> drops = table.getRandomItems(params);
            helper.assertTrue(drops.stream().anyMatch(s -> s.is(ModItems.NAMEK_FROG_LEGS.get())), "No soltó ancas: " + drops);
        } finally {
            frog.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void jumpingGlandBrewsLeaping(GameTestHelper helper) {

        ItemStack awkward = net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,
                net.minecraft.world.item.alchemy.Potions.AWKWARD);
        ItemStack out = helper.getLevel().potionBrewing().mix(new ItemStack(ModItems.JUMPING_GLAND.get()), awkward);
        var contents = out.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        helper.assertTrue(contents != null && contents.is(net.minecraft.world.item.alchemy.Potions.LEAPING), "La glándula no da poción de Salto: " + out);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFrogSpawnsOnlyInTheSwamp(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (ResourceKey<Biome> key : List.of(ModBiomes.NAMEK_PLAINS, ModBiomes.NAMEK_FOREST, ModBiomes.NAMEK_GIANT_FOREST, ModBiomes.NAMEK_SHORE,
                ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_HILLS, ModBiomes.NAMEK_SPIRES, ModBiomes.NAMEK_SWAMP,
                ModBiomes.NAMEK_NEST_CAVE, ModBiomes.NAMEK_FLOODED_CAVE)) {
            boolean has = biomes.getOrThrow(key).getMobSettings().getMobs(MobCategory.CREATURE).unwrap().stream()
                    .anyMatch(s -> s.type == ModEntities.NAMEK_FROG.get());
            helper.assertTrue(has == (key == ModBiomes.NAMEK_SWAMP), key.location() + (has ? " no debía tener ranas" : " se quedó sin ranas"));
        }
        helper.succeed();
    }

    // ── Pez gigante namek ───────────────────────────────────────────────────

    private static NamekFishEntity fish(GameTestHelper helper, BlockPos at, boolean swamp) {
        NamekFishEntity e = ModEntities.NAMEK_FISH.get().create(helper.getLevel());
        e.setUpFor(swamp);
        BlockPos abs = helper.absolutePos(at);
        e.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5, 0F, 0F);
        e.setNoAi(true);
        helper.getLevel().addFreshEntity(e);
        e.setPersistenceRequired();   // un jugador simulado de otra prueba, a más de 128 bloques, lo haría desaparecer
        return e;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishSizeAndTpDependOnWhereItIsFrom(GameTestHelper helper) {
        NamekFishEntity sea = fish(helper, new BlockPos(2, 2, 2), false);
        NamekFishEntity swamp = fish(helper, new BlockPos(6, 2, 6), true);
        try {
            helper.assertTrue(sea.getMaxHealth() == 24F && sea.getScale() == 1F, "El de mar no tiene 24 de vida a escala 1: " + sea.getMaxHealth());
            helper.assertTrue(swamp.getMaxHealth() == 16F && Math.abs(swamp.getScale() - 2F / 3F) < .001F, "El de pantano no tiene 16 de vida a escala 2/3: " + swamp.getMaxHealth());
            helper.assertTrue(sea.getVariant() != NamekFishVariant.CORAL, "Salió un coral en el mar");
            helper.assertTrue(swamp.getVariant() != NamekFishVariant.ABYSS, "Salió un abismo en el pantano");
            int seaTp = sea.getData(ZenkaiDataAttachments.ENTITY_STATS.get()).getTpReward();
            int swampTp = swamp.getData(ZenkaiDataAttachments.ENTITY_STATS.get()).getTpReward();
            helper.assertTrue(seaTp == 6 && swampTp == 4, "Debían dar 6 y 4 TP (por vida, no por PL) y dan " + seaTp + " y " + swampTp);
        } finally {
            sea.discard();
            swamp.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishBreedsWithAlgaeIntoAFry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NamekFishEntity a = fish(helper, new BlockPos(3, 2, 3), true);
        NamekFishEntity b = fish(helper, new BlockPos(5, 2, 5), true);
        List<NamekFishEntity> fry = List.of();
        try {
            helper.assertTrue(a.isFood(new ItemStack(ModBlocks.NAMEK_ALGAE.get())), "El alga namek no es su comida");
            a.spawnChildFromBreeding(level, b);
            fry = level.getEntitiesOfClass(NamekFishEntity.class, a.getBoundingBox().inflate(4), NamekFishEntity::isBaby);
            helper.assertTrue(fry.size() == 1, "De dos adultos debía salir un alevín y salieron " + fry.size());
            NamekFishEntity baby = fry.get(0);
            helper.assertTrue(baby.getMaxHealth() == 16F, "El alevín de dos peces de pantano no es de pantano");
            helper.assertTrue(baby.getVariant() == a.getVariant() || baby.getVariant() == b.getVariant(), "El alevín no tiene la piel de ninguno de sus padres");
            helper.assertTrue(!baby.removeWhenFarAway(10000), "El alevín criado desaparecería al alejarse");
            helper.assertTrue(a.removeWhenFarAway(10000), "Un pez salvaje no desaparecería nunca: llenaría el cupo");
        } finally {
            fry.forEach(NamekFishEntity::discard);
            a.discard();
            b.discard();
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishDropsMeatOilAndSometimesTheBladder(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        NamekFishEntity animal = fish(helper, new BlockPos(3, 2, 3), false);
        try {
            var table = level.getServer().reloadableRegistries().getLootTable(animal.getLootTable());
            var params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, animal)
                    .withParameter(LootContextParams.ORIGIN, animal.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            int bladders = 0;
            for (int i = 0; i < 300; i++) {
                List<ItemStack> drops = table.getRandomItems(params);
                for (Item wanted : List.of(ModItems.NAMEK_FISH.get(), ModItems.NAMEK_FISH_LIVER.get())) {
                    helper.assertTrue(drops.stream().anyMatch(s -> s.is(wanted)), "No soltó " + wanted + ": " + drops);
                }
                if (drops.stream().anyMatch(s -> s.is(ModItems.NAMEK_SWIM_BLADDER.get()))) bladders++;
            }
            helper.assertTrue(bladders > 0 && bladders < 300, "La vejiga debía salir a veces y salió " + bladders + "/300");
        } finally {
            animal.discard();
        }
        helper.succeed();
    }

    /** Lote propio: en el común, según qué tests le tocaran de vecinos, el golpe no entraba. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFishTail")
    public static void namekFishTailHitsOnlyWhenTheTailArrives(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        }
        NamekFishEntity animal = fish(helper, new BlockPos(3, 2, 3), false);
        LivingEntity culprit = helper.spawn(EntityType.HUSK, new BlockPos(4, 2, 3));
        ((net.minecraft.world.entity.Mob) culprit).setNoAi(true);
        float before = culprit.getHealth();
        animal.startStrike(culprit);
        helper.startSequence()
                .thenExecuteAfter(NamekFishEntity.STRIKE_TICKS - 4, () -> {
                    boolean early = culprit.getHealth() < before;
                    if (early) {
                        animal.discard();
                        culprit.discard();
                    }
                    helper.assertTrue(!early, "El daño llegó antes que la cola");
                })
                .thenExecuteAfter(9, () -> {
                    boolean hurt = culprit.getHealth() < before || !culprit.isAlive();
                    String state = " (vida " + before + " -> " + culprit.getHealth() + ", a " + animal.distanceTo(culprit)
                            + " bloques, pez vivo: " + animal.isAlive() + ")";
                    animal.discard();
                    culprit.discard();
                    helper.assertTrue(hurt, "El coletazo no hizo daño" + state);
                })
                .thenSucceed();
    }

    /** La velocidad sale de encadenar atributo, control de nado y travel: un factor de más lo deja clavado sin fallar nada más. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFishSwim", timeoutTicks = 200)
    public static void namekFishActuallySwims(GameTestHelper helper) {
        for (int x = 0; x < 12; x++) {
            for (int z = 0; z < 5; z++) {
                boolean wall = x == 0 || x == 11 || z == 0 || z == 4;
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y <= 5; y++) helper.setBlock(new BlockPos(x, y, z), wall ? Blocks.GLASS : Blocks.WATER);
            }
        }
        NamekFishEntity animal = fish(helper, new BlockPos(2, 3, 2), true);
        animal.setNoAi(false);
        animal.removeAllGoals(goal -> true);
        var start = animal.position();
        BlockPos goal = helper.absolutePos(new BlockPos(9, 3, 2));
        helper.startSequence()
                .thenExecuteAfter(10, () -> animal.getNavigation().moveTo(goal.getX() + 0.5, goal.getY(), goal.getZ() + 0.5, 1.0))
                .thenExecuteAfter(100, () -> {
                    double moved = animal.position().subtract(start).horizontalDistance();
                    animal.discard();
                    helper.assertTrue(moved > 3, "En cinco segundos solo nadó " + moved + " bloques");
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishingOnlyInNamekSeaAndSwamp(GameTestHelper helper) {
        var namek = com.hmc.zenkai.registry.ModDimensions.NAMEK_LEVEL;
        helper.assertTrue(NamekFishing.eligible(namek, ModBiomes.NAMEK_OCEAN), "En el mar de Namek no pica");
        helper.assertTrue(NamekFishing.eligible(namek, ModBiomes.NAMEK_SWAMP), "En el pantano de Namek no pica");
        helper.assertTrue(!NamekFishing.eligible(namek, ModBiomes.NAMEK_PLAINS), "Pica en una charca de la llanura");
        helper.assertTrue(!NamekFishing.eligible(net.minecraft.world.level.Level.OVERWORLD, ModBiomes.NAMEK_OCEAN), "Pica fuera de Namek");

        ServerLevel level = helper.getLevel();
        var player = net.neoforged.neoforge.common.util.FakePlayerFactory.get(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "NamekAngler"));
        BlockPos stand = helper.absolutePos(new BlockPos(1, 2, 1));
        player.moveTo(stand.getX(), stand.getY(), stand.getZ());
        NamekFishEntity caught = NamekFishing.launch(level, player,
                net.minecraft.world.phys.Vec3.atCenterOf(helper.absolutePos(new BlockPos(7, 2, 7))), false);
        helper.assertTrue(caught != null, "No salió el pez");
        var v = caught.getDeltaMovement();
        caught.discard();
        level.getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class, player.getBoundingBox().inflate(3)).forEach(net.minecraft.world.entity.Entity::discard);
        helper.assertTrue(v.y > 0 && v.x < 0 && v.z < 0, "El pez no sale volando hacia quien pesca: " + v);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void swimBladderBrewsWaterBreathing(GameTestHelper helper) {
        ItemStack awkward = net.minecraft.world.item.alchemy.PotionContents.createItemStack(net.minecraft.world.item.Items.POTION,
                net.minecraft.world.item.alchemy.Potions.AWKWARD);
        ItemStack out = helper.getLevel().potionBrewing().mix(new ItemStack(ModItems.NAMEK_SWIM_BLADDER.get()), awkward);
        var contents = out.get(net.minecraft.core.component.DataComponents.POTION_CONTENTS);
        helper.assertTrue(contents != null && contents.is(net.minecraft.world.item.alchemy.Potions.WATER_BREATHING), "La vejiga no da Respiración acuática: " + out);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishOilIsFurnaceFuel(GameTestHelper helper) {
        int burn = new ItemStack(ModItems.NAMEK_FISH_LIVER.get()).getBurnTime(net.minecraft.world.item.crafting.RecipeType.SMELTING);
        helper.assertTrue(burn == 3200, "El aceite debía arder 3200 ticks y arde " + burn);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekFishSpawnsOnlyInSeaAndSwamp(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Set<ResourceKey<Biome>> with = Set.of(ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_SWAMP);
        for (ResourceKey<Biome> key : List.of(ModBiomes.NAMEK_PLAINS, ModBiomes.NAMEK_FOREST, ModBiomes.NAMEK_GIANT_FOREST, ModBiomes.NAMEK_SHORE,
                ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_HILLS, ModBiomes.NAMEK_SPIRES, ModBiomes.NAMEK_SWAMP,
                ModBiomes.NAMEK_NEST_CAVE, ModBiomes.NAMEK_FLOODED_CAVE)) {
            boolean has = biomes.getOrThrow(key).getMobSettings().getMobs(MobCategory.WATER_CREATURE).unwrap().stream()
                    .anyMatch(s -> s.type == ModEntities.NAMEK_FISH.get());
            helper.assertTrue(has == with.contains(key), key.location() + (has ? " no debía tener peces gigantes" : " se quedó sin peces gigantes"));
        }
        helper.succeed();
    }

    /** Lobo y oso polar tienen ficha con PL para pelear, pero son animales: pagan por vida como el resto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void animalsWithStatsPayTpByHealth(GameTestHelper helper) {
        for (EntityType<? extends net.minecraft.world.entity.Mob> type : List.of(EntityType.WOLF, EntityType.POLAR_BEAR)) {
            net.minecraft.world.entity.Mob mob = helper.spawn(type, new BlockPos(3, 2, 3));
            mob.setNoAi(true);
            var stats = mob.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
            int reward = stats.getTpReward();
            boolean ready = stats.isInitialized();
            float max = mob.getMaxHealth();
            mob.discard();
            helper.assertTrue(ready, type + " no recibió stats");
            helper.assertTrue(reward == Math.max(1, Math.round(max * 0.25F)), type + " con " + max + " de vida da " + reward + " TP");
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekSauropodSpawnsOnlyInItsFourBiomes(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        Set<ResourceKey<Biome>> with = Set.of(ModBiomes.NAMEK_PLAINS, ModBiomes.NAMEK_FOREST, ModBiomes.NAMEK_GIANT_FOREST, ModBiomes.NAMEK_SHORE);
        for (ResourceKey<Biome> key : List.of(ModBiomes.NAMEK_PLAINS, ModBiomes.NAMEK_FOREST, ModBiomes.NAMEK_GIANT_FOREST, ModBiomes.NAMEK_SHORE,
                ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_HILLS, ModBiomes.NAMEK_SPIRES, ModBiomes.NAMEK_SWAMP,
                ModBiomes.NAMEK_NEST_CAVE, ModBiomes.NAMEK_FLOODED_CAVE)) {
            boolean has = biomes.getOrThrow(key).getMobSettings().getMobs(MobCategory.CREATURE).unwrap().stream()
                    .anyMatch(s -> s.type == ModEntities.NAMEK_SAUROPOD.get());
            helper.assertTrue(has == with.contains(key), key.location() + (has ? " no debía tener saurópodos" : " se quedó sin saurópodos"));
        }
        helper.succeed();
    }

    // ── T-Rex ───────────────────────────────────────────────────────────────

    /** T-Rex que mira hacia +Z, saciado para que no cace por su cuenta. */
    private static TRexEntity rex(GameTestHelper helper, boolean ai) {
        TRexEntity e = helper.spawn(ModEntities.TREX.get(), new BlockPos(4, 2, 4));
        e.setNoAi(!ai);
        e.setYRot(0F);
        e.setYBodyRot(0F);
        e.setYHeadRot(0F);
        e.makeHungry(100000);
        return e;
    }

    private static net.minecraft.world.entity.animal.Cow cowAhead(GameTestHelper helper, TRexEntity rex, double blocks) {
        var cow = helper.spawn(EntityType.COW, new BlockPos(4, 2, 4));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(rex.getX(), rex.getY(), rex.getZ() + blocks);
        return cow;
    }

    /** Un guerrero namekiano no lo tumba de un golpe: dos los aguanta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_warrior")
    public static void trexSurvivesTwoWarriorHits(GameTestHelper helper) {
        var trex = helper.spawnWithNoFreeWill(com.hmc.zenkai.registry.ModEntities.TREX.get(), new net.minecraft.core.BlockPos(2, 2, 2));
        var warrior = helper.spawnWithNoFreeWill(com.hmc.zenkai.registry.ModEntities.NAMEKIAN_WARRIOR.get(), new net.minecraft.core.BlockPos(4, 2, 2));
        helper.runAfterDelay(5, () -> {
            for (int i = 1; i <= 3; i++) {
                trex.invulnerableTime = 0;
                trex.hurt(trex.damageSources().mobAttack(warrior), 10000f);
                if (i == 2) helper.assertTrue(trex.isAlive(), "el T-Rex cae antes del tercer golpe");
            }
            helper.assertTrue(!trex.isAlive(), "el T-Rex sigue vivo tras tres golpes: " + trex.getHealth());
            trex.discard();
            warrior.discard();
            helper.succeed();
        });
    }

    /** Alcanza hasta la boca por delante, no por detrás, y los que nacen con el terreno no desaparecen. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_reach")
    public static void trexReachesWhereItsMouthIs(GameTestHelper helper) {
        TRexEntity rex = rex(helper, false);
        var cow = cowAhead(helper, rex, 3.6);
        try {
            helper.assertTrue(rex.isWithinMeleeAttackRange(cow), "No alcanza a lo que tiene delante de la boca");
            cow.setPos(rex.getX(), rex.getY(), rex.getZ() + 7.5);
            helper.assertTrue(!rex.isWithinMeleeAttackRange(cow), "Muerde a siete bloques y medio, más allá del hocico");
            cow.setPos(rex.getX(), rex.getY(), rex.getZ() - 2);
            helper.assertTrue(!rex.isWithinMeleeAttackRange(cow), "Muerde a lo que tiene detrás");
            helper.assertTrue(!rex.removeWhenFarAway(130 * 130), "Se borraría al alejarse el jugador");
        } finally {
            cow.discard();
            rex.discard();
        }
        helper.succeed();
    }

    /** El mordisco avisa: no daña antes de su contacto, sí a quien se queda, y no a quien se aparta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_bite")
    public static void trexBiteHitsOnContactAndCanBeDodged(GameTestHelper helper) {
        TRexEntity rex = rex(helper, false);
        var cow = cowAhead(helper, rex, 3.4);
        float full = cow.getHealth();
        rex.startMeleeSwing(cow);
        helper.runAfterDelay(TRexEntity.BITE_CONTACT_TICKS - 3, () -> {
            helper.assertTrue(cow.getHealth() == full, "Pegó antes de cerrar la boca");
            cow.setPos(rex.getX() + 4, rex.getY(), rex.getZ() + 1);
        });
        helper.runAfterDelay(TRexEntity.BITE_CONTACT_TICKS + 3, () -> {
            helper.assertTrue(cow.getHealth() == full, "Le pegó aunque se apartó");
            cow.setPos(rex.getX(), rex.getY(), rex.getZ() + 3.4);
            rex.startMeleeSwing(cow);
        });
        helper.runAfterDelay(TRexEntity.BITE_CONTACT_TICKS * 2 + 8, () -> {
            boolean hurt = cow.getHealth() < full;
            cow.discard();
            rex.discard();
            helper.assertTrue(hurt, "No le pegó a quien se quedó delante");
            helper.succeed();
        });
    }

    /** La cabeza queda tres bloques por delante del torso y la cola cinco por detrás: las dos reciben golpes. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_parts")
    public static void trexTakesHitsOnHeadAndTail(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TRexEntity rex = rex(helper, false);
        helper.runAfterDelay(5, () -> {
            try {
                for (double z : new double[]{3.0, -5.0}) {
                    double y = z > 0 ? 3.0 : 1.6;
                    var from = rex.position().add(6, y, z);
                    var to = rex.position().add(-6, y, z);
                    var hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(level, rex, from, to,
                            new net.minecraft.world.phys.AABB(from, to).inflate(1), e -> e instanceof net.neoforged.neoforge.entity.PartEntity<?>);
                    helper.assertTrue(hit != null, "A " + z + " bloques del centro el golpe no le da a nada");
                    float before = rex.getHealth();
                    rex.invulnerableTime = 0;
                    hit.getEntity().hurt(level.damageSources().generic(), 5F);
                    helper.assertTrue(rex.getHealth() < before, "Pegarle a " + z + " bloques del centro no le hizo daño");
                }
            } finally {
                rex.discard();
            }
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_tail", timeoutTicks = 200)
    public static void trexWhipsWhoeverStandsBehind(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        }
        TRexEntity rex = rex(helper, true);
        var behind = cowAhead(helper, rex, -3);
        var front = cowAhead(helper, rex, 3);
        float full = behind.getHealth();
        rex.setTarget(behind);
        rex.tailWhip();
        helper.runAfterDelay(TRexEntity.TAIL_CONTACT_TICKS + 3, () -> {
            boolean hit = behind.getHealth() < full, wrong = front.getHealth() < full;
            behind.discard();
            front.discard();
            rex.discard();
            helper.assertTrue(hit, "La cola no le dio a quien tenía detrás");
            helper.assertTrue(!wrong, "La cola le dio a quien tenía delante");
            helper.succeed();
        });
    }

    /** Una caza que se le escapa no gasta el descanso: lo reintenta pronto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_retry")
    public static void trexRetriesSoonWhenThePreyGetsAway(GameTestHelper helper) {
        TRexEntity rex = rex(helper, true);
        NamekSauropodEntity prey = still(helper, new BlockPos(7, 2, 7), false);
        rex.setTarget(prey);
        rex.setTarget(null);
        helper.assertTrue(rex.huntCooldown() == TRexEntity.HUNT_RETRY, "Presa escapada y descansa " + rex.huntCooldown());
        rex.discard();
        prey.discard();
        helper.succeed();
    }

    /** Con hambre caza un saurópodo, al matarlo descansa y después se come la carne que soltó; saciado lo deja en paz. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_hunt", timeoutTicks = 1600)
    public static void trexHuntsASauropodWhenHungryAndThenRests(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        }
        TRexEntity rex = rex(helper, true);
        NamekSauropodEntity prey = still(helper, new BlockPos(7, 2, 7), false);
        helper.startSequence()
                .thenExecuteAfter(60, () -> {
                    helper.assertTrue(rex.getTarget() == null, "Saciado fue a por " + rex.getTarget());
                    rex.makeHungry(0);
                })
                .thenWaitUntil(() -> helper.assertTrue(!prey.isAlive(), "El saurópodo sigue vivo; objetivo " + rex.getTarget()))
                .thenWaitUntil(() -> helper.assertTrue(rex.huntCooldown() > 1000, "Tras cazar no descansa: " + rex.huntCooldown()))
                // Matado de verdad: la carne sale del botín y la tiene que encontrar solo.
                .thenWaitUntil(() -> helper.assertTrue(rex.isAsleep(), "No comió y se echó: objetivo " + rex.getTarget()
                        + ", carne en el suelo " + helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                                rex.getBoundingBox().inflate(16), i -> i.getItem().is(ModItems.DINOSAUR_MEAT.get()))
                        .stream().map(i -> i.getItem().getCount() + " a " + (int) rex.distanceTo(i)).toList()))
                .thenExecute(() -> {
                    helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
                            rex.getBoundingBox().inflate(24), i -> true).forEach(net.minecraft.world.entity.Entity::discard);
                    rex.discard();
                })
                .thenSucceed();
    }

    /** Carne tirada en el suelo, que no es de su caza: va a por ella, se la come y recupera vida. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_eat", timeoutTicks = 600)
    public static void trexEatsTheMeatOfItsKill(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        }
        TRexEntity rex = rex(helper, true);
        // La siesta al azar puede empezar antes de que huela la carne, y dormido no va a por ella.
        rex.goalSelector.removeAllGoals(goal -> goal.getClass().getSimpleName().equals("NapGoal"));
        rex.setHealth(20F);
        var at = helper.absoluteVec(new net.minecraft.world.phys.Vec3(6.5, 2, 6.5));
        var meat = new net.minecraft.world.entity.item.ItemEntity(helper.getLevel(), at.x, at.y, at.z,
                new ItemStack(ModItems.DINOSAUR_MEAT.get(), 2), 0, 0, 0);
        helper.getLevel().addFreshEntity(meat);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!meat.isAlive(), "No se comió la carne; queda " + meat.getItem().getCount()))
                .thenExecute(() -> helper.assertTrue(rex.getHealth() > 30F, "Comió y no recuperó vida: " + rex.getHealth()))
                .thenExecute(rex::discard)
                .thenSucceed();
    }

    private static void floor(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) helper.setBlock(new BlockPos(x, 1, z), ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        }
    }

    /** Las crías no sueltan carne: con hambre y solo una cría delante, no caza. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_calf", timeoutTicks = 200)
    public static void trexLeavesCalvesAlone(GameTestHelper helper) {
        floor(helper);
        TRexEntity rex = rex(helper, true);
        NamekSauropodEntity calf = still(helper, new BlockPos(7, 2, 7), true);
        rex.makeHungry(0);
        helper.runAfterDelay(100, () -> {
            helper.assertTrue(rex.getTarget() == null, "Fue a por " + rex.getTarget());
            rex.discard();
            calf.discard();
            helper.succeed();
        });
    }

    /** Hambriento y con una presa a la vista deja en paz al jugador lejano; dormido solo nota al que pasa muy cerca. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "trex_notice", timeoutTicks = 200)
    public static void trexPrefersItsPreyAndSleepsThroughSneakers(GameTestHelper helper) {
        floor(helper);
        TRexEntity rex = rex(helper, true);
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        player.setPos(rex.getX() + 14, rex.getY(), rex.getZ());
        helper.assertTrue(rex.noticesPlayer(player), "Libre y saciado, ignora al jugador");
        NamekSauropodEntity prey = still(helper, new BlockPos(7, 2, 7), false);
        rex.makeHungry(0);
        helper.assertTrue(!rex.noticesPlayer(player), "Con hambre y presa a la vista fue a por el jugador lejano");
        player.setPos(rex.getX() + 8, rex.getY(), rex.getZ());
        helper.assertTrue(rex.noticesPlayer(player), "No defiende su caza de quien se acerca");
        prey.discard();
        rex.makeHungry(100000);
        rex.makeSleepy(400);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(rex.isAsleep(), "No se durmió"))
                .thenExecute(() -> {
                    player.setShiftKeyDown(true);
                    helper.assertTrue(!rex.noticesPlayer(player), "Dormido, nota a quien va agachado a ocho bloques");
                    player.setShiftKeyDown(false);
                    helper.assertTrue(rex.noticesPlayer(player), "Dormido, no nota a quien pasa de pie a ocho bloques");
                    var cow = helper.spawn(EntityType.COW, new BlockPos(1, 2, 1));
                    rex.hurt(helper.getLevel().damageSources().mobAttack(cow), 1F);
                })
                .thenWaitUntil(() -> helper.assertTrue(!rex.isAsleep(), "Le pegan y sigue durmiendo"))
                .thenExecute(rex::discard)
                .thenSucceed();
    }

    /** El golpe a uno alarma a la manada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "sauropod_alarm")
    public static void sauropodsWarnTheHerd(GameTestHelper helper) {
        NamekSauropodEntity a = still(helper, new BlockPos(2, 2, 2), false);
        NamekSauropodEntity b = still(helper, new BlockPos(6, 2, 6), false);
        var cow = helper.spawn(EntityType.COW, new BlockPos(4, 2, 4));
        a.hurt(helper.getLevel().damageSources().mobAttack(cow), 1F);
        boolean heard = b.isAlarmed();
        a.discard();
        b.discard();
        cow.discard();
        helper.assertTrue(heard, "El otro saurópodo no se enteró");
        helper.succeed();
    }

    /** Las ranas salvajes ponen solas: de ahí salen los renacuajos. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "frog_wild")
    public static void wildFrogsBreedOnTheirOwn(GameTestHelper helper) {
        floor(helper);
        var a = helper.spawn(ModEntities.NAMEK_FROG.get(), new BlockPos(3, 2, 3));
        var b = helper.spawn(ModEntities.NAMEK_FROG.get(), new BlockPos(5, 2, 5));
        a.makeBroody(1);
        helper.runAfterDelay(10, () -> {
            boolean carrying = a.isCarryingEggs();
            a.discard();
            b.discard();
            helper.assertTrue(carrying, "No quedó con huevos");
            helper.succeed();
        });
    }

    /** El pez gigante salvaje y con hambre se come un renacuajo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "fish_tadpole", timeoutTicks = 600)
    public static void fishEatsTadpoles(GameTestHelper helper) {
        for (int x = 0; x < 9; x++) {
            for (int z = 0; z < 9; z++) {
                boolean wall = x == 0 || x == 8 || z == 0 || z == 8;
                helper.setBlock(new BlockPos(x, 1, z), net.minecraft.world.level.block.Blocks.STONE);
                for (int y = 2; y <= 3; y++) {
                    helper.setBlock(new BlockPos(x, y, z), wall ? net.minecraft.world.level.block.Blocks.STONE
                            : net.minecraft.world.level.block.Blocks.WATER);
                }
            }
        }
        var fish = helper.spawn(ModEntities.NAMEK_FISH.get(), new BlockPos(3, 2, 3));
        fish.setUpFor(true);
        var tadpole = helper.spawn(ModEntities.NAMEK_TADPOLE.get(), new BlockPos(6, 2, 6));
        fish.makeHungry(0);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(!tadpole.isAlive(), "El renacuajo sigue vivo"))
                .thenExecute(fish::discard)
                .thenSucceed();
    }

    /** El cangrejo sin pelea va a un huevo y lo repasa sin romperlo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "crab_eggs", timeoutTicks = 400)
    public static void crabTendsItsEggs(GameTestHelper helper) {
        floor(helper);
        var egg = new BlockPos(6, 2, 6);
        helper.setBlock(egg, ModBlocks.NAMEK_PEARL_EGGS.get());
        var crab = helper.spawn(ModEntities.NAMEK_CRAB.get(), new BlockPos(2, 2, 2));
        crab.makeAttentive();
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(crab.eggsTended() >= 2, "Repasos: " + crab.eggsTended()))
                .thenExecute(() -> helper.assertBlockPresent(ModBlocks.NAMEK_PEARL_EGGS.get(), egg))
                .thenExecute(crab::discard)
                .thenSucceed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void trexDropsMoreMeatThanItsPreyAndNoNamekHide(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TRexEntity rex = rex(helper, false);
        try {
            var table = level.getServer().reloadableRegistries().getLootTable(rex.getLootTable());
            var params = new LootParams.Builder(level)
                    .withParameter(LootContextParams.THIS_ENTITY, rex)
                    .withParameter(LootContextParams.ORIGIN, rex.position())
                    .withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
                    .create(LootContextParamSets.ENTITY);
            List<ItemStack> drops = table.getRandomItems(params);
            int meat = drops.stream().filter(s -> s.is(ModItems.DINOSAUR_MEAT.get())).mapToInt(ItemStack::getCount).sum();
            helper.assertTrue(meat >= 4, "Debía soltar 4 carnes o más y soltó " + meat);
            helper.assertTrue(drops.stream().anyMatch(s -> s.is(ModItems.LARGE_BONE.get())), "No soltó hueso grande: " + drops);
            helper.assertTrue(drops.stream().noneMatch(s -> s.is(ModItems.NAMEK_HIDE.get())), "Suelta cuero namek");
        } finally {
            rex.discard();
        }
        helper.succeed();
    }
}
