package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekVillages;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Que se pueda vivir en Namek: población que no se borra ni se agota y materiales básicos. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekLifeGameTests {
    private NamekLifeGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekiansPersistAndFearHunters(GameTestHelper helper) {
        var level = helper.getLevel();
        NamekianEntity villager = ModEntities.NAMEKIAN.get().create(level);
        helper.assertFalse(villager.removeWhenFarAway(1e6), "El namekiano se borra al alejarse");
        helper.assertFalse(ModEntities.NAMEKIAN_WARRIOR.get().create(level).removeWhenFarAway(1e6), "El guerrero se borra");
        helper.assertTrue(NamekianEntity.isThreat(ModEntities.TREX.get().create(level)), "No teme al T-Rex");
        helper.assertTrue(ModEntities.TREX.get().create(level).getExperienceReward(level, null) > 0, "El T-Rex no da XP");

        CompoundTag saved = new CompoundTag();
        villager.addAdditionalSaveData(saved);
        saved.putInt("NamekRestock", 1234);
        villager.readAdditionalSaveData(saved);
        CompoundTag again = new CompoundTag();
        villager.addAdditionalSaveData(again);
        helper.assertTrue(again.getInt("NamekRestock") == 1234, "La cuenta de reabastecimiento no se guarda");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekMaterialsCoverTheBasics(GameTestHelper helper) {
        ItemStack cobble = new ItemStack(ModBlocks.NAMEKIAN_COBBLESTONE.get());
        helper.assertTrue(cobble.is(ItemTags.STONE_CRAFTING_MATERIALS), "No sirve para el horno");
        helper.assertTrue(cobble.is(ItemTags.STONE_TOOL_MATERIALS), "No sirve para herramientas");
        helper.assertTrue(new ItemStack(ModBlocks.NAMEKIAN_SAND.get()).is(ItemTags.SMELTS_TO_GLASS), "La arena no da vidrio");
        helper.succeed();
    }

    /** Nada vacío: cada cofre y barril de las estructuras de Namek trae su tabla de botín. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyNamekContainerHasLoot(GameTestHelper helper) {
        var resources = helper.getLevel().getServer().getResourceManager();
        var found = resources.listResources("structure", id -> id.getNamespace().equals(Zenkai.MOD_ID)
                && id.getPath().contains("namek") && id.getPath().endsWith(".nbt"));
        helper.assertFalse(found.isEmpty(), "No se encontró ninguna estructura de Namek");
        found.forEach((id, resource) -> {
            try (var in = resource.open()) {
                CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                var palette = root.getList("palette", 10);
                for (var raw : root.getList("blocks", 10)) {
                    CompoundTag block = (CompoundTag) raw;
                    String name = palette.getCompound(block.getInt("state")).getString("Name");
                    if (!name.equals("minecraft:chest") && !name.equals("minecraft:barrel")) continue;
                    helper.assertTrue(block.getCompound("nbt").contains("LootTable"), "Vacío en " + id + ": " + name);
                }
            } catch (java.io.IOException e) {
                helper.fail("No se pudo leer " + id);
            }
        });
        helper.succeed();
    }

    /** Cada mob de vainilla está en el bioma donde tiene con quién relacionarse, y en ningún otro de Namek. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void vanillaFaunaLivesInNamekWater(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(net.minecraft.core.registries.Registries.BIOME);
        var expected = java.util.Map.of(
                com.hmc.zenkai.registry.ModBiomes.NAMEK_OCEAN, java.util.Set.of("cod", "tropical_fish"),
                com.hmc.zenkai.registry.ModBiomes.NAMEK_SWAMP, java.util.Set.of("cod", "tropical_fish"),
                com.hmc.zenkai.registry.ModBiomes.NAMEK_FLOODED_CAVE, java.util.Set.of("tropical_fish", "glow_squid", "axolotl"),
                com.hmc.zenkai.registry.ModBiomes.NAMEK_PLAINS, java.util.Set.<String>of());
        expected.forEach((key, names) -> {
            var settings = biomes.getOrThrow(key).getMobSettings();
            var found = new java.util.HashSet<String>();
            for (var category : net.minecraft.world.entity.MobCategory.values()) {
                for (var data : settings.getMobs(category).unwrap()) {
                    var id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(data.type);
                    if (id.getNamespace().equals("minecraft")) found.add(id.getPath());
                }
            }
            helper.assertTrue(found.equals(names), key.location() + " tiene " + found + " y se esperaba " + names);
        });
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void aFrogEatsASmallFish(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(1, 2, 1)).getCenter();
        var frog = ModEntities.NAMEK_FROG.get().create(level);
        var fish = net.minecraft.world.entity.EntityType.COD.create(level);
        frog.setPos(at);
        fish.setPos(at.add(0.5, 0, 0));
        level.addFreshEntity(frog);
        level.addFreshEntity(fish);
        helper.assertTrue(frog.snapAtFish() && !fish.isAlive(), "La rana no atrapó al pez");
        frog.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void aCatchBecomesAnOffer(GameTestHelper helper) {
        var villager = ModEntities.NAMEKIAN.get().create(helper.getLevel());
        villager.offerCatch();
        villager.offerCatch();
        long fish = villager.getOffers().stream().filter(o -> o.getResult().is(net.minecraft.world.item.Items.COOKED_COD)).count();
        helper.assertTrue(fish == 1, "Ofertas de pescado: " + fish);
        helper.succeed();
    }

    /** Las ruinas traen su guarnición (tres soldados y un rastreador, persistentes) y la casa, su habitante. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekHousesAndRuinsBringTheirPeople(GameTestHelper helper) {
        var expected = java.util.Map.of(
                "namek_lone_house_small", "namekian=1", "namek_lone_house_large", "namekian=2",
                "namek_ruins_hamlet", "frieza_scout=1,frieza_soldier=3", "namek_ruins_hall", "frieza_scout=1,frieza_soldier=3");
        expected.forEach((name, people) -> {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "structure/" + name + ".nbt");
            try (var in = helper.getLevel().getServer().getResourceManager().open(id)) {
                CompoundTag root = net.minecraft.nbt.NbtIo.readCompressed(in, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
                var found = new java.util.TreeMap<String, Integer>();
                for (var raw : root.getList("entities", 10)) {
                    CompoundTag mob = ((CompoundTag) raw).getCompound("nbt");
                    helper.assertTrue(mob.getBoolean("PersistenceRequired"), "No persiste en " + name);
                    found.merge(mob.getString("id").replace(Zenkai.MOD_ID + ":", ""), 1, Integer::sum);
                }
                String got = found.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue())
                        .collect(java.util.stream.Collectors.joining(","));
                helper.assertTrue(got.equals(people), name + " trae " + got);
            } catch (java.io.IOException e) {
                helper.fail("No se pudo leer " + name);
            }
        });
        helper.succeed();
    }

    private static void floor(GameTestHelper helper, BlockPos from, BlockPos to, net.minecraft.world.level.block.Block block) {
        for (BlockPos p : BlockPos.betweenClosed(from, to)) helper.getLevel().setBlock(p, block.defaultBlockState(), 2);
    }

    private static <T extends net.minecraft.world.entity.Mob> T place(GameTestHelper helper, net.minecraft.world.entity.EntityType<T> type, BlockPos at) {
        T mob = type.create(helper.getLevel());
        mob.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        mob.setPersistenceRequired();
        helper.getLevel().addFreshEntity(mob);
        return mob;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void warriorsCannotHurtVillagers(GameTestHelper helper) {
        var villager = ModEntities.NAMEKIAN.get().create(helper.getLevel());
        var warrior = ModEntities.NAMEKIAN_WARRIOR.get().create(helper.getLevel());
        helper.assertFalse(villager.hurt(helper.getLevel().damageSources().mobAttack(warrior), 5F), "El guerrero hirió al aldeano");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void theNautilusCatchesAFloatingJellyfish(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 30, 1));
        floor(helper, at.offset(-8, -1, -8), at.offset(8, -1, 8), Blocks.STONE);
        var nautilus = place(helper, ModEntities.NAMEK_NAUTILUS.get(), at);
        var jelly = place(helper, ModEntities.NAMEK_JELLYFISH.get(), at.offset(4, 2, 0));
        helper.succeedWhen(() -> {
            helper.assertTrue(!jelly.isAlive(), "Aún no la ha cazado; está a " + nautilus.distanceTo(jelly));
            nautilus.discard();
        });
    }

    /** Anfibio: en una poza honda no se ahoga ni flota hacia fuera, y llega nadando a quien tiene por objetivo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void theNautilusHuntsUnderwater(GameTestHelper helper) {
        // Entera hacia +X y +Z: fuera del área de la prueba las entidades no avanzan.
        BlockPos at = helper.absolutePos(new BlockPos(1, 125, 1));
        floor(helper, at.offset(0, -1, 0), at.offset(10, 6, 4), Blocks.STONE);
        floor(helper, at.offset(1, 0, 1), at.offset(9, 5, 3), Blocks.WATER);
        var nautilus = place(helper, ModEntities.NAMEK_NAUTILUS.get(), at.offset(1, 1, 2));
        var victim = place(helper, net.minecraft.world.entity.EntityType.ZOMBIE, at.offset(8, 0, 2));
        victim.setNoAi(true);
        nautilus.setTarget(victim);
        helper.succeedWhen(() -> {
            helper.assertTrue(victim.getHealth() < victim.getMaxHealth(), "No le alcanza nadando; está a " + nautilus.distanceTo(victim));
            helper.assertTrue(nautilus.isInWater() && nautilus.getHealth() == nautilus.getMaxHealth(), "Se ha salido o se ahoga");
            nautilus.discard();
            victim.discard();
            // Sin vaciar, el agua se derramaría sobre otras arenas.
            floor(helper, at.offset(0, -1, 0), at.offset(10, 6, 4), Blocks.AIR);
        });
    }

    /** El calamar no desaparece al tocarlo: primero recibe mordiscos y con el último se lo come. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void theNautilusBitesASquidBeforeEatingIt(GameTestHelper helper) {
        bitesThenEats(helper, net.minecraft.world.entity.EntityType.SQUID, 140);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void theNautilusBitesAGlowSquidBeforeEatingIt(GameTestHelper helper) {
        bitesThenEats(helper, net.minecraft.world.entity.EntityType.GLOW_SQUID, 160);
    }

    private static void bitesThenEats(GameTestHelper helper, net.minecraft.world.entity.EntityType<? extends net.minecraft.world.entity.Mob> type, int height) {
        BlockPos at = helper.absolutePos(new BlockPos(1, height, 1));
        floor(helper, at.offset(0, -1, 0), at.offset(6, 6, 4), Blocks.STONE);
        floor(helper, at.offset(1, 0, 1), at.offset(5, 5, 3), Blocks.WATER);
        var nautilus = place(helper, ModEntities.NAMEK_NAUTILUS.get(), at.offset(1, 1, 2));
        var squid = place(helper, type, at.offset(4, 1, 2));
        boolean[] wounded = {false};
        helper.succeedWhen(() -> {
            if (squid.isAlive() && squid.getHealth() < squid.getMaxHealth()) wounded[0] = true;
            helper.assertTrue(!squid.isAlive(), "No se lo ha comido; vida " + squid.getHealth());
            helper.assertTrue(wounded[0], "Desapareció sin haber sido atacado");
            nautilus.discard();
            floor(helper, at.offset(0, -1, 0), at.offset(6, 6, 4), Blocks.AIR);
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 900)
    public static void theNautilusGoesBackToItsCeiling(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 50, 1));
        floor(helper, at.offset(-8, -1, -8), at.offset(8, -1, 8), Blocks.STONE);
        floor(helper, at.offset(-8, 14, -8), at.offset(8, 14, 8), Blocks.STONE);
        var nautilus = place(helper, ModEntities.NAMEK_NAUTILUS.get(), at.above(13));
        nautilus.hang();
        nautilus.hurt(helper.getLevel().damageSources().generic(), 1F);
        helper.runAfterDelay(20, () -> helper.succeedWhen(() -> {
            helper.assertTrue(nautilus.isHanging() && nautilus.getY() > at.getY() + 10, "No ha vuelto arriba: y=" + (nautilus.getY() - at.getY()));
            nautilus.discard();
        }));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void jellyfishStayByTheCrystal(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 80, 1));
        floor(helper, at.offset(-10, -1, -10), at.offset(10, -1, 10), Blocks.STONE);
        BlockPos ore = at.offset(7, 0, 0);
        helper.getLevel().setBlock(ore, ModBlocks.NAMEK_CRYSTAL_ORE.get().defaultBlockState(), 2);
        var jelly = place(helper, ModEntities.NAMEK_JELLYFISH.get(), at.above(2));
        helper.runAfterDelay(300, () -> helper.succeedWhen(() -> {
            helper.assertTrue(jelly.distanceToSqr(ore.getCenter()) < 16, "Lejos del cristal: " + Math.sqrt(jelly.distanceToSqr(ore.getCenter())));
            jelly.discard();
        }));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void aFrogGoesAfterADistantFish(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 100, 1));
        floor(helper, at.offset(-10, -1, -10), at.offset(10, -1, 10), Blocks.STONE);
        var frog = place(helper, ModEntities.NAMEK_FROG.get(), at);
        var fish = place(helper, net.minecraft.world.entity.EntityType.COD, at.offset(8, 0, 0));
        fish.setNoAi(true);
        helper.succeedWhen(() -> {
            helper.assertTrue(!fish.isAlive(), "Aún no lo ha comido; está a " + frog.distanceTo(fish));
            frog.discard();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 900)
    public static void anIdleVillagerFishes(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 120, 1));
        floor(helper, at.offset(-6, -1, -6), at.offset(6, -1, 6), Blocks.STONE);
        floor(helper, at.offset(3, -1, -1), at.offset(4, -1, 1), Blocks.WATER);
        helper.getLevel().setDayTime(6000);
        var villager = place(helper, ModEntities.NAMEKIAN.get(), at);
        villager.fishNow();
        helper.succeedWhen(() -> {
            helper.assertTrue(villager.getOffers().stream().anyMatch(o -> o.getResult().is(net.minecraft.world.item.Items.COOKED_COD)),
                    "No ha pescado");
            villager.discard();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 600)
    public static void soldiersPlunderUntouchedVillageBarrels(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 140, 1));
        floor(helper, at.offset(-6, -1, -6), at.offset(6, -1, 6), Blocks.STONE);
        BlockPos barrel = at.offset(4, 0, 0);
        helper.getLevel().setBlock(barrel, Blocks.BARREL.defaultBlockState(), 2);
        var box = (net.minecraft.world.RandomizableContainer) helper.getLevel().getBlockEntity(barrel);
        box.setLootTable(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.LOOT_TABLE,
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "chests/namek_village_barrel")));
        var soldier = place(helper, ModEntities.FRIEZA_SOLDIER.get(), at);
        helper.succeedWhen(() -> {
            helper.assertFalse(soldier.stolen().isEmpty(), "No ha saqueado");
            soldier.discard();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void theNautilusBiteWhileHoldingPoisons(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(new BlockPos(1, 160, 1));
        floor(helper, at.offset(-4, -1, -4), at.offset(4, -1, 4), Blocks.STONE);
        var nautilus = place(helper, ModEntities.NAMEK_NAUTILUS.get(), at);
        var victim = place(helper, ModEntities.NAMEKIAN.get(), at.offset(1, 0, 0));
        victim.setNoAi(true);
        nautilus.grab(victim);
        helper.succeedWhen(() -> {
            helper.assertTrue(victim.hasEffect(net.minecraft.world.effect.MobEffects.POISON), "Sin veneno");
            nautilus.discard();
            victim.discard();
        });
    }

    /** Los carteles del mod llevan su bloque-entidad y las barcas, su tipo propio con su ítem de vuelta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void modWoodsHaveSignsAndBoats(GameTestHelper helper) {
        for (var sign : java.util.List.of(ModBlocks.AJISA_SIGN, ModBlocks.AJISA_WALL_SIGN, ModBlocks.MIRE_SIGN, ModBlocks.MIRE_WALL_SIGN)) {
            helper.assertTrue(net.minecraft.world.level.block.entity.BlockEntityType.SIGN.isValid(sign.get().defaultBlockState()),
                    "Sin bloque-entidad: " + sign.getId());
        }
        for (var sign : java.util.List.of(ModBlocks.AJISA_HANGING_SIGN, ModBlocks.MIRE_WALL_HANGING_SIGN)) {
            helper.assertTrue(net.minecraft.world.level.block.entity.BlockEntityType.HANGING_SIGN.isValid(sign.get().defaultBlockState()),
                    "Sin bloque-entidad: " + sign.getId());
        }
        var ajisa = com.hmc.zenkai.registry.ModBoatTypes.AJISA.getValue();
        var mire = com.hmc.zenkai.registry.ModBoatTypes.MIRE.getValue();
        helper.assertTrue(ajisa.getName().equals("zenkai:ajisa") && mire.getName().equals("zenkai:mire"), "Nombres de barca");
        var boat = new net.minecraft.world.entity.vehicle.Boat(helper.getLevel(), 0, 0, 0);
        boat.setVariant(mire);
        helper.assertTrue(boat.getDropItem() == ModItems.MIRE_BOAT.get(), "La barca de ciénaga no vuelve como su ítem: " + boat.getDropItem());
        helper.succeed();
    }

    /** Cada oficio, en sus cinco niveles, genera todas sus ofertas sin ítems vacíos. */
    /** La etiqueta junta las siete aldeas y el autocompletado la ofrece a ella, no a las variantes. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekVillagesAreSearchedByTag(GameTestHelper helper) {
        var key = net.minecraft.core.registries.Registries.STRUCTURE;
        var registry = helper.getLevel().registryAccess().registryOrThrow(key);
        var tag = net.minecraft.tags.TagKey.create(key, net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek_village"));
        helper.assertTrue(registry.getTag(tag).map(set -> set.size()).orElse(0) == 7, "La etiqueta no junta las siete");
        var builder = new com.mojang.brigadier.suggestion.SuggestionsBuilder("", 0);
        var offered = helper.getLevel().getServer().createCommandSourceStack().suggestRegistryElements(key,
                        net.minecraft.commands.SharedSuggestionProvider.ElementSuggestionType.ALL, builder, null).join()
                .getList().stream().map(s -> s.getText()).toList();
        helper.assertTrue(offered.contains("#zenkai:namek_village") && offered.contains("zenkai:namek_shrine"), "Faltan sugerencias");
        helper.assertTrue(offered.stream().noneMatch(s -> s.startsWith("zenkai:namek_village")), "Siguen saliendo las variantes");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyJobOfferIsValid(GameTestHelper helper) {
        var villager = ModEntities.NAMEKIAN.get().create(helper.getLevel());
        int total = 0;
        for (var job : com.hmc.zenkai.content.entity.namek.NamekianJob.values()) {
            for (int level = 1; level <= 5; level++) {
                for (var listing : com.hmc.zenkai.content.entity.ModVillagerTrades.forJob(job, level)) {
                    var offer = listing.getOffer(villager, villager.getRandom());
                    helper.assertTrue(offer != null && !offer.getResult().isEmpty() && !offer.getCostA().isEmpty(),
                            "Oferta vacía en " + job + " " + level);
                    total++;
                }
            }
        }
        helper.assertTrue(total > 40, "Faltan ofertas: " + total);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void aJellyfishStings(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(1, 2, 1)).getCenter();
        var jelly = ModEntities.NAMEK_JELLYFISH.get().create(level);
        var frog = ModEntities.NAMEK_FROG.get().create(level);
        jelly.setPos(at);
        frog.setPos(at);
        level.addFreshEntity(jelly);
        level.addFreshEntity(frog);
        jelly.sting();
        helper.assertTrue(frog.getHealth() < frog.getMaxHealth() || !frog.isAlive(), "El calambre no hizo daño");
        jelly.discard();
        frog.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void foodMakesTheNautilusLetGo(GameTestHelper helper) {
        var level = helper.getLevel();
        var at = helper.absolutePos(new BlockPos(1, 2, 1)).getCenter();
        var nautilus = ModEntities.NAMEK_NAUTILUS.get().create(level);
        var victim = ModEntities.NAMEKIAN.get().create(level);
        nautilus.setPos(at);
        victim.setPos(at);
        level.addFreshEntity(nautilus);
        level.addFreshEntity(victim);
        nautilus.grab(victim);
        var food = new net.minecraft.world.entity.item.ItemEntity(level, at.x, at.y, at.z, new ItemStack(ModItems.NAMEK_FISH.get()));
        level.addFreshEntity(food);
        helper.assertTrue(nautilus.seekBait() && !nautilus.isGrabbing(), "No soltó a la víctima por la comida");
        nautilus.discard();
        victim.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void theShrineBlessesOnlyOncePerDay(GameTestHelper helper) {
        var player = helper.makeMockPlayer(net.minecraft.world.level.GameType.SURVIVAL);
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(player);
        att.setRaceChosen(true);
        helper.assertTrue(com.hmc.zenkai.content.block.NamekShrineAltarBlock.bless(player), "La primera vez no bendijo");
        helper.assertFalse(com.hmc.zenkai.content.block.NamekShrineAltarBlock.bless(player), "Bendijo dos veces el mismo día");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void aVillagerFindsARoof(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-15, -1, -15), at.offset(15, -1, 15))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        }
        for (BlockPos p : BlockPos.betweenClosed(at.offset(3, 3, 3), at.offset(10, 3, 10))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        }
        NamekianEntity villager = ModEntities.NAMEKIAN.get().create(level);
        villager.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
        helper.runAfterDelay(5, () -> {
            BlockPos roof = null;
            for (int i = 0; i < 10 && roof == null; i++) roof = NamekianEntity.findShelter(villager);
            helper.assertTrue(roof != null && !level.canSeeSky(roof), "No encontró el techo: " + roof);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void anEmptyVillageGetsANewVillager(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos center = helper.absolutePos(new BlockPos(1, 2, 1));
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-16, -1, -16), center.offset(16, -1, 16))) {
            level.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
        }
        var born = NamekVillages.replenish(level, center);
        helper.assertTrue(born instanceof NamekianEntity, "No salió ningún aldeano: " + born);
        born.discard();
        helper.succeed();
    }
}
