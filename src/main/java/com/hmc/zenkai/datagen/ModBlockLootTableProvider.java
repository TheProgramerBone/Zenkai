package com.hmc.zenkai.datagen;

import com.hmc.zenkai.content.block.NamekianHerbCropBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.advancements.critereon.StatePropertiesPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.ApplyBonusCount;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;

public class ModBlockLootTableProvider extends BlockLootSubProvider {
    protected ModBlockLootTableProvider(HolderLookup.Provider registries) {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags(), registries);
    }

    @Override
    protected void generate() {
        dropSelf(ModBlocks.DRAGON_BALL_1.get());
        dropSelf(ModBlocks.DRAGON_BALL_2.get());
        dropSelf(ModBlocks.DRAGON_BALL_3.get());
        dropSelf(ModBlocks.DRAGON_BALL_4.get());
        dropSelf(ModBlocks.DRAGON_BALL_5.get());
        dropSelf(ModBlocks.DRAGON_BALL_6.get());
        dropSelf(ModBlocks.DRAGON_BALL_7.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_1.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_2.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_3.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_4.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_5.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_6.get());
        dropSelf(ModBlocks.NAMEK_DRAGON_BALL_7.get());
        dropSelf(ModBlocks.UPGRADE_BENCH.get());
        add(ModBlocks.ALL_DRAGON_BALLS.get(), noDrop());
        add(ModBlocks.NAMEK_ALL_DRAGON_BALLS.get(), noDrop());
        // Cápsula Hoi-Poi colocada: su stack (con rango y contenido) lo suelta CapsuleBlock.onRemove, no la tabla.
        add(ModBlocks.CAPSULE.get(), noDrop());
        dropOther(ModBlocks.SHIP_CAPSULE.get(), com.hmc.zenkai.registry.ModItems.CAPSULE_SHIP.get());
        dropSelf(ModBlocks.NAMEKIAN_GRASS_BLOCK.get());
        dropSelf(ModBlocks.NAMEKIAN_DIRT.get());
        dropSelf(ModBlocks.ROCKY_BLOCK.get());
        dropSelf(ModBlocks.SAIBAMAN_NEST.get());
        dropSelf(ModBlocks.HFIL_SCORCHED_STONE.get());
        dropSelf(ModBlocks.HFIL_PALE_STONE.get());
        dropSelf(ModBlocks.HFIL_BOILING_MUD.get());
        // Como el hielo compacto: solo con toque de seda.
        dropWhenSilkTouch(ModBlocks.HFIL_BLOOD_ICE.get());
        dropSelf(ModBlocks.HFIL_SULFUR_CRUST.get());
        dropSelf(ModBlocks.HFIL_FUMAROLE.get());
        // Menas del HFIL: los mismos drops que su mena vanilla (fortuna y toque de seda incluidos).
        ModBlocks.HFIL_ORES.values().forEach(m -> m.forEach((type, ore) -> {
            switch (type) {
                case COAL -> add(ore.get(), b -> createOreDrop(b, Items.COAL));
                case IRON -> add(ore.get(), b -> createOreDrop(b, Items.RAW_IRON));
                case COPPER -> add(ore.get(), this::createCopperOreDrops);
                case GOLD -> add(ore.get(), b -> createOreDrop(b, Items.RAW_GOLD));
                case REDSTONE -> add(ore.get(), this::createRedstoneOreDrops);
                case LAPIS -> add(ore.get(), this::createLapisOreDrops);
                case DIAMOND -> add(ore.get(), b -> createOreDrop(b, Items.DIAMOND));
                case KATCHIN -> add(ore.get(), b -> createOreDrop(b, ModItems.RAW_KATCHIN.get()));
            }
        }));
        dropSelf(ModBlocks.HFIL_GEYSER.get());
        dropSelf(ModBlocks.HFIL_SPIKE_ROCK.get());
        dropSelf(ModBlocks.HFIL_CORRUPTED_FLESH.get());
        dropSelf(ModBlocks.HFIL_VOID_STONE.get());
        dropSelf(ModBlocks.HFIL_JANEMBA_BLUE_MASS.get());
        // Como el cristal: solo con toque de seda (romper una esfera no debe dar cientos de bloques).
        // Copia el COLOR al componente BLOCK_STATE del ítem: sin eso la gelatina teñida volvía a ser
        // rosa al recogerla. El reflejo (SHINE) no se copia: es cosa de la generación.
        add(ModBlocks.HFIL_JANEMBA_BUBBLE.get(), b -> net.minecraft.world.level.storage.loot.LootTable.lootTable()
                .withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool()
                        .when(hasSilkTouch())
                        .setRolls(net.minecraft.world.level.storage.loot.providers.number.ConstantValue.exactly(1.0f))
                        .add(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(b)
                                .apply(net.minecraft.world.level.storage.loot.functions.CopyBlockState.copyState(b)
                                        .copy(com.hmc.zenkai.content.block.JanembaBubbleBlock.COLOR)))));
        dropSelf(ModBlocks.HFIL_CINDER_SAND.get());
        dropSelf(ModBlocks.HFIL_CINDER_SANDSTONE.get());
        dropSelf(ModBlocks.NAMEKIAN_COBBLESTONE.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_BLACK.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_BLUE.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_BROWN.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_CYAN.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_GRAY.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_LIGHT_BLUE.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_LIGHT_GRAY.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_DARK_GREEN.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_RED.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_YELLOW.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_MAGENTA.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_WHITE.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_PURPLE.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_GREEN.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_PINK.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_ORANGE.get());
        dropSelf(ModBlocks.STRUCTURAL_CONCRETE_DARK_RED.get());
        dropSelf(ModBlocks.KATCHIN_BLOCK.get());
        ModBlocks.INFUSED_KATCHIN_BLOCKS.values().forEach(b -> dropSelf(b.get()));
        dropSelf(ModBlocks.ARMOR_FABRICATOR.get());
        dropSelf(ModBlocks.IMBUING_STATION.get());
        dropSelf(ModBlocks.CRUSHER.get());
        dropSelf(ModBlocks.TRANSMISSION_BEACON.get());
        dropSelf(ModBlocks.KI_TURRET.get());
        dropSelf(ModBlocks.BARRIER_GENERATOR.get());
        dropSelf(ModBlocks.KI_INFUSER.get());
        dropSelf(ModBlocks.KI_CONDENSER.get());
        dropSelf(ModBlocks.KI_REFINER.get());
        dropSelf(ModBlocks.CUT_KATCHIN.get());
        dropSelf(ModBlocks.CUT_KATCHIN_STAIRS.get());
        dropSelf(ModBlocks.CUT_KATCHIN_WALL.get());
        dropSelf(ModBlocks.KATCHIN_PILLAR.get());
        add(ModBlocks.CUT_KATCHIN_SLAB.get(), this::createSlabItemTable);
        dropSelf(ModBlocks.NAMEKIAN_LAMP.get());
        // Una lámina limpia por cara (como el liquen); la copia no viaja en el ítem.
        add(ModBlocks.COPYCAT_SHEET.get(), b -> createMultifaceBlockDrops(b,
                net.minecraft.world.level.storage.loot.predicates.ExplosionCondition.survivesExplosion()));
        dropSelf(ModBlocks.ENERGY_GENERATOR.get());
        dropSelf(ModBlocks.GRAVITY_CHAMBER.get());
        dropSelf(ModBlocks.GRAVITY_CHAMBER_PORT.get());
        dropSelf(ModBlocks.ENERGY_CABLE.get());
        dropSelf(ModBlocks.FLUID_PIPE.get());
        dropSelf(ModBlocks.ITEM_PIPE.get());
        // Los tanques sueltan su contenido y los modos de cara dentro del ítem.
        add(ModBlocks.ENERGY_TANK.get(), this::transportTankTable);
        add(ModBlocks.FLUID_TANK.get(), this::transportTankTable);
        // Dos mitades, un solo ítem: suelta solo la inferior (como las puertas de vanilla).
        // Cámaras multibloque (0.7.2): cada pieza suelta su ítem con SU parte del contenido (MachineState).
        dropSelf(ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        dropSelf(ModBlocks.RECOVERY_TANK.get());

        for (var fam : ModBlocks.buildingFamilies()) {
            dropSelf(fam.block().get());
            dropSelf(fam.stairs().get());
            dropSelf(fam.wall().get());
            add(fam.slab().get(), this::createSlabItemTable);
        }
        for (var v : com.hmc.zenkai.registry.VanillaColoredVariants.ALL) {
            dropSelf(v.stairs().get());
            add(v.slab().get(), this::createSlabItemTable);
        }

        add(ModBlocks.NAMEKIAN_STONE.get(),
                createSingleItemTableWithSilkTouch(ModBlocks.NAMEKIAN_STONE.get(), ModBlocks.NAMEKIAN_COBBLESTONE));
        add(ModBlocks.NAMEKIAN_GRASS_BLOCK.get(),
                createSingleItemTableWithSilkTouch(ModBlocks.NAMEKIAN_GRASS_BLOCK.get(), ModBlocks.NAMEKIAN_DIRT));
        dropSelf(ModBlocks.NAMEKIAN_SAND.get());
        // Pedernal como la grava de vainilla: sin él no había flechas ni mechero con material de Namek.
        add(ModBlocks.NAMEKIAN_GRAVEL.get(), b -> createSilkTouchDispatchTable(b, applyExplosionCondition(b,
                net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(net.minecraft.world.item.Items.FLINT)
                        .when(net.minecraft.world.level.storage.loot.predicates.BonusLevelTableCondition.bonusLevelFlatChance(
                                registries.lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT)
                                        .getOrThrow(net.minecraft.world.item.enchantment.Enchantments.FORTUNE),
                                0.1f, 0.14285715f, 0.25f, 1.0f))
                        .otherwise(net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(b)))));
        add(ModBlocks.NAMEKIAN_COAL_ORE.get(),
                b -> createOreDrop(b, Items.COAL));
        add(ModBlocks.NAMEKIAN_IRON_ORE.get(),
                b -> createOreDrop(b, Items.RAW_IRON));
        add(ModBlocks.NAMEKIAN_GOLD_ORE.get(),
                b -> createOreDrop(b, Items.RAW_GOLD));
        add(ModBlocks.NAMEKIAN_DIAMOND_ORE.get(),
                b -> createOreDrop(b, Items.DIAMOND));
        add(ModBlocks.NAMEKIAN_COPPER_ORE.get(),
                this::createCopperOreDrops);
        add(ModBlocks.NAMEKIAN_REDSTONE_ORE.get(),
                this::createRedstoneOreDrops);
        add(ModBlocks.NAMEKIAN_LAPIS_ORE.get(),
                this::createLapisOreDrops);
        add(ModBlocks.NAMEKIAN_DIRT_PATH.get(),
                b -> createSingleItemTable(ModBlocks.NAMEKIAN_DIRT.get()));
        add(ModBlocks.KATCHIN_ORE.get(),
                b -> createOreDrop(b, ModItems.RAW_KATCHIN.get()));
        add(ModBlocks.DEEPSLATE_KATCHIN_ORE.get(),
                b -> createOreDrop(b, ModItems.RAW_KATCHIN.get()));

        dropSelf(ModBlocks.AJISA_LOG.get());
        dropSelf(ModBlocks.AJISA_WOOD.get());
        dropSelf(ModBlocks.STRIPPED_AJISA_LOG.get());
        dropSelf(ModBlocks.STRIPPED_AJISA_WOOD.get());
        dropSelf(ModBlocks.AJISA_PLANKS.get());
        dropSelf(ModBlocks.AJISA_ROOT.get());
        dropSelf(ModBlocks.AJISA_ROOTWOOD.get());
        dropSelf(ModBlocks.AJISA_POD.get());
        dropSelf(ModBlocks.NAMEK_ROOT_MOSS.get());
        dropSelf(ModBlocks.NAMEK_ROOT_MOSS_CARPET.get());
        dropSelf(ModBlocks.AJISA_SAPLING.get());
        dropSelf(ModBlocks.AJISA_STAIRS.get());
        dropSelf(ModBlocks.AJISA_FENCE.get());
        dropSelf(ModBlocks.AJISA_FENCE_GATE.get());
        dropSelf(ModBlocks.AJISA_TRAPDOOR.get());
        dropSelf(ModBlocks.AJISA_BUTTON.get());
        dropSelf(ModBlocks.AJISA_PRESSURE_PLATE.get());
        dropSelf(ModBlocks.AJISA_FLOWER.get());

        // Macetas llenas: sueltan la maceta y la planta.
        ModBlocks.POTTED_PLANTS.forEach(pot -> dropPottedContents(pot.get()));

        // Plantas de Namek (1b): como sus equivalentes de vainilla (semillas de trigo o tijeras), salvo el junco, que se
        // suelta entero, y el hongo, que se suelta siempre.
        // La hierba de Namek da semillas de su hierba curativa, no trigo de la Tierra.
        add(ModBlocks.NAMEK_DEW_TUFT.get(), this::namekGrassDrops);
        add(ModBlocks.NAMEK_SPIRAL_FERN.get(), this::namekGrassDrops);
        add(ModBlocks.NAMEK_CYAN_STALK.get(), b -> namekTallGrassDrops(b, ModBlocks.NAMEK_DEW_TUFT.get()));
        add(ModBlocks.NAMEK_BLUE_RUSH.get(), b -> createSinglePropConditionTable(b, DoublePlantBlock.HALF, DoubleBlockHalf.LOWER));
        add(ModBlocks.NAMEK_ALGAE.get(), this::createDoublePlantShearsDrop);
        dropSelf(ModBlocks.NAMEK_LAMP_MUSHROOM.get());
        dropSelf(ModBlocks.NAMEK_SHELL_STONE.get());
        dropSelf(ModBlocks.NAMEK_PEARL_EGGS.get());
        add(ModBlocks.NAMEK_FROGSPAWN.get(), b -> LootTable.lootTable()
                .withPool(LootPool.lootPool().when(hasSilkTouch()).setRolls(ConstantValue.exactly(1.0f))
                        .add(LootItem.lootTableItem(b)
                                .apply(net.minecraft.world.level.storage.loot.functions.CopyBlockState.copyState(b)
                                        .copy(com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock.PARENT_A)
                                        .copy(com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock.PARENT_B)))));
        dropSelf(ModBlocks.NAMEK_MANTA_EGG.get());
        dropSelf(ModBlocks.NAMEK_NACRE.get());
        dropSelf(ModBlocks.NAMEK_NACRE_RIB.get());
        dropSelf(ModBlocks.NAMEK_POLISHED_NACRE.get());
        dropSelf(ModBlocks.NAMEK_PEARL_LAMP.get());
        dropSelf(ModBlocks.NAMEK_JELLYFISH_JAR.get());
        // Como la grava sospechosa: romperla pierde lo que hubiera dentro.
        add(ModBlocks.NAMEK_BURIED_SHELL.get(), noDrop());
        add(ModBlocks.NAMEK_CRACKED_STONE.get(),
                createSingleItemTableWithSilkTouch(ModBlocks.NAMEK_CRACKED_STONE.get(), ModBlocks.NAMEKIAN_COBBLESTONE));

        // Segunda tanda: flores y raíces, siempre; el moho y el liquen, solo con tijeras (como sus equivalentes de vanilla);
        // el arbusto de baya, como la baya dulce (2-3 bayas maduro, 1-2 a medias) y también con fortuna.
        dropSelf(ModBlocks.NAMEK_BELLFLOWER.get());
        dropSelf(ModBlocks.NAMEK_STAR_FLOWER.get());
        dropSelf(ModBlocks.MIRE_ROOTS.get());
        add(ModBlocks.NAMEK_MOSS_VINES.get(), b -> createShearsOnlyDrop(ModBlocks.NAMEK_MOSS_VINES.get()));
        add(ModBlocks.NAMEK_MOSS_VINES_PLANT.get(), b -> createShearsOnlyDrop(ModBlocks.NAMEK_MOSS_VINES.get()));
        add(ModBlocks.NAMEK_ROCK_LICHEN.get(), b -> createMultifaceBlockDrops(b, HAS_SHEARS));
        add(ModBlocks.NAMEK_BERRY_BUSH.get(), this::berryBushDrops);

        // La losa suelta dos si estaba doble; la puerta solo una vez pese a ocupar dos bloques.
        add(ModBlocks.AJISA_SLAB.get(), this::createSlabItemTable);
        add(ModBlocks.AJISA_DOOR.get(), this::createDoorTable);
        dropSelf(ModBlocks.AJISA_SIGN.get());
        dropSelf(ModBlocks.AJISA_HANGING_SIGN.get());
        dropSelf(ModBlocks.MIRE_SIGN.get());
        dropSelf(ModBlocks.MIRE_HANGING_SIGN.get());

        // Hojas: sapling con la probabilidad de vainilla y palos con la suya.
        add(ModBlocks.AJISA_LEAVES.get(),
                b -> createLeavesDrops(b, ModBlocks.AJISA_SAPLING.get(), NORMAL_LEAVES_SAPLING_CHANCES));

        dropSelf(ModBlocks.MIRE_LOG.get());
        dropSelf(ModBlocks.MIRE_WOOD.get());
        dropSelf(ModBlocks.STRIPPED_MIRE_LOG.get());
        dropSelf(ModBlocks.STRIPPED_MIRE_WOOD.get());
        dropSelf(ModBlocks.MIRE_PLANKS.get());
        dropSelf(ModBlocks.MIRE_SAPLING.get());
        dropSelf(ModBlocks.MIRE_STAIRS.get());
        dropSelf(ModBlocks.MIRE_FENCE.get());
        dropSelf(ModBlocks.MIRE_FENCE_GATE.get());
        dropSelf(ModBlocks.MIRE_TRAPDOOR.get());
        dropSelf(ModBlocks.MIRE_BUTTON.get());
        dropSelf(ModBlocks.MIRE_PRESSURE_PLATE.get());

        // La losa suelta dos si estaba doble; la puerta solo una vez pese a ocupar dos bloques.
        add(ModBlocks.MIRE_SLAB.get(), this::createSlabItemTable);
        add(ModBlocks.MIRE_DOOR.get(), this::createDoorTable);

        // Hojas: sapling con la probabilidad de vainilla y palos con la suya.
        add(ModBlocks.MIRE_LEAVES.get(),
                b -> createLeavesDrops(b, ModBlocks.MIRE_SAPLING.get(), NORMAL_LEAVES_SAPLING_CHANCES));

        addRandomDrops(ModBlocks.DRAGON_BALL_STONE.get(), List.of(
                ModBlocks.DRAGON_BALL_1.get(),
                ModBlocks.DRAGON_BALL_2.get(),
                ModBlocks.DRAGON_BALL_3.get(),
                ModBlocks.DRAGON_BALL_4.get(),
                ModBlocks.DRAGON_BALL_5.get(),
                ModBlocks.DRAGON_BALL_6.get(),
                ModBlocks.DRAGON_BALL_7.get()
        ));

        addRandomDrops(ModBlocks.NAMEK_DRAGON_BALL_STONE.get(), List.of(
                ModBlocks.NAMEK_DRAGON_BALL_1.get(),
                ModBlocks.NAMEK_DRAGON_BALL_2.get(),
                ModBlocks.NAMEK_DRAGON_BALL_3.get(),
                ModBlocks.NAMEK_DRAGON_BALL_4.get(),
                ModBlocks.NAMEK_DRAGON_BALL_5.get(),
                ModBlocks.NAMEK_DRAGON_BALL_6.get(),
                ModBlocks.NAMEK_DRAGON_BALL_7.get()
        ));

        // Madura suelta 1-2 hierbas y 1-2 semillas; verde solo la semilla.
        LootItemCondition.Builder grown = LootItemBlockStatePropertyCondition
                .hasBlockStateProperties(ModBlocks.NAMEKIAN_HERB_CROP.get())
                .setProperties(StatePropertiesPredicate.Builder.properties()
                        .hasProperty(NamekianHerbCropBlock.AGE, NamekianHerbCropBlock.MAX_AGE));

        add(ModBlocks.NAMEKIAN_HERB_CROP.get(),
                createCropDrops(ModBlocks.NAMEKIAN_HERB_CROP.get(),
                        ModItems.NAMEKIAN_HERB.get(),
                        ModItems.NAMEKIAN_HERB_SEEDS.get(),
                        grown));

        // Cristal de Namek: 1 con fortuna, como el diamante. Ciclo cortísimo mena -> moneda.
        add(ModBlocks.NAMEK_CRYSTAL_ORE.get(),
                b -> createOreDrop(b, ModItems.NAMEK_CRYSTAL.get()));

        // Racimo: 1-2 cristales (es la moneda del comercio: poco); con toque de seda, el racimo.
        add(ModBlocks.NAMEK_CRYSTAL_CLUSTER.get(),
                b -> createSilkTouchDispatchTable(b, applyExplosionDecay(b,
                        LootItem.lootTableItem(ModItems.NAMEK_CRYSTAL.get())
                                .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0F, 2.0F))))));

        // El germinal y sus brotes no sueltan nada, ni con toque de seda: solo da cristal el racimo completo.
        add(ModBlocks.BUDDING_NAMEK_CRYSTAL.get(), noDrop());
        add(ModBlocks.SMALL_NAMEK_CRYSTAL_BUD.get(), this::createSilkTouchOnlyTable);
        add(ModBlocks.MEDIUM_NAMEK_CRYSTAL_BUD.get(), this::createSilkTouchOnlyTable);
        add(ModBlocks.LARGE_NAMEK_CRYSTAL_BUD.get(), this::createSilkTouchOnlyTable);

        // Cristal Energético: 4-5 con fortuna, como la redstone. Es el "redstone de Namek",
        // así que tiene que salir a puñados o no da para fabricar nada.
        add(ModBlocks.ENERGY_CRYSTAL_ORE.get(),
                b -> createSilkTouchDispatchTable(b, applyExplosionDecay(b,
                        LootItem.lootTableItem(ModItems.ENERGY_CRYSTAL.get())
                                .apply(SetItemCountFunction.setCount(UniformGenerator.between(4.0F, 5.0F)))
                                .apply(ApplyBonusCount.addOreBonusCount(
                                        registries.holderOrThrow(Enchantments.FORTUNE))))));

        // Piedra Sagrada: 4-9 con fortuna, tabla idéntica a la del lapislázuli.
        add(ModBlocks.SACRED_STONE_ORE.get(),
                b -> createSilkTouchDispatchTable(b, applyExplosionDecay(b,
                        LootItem.lootTableItem(ModItems.SACRED_STONE.get())
                                .apply(SetItemCountFunction.setCount(UniformGenerator.between(4.0F, 9.0F)))
                                .apply(ApplyBonusCount.addOreBonusCount(
                                        registries.holderOrThrow(Enchantments.FORTUNE))))));



        dropSelf(ModBlocks.NAMEK_CRYSTAL_BLOCK.get());
        dropSelf(ModBlocks.ENERGY_CRYSTAL_BLOCK.get());
        dropSelf(ModBlocks.SACRED_STONE_BLOCK.get());
        dropSelf(ModBlocks.SACRED_STONE_STAIRS.get());
        dropSelf(ModBlocks.SACRED_STONE_WALL.get());
        dropSelf(ModBlocks.POLISHED_SACRED_STONE.get());
        dropSelf(ModBlocks.POLISHED_SACRED_STONE_STAIRS.get());
        dropSelf(ModBlocks.POLISHED_SACRED_STONE_WALL.get());
        dropSelf(ModBlocks.SACRED_STONE_BRICKS.get());
        dropSelf(ModBlocks.SACRED_STONE_BRICK_STAIRS.get());
        dropSelf(ModBlocks.SACRED_STONE_BRICK_WALL.get());

        add(ModBlocks.SACRED_STONE_SLAB.get(), this::createSlabItemTable);
        add(ModBlocks.POLISHED_SACRED_STONE_SLAB.get(), this::createSlabItemTable);
        add(ModBlocks.SACRED_STONE_BRICK_SLAB.get(), this::createSlabItemTable);

    }

    protected LootTable.Builder createMultipleOreDrops(Block pBlock, Item item, float minDrops, float maxDrops) {
        HolderLookup.RegistryLookup<Enchantment> registrylookup = this.registries.lookupOrThrow(Registries.ENCHANTMENT);
        return this.createSilkTouchDispatchTable(pBlock,
                this.applyExplosionDecay(pBlock, LootItem.lootTableItem(item)
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(minDrops, maxDrops)))
                        .apply(ApplyBonusCount.addOreBonusCount(registrylookup.getOrThrow(Enchantments.FORTUNE)))));
    }

    private void addRandomDrops(Block block, List<Block> drops) {
        LootPool.Builder pool = LootPool.lootPool()
                .setRolls(ConstantValue.exactly(1));

        for (Block block1 : drops) {
            pool.add(LootItem.lootTableItem(block1).setWeight(1));
        }

        this.add(block, LootTable.lootTable().withPool(pool));
    }

    @Override
    protected @NotNull Iterable<Block> getKnownBlocks() {
        // El Motor de Ki trae su tabla escrita a mano en src/main/resources (compat de Create): sin
        // excluirlo, runData se cae con «Missing loottable zenkai:blocks/ki_motor».
        return ModBlocks.MOD_BLOCKS.getEntries().stream().map(Holder::value)
                .filter(b -> b != ModBlocks.KI_MOTOR.get())::iterator;
    }

    /** Tabla de un tanque de transporte: él mismo, con los componentes que escribe su block entity. */
    private LootTable.Builder transportTankTable(Block block) {
        return LootTable.lootTable().withPool(applyExplosionCondition(block, LootPool.lootPool()
                .setRolls(ConstantValue.exactly(1.0f))
                .add(LootItem.lootTableItem(block).apply(
                        net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction
                                .copyComponents(net.minecraft.world.level.storage.loot.functions.CopyComponentsFunction.Source.BLOCK_ENTITY)
                                .include(com.hmc.zenkai.registry.ModDataComponents.STORED_ENERGY.get())
                                .include(com.hmc.zenkai.registry.ModDataComponents.TRANSPORT_FLUID.get())
                                .include(com.hmc.zenkai.registry.ModDataComponents.TRANSPORT_MODES.get())))));
    }

    /** Arbusto de baya: 2-3 bayas con la etapa 3, 1-2 con la 2; ninguna antes. La fortuna suma bayas. */
    private LootTable.Builder berryBushDrops(Block bush) {
        var berry = ModItems.NAMEK_BERRY.get();
        var age = net.minecraft.world.level.block.SweetBerryBushBlock.AGE;
        return applyExplosionDecay(bush, LootTable.lootTable()
                .withPool(LootPool.lootPool()
                        .when(LootItemBlockStatePropertyCondition.hasBlockStateProperties(bush)
                                .setProperties(StatePropertiesPredicate.Builder.properties().hasProperty(age, 3)))
                        .add(LootItem.lootTableItem(berry))
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(2.0F, 3.0F)))
                        .apply(ApplyBonusCount.addUniformBonusCount(registries.holderOrThrow(Enchantments.FORTUNE))))
                .withPool(LootPool.lootPool()
                        .when(LootItemBlockStatePropertyCondition.hasBlockStateProperties(bush)
                                .setProperties(StatePropertiesPredicate.Builder.properties().hasProperty(age, 2)))
                        .add(LootItem.lootTableItem(berry))
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(1.0F, 2.0F)))
                        .apply(ApplyBonusCount.addUniformBonusCount(registries.holderOrThrow(Enchantments.FORTUNE)))));
    }

    private static final float NAMEK_SEED_CHANCE = 0.03F;

    private LootTable.Builder namekGrassDrops(net.minecraft.world.level.block.Block block) {
        return createShearsDispatchTable(block, applyExplosionDecay(block,
                net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(com.hmc.zenkai.registry.ModItems.NAMEKIAN_HERB_SEEDS.get())
                        .when(net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition.randomChance(NAMEK_SEED_CHANCE))));
    }

    /** La planta doble de vainilla (tijeras: dos matas), con las semillas de Namek en lugar de las de trigo. */
    private LootTable.Builder namekTallGrassDrops(net.minecraft.world.level.block.Block block,
                                                  net.minecraft.world.level.block.Block sheared) {
        var shears = net.minecraft.world.level.storage.loot.predicates.MatchTool.toolMatches(
                net.minecraft.advancements.critereon.ItemPredicate.Builder.item()
                        .of(net.neoforged.neoforge.common.Tags.Items.TOOLS_SHEAR));
        var entry = net.minecraft.world.level.storage.loot.entries.LootItem.lootTableItem(sheared)
                .apply(net.minecraft.world.level.storage.loot.functions.SetItemCountFunction.setCount(
                        net.minecraft.world.level.storage.loot.providers.number.ConstantValue.exactly(2f)))
                .when(shears)
                .otherwise(net.minecraft.world.level.storage.loot.entries.LootItem
                        .lootTableItem(com.hmc.zenkai.registry.ModItems.NAMEKIAN_HERB_SEEDS.get())
                        .when(net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition.randomChance(NAMEK_SEED_CHANCE)));
        var table = LootTable.lootTable();
        // Un pool por mitad: cada uno exige que la otra siga en su sitio, así se rompa por donde se rompa sale una vez.
        for (var half : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.values()) {
            var other = half == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                    ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER
                    : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER;
            table.withPool(net.minecraft.world.level.storage.loot.LootPool.lootPool().add(entry)
                    .when(net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition
                            .hasBlockStateProperties(block).setProperties(net.minecraft.advancements.critereon.StatePropertiesPredicate.Builder
                                    .properties().hasProperty(net.minecraft.world.level.block.DoublePlantBlock.HALF, half)))
                    .when(net.minecraft.world.level.storage.loot.predicates.LocationCheck.checkLocation(
                            net.minecraft.advancements.critereon.LocationPredicate.Builder.location().setBlock(
                                    net.minecraft.advancements.critereon.BlockPredicate.Builder.block().of(block).setProperties(
                                            net.minecraft.advancements.critereon.StatePropertiesPredicate.Builder.properties()
                                                    .hasProperty(net.minecraft.world.level.block.DoublePlantBlock.HALF, other))),
                            new net.minecraft.core.BlockPos(0, half == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? 1 : -1, 0))));
        }
        return table;
    }
}
