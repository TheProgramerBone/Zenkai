package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.ArmorFabricatorBlockEntity;
import com.hmc.zenkai.content.blockentity.ImbuingStationBlockEntity;
import com.hmc.zenkai.content.item.BloodItem;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.armor.ArmorSets;
import com.hmc.zenkai.feature.armor.ImbuedAttributes;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModDataMaps;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fase 5b de la 0.7.0: la máquina de fabricación fabrica una pieza con patrón + material + FE (el patrón no se gasta),
 * la pestaña de atributos imbuye con FE + fluido de Ki + sangre según la curva de ImbueCost, y el data map de sangre
 * carga del datapack.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ArmorFabricatorGameTests {
    private ArmorFabricatorGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    /** Estación de imbuido (separada de la fabricadora el 2026-11-23): imbuir, plantillas e infundir viven ahí. */
    private static ImbuingStationBlockEntity station(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.IMBUING_STATION.get());
        return (ImbuingStationBlockEntity) helper.getBlockEntity(POS);
    }

    private static ArmorFabricatorBlockEntity place(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.ARMOR_FABRICATOR.get());
        return (ArmorFabricatorBlockEntity) helper.getBlockEntity(POS);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fabricatesPieceAndKeepsPattern(GameTestHelper helper) {
        ArmorFabricatorBlockEntity be = place(helper);
        be.fillEnergyForTests(100_000);
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_PATTERN, ArmorSets.pattern(ArmorSets.FRIEZA_FORCE_ARMOR));
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST, new ItemStack(ModItems.KATCHIN_INGOT.get(), 5));
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST + 4, new ItemStack(ModItems.KATCHIN_INGOT.get(), 5));
        be.selectPiece(1);   // peto: 8 lingotes, 40 000 FE, 200 ticks

        BlockPos abs = helper.absolutePos(POS);
        for (int i = 0; i < 250; i++) {
            ArmorFabricatorBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        }
        ItemStack out = be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_OUTPUT);
        helper.assertTrue(out.is(ModItems.dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.FRIEZA_FORCE_ARMOR, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE)), "Debería salir el peto del ejército de Freezer, sale " + out);
        int left = be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST).getCount()
                + be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST + 4).getCount();
        helper.assertTrue(left == 2, "De 10 lingotes deberían quedar 2, quedan " + left);
        helper.assertTrue(be.energyStored() == 60_000, "Deberían quedar 60 000 FE, quedan " + be.energyStored());
        helper.assertTrue(!be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_PATTERN).isEmpty(),
                "El patrón no debe gastarse");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void imbueSpendsBloodEnergyAndFluid(GameTestHelper helper) {
        ImbuingStationBlockEntity be = station(helper);
        be.fillEnergyForTests(100_000);
        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_ARMOR, new ItemStack(Items.IRON_CHESTPLATE));
        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_BLOOD, BloodItem.of(ModItems.STRENGTH_BLOOD.get(), 2, 1));

        helper.assertTrue(be.imbue() == ImbuingStationBlockEntity.ImbueResult.NO_FLUID, "Sin fluido de Ki no debe imbuir");
        be.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), 1000), IFluidHandler.FluidAction.EXECUTE);

        helper.assertTrue(be.imbue() == ImbuingStationBlockEntity.ImbueResult.OK, "Con FE, fluido y sangre debe imbuir");
        ItemStack piece = be.items().getStackInSlot(ImbuingStationBlockEntity.SLOT_ARMOR);
        int str = piece.getOrDefault(ModDataComponents.IMBUED.get(), ImbuedAttributes.NONE).get(ZenkaiAttributes.STRENGTH);
        helper.assertTrue(str == 2, "Sangre Saiyan concentrada = +2 STR, da " + str);
        helper.assertTrue(be.items().getStackInSlot(ImbuingStationBlockEntity.SLOT_BLOOD).isEmpty(), "La sangre se gasta");
        helper.assertTrue(be.energyStored() == 98_000, "2 puntos bajo el umbral = 2 000 FE; quedan " + be.energyStored());
        helper.assertTrue(be.tank().getFluidAmount() == 800, "2 puntos = 200 mB; quedan " + be.tank().getFluidAmount());
        helper.assertTrue(be.imbue() == ImbuingStationBlockEntity.ImbueResult.NO_INPUT, "Sin sangre no debe imbuir");
        helper.succeed();
    }

    /**
     * Tipo de Ki (2026-11-22): el peto de diamante pide Ki Súper (automático); con Base no vale, con Súper cuesta lo de
     * siempre y con Divino (un tipo más) la mitad.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void imbueRequiresKiTypeAndHigherCostsHalf(GameTestHelper helper) {
        ImbuingStationBlockEntity be = station(helper);
        be.fillEnergyForTests(100_000);
        ItemStack diamond = new ItemStack(Items.DIAMOND_CHESTPLATE);
        helper.assertTrue(ImbuingStationBlockEntity.requiredKiType(helper.getLevel(), diamond) == KiEnergyType.SUPER,
                "El peto de diamante debería pedir Ki Súper (tipo automático: armadura + dureza)");
        helper.assertTrue(ImbuingStationBlockEntity.requiredKiType(helper.getLevel(), new ItemStack(Items.IRON_CHESTPLATE))
                == KiEnergyType.BASE, "Una pieza sin receta pide Ki Base");

        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_ARMOR, diamond);
        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_BLOOD, BloodItem.of(ModItems.STRENGTH_BLOOD.get(), 2, 2));
        be.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), 1000), IFluidHandler.FluidAction.EXECUTE);
        helper.assertTrue(be.imbue() == ImbuingStationBlockEntity.ImbueResult.NO_FLUID, "Ki Base no vale si pide Súper");

        be.tank().setFluid(new FluidStack(KiEnergyType.DIVINE.fluid().source().get(), 1000));
        helper.assertTrue(be.imbue() == ImbuingStationBlockEntity.ImbueResult.OK, "Ki Divino (superior) debe valer");
        helper.assertTrue(be.tank().getFluidAmount() == 900, "2 puntos = 200 mB de Súper = 100 mB de Divino; quedan "
                + be.tank().getFluidAmount());
        helper.succeed();
    }

    /** Carga de imbuir (2026-11-22): no imbuye al pulsar, sino tras IMBUE_TICKS; quitar la sangre a mitad cancela sin gastar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void imbueChargesBeforeApplying(GameTestHelper helper) {
        ImbuingStationBlockEntity be = station(helper);
        be.fillEnergyForTests(100_000);
        be.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), 1000), IFluidHandler.FluidAction.EXECUTE);
        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_ARMOR, new ItemStack(Items.IRON_CHESTPLATE));
        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_BLOOD, BloodItem.of(ModItems.STRENGTH_BLOOD.get(), 1, 2));
        BlockPos abs = helper.absolutePos(POS);
        Runnable tick = () -> ImbuingStationBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);

        helper.assertTrue(be.startImbue() == ImbuingStationBlockEntity.ImbueResult.OK, "Debe arrancar la carga");
        for (int i = 0; i < ImbuingStationBlockEntity.IMBUE_TICKS - 2; i++) tick.run();
        ItemStack piece = be.items().getStackInSlot(ImbuingStationBlockEntity.SLOT_ARMOR);
        helper.assertTrue(piece.getOrDefault(ModDataComponents.IMBUED.get(), ImbuedAttributes.NONE).get(ZenkaiAttributes.STRENGTH) == 0,
                "Antes de acabar la carga no debe imbuir");
        for (int i = 0; i < 3; i++) tick.run();
        piece = be.items().getStackInSlot(ImbuingStationBlockEntity.SLOT_ARMOR);
        helper.assertTrue(piece.getOrDefault(ModDataComponents.IMBUED.get(), ImbuedAttributes.NONE).get(ZenkaiAttributes.STRENGTH) == 1,
                "Al acabar la carga debe dar +1 STR");

        be.startImbue();
        tick.run();
        be.items().setStackInSlot(ImbuingStationBlockEntity.SLOT_BLOOD, ItemStack.EMPTY);
        tick.run();
        helper.assertTrue(!be.imbuing(), "Quitar la sangre a mitad cancela la carga");
        helper.assertTrue(be.tank().getFluidAmount() == 900, "La carga cancelada no gasta fluido; quedan " + be.tank().getFluidAmount());
        helper.succeed();
    }

    /** Tipo automático (2026-11-22): armadura + dureza frente a la vanilla del mismo tipo; las recetas mandan, también para bajar. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void autoKiTierByArmorAndToughness(GameTestHelper helper) {
        var level = helper.getLevel();
        record Case(net.minecraft.world.item.Item item, KiEnergyType want) {}
        for (Case c : new Case[]{
                new Case(Items.LEATHER_HELMET, KiEnergyType.BASE), new Case(Items.IRON_CHESTPLATE, KiEnergyType.BASE),
                new Case(Items.GOLDEN_LEGGINGS, KiEnergyType.BASE), new Case(Items.DIAMOND_BOOTS, KiEnergyType.SUPER),
                new Case(Items.DIAMOND_CHESTPLATE, KiEnergyType.SUPER), new Case(Items.NETHERITE_HELMET, KiEnergyType.DIVINE),
                new Case(ModItems.dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.FRIEZA_FORCE_ARMOR, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE), KiEnergyType.SUPER),
                new Case(ModItems.dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.PICCOLO_GI, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE), KiEnergyType.BASE),   // receta: la ropa baja a Base
                new Case(ModItems.dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.PICCOLO_GI, net.minecraft.world.item.ArmorItem.Type.LEGGINGS), KiEnergyType.BASE)}) {
            KiEnergyType got = ImbuingStationBlockEntity.requiredKiType(level, new ItemStack(c.item()));
            helper.assertTrue(got == c.want(), c.item() + " debería pedir " + c.want() + ", pide " + got);
        }
        helper.succeed();
    }


    /** Interruptor de la fabricación (2026-11-22): en pausa no gasta material ni FE. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void pausedFabricatorSpendsNothing(GameTestHelper helper) {
        ArmorFabricatorBlockEntity be = place(helper);
        be.fillEnergyForTests(100_000);
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_PATTERN, ArmorSets.pattern(ArmorSets.FRIEZA_FORCE_ARMOR));
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST, new ItemStack(ModItems.KATCHIN_INGOT.get(), 10));
        be.selectPiece(1);
        be.toggleCraft();
        BlockPos abs = helper.absolutePos(POS);
        for (int i = 0; i < 250; i++) {
            ArmorFabricatorBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        }
        helper.assertTrue(be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_OUTPUT).isEmpty(), "En pausa no fabrica");
        helper.assertTrue(be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST).getCount() == 10,
                "En pausa no gasta material");
        helper.assertTrue(be.energyStored() == 100_000, "En pausa no gasta FE; quedan " + be.energyStored());
        helper.succeed();
    }

    /** Regresión 2026-11-22: un ciclo de inicialización dejaba las 12 piezas con material nulo y el creativo crasheaba. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dragonBallArmorHasMaterial(GameTestHelper helper) {
        for (var holder : ModItems.ITEMS.getEntries()) {
            if (holder.get() instanceof net.minecraft.world.item.ArmorItem armor) {
                helper.assertTrue(armor.getMaterial() != null, "Material nulo en " + holder.getId());
            }
        }
        helper.assertTrue(((net.minecraft.world.item.ArmorItem) ModItems.dbArmor(com.hmc.zenkai.feature.armor.ArmorSets.FRIEZA_FORCE_ARMOR, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE)).getDefense() == 9, "El peto del ejército de Freezer (set sin casco: reparte los 3 del casco) debería dar 9 de armadura");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bloodSourcesLoadFromDatapack(GameTestHelper helper) {
        // 2026-11-22: varias sangres por mob; el zombi suelta Constitución y Fuerza.
        var zombie = EntityType.ZOMBIE.builtInRegistryHolder().getData(ModDataMaps.BLOOD_SOURCES);
        helper.assertTrue(zombie != null && zombie.size() == 2
                        && zombie.stream().anyMatch(s -> s.blood() == ModItems.CONSTITUTION_BLOOD.get() && s.quality() == 1)
                        && zombie.stream().anyMatch(s -> s.blood() == ModItems.STRENGTH_BLOOD.get()),
                "El zombi debería soltar Sangre de Constitución y de Fuerza +1, suelta " + zombie);
        var ogre = com.hmc.zenkai.registry.ModEntities.RED_OGRE.get().builtInRegistryHolder()
                .getData(ModDataMaps.BLOOD_SOURCES);
        helper.assertTrue(ogre != null && ogre.stream().allMatch(s -> s.quality() == 2), "El ogro debería soltar sangre +2");
        helper.succeed();
    }

    /**
     * Cada patrón se puede encontrar en cofres, también los BASIC (que además tienen receta; usuario 2026-12-06): necesitan su
     * modificador de loot (data/zenkai/loot_modifiers/pattern_<set>_in_chests.json) y su entrada en la lista global de NeoForge.
     * El nombre del test se conserva por las citas de las guías.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyNonBasicPatternHasLoot(GameTestHelper helper) {
        var rm = helper.getLevel().getServer().getResourceManager();
        // El juego SUMA las copias de cada pack; getResource daría solo la de más arriba, que puede ser la de otro.
        StringBuilder list = new StringBuilder();
        for (var res : rm.getResourceStack(net.minecraft.resources.ResourceLocation.parse("neoforge:loot_modifiers/global_loot_modifiers.json"))) {
            try (var in = res.open()) {
                list.append(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            } catch (java.io.IOException e) {
                throw new IllegalStateException("No se pudo leer global_loot_modifiers.json: " + e);
            }
        }
        var ids = ArmorSets.patternIconOrder();   // sets con armadura + los de solo patrón (Vegeta)
        for (var id : ids) {
            String name = "pattern_" + id.getPath() + "_in_chests";
            helper.assertTrue(rm.getResource(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                            "loot_modifiers/" + name + ".json")).isPresent(),
                    "Falta el modificador de loot " + name + " del set " + id);
            helper.assertTrue(list.indexOf("zenkai:" + name) >= 0,
                    name + " no está en global_loot_modifiers.json: el patrón no se conseguiría");
        }
        helper.succeed();
    }

    /**
     * Cada set con piezas (ALL) tiene, por pieza, su ítem, su receta de Fabricadora y su reciclaje en el triturador, y una
     * receta de imbuido por set (2026-12-06, al pasar Vegeta 1–4 de solo patrón a set completo). Ningún set puede quedar en
     * PATTERN_ONLY con piezas ni en ALL sin recetas.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everySetHasPiecesAndRecipes(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager();
        for (ArmorSets.Def set : ArmorSets.ALL) {
            helper.assertTrue(!ArmorSets.PATTERN_ONLY.contains(set.id()), set.id() + " está a la vez en ALL y en PATTERN_ONLY");
            String sid = set.id().getPath();
            for (var type : set.piezas()) {
                String piece = sid + "_" + type.getName();
                helper.assertTrue(ModItems.dbArmor(set, type) != null, "Falta el ítem " + piece);
                helper.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                        "armor_fabrication/" + piece)).isPresent(), "Falta la receta de Fabricadora de " + piece);
                helper.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                        "crushing/recycle_" + piece)).isPresent(), "Falta el reciclaje de " + piece);
            }
            helper.assertTrue(recipes.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                    "armor_imbuing/" + sid)).isPresent(), "Falta la receta de imbuido de " + sid);
        }
        helper.succeed();
    }

    /** Un set de loot de batalla (Vegeta de Super) se fabrica con lingotes igual que la Saiyan, y la ropa de Vegeta pide Ki Base. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fabricatesVegetaPiece(GameTestHelper helper) {
        ArmorFabricatorBlockEntity be = place(helper);
        be.fillEnergyForTests(100_000);
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_PATTERN, ArmorSets.pattern(ArmorSets.VEGETA_SUPER));
        be.items().setStackInSlot(ArmorFabricatorBlockEntity.SLOT_MATERIAL_FIRST, new ItemStack(ModItems.KATCHIN_INGOT.get(), 10));
        be.selectPiece(1);
        BlockPos abs = helper.absolutePos(POS);
        for (int i = 0; i < 250; i++) {
            ArmorFabricatorBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        }
        ItemStack out = be.items().getStackInSlot(ArmorFabricatorBlockEntity.SLOT_OUTPUT);
        helper.assertTrue(out.is(ModItems.dbArmor(ArmorSets.VEGETA_SUPER, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE)),
                "Debería salir el peto de Vegeta (Super), sale " + out);
        helper.assertTrue(ImbuingStationBlockEntity.requiredKiType(helper.getLevel(),
                        new ItemStack(ModItems.dbArmor(ArmorSets.VEGETA_MAJIN_SAGA, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE)))
                == KiEnergyType.BASE, "El traje de la saga Buu es ropa: Ki Base");
        helper.assertTrue(ImbuingStationBlockEntity.requiredKiType(helper.getLevel(),
                        new ItemStack(ModItems.dbArmor(ArmorSets.VEGETA_SAIYAN_SAGA, net.minecraft.world.item.ArmorItem.Type.CHESTPLATE)))
                == KiEnergyType.SUPER, "La armadura de la saga Saiyan es de batalla: Ki Súper");
        helper.succeed();
    }

}
