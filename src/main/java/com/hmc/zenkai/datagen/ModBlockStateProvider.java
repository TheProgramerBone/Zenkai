package com.hmc.zenkai.datagen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.EnergyGeneratorBlock;
import com.hmc.zenkai.content.block.HfilGeyserBlock;
import com.hmc.zenkai.content.block.NamekianHerbCropBlock;
import com.hmc.zenkai.content.block.NamekianLampBlock;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.*;
import net.neoforged.neoforge.client.model.generators.BlockStateProvider;
import net.neoforged.neoforge.client.model.generators.ConfiguredModel;
import net.neoforged.neoforge.client.model.generators.ModelFile;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import net.neoforged.neoforge.registries.DeferredBlock;

public class ModBlockStateProvider extends BlockStateProvider {
    public ModBlockStateProvider(PackOutput output, ExistingFileHelper exFileHelper) {
        super(output, Zenkai.MOD_ID, exFileHelper);
    }

    @Override
    public ResourceLocation blockTexture(Block block) {
        ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
        return ResourceLocation.fromNamespaceAndPath(id.getNamespace(), com.hmc.zenkai.util.AssetPaths.block(id.getPath()));
    }

    /** Textura propia en su carpeta de familia. Solo para texturas: un modelo padre va con modLoc. */
    private ResourceLocation tex(String path) {
        return modLoc(com.hmc.zenkai.util.AssetPaths.texture(path));
    }

    @Override
    protected void registerStatesAndModels() {
        // Tierra y camino de Namek: textura GRIS teñida por bioma (client/world/NamekTintColors, tintindex 0). El padre
        // block/leaves de vanilla es un cubo con tintindex 0 en las seis caras.
        simpleBlockWithItem(ModBlocks.NAMEKIAN_DIRT.get(),
                models().withExistingParent("namekian_dirt", mcLoc("block/leaves"))
                        .texture("all", tex("block/namekian_dirt")));
        var path = models().getBuilder("namekian_dirt_path")
                .parent(models().getExistingFile(mcLoc("block/block")))
                .texture("particle", tex("block/namekian_dirt"))
                .texture("top",  tex("block/namekian_dirt_path_top"))
                .texture("side", tex("block/namekian_dirt_path_side"))
                .texture("bottom", tex("block/namekian_dirt"));
        var pathBox = path.element().from(0, 0, 0).to(16, 15, 16);
        pathBox.face(net.minecraft.core.Direction.DOWN).uvs(0, 0, 16, 16).texture("#bottom")
                .cullface(net.minecraft.core.Direction.DOWN).tintindex(0).end();
        pathBox.face(net.minecraft.core.Direction.UP).uvs(0, 0, 16, 16).texture("#top").tintindex(0).end();
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            pathBox.face(side).uvs(0, 1, 16, 16).texture("#side").cullface(side).tintindex(0).end();
        }
        pathBox.end();
        simpleBlockWithItem(ModBlocks.NAMEKIAN_DIRT_PATH.get(), path);
        blockWithItem(ModBlocks.KATCHIN_ORE);
        blockWithItem(ModBlocks.DEEPSLATE_KATCHIN_ORE);
        blockWithItem(ModBlocks.KATCHIN_BLOCK);
        // Katchin infundido (2026-11-23): cubo normal con la llama animada PINTADA en el sprite y tileable en las seis caras
        // (tools/gen_infused_katchin_textures.py). Sustituye al modelo de dos cajas con aura translúcida por encima, a
        // petición del usuario («que sea parte del sprite y no una capa superior»).
        ModBlocks.INFUSED_KATCHIN_BLOCKS.values().forEach(this::blockWithItem);
        blockWithItem(ModBlocks.CUT_KATCHIN);
        stairsBlock((StairBlock) ModBlocks.CUT_KATCHIN_STAIRS.get(), tex("block/cut_katchin"));
        slabBlock((SlabBlock) ModBlocks.CUT_KATCHIN_SLAB.get(), modLoc("block/cut_katchin"), tex("block/cut_katchin"));
        wallBlock((WallBlock) ModBlocks.CUT_KATCHIN_WALL.get(), tex("block/cut_katchin"));
        axisBlock((RotatedPillarBlock) ModBlocks.KATCHIN_PILLAR.get(),
                tex("block/katchin_pillar"), tex("block/katchin_pillar_top"));
        blockWithItem(ModBlocks.NAMEKIAN_SAND);
        blockWithItem(ModBlocks.NAMEKIAN_GRAVEL);
        blockWithItem(ModBlocks.NAMEKIAN_COAL_ORE);
        blockWithItem(ModBlocks.NAMEKIAN_IRON_ORE);
        blockWithItem(ModBlocks.NAMEKIAN_COPPER_ORE);
        blockWithItem(ModBlocks.NAMEKIAN_GOLD_ORE);
        blockWithItem(ModBlocks.NAMEKIAN_REDSTONE_ORE);
        blockWithItem(ModBlocks.NAMEKIAN_LAPIS_ORE);
        blockWithItem(ModBlocks.NAMEKIAN_DIAMOND_ORE);
        blockWithItem(ModBlocks.ROCKY_BLOCK);
        // Un modelo por etapa de carga: los brotes de arriba crecen y en la última la textura late (mcmeta).
        net.neoforged.neoforge.client.model.generators.ModelFile[] nest = new net.neoforged.neoforge.client.model.generators.ModelFile[4];
        for (int i = 0; i < nest.length; i++) {
            nest[i] = models().cubeBottomTop("saibaman_nest_" + i,
                    tex("block/saibaman_nest_side"), tex("block/rocky_block"), tex("block/saibaman_nest_top_" + i));
        }
        getVariantBuilder(ModBlocks.SAIBAMAN_NEST.get()).forAllStates(state -> net.neoforged.neoforge.client.model.generators.ConfiguredModel.builder()
                .modelFile(nest[state.getValue(com.hmc.zenkai.content.block.SaibamanNestBlock.CHARGE)]).build());
        simpleBlockItem(ModBlocks.SAIBAMAN_NEST.get(), nest[2]);
        blockWithItem(ModBlocks.HFIL_SCORCHED_STONE);
        blockWithItem(ModBlocks.HFIL_PALE_STONE);
        blockWithItem(ModBlocks.HFIL_BOILING_MUD);
        blockWithItem(ModBlocks.HFIL_BLOOD_ICE);
        blockWithItem(ModBlocks.HFIL_SULFUR_CRUST);
        simpleBlockWithItem(ModBlocks.HFIL_FUMAROLE.get(), models().cubeBottomTop("hfil_fumarole",
                tex("block/hfil_sulfur_crust"), tex("block/hfil_sulfur_crust"),
                tex("block/hfil_fumarole_top")));
        // Menas del HFIL: textura = id (tools/gen_hfil_ores.py). La redstone tiene LIT, pero
        // como la vanilla usa el mismo modelo encendida y apagada.
        // Las de ceniza, de tres caras como su arenisca (si no, el canto del lateral sale arriba).
        ModBlocks.HFIL_ORES.forEach((stone, m) -> m.values().forEach(ore -> {
            if (stone != com.hmc.zenkai.registry.HfilOres.Stone.CINDER) { blockWithItem(ore); return; }
            String id = ore.getId().getPath();
            simpleBlockWithItem(ore.get(), models().cubeBottomTop(id, tex("block/" + id),
                    tex("block/" + id + "_bottom"), tex("block/" + id + "_top")));
        }));
        // Géiser: un modelo por suelo (GROUND), hecho del MISMO bloque que el bioma donde sale —
        // costados y base = ese bloque, arriba = ese bloque con la boca. Mismo modelo en las 16
        // etapas de STAGE: la erupción se ve por partículas, no por modelo.
        java.util.Map<HfilGeyserBlock.Ground, ModelFile> geyserModels = new java.util.EnumMap<>(HfilGeyserBlock.Ground.class);
        for (HfilGeyserBlock.Ground g : HfilGeyserBlock.Ground.values()) {
            String base = switch (g) {
                case SCORCHED -> "block/hfil_scorched_stone";
                case PALE -> "block/hfil_pale_stone";
                case CINDER -> "block/hfil_cinder_sand";
            };
            geyserModels.put(g, models().cubeBottomTop("hfil_geyser_" + g.getSerializedName(),
                    tex(base), tex(base), tex("block/hfil_geyser_top_" + g.getSerializedName())));
        }
        getVariantBuilder(ModBlocks.HFIL_GEYSER.get()).forAllStates(s -> ConfiguredModel.builder()
                .modelFile(geyserModels.get(s.getValue(HfilGeyserBlock.GROUND))).build());
        simpleBlockItem(ModBlocks.HFIL_GEYSER.get(), geyserModels.get(HfilGeyserBlock.Ground.SCORCHED));
        blockWithItem(ModBlocks.HFIL_SPIKE_ROCK);
        blockWithItem(ModBlocks.HFIL_CORRUPTED_FLESH);
        blockWithItem(ModBlocks.HFIL_VOID_STONE);
        blockWithItem(ModBlocks.HFIL_JANEMBA_BLUE_MASS);
        // Gelatina de las esferas: un cubo con tintindex 0 en las 6 caras (el modelo de las hojas
        // vanilla) y translúcido. Mismo modelo en los 14 estados: el color lo pone el tinte del
        // cliente (JanembaBubbleColors), no el modelo.
        simpleBlockWithItem(ModBlocks.HFIL_JANEMBA_BUBBLE.get(),
                models().withExistingParent("hfil_janemba_bubble", mcLoc("block/leaves"))
                        .texture("all", tex("block/hfil_janemba_bubble"))
                        .renderType("translucent"));
        blockWithItem(ModBlocks.HFIL_CINDER_SAND);
        // Tres caras como la arenisca vanilla: con cubeAll arriba y abajo salía el canto del lateral.
        simpleBlockWithItem(ModBlocks.HFIL_CINDER_SANDSTONE.get(), models().cubeBottomTop("hfil_cinder_sandstone",
                tex("block/hfil_cinder_sandstone"), tex("block/hfil_cinder_sandstone_bottom"),
                tex("block/hfil_cinder_sandstone_top")));
        blockWithItem(ModBlocks.HTC_BLOCK);
        blockWithItem(ModBlocks.HTC_PORTAL);
        // Escaleras/losas de lana, terracota y concreto vanilla: texturas de Mojang tal cual, y el
        // doble de la losa es el propio bloque vanilla (como hace vanilla con sus losas).
        for (var v : com.hmc.zenkai.registry.VanillaColoredVariants.ALL) {
            ResourceLocation tex = mcLoc("block/" + v.base());
            stairsBlock(v.stairs().get(), tex);
            slabBlock(v.slab().get(), tex, tex);
        }
        for (var fam : ModBlocks.buildingFamilies()) {
            ResourceLocation tex = tex("block/" + fam.name());
            if (fam.block() == ModBlocks.CUT_HFIL_CINDER_SANDSTONE) {
                // Como cut_sandstone vanilla: lateral cortado, arriba y abajo la cara lisa de la arenisca.
                ResourceLocation end = tex("block/hfil_cinder_sandstone_top");
                simpleBlockWithItem(fam.block().get(), models().cubeColumn(fam.name(), tex, end));
                stairsBlock(fam.stairs().get(), tex, end, end);
                slabBlock(fam.slab().get(), modLoc("block/" + fam.name()), tex, end, end);
                wallBlock(fam.wall().get(), tex);
                continue;
            }
            blockWithItem(fam.block());
            stairsBlock(fam.stairs().get(), tex);
            slabBlock(fam.slab().get(), modLoc("block/" + fam.name()), tex);
            wallBlock(fam.wall().get(), tex);
        }
        blockWithItem(ModBlocks.OTHERWORLD_CLOUD);
        var energyOreModel = models().cubeAll("energy_crystal_ore", tex("block/energy_crystal_ore"));
        getVariantBuilder(ModBlocks.ENERGY_CRYSTAL_ORE.get())
                .forAllStates(s -> ConfiguredModel.builder().modelFile(energyOreModel).build());
        simpleBlockItem(ModBlocks.ENERGY_CRYSTAL_ORE.get(), energyOreModel);

        var lampOn  = models().cubeAll("namekian_lamp", tex("block/namekian_lamp"));
        var lampOff = models().cubeAll("namekian_lamp_off", tex("block/namekian_lamp_off"));
        getVariantBuilder(ModBlocks.NAMEKIAN_LAMP.get())
                .forAllStates(s -> ConfiguredModel.builder()
                        .modelFile(s.getValue(NamekianLampBlock.LIT) ? lampOn : lampOff)
                        .build());
        simpleBlockItem(ModBlocks.NAMEKIAN_LAMP.get(), lampOn);
        // Variantes que imitan la piedra vecina (client/model/NamekianLampModel).
        for (String lamp : new String[]{"namekian_lamp_bricks", "namekian_lamp_bricks_off",
                "namekian_lamp_polished", "namekian_lamp_polished_off"}) {
            models().cubeAll(lamp, tex("block/" + lamp));
        }
        blockWithItem(ModBlocks.NPC_MARKER);
        // Lámina imitadora: la plantilla es una alfombra girada hacia FACING (la cara vista). Con un bloque copiado
        // el modelo lo arma client/model/CopycatSheetModel; el fluido, la oclusión y la lana no cambian el modelo.
        var copycat = models().withExistingParent("copycat_sheet", mcLoc("block/carpet"))
                .texture("wool", tex("block/copycat_sheet"));
        // Multipart: una alfombra girada por cada lado con lámina (la plantilla mira hacia fuera de ese lado).
        var copycatParts = getMultipartBuilder(ModBlocks.COPYCAT_SHEET.get());
        for (net.minecraft.core.Direction side : net.minecraft.core.Direction.values()) {
            net.minecraft.core.Direction dir = side.getOpposite();   // hacia donde mira la cara vista
            copycatParts.part().modelFile(copycat)
                    .rotationX(dir == net.minecraft.core.Direction.DOWN ? 180 : dir.getAxis().isHorizontal() ? 90 : 0)
                    .rotationY(dir.getAxis().isVertical() ? 0 : (((int) dir.toYRot()) + 180) % 360)
                    .addModel()
                    .condition(com.hmc.zenkai.content.block.CopycatSheetBlock.FACES.get(side), true)
                    .end();
        }
        simpleBlockItem(ModBlocks.COPYCAT_SHEET.get(), copycat);
        makeCrop((CropBlock) ModBlocks.NAMEKIAN_HERB_CROP.get(), "namekian_herb_crop_stage", "namekian_herb_crop_stage");
        logBlock((RotatedPillarBlock) ModBlocks.AJISA_LOG.get());
        logBlock((RotatedPillarBlock) ModBlocks.STRIPPED_AJISA_LOG.get());
        axisBlock((RotatedPillarBlock) ModBlocks.AJISA_WOOD.get(),
                tex("block/ajisa_log"), tex("block/ajisa_log"));
        axisBlock((RotatedPillarBlock) ModBlocks.STRIPPED_AJISA_WOOD.get(),
                tex("block/stripped_ajisa_log"), tex("block/stripped_ajisa_log"));

        blockWithItem(ModBlocks.AJISA_PLANKS);

        // Hojas de ajisa: textura gris con el follaje del bioma (tintindex 0 del padre block/leaves).
        simpleBlockWithItem(ModBlocks.AJISA_LEAVES.get(),
                models().withExistingParent("ajisa_leaves", mcLoc("block/leaves"))
                        .texture("all", tex("block/ajisa_leaves")).renderType("cutout_mipped"));

        simpleBlock(ModBlocks.AJISA_SAPLING.get(),
                models().cross("ajisa_sapling", tex("block/ajisa_sapling")).renderType("cutout"));
        itemModels().getBuilder("ajisa_sapling")
                .parent(itemModels().getExistingFile(mcLoc("item/generated")))
                .texture("layer0", tex("block/ajisa_sapling"));
        simpleBlock(ModBlocks.AJISA_FLOWER.get(),
                models().cross("ajisa_flower", tex("block/ajisa_flower")).renderType("cutout"));
        itemModels().getBuilder("ajisa_flower")
                .parent(itemModels().getExistingFile(mcLoc("item/generated")))
                .texture("layer0", tex("block/ajisa_flower"));

        // Macetas llenas: la maceta de vanilla con la textura de la planta en cruz.
        for (var pot : ModBlocks.POTTED_PLANTS) {
            var plant = ((FlowerPotBlock) pot.get()).getPotted();
            String plantName = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(plant).getPath();
            // Helecho, hongo y tallo cian llevan textura propia recogida (tools/gen_potted_namek.py): la de la planta
            // asoma por los lados de la maceta. Helecho y tallo van en gris y se tiñen con el bioma.
            boolean tinted = plant == ModBlocks.NAMEK_SPIRAL_FERN.get() || plant == ModBlocks.NAMEK_CYAN_STALK.get();
            boolean own = tinted || plant == ModBlocks.NAMEK_LAMP_MUSHROOM.get();
            var model = models().withExistingParent(pot.getId().getPath(),
                            mcLoc(tinted ? "block/tinted_flower_pot_cross" : "block/flower_pot_cross"))
                    .texture("plant", tex("block/" + (own ? "potted_" : "") + plantName)).renderType("cutout");
            if (plant == ModBlocks.NAMEK_CYAN_STALK.get()) {
                // Las puntas cian no se tiñen: van en un segundo modelo encima (multipart).
                getMultipartBuilder(pot.get()).part().modelFile(model).addModel().end()
                        .part().modelFile(pottedOverlay(pot.getId().getPath() + "_overlay",
                                "block/potted_" + plantName + "_overlay")).addModel().end();
            } else {
                simpleBlock(pot.get(), model);
            }
        }

        namekPlants();

        stairsBlock((StairBlock) ModBlocks.AJISA_STAIRS.get(), tex("block/ajisa_planks"));
        slabBlock((SlabBlock) ModBlocks.AJISA_SLAB.get(), modLoc("block/ajisa_planks"), tex("block/ajisa_planks"));
        fenceBlock((FenceBlock) ModBlocks.AJISA_FENCE.get(), tex("block/ajisa_planks"));
        fenceGateBlock((FenceGateBlock) ModBlocks.AJISA_FENCE_GATE.get(), tex("block/ajisa_planks"));
        doorBlockWithRenderType((DoorBlock) ModBlocks.AJISA_DOOR.get(),
                tex("block/ajisa_door_bottom"), tex("block/ajisa_door_top"), "cutout");
        trapdoorBlockWithRenderType((TrapDoorBlock) ModBlocks.AJISA_TRAPDOOR.get(),
                tex("block/ajisa_trapdoor"), true, "cutout");
        buttonBlock((ButtonBlock) ModBlocks.AJISA_BUTTON.get(), tex("block/ajisa_planks"));
        pressurePlateBlock((PressurePlateBlock) ModBlocks.AJISA_PRESSURE_PLATE.get(), tex("block/ajisa_planks"));

        logBlock((RotatedPillarBlock) ModBlocks.MIRE_LOG.get());
        logBlock((RotatedPillarBlock) ModBlocks.STRIPPED_MIRE_LOG.get());
        axisBlock((RotatedPillarBlock) ModBlocks.MIRE_WOOD.get(),
                tex("block/mire_log"), tex("block/mire_log"));
        axisBlock((RotatedPillarBlock) ModBlocks.STRIPPED_MIRE_WOOD.get(),
                tex("block/stripped_mire_log"), tex("block/stripped_mire_log"));

        blockWithItem(ModBlocks.MIRE_PLANKS);

        simpleBlockWithItem(ModBlocks.MIRE_LEAVES.get(),
                models().cubeAll("mire_leaves", tex("block/mire_leaves")).renderType("cutout_mipped"));

        simpleBlock(ModBlocks.MIRE_SAPLING.get(),
                models().cross("mire_sapling", tex("block/mire_sapling")).renderType("cutout"));
        itemModels().getBuilder("mire_sapling")
                .parent(itemModels().getExistingFile(mcLoc("item/generated")))
                .texture("layer0", tex("block/mire_sapling"));

        stairsBlock((StairBlock) ModBlocks.MIRE_STAIRS.get(), tex("block/mire_planks"));
        slabBlock((SlabBlock) ModBlocks.MIRE_SLAB.get(), modLoc("block/mire_planks"), tex("block/mire_planks"));
        fenceBlock((FenceBlock) ModBlocks.MIRE_FENCE.get(), tex("block/mire_planks"));
        fenceGateBlock((FenceGateBlock) ModBlocks.MIRE_FENCE_GATE.get(), tex("block/mire_planks"));
        doorBlockWithRenderType((DoorBlock) ModBlocks.MIRE_DOOR.get(),
                tex("block/mire_door_bottom"), tex("block/mire_door_top"), "cutout");
        trapdoorBlockWithRenderType((TrapDoorBlock) ModBlocks.MIRE_TRAPDOOR.get(),
                tex("block/mire_trapdoor"), true, "cutout");
        buttonBlock((ButtonBlock) ModBlocks.MIRE_BUTTON.get(), tex("block/mire_planks"));
        pressurePlateBlock((PressurePlateBlock) ModBlocks.MIRE_PRESSURE_PLATE.get(), tex("block/mire_planks"));

        blockWithItem(ModBlocks.NAMEK_CRYSTAL_ORE);
        blockWithItem(ModBlocks.SACRED_STONE_ORE);
        blockWithItem(ModBlocks.NAMEK_CRYSTAL_BLOCK);
        blockWithItem(ModBlocks.ENERGY_CRYSTAL_BLOCK);
        blockWithItem(ModBlocks.SACRED_STONE_BLOCK);
        blockWithItem(ModBlocks.POLISHED_SACRED_STONE);
        blockWithItem(ModBlocks.SACRED_STONE_BRICKS);

        stairsBlock((StairBlock) ModBlocks.SACRED_STONE_STAIRS.get(), tex("block/sacred_stone_block"));
        slabBlock((SlabBlock) ModBlocks.SACRED_STONE_SLAB.get(), modLoc("block/sacred_stone_block"), tex("block/sacred_stone_block"));
        wallBlock((WallBlock) ModBlocks.SACRED_STONE_WALL.get(), tex("block/sacred_stone_block"));

        stairsBlock((StairBlock) ModBlocks.POLISHED_SACRED_STONE_STAIRS.get(), tex("block/polished_sacred_stone"));
        slabBlock((SlabBlock) ModBlocks.POLISHED_SACRED_STONE_SLAB.get(), modLoc("block/polished_sacred_stone"), tex("block/polished_sacred_stone"));
        wallBlock((WallBlock) ModBlocks.POLISHED_SACRED_STONE_WALL.get(), tex("block/polished_sacred_stone"));

        stairsBlock((StairBlock) ModBlocks.SACRED_STONE_BRICK_STAIRS.get(), tex("block/sacred_stone_bricks"));
        slabBlock((SlabBlock) ModBlocks.SACRED_STONE_BRICK_SLAB.get(), modLoc("block/sacred_stone_bricks"), tex("block/sacred_stone_bricks"));
        wallBlock((WallBlock) ModBlocks.SACRED_STONE_BRICK_WALL.get(), tex("block/sacred_stone_bricks"));

        // Un modelo POR ESTADO y con nombre propio. Generar los dos con el mismo nombre hace
        // que el segundo sobrescriba al primero en disco y el bloque apagado acabe con la
        // textura encendida — sin error de compilación ni aviso en el log.
        horizontalBlock(ModBlocks.ENERGY_GENERATOR.get(), state ->
                state.getValue(EnergyGeneratorBlock.LIT)
                        ? models().orientable("energy_generator_on",
                        tex("block/energy_generator_side_on"),
                        tex("block/energy_generator_front"),
                        tex("block/energy_generator_top_on"))   // rejilla animada (gen_energy_generator_grill.py)
                        : models().orientable("energy_generator",
                        tex("block/energy_generator_side"),
                        tex("block/energy_generator_front"),
                        tex("block/energy_generator_top")));

        // Máquina de fabricación (Fase 5b): cubo orientable con cara frontal encendida al fabricar.
        ModelFile fabOff = models().orientable("armor_fabricator", tex("block/armor_fabricator_side"),
                tex("block/armor_fabricator_front"), tex("block/armor_fabricator_top"));
        ModelFile fabOn = models().orientable("armor_fabricator_on", tex("block/armor_fabricator_side"),
                tex("block/armor_fabricator_front_on"), tex("block/armor_fabricator_top"));
        horizontalBlock(ModBlocks.ARMOR_FABRICATOR.get(),
                state -> state.getValue(com.hmc.zenkai.content.block.ArmorFabricatorBlock.LIT) ? fabOn : fabOff);
        simpleBlockItem(ModBlocks.ARMOR_FABRICATOR.get(), fabOff);
        // Estación de imbuido (2026-11-23): mismo cuerpo que la fabricadora, frente y tapa propios (arte provisional,
        // tools/gen_imbuing_station_textures.py).
        ModelFile stOff = models().orientable("imbuing_station", tex("block/armor_fabricator_side"),
                tex("block/imbuing_station_front"), tex("block/imbuing_station_top"));
        ModelFile stOn = models().orientable("imbuing_station_on", tex("block/armor_fabricator_side"),
                tex("block/imbuing_station_front_on"), tex("block/imbuing_station_top"));
        horizontalBlock(ModBlocks.IMBUING_STATION.get(),
                state -> state.getValue(com.hmc.zenkai.content.block.ImbuingStationBlock.LIT) ? stOn : stOff);
        simpleBlockItem(ModBlocks.IMBUING_STATION.get(), stOff);
        // Triturador (Fase 5d): mismo cuerpo, frente con rodillos (provisional, tools/gen_crusher_textures.py).
        ModelFile crOff = models().orientable("crusher", tex("block/armor_fabricator_side"),
                tex("block/crusher_front"), tex("block/crusher_top"));
        ModelFile crOn = models().orientable("crusher_on", tex("block/armor_fabricator_side"),
                tex("block/crusher_front_on"), tex("block/crusher_top"));
        horizontalBlock(ModBlocks.CRUSHER.get(),
                state -> state.getValue(com.hmc.zenkai.content.block.CrusherBlock.LIT) ? crOn : crOff);
        simpleBlockItem(ModBlocks.CRUSHER.get(), crOff);

        // Infusora de Ki (Fase 5c): igual que la de fabricación, con su cara de cristal.
        ModelFile infOff = models().orientable("ki_infuser", tex("block/ki_infuser_side"),
                tex("block/ki_infuser_front"), tex("block/ki_infuser_top"));
        ModelFile infOn = models().orientable("ki_infuser_on", tex("block/ki_infuser_side"),
                tex("block/ki_infuser_front_on"), tex("block/ki_infuser_top"));
        horizontalBlock(ModBlocks.KI_INFUSER.get(),
                state -> state.getValue(com.hmc.zenkai.content.block.KiInfuserBlock.LIT) ? infOn : infOff);
        simpleBlockItem(ModBlocks.KI_INFUSER.get(), infOff);

        // Condensador de Ki: al producir cambian la gota del frente y la cúpula de arriba.
        ModelFile condOff = models().orientable("ki_condenser", tex("block/ki_condenser_side"),
                tex("block/ki_condenser_front"), tex("block/ki_condenser_top"));
        ModelFile condOn = models().orientable("ki_condenser_on", tex("block/ki_condenser_side"),
                tex("block/ki_condenser_front_on"), tex("block/ki_condenser_top_on"));
        horizontalBlock(ModBlocks.KI_CONDENSER.get(),
                state -> state.getValue(com.hmc.zenkai.content.block.KiCondenserBlock.LIT) ? condOn : condOff);
        simpleBlockItem(ModBlocks.KI_CONDENSER.get(), condOff);

        // Refinador de Ki: el frente depende de si trabaja y la tapa (la escotilla) de lo que guarda la siembra.
        horizontalBlock(ModBlocks.KI_REFINER.get(), state -> {
            var hatch = state.getValue(com.hmc.zenkai.content.block.KiRefinerBlock.HATCH);
            boolean lit = state.getValue(com.hmc.zenkai.content.block.KiRefinerBlock.LIT);
            String seed = hatch == com.hmc.zenkai.content.block.KiRefinerBlock.Hatch.EMPTY ? "" : "_" + hatch.getSerializedName();
            return models().orientable("ki_refiner" + (lit ? "_on" : "") + seed, tex("block/ki_refiner_side"),
                    tex("block/ki_refiner_front" + (lit ? "_on" : "")), tex("block/ki_refiner_top" + seed));
        });
        simpleBlockItem(ModBlocks.KI_REFINER.get(),
                models().getBuilder("ki_refiner"));

        // Cámara de gravedad: el modelo de pedestal es a mano (models/block/gravity_chamber*.json);
        // aquí solo la orientación y la pantalla encendida. El puerto es un cubo con una textura.
        horizontalBlock(ModBlocks.GRAVITY_CHAMBER.get(), state ->
                models().getExistingFile(modLoc(state.getValue(com.hmc.zenkai.content.block.GravityChamberBlock.ACTIVE)
                        ? "block/gravity_chamber_on" : "block/gravity_chamber")));
        simpleBlockWithItem(ModBlocks.GRAVITY_CHAMBER_PORT.get(),
                models().cubeAll("gravity_chamber_port", tex("block/gravity_chamber_port")));

        transportCable(ModBlocks.ENERGY_CABLE, "energy_cable");
        transportCable(ModBlocks.FLUID_PIPE, "fluid_pipe");
        transportCable(ModBlocks.ITEM_PIPE, "item_pipe");
        transportTank(ModBlocks.ENERGY_TANK, "energy_tank");
        transportTank(ModBlocks.FLUID_TANK, "fluid_tank");
        simpleBlockWithItem(ModBlocks.CREATIVE_ENERGY_TANK.get(), models().cubeAll("creative_energy_tank", tex("block/creative_energy_tank")));

        // piece_connector: bloque de 6 direcciones (FACING incluye arriba/abajo, no solo
        // horizontal) — directionalBlock() es el helper de NeoForge para justo este caso:
        // calcula rotación X/Y por estado a partir de UN modelo donde la cara "arriba" del
        // modelo sin rotar es la que se toma como "frente" (a diferencia de horizontalBlock/
        // "orientable", donde el frente es la cara norte). Antes esto era un cubeAll con una
        // sola textura para las 6 caras — no se distinguía hacia dónde apuntaba el conector con
        // solo mirarlo, justo lo que hace falta ver al construir una pieza a mano.
        directionalBlock(ModBlocks.PIECE_CONNECTOR.get(), models().cubeBottomTop("piece_connector",
                tex("block/piece_connector_side"),
                tex("block/piece_connector_side"),
                tex("block/piece_connector_front")));

        // El fluido en sí lo pinta LiquidBlockRenderer (ver HealingWaterFluidClientExtensions),
        // NUNCA este modelo — pero BlockStateModelLoader igual pide un modelo para CADA valor
        // de LEVEL (0-15) de este bloque, y sin blockstate/modelo propios lanzaba "missing
        // model for variant" 16 veces en el log. Mismo patrón que minecraft:water: un modelo
        // sin "elements" (invisible) que solo declara la textura "particle", usada para las
        // partículas de goteo/salpicadura, no para el render del bloque.
        var healingWaterModel = models().getBuilder("healing_water")
                .texture("particle", mcLoc("block/water_still"));
        getVariantBuilder(ModBlocks.HEALING_WATER_BLOCK.get())
                .forAllStates(s -> ConfiguredModel.builder().modelFile(healingWaterModel).build());

        // Mismo caso que healing_water: modelo invisible solo con "particle".
        var boilingWaterModel = models().getBuilder("hfil_boiling_water")
                .texture("particle", mcLoc("block/water_still"));
        getVariantBuilder(ModBlocks.HFIL_BOILING_WATER_BLOCK.get())
                .forAllStates(s -> ConfiguredModel.builder().modelFile(boilingWaterModel).build());
    }

    // Atlas 16x16 de cada cable (tools/gen_transport_textures.py): núcleo con símbolo, placa del brazo,
    // punta de «empujar» y collar de «tirar».
    private static final float[] UV_CORE = {0, 0, 6, 6}, UV_PLATE = {6, 0, 12, 6},
            UV_PUSH = {12, 0, 16, 4}, UV_PULL = {12, 4, 16, 8};

    /** Una caja {x0,y0,z0,x1,y1,z1} (16avos) con la misma región de textura en cada cara, salvo la que se omita. */
    private static <T extends net.neoforged.neoforge.client.model.generators.ModelBuilder<T>> void box(
            T model, double[] b, net.minecraft.core.Direction skip, float[] uv) {
        var e = model.element().from((float) b[0], (float) b[1], (float) b[2]).to((float) b[3], (float) b[4], (float) b[5]);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            if (d == skip) continue;
            e.face(d).texture("#all").uvs(uv[0], uv[1], uv[2], uv[3]).end();
        }
        e.end();
    }

    /** Pieza suelta de un modelo compuesto, con la textura del bloque. */
    private net.neoforged.neoforge.client.model.generators.BlockModelBuilder part(ResourceLocation tex) {
        return models().nested().texture("particle", tex).texture("all", tex);
    }

    /**
     * Cable/tubería. Modelo COMPUESTO con una pieza por cada aspecto posible de cada cara: el núcleo
     * y, por cada una de las seis direcciones, el brazo normal, el de empujar (punta estrecha) y el
     * de tirar (collar ancho). Qué piezas se ven lo decide TransportBakedModel con los datos del
     * block entity, así el bloque tiene UN solo blockstate (como Mekanism). Las cajas salen de
     * TransportGeometry, las mismas que usan la forma y el clic.
     */
    private void transportCable(DeferredBlock<Block> block, String name) {
        ResourceLocation tex = tex("block/" + name);
        var loader = models().getBuilder(name).texture("particle", tex)
                .customLoader(net.neoforged.neoforge.client.model.generators.loaders.CompositeModelBuilder::begin);

        var core = part(tex);
        box(core, new double[] {5, 5, 5, 11, 11, 11}, null, UV_CORE);
        loader.child("core", core);

        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            var toCore = d.getOpposite();   // la cara del brazo pegada al núcleo no se ve
            var normal = part(tex);
            box(normal, com.hmc.zenkai.content.block.TransportGeometry.box(d, 0, 5, 5, 11), toCore, UV_PLATE);
            loader.child(d.getName() + "_normal", normal);

            var push = part(tex);
            box(push, com.hmc.zenkai.content.block.TransportGeometry.box(d, 2, 5, 5, 11), toCore, UV_PLATE);
            box(push, com.hmc.zenkai.content.block.TransportGeometry.box(d, 0, 2, 6, 10), toCore, UV_PUSH);
            loader.child(d.getName() + "_push", push);

            var pull = part(tex);
            box(pull, com.hmc.zenkai.content.block.TransportGeometry.box(d, 2, 5, 5, 11), toCore, UV_PLATE);
            box(pull, com.hmc.zenkai.content.block.TransportGeometry.box(d, 0, 2, 4, 12), null, UV_PULL);   // el collar enseña su cara interior
            loader.child(d.getName() + "_pull", pull);
        }
        simpleBlock(block.get(), loader.end());

        // Ítem: un tramo recto (el parent block/block aporta las transformaciones de GUI y mano).
        var item = itemModels().getBuilder(name)
                .parent(new ModelFile.UncheckedModelFile(mcLoc("block/block")))
                .texture("particle", tex).texture("all", tex);
        box(item, new double[] {5, 5, 5, 11, 11, 11}, null, UV_CORE);
        box(item, com.hmc.zenkai.content.block.TransportGeometry.box(net.minecraft.core.Direction.NORTH, 0, 5, 5, 11),
                net.minecraft.core.Direction.SOUTH, UV_PLATE);
        box(item, com.hmc.zenkai.content.block.TransportGeometry.box(net.minecraft.core.Direction.SOUTH, 0, 5, 5, 11),
                net.minecraft.core.Direction.NORTH, UV_PLATE);
    }

    /**
     * Tanque. Modelo COMPUESTO con TEXTURA CONECTADA: por cada cara, 16 piezas (una por variante de
     * bordes del grupo multibloque: izquierda=1, derecha=2, arriba=4, abajo=8, ver
     * TransportBlockEntity#CT_PROPERTY), cada una con su celda del atlas de 128x128 ({name}_side para
     * los lados, {name}_top para arriba y abajo; celda = bits % 4, bits / 4). Con cullface, así las caras
     * entre dos bloques del grupo no se dibujan. Encima, por cada cara y modo distinto de Normal, una
     * placa en RECORTE (textura con fondo transparente) 0,02 px por fuera: deja ver la cara conectada.
     * Qué piezas se ven lo decide TransportBakedModel con los datos del block entity.
     */
    private void transportTank(DeferredBlock<Block> block, String name) {
        ResourceLocation side = tex("block/" + name + "_side");
        ResourceLocation top = tex("block/" + name + "_top");
        ResourceLocation particle = tex("block/" + name + "_particle");   // el atlas entero daría trozos de marco

        var loader = models().getBuilder(name).texture("particle", particle)
                .customLoader(net.neoforged.neoforge.client.model.generators.loaders.CompositeModelBuilder::begin);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            ResourceLocation tex = d.getAxis() == net.minecraft.core.Direction.Axis.Y ? top : side;
            for (int bits = 0; bits < 16; bits++) {
                float u = (bits % 4) * 4f, v = (bits / 4) * 4f;
                var face = models().nested().texture("particle", particle).texture("all", tex);
                face.element().from(0, 0, 0).to(16, 16, 16)
                        .face(d).texture("#all").uvs(u, v, u + 4, v + 4).cullface(d).end().end();
                loader.child("face_" + d.getName() + "_" + bits, face);
            }
        }
        for (com.hmc.zenkai.feature.transport.Look look : new com.hmc.zenkai.feature.transport.Look[] {
                com.hmc.zenkai.feature.transport.Look.PUSH,
                com.hmc.zenkai.feature.transport.Look.PULL,
                com.hmc.zenkai.feature.transport.Look.NONE}) {
            ResourceLocation plateTex = tex("block/" + name + "_io_" + look.part());
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                float o = d.getAxisDirection() == net.minecraft.core.Direction.AxisDirection.POSITIVE ? 16.02f : -0.02f;
                var plate = part(plateTex).texture("particle", particle).renderType("cutout");
                var e = switch (d.getAxis()) {
                    case X -> plate.element().from(o, 0, 0).to(o, 16, 16);
                    case Y -> plate.element().from(0, o, 0).to(16, o, 16);
                    case Z -> plate.element().from(0, 0, o).to(16, 16, o);
                };
                e.face(d).texture("#all").uvs(0, 0, 16, 16).end().end();
                loader.child(d.getName() + "_" + look.part(), plate);
            }
        }
        simpleBlock(block.get(), loader.end());

        // Ítem: el tanque suelto (celda 15 = los cuatro bordes en cada cara).
        var item = itemModels().getBuilder(name)
                .parent(new ModelFile.UncheckedModelFile(mcLoc("block/block")))
                .texture("particle", particle).texture("side", side).texture("top", top);
        var e = item.element().from(0, 0, 0).to(16, 16, 16);
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
            e.face(d).texture(d.getAxis() == net.minecraft.core.Direction.Axis.Y ? "#top" : "#side")
                    .uvs(12, 12, 16, 16).cullface(d).end();
        }
        e.end();
    }

    private void blockWithItem(DeferredBlock<?> deferredBlock) {
        simpleBlockWithItem(deferredBlock.get(), cubeAll(deferredBlock.get()));
    }

    private void makeCrop(CropBlock block, String modelName, String textureName) {
        getVariantBuilder(block).forAllStates(state -> {
            int age = state.getValue(NamekianHerbCropBlock.AGE);
            return ConfiguredModel.builder().modelFile(
                    models().crop(modelName + age, tex("block/" + textureName + age)).renderType("cutout")).build();
        });
    }

    // ── Plantas propias de Namek (1b) ────────────────────────────────────────
    //
    // El tinte del cliente multiplica TODA la capa con tintindex; el color que no debe cambiar por bioma (gotas, bayas, espigas)
    // va en una segunda capa «_overlay» sin tinte (tools/gen_namek_plants*.py las separan solas). Por eso el modelo es una
    // cruz de dos capas, no el `tinted_cross` de vanilla.

    /** Cruz de dos planos con capa teñida (tintindex 0) y, si existe, una capa de color fijo encima. */
    private net.neoforged.neoforge.client.model.generators.BlockModelBuilder layeredCross(String modelName, String baseTex,
                                                                                           String overlayTex, boolean tinted) {
        var m = models().getBuilder(modelName).texture("particle", tex("block/" + baseTex)).texture("cross", tex("block/" + baseTex))
                .renderType("cutout");
        if (overlayTex != null) m.texture("overlay", tex("block/" + overlayTex));
        crossLayer(m, "#cross", tinted ? 0 : -1, 0f);
        if (overlayTex != null) crossLayer(m, "#overlay", -1, 0.03f);
        return m;
    }

    /** Los dos planos cruzados de vanilla (inclinados 45°); {@code nudge} separa la capa de encima para que no parpadee. */
    private static void crossLayer(net.neoforged.neoforge.client.model.generators.BlockModelBuilder m, String texture, int tint, float nudge) {
        var e1 = m.element().from(0.8f, 0, 8 + nudge).to(15.2f, 16, 8 + nudge).shade(false)
                .rotation().origin(8, 8, 8).axis(net.minecraft.core.Direction.Axis.Y).angle(45).rescale(true).end();
        for (var dir : new net.minecraft.core.Direction[]{net.minecraft.core.Direction.NORTH, net.minecraft.core.Direction.SOUTH}) {
            var f = e1.face(dir).uvs(0, 0, 16, 16).texture(texture);
            if (tint >= 0) f.tintindex(tint);
            f.end();
        }
        e1.end();
        var e2 = m.element().from(8 + nudge, 0, 0.8f).to(8 + nudge, 16, 15.2f).shade(false)
                .rotation().origin(8, 8, 8).axis(net.minecraft.core.Direction.Axis.Y).angle(45).rescale(true).end();
        for (var dir : new net.minecraft.core.Direction[]{net.minecraft.core.Direction.WEST, net.minecraft.core.Direction.EAST}) {
            var f = e2.face(dir).uvs(0, 0, 16, 16).texture(texture);
            if (tint >= 0) f.tintindex(tint);
            f.end();
        }
        e2.end();
    }

    /** Texturas que llevan capa de color fijo (`<nombre>_overlay.png`); la lista sale de lo que escriben tools/gen_namek_plants*.py. */
    private static final java.util.Set<String> WITH_OVERLAY = java.util.Set.of("namek_dew_tuft", "namek_cyan_stalk_top",
            "namek_blue_rush_top", "namek_berry_bush_stage2", "namek_berry_bush_stage3", "namek_moss_vines");

    /** Capa de color fijo de una textura, o {@code null} si la textura no la tiene. */
    private String overlayOf(String name) {
        return WITH_OVERLAY.contains(name) ? name + "_overlay" : null;
    }

    private void generatedItem(String itemName, String layer0, String layer1) {
        var b = itemModels().getBuilder(itemName).parent(itemModels().getExistingFile(mcLoc("item/generated")))
                .texture("layer0", tex("block/" + layer0));
        if (layer1 != null) b.texture("layer1", tex("block/" + layer1));
    }

    /** Planta baja: cruz de dos capas con su ítem plano. */
    private void lowCross(net.minecraft.world.level.block.Block block, String name, boolean tinted) {
        simpleBlock(block, layeredCross(name, name, overlayOf(name), tinted));
        generatedItem(name, name, overlayOf(name));
    }

    /** Planta alta: modelo propio por mitad. El ítem usa la mitad de arriba. */
    private void doubleCross(net.minecraft.world.level.block.Block block, String name, boolean tinted) {
        var lower = layeredCross(name + "_bottom", name + "_bottom", overlayOf(name + "_bottom"), tinted);
        var upper = layeredCross(name + "_top", name + "_top", overlayOf(name + "_top"), tinted);
        getVariantBuilder(block).forAllStates(state -> ConfiguredModel.builder()
                .modelFile(state.getValue(net.minecraft.world.level.block.DoublePlantBlock.HALF)
                        == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? lower : upper).build());
        generatedItem(name, name + "_top", overlayOf(name + "_top"));
    }

    /**
     * Huevo-perla: un ovoide de capas que sale por arriba de su bloque. Tres tallas y cuatro giros, sorteados por posición,
     * para que un montón no se vea como el mismo huevo repetido.
     */
    private void pearlEggs() {
        // Por talla, capas de {hasta qué altura, ancho} en píxeles.
        int[][][] sizes = {
                {{3, 8}, {7, 12}, {15, 14}, {20, 12}, {23, 8}, {25, 4}},
                {{3, 9}, {8, 13}, {17, 15}, {23, 13}, {26, 9}, {28, 5}},
                {{4, 10}, {9, 14}, {19, 16}, {25, 14}, {29, 10}, {31, 5}},
        };
        var variants = new java.util.ArrayList<ConfiguredModel>();
        for (int s = 0; s < sizes.length; s++) {
            var model = models().withExistingParent("namek_pearl_eggs_" + s, mcLoc("block/block"))
                    .texture("egg", tex("block/namek_pearl_eggs")).texture("particle", tex("block/namek_pearl_eggs"));
            float from = 0, top = sizes[s][sizes[s].length - 1][0];
            for (int[] layer : sizes[s]) {
                float min = 8 - layer[1] / 2f, max = 8 + layer[1] / 2f, to = layer[0], bottom = from;
                // La textura se estira a lo alto del huevo entero, no se repite por capa: arriba claro, abajo en sombra.
                float v0 = 16 - to * 16 / top, v1 = 16 - bottom * 16 / top;
                var box = model.element().from(min, bottom, min).to(max, to, max);
                for (var side : net.minecraft.core.Direction.values()) {
                    boolean cap = side.getAxis().isVertical();
                    float cv = side == net.minecraft.core.Direction.UP ? v0 : Math.max(0, v1 - 1);
                    box.face(side).texture("#egg").uvs(min, cap ? cv : v0, max, cap ? Math.min(16, cv + 1) : v1);
                }
                from = to;
            }
            for (int y = 0; y < 360; y += 90) {
                variants.add(new ConfiguredModel(model, 0, y, false));
            }
        }
        // Huevo de manta: la forma del de tortuga, con la piel de quien lo puso.
        getVariantBuilder(ModBlocks.NAMEK_MANTA_EGG.get()).forAllStates(state -> {
            String n = "namek_manta_egg_" + state.getValue(com.hmc.zenkai.content.block.namek.NamekMantaEggBlock.VARIANT).getSerializedName();
            var model = models().withExistingParent(n, mcLoc("block/turtle_egg")).renderType("cutout")
                    .texture("all", tex("block/" + n)).texture("particle", tex("block/" + n));
            return net.neoforged.neoforge.client.model.generators.ConfiguredModel.builder().modelFile(model).build();
        });
        // Huevos de rana: una lámina sobre el agua con la textura de la piel de quien los puso.
        getVariantBuilder(ModBlocks.NAMEK_FROGSPAWN.get()).forAllStatesExcept(state -> {
            String n = "namek_frogspawn_" + state.getValue(com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock.PARENT_A).getSerializedName();
            var model = models().withExistingParent(n, mcLoc("block/block")).renderType("translucent")
                    .texture("egg", tex("block/" + n)).texture("particle", tex("block/" + n))
                    .element().from(0, 0.25F, 0).to(16, 0.25F, 16)
                    .face(net.minecraft.core.Direction.UP).texture("#egg").uvs(0, 0, 16, 16).end()
                    .face(net.minecraft.core.Direction.DOWN).texture("#egg").uvs(0, 16, 16, 0).end()
                    .end();
            return net.neoforged.neoforge.client.model.generators.ConfiguredModel.builder().modelFile(model).build();
        }, com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock.PARENT_B);
        getVariantBuilder(ModBlocks.NAMEK_PEARL_EGGS.get()).partialState()
                .setModels(variants.toArray(ConfiguredModel[]::new));
        generatedItem("namek_pearl_eggs", "namek_pearl_eggs_icon", null);
    }

    private void namekCaveBlocks() {
        // Concha enterrada: un dibujo por nivel de cepillado (dusted 0..3).
        var buried = new net.neoforged.neoforge.client.model.generators.ModelFile[4];
        for (int i = 0; i < 4; i++) {
            buried[i] = models().cubeAll("namek_buried_shell_" + i, tex("block/namek_buried_shell_" + i));
        }
        getVariantBuilder(ModBlocks.NAMEK_BURIED_SHELL.get()).forAllStates(state -> ConfiguredModel.builder()
                .modelFile(buried[state.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DUSTED)])
                .build());
        itemModels().getBuilder("namek_buried_shell").parent(buried[0]);
        var lamp = models().cubeAll("namek_pearl_lamp", tex("block/namek_pearl_lamp"));
        simpleBlock(ModBlocks.NAMEK_PEARL_LAMP.get(), lamp);
        itemModels().getBuilder("namek_pearl_lamp").parent(lamp);
        simpleBlock(ModBlocks.NAMEK_LURE_LIGHT.get(), models().getBuilder("namek_lure_light")
                .texture("particle", tex("block/namek_pearl_lamp")));
        var standing = jellyfishJar("namek_jellyfish_jar", 0);
        var hanging = jellyfishJar("namek_jellyfish_jar_hanging", 1);
        getVariantBuilder(ModBlocks.NAMEK_JELLYFISH_JAR.get()).forAllStatesExcept(state -> ConfiguredModel.builder()
                        .modelFile(state.getValue(net.minecraft.world.level.block.LanternBlock.HANGING) ? hanging : standing).build(),
                net.minecraft.world.level.block.LanternBlock.WATERLOGGED);
        generatedItem("namek_jellyfish_jar", "namek_jellyfish_jar_icon", null);
    }

    /** Frasco de 6x8 con corcho y la medusa dentro; {@code lift} lo sube cuando cuelga y le pone la anilla. */
    private net.neoforged.neoforge.client.model.generators.ModelFile jellyfishJar(String name, int lift) {
        var model = models().withExistingParent(name, mcLoc("block/block")).renderType("translucent")
                .texture("glass", tex("block/namek_jellyfish_jar_glass"))
                .texture("cork", tex("block/namek_jellyfish_jar_cork"))
                .texture("jelly", tex("block/namek_jellyfish_jar_jelly"))
                .texture("particle", tex("block/namek_jellyfish_jar_glass"));
        box(model, "#glass", 5, lift, 5, 11, lift + 8, 11);
        box(model, "#cork", 6, lift + 8, 6, 10, lift + 10, 10);
        box(model, "#jelly", 6.5F, lift + 3, 6.5F, 9.5F, lift + 6, 9.5F);
        box(model, "#jelly", 7, lift + 1, 7, 7.5F, lift + 3, 7.5F);
        box(model, "#jelly", 8.5F, lift + 1, 8.5F, 9, lift + 3, 9);
        if (lift > 0) box(model, "#cork", 7, lift + 10, 7, 9, 16, 9);
        return model;
    }

    private static void box(net.neoforged.neoforge.client.model.generators.BlockModelBuilder model, String texture,
                            float x0, float y0, float z0, float x1, float y1, float z1) {
        model.element().from(x0, y0, z0).to(x1, y1, z1)
                .allFaces((face, builder) -> builder.texture(texture)).end();
    }

    private void namekPlants() {
        lowCross(ModBlocks.NAMEK_DEW_TUFT.get(), "namek_dew_tuft", true);
        lowCross(ModBlocks.NAMEK_SPIRAL_FERN.get(), "namek_spiral_fern", true);
        doubleCross(ModBlocks.NAMEK_CYAN_STALK.get(), "namek_cyan_stalk", true);
        doubleCross(ModBlocks.NAMEK_BLUE_RUSH.get(), "namek_blue_rush", true);
        doubleCross(ModBlocks.NAMEK_ALGAE.get(), "namek_algae", false);
        simpleBlock(ModBlocks.NAMEK_LAMP_MUSHROOM.get(),
                models().cross("namek_lamp_mushroom", tex("block/namek_lamp_mushroom")).renderType("cutout"));
        itemModels().getBuilder("namek_lamp_mushroom").parent(itemModels().getExistingFile(mcLoc("item/generated")))
                .texture("layer0", tex("block/namek_lamp_mushroom"));
        namekPlants2();
        // Cuevas de Namek: colgante con una textura por tramo (la marca `natural` no cambia el modelo), rocas y huevos.
        pearlEggs();
        // Nácar y costilla llevan client/model/NacreModel encima (dibujo de 4x4 bloques y filo del nervio). La
        // costilla es cutout porque ese filo es una capa transparente sobre la propia cara.
        for (var nacre : java.util.List.of(ModBlocks.NAMEK_NACRE_RIB)) {
            String name = nacre.getId().getPath();
            var model = models().cubeAll(name, tex("block/" + name));
            if (nacre == ModBlocks.NAMEK_NACRE_RIB) model.renderType("cutout_mipped");
            simpleBlock(nacre.get(), model);
            itemModels().getBuilder(name).parent(model);
        }
        namekCaveBlocks();
        var ajisaSign = models().sign("ajisa_sign", tex("block/ajisa_planks"));
        for (var sign : java.util.List.of(ModBlocks.AJISA_SIGN, ModBlocks.AJISA_WALL_SIGN, ModBlocks.AJISA_HANGING_SIGN, ModBlocks.AJISA_WALL_HANGING_SIGN)) {
            simpleBlock(sign.get(), ajisaSign);
        }
        var mireSign = models().sign("mire_sign", tex("block/mire_planks"));
        for (var sign : java.util.List.of(ModBlocks.MIRE_SIGN, ModBlocks.MIRE_WALL_SIGN, ModBlocks.MIRE_HANGING_SIGN, ModBlocks.MIRE_WALL_HANGING_SIGN)) {
            simpleBlock(sign.get(), mireSign);
        }
        simpleBlockWithItem(ModBlocks.NAMEK_SHRINE_ALTAR.get(), models().cubeBottomTop("namek_shrine_altar",
                tex("block/sacred_stone_bricks"), tex("block/polished_sacred_stone"), tex("block/namek_crystal_block")));
        var cracked = models().cubeAll("namek_cracked_stone", tex("block/namek_cracked_stone"));
        getVariantBuilder(ModBlocks.NAMEK_CRACKED_STONE.get())
                .forAllStates(state -> ConfiguredModel.builder().modelFile(cracked).build());
        itemModels().getBuilder("namek_cracked_stone").parent(cracked);
        var shell = models().cubeAll("namek_shell_stone", tex("block/namek_shell_stone"));
        // Cuatro dibujos al azar por posición. Sin girarlos: los trozos llevan la sombra debajo.
        var shellVariants = new java.util.ArrayList<ConfiguredModel>();
        shellVariants.add(new ConfiguredModel(shell));
        for (int i = 1; i < 4; i++) {
            String name = "namek_shell_stone_" + i;
            shellVariants.add(new ConfiguredModel(models().cubeAll(name, tex("block/" + name))));
        }
        getVariantBuilder(ModBlocks.NAMEK_SHELL_STONE.get()).partialState()
                .setModels(shellVariants.toArray(ConfiguredModel[]::new));
        itemModels().getBuilder("namek_shell_stone").parent(shell);
        // Racimo de cristal y sus brotes: cruz girada hacia la cara en la que crecen, como los de amatista.
        for (var crystal : java.util.List.of(ModBlocks.NAMEK_CRYSTAL_CLUSTER, ModBlocks.SMALL_NAMEK_CRYSTAL_BUD,
                ModBlocks.MEDIUM_NAMEK_CRYSTAL_BUD, ModBlocks.LARGE_NAMEK_CRYSTAL_BUD)) {
            String name = crystal.getId().getPath();
            directionalBlock(crystal.get(), models().cross(name, tex("block/" + name)).renderType("cutout"));
            generatedItem(name, name, null);
        }
        var budding = models().cubeAll("budding_namek_crystal", tex("block/budding_namek_crystal"));
        simpleBlock(ModBlocks.BUDDING_NAMEK_CRYSTAL.get(), budding);
        itemModels().getBuilder("budding_namek_crystal").parent(budding);
    }

    // ── Segunda tanda ────────────────────────────────────────────────────────

    private void namekPlants2() {
        // Flores: cruz normal sin tinte, como la flor de ajisa.
        for (var pair : java.util.List.of(
                java.util.Map.entry(ModBlocks.NAMEK_BELLFLOWER, "namek_bellflower"),
                java.util.Map.entry(ModBlocks.NAMEK_STAR_FLOWER, "namek_star_flower"))) {
            simpleBlock(pair.getKey().get(), models().cross(pair.getValue(), tex("block/" + pair.getValue())).renderType("cutout"));
            generatedItem(pair.getValue(), pair.getValue(), null);
        }

        // Arbusto de baya: un modelo por etapa (0-3), hojas teñidas + fruta fija. Sin ítem de bloque (lo da la baya).
        getVariantBuilder(ModBlocks.NAMEK_BERRY_BUSH.get()).forAllStates(state -> {
            int age = state.getValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE);
            String n = "namek_berry_bush_stage" + age;
            return ConfiguredModel.builder().modelFile(layeredCross(n, n, overlayOf(n), true)).build();
        });

        // Moho colgante: punta y cuerpo; teñidos con el follaje. La punta lleva las perlas fijas.
        var head = layeredCross("namek_moss_vines", "namek_moss_vines", overlayOf("namek_moss_vines"), true);
        var body = layeredCross("namek_moss_vines_plant", "namek_moss_vines_plant", overlayOf("namek_moss_vines_plant"), true);
        getVariantBuilder(ModBlocks.NAMEK_MOSS_VINES.get()).forAllStates(s -> ConfiguredModel.builder().modelFile(head).build());
        getVariantBuilder(ModBlocks.NAMEK_MOSS_VINES_PLANT.get()).forAllStates(s -> ConfiguredModel.builder().modelFile(body).build());
        generatedItem("namek_moss_vines", "namek_moss_vines", overlayOf("namek_moss_vines"));

        // Raíz zancuda: el modelo del manglar de vanilla con nuestras texturas (planos cruzados con huecos).
        var roots = models().withExistingParent("mire_roots", mcLoc("block/mangrove_roots"))
                .texture("side", tex("block/mire_roots_side")).texture("top", tex("block/mire_roots_top"))
                .texture("particle", tex("block/mire_roots_side")).renderType("cutout");
        simpleBlock(ModBlocks.MIRE_ROOTS.get(), roots);
        itemModels().getBuilder("mire_roots").parent(roots);

        // Liquen de roca: un plano pegado a cada cara activa (multipart como el liquen luminoso de vanilla).
        var lichen = models().getBuilder("namek_rock_lichen").texture("particle", tex("block/namek_rock_lichen"))
                .texture("lichen", tex("block/namek_rock_lichen")).renderType("cutout");
        lichen.element().from(0, 0, 0.1f).to(16, 16, 0.1f)
                .face(net.minecraft.core.Direction.NORTH).uvs(16, 0, 0, 16).texture("#lichen").end()
                .face(net.minecraft.core.Direction.SOUTH).uvs(0, 0, 16, 16).texture("#lichen").end().end();
        var multipart = getMultipartBuilder(ModBlocks.NAMEK_ROCK_LICHEN.get());
        record Face(net.minecraft.core.Direction dir, int x, int y) {}
        for (Face f : new Face[]{new Face(net.minecraft.core.Direction.NORTH, 0, 0), new Face(net.minecraft.core.Direction.EAST, 0, 90),
                new Face(net.minecraft.core.Direction.SOUTH, 0, 180), new Face(net.minecraft.core.Direction.WEST, 0, 270),
                new Face(net.minecraft.core.Direction.UP, 270, 0), new Face(net.minecraft.core.Direction.DOWN, 90, 0)}) {
            multipart.part().modelFile(lichen).rotationX(f.x()).rotationY(f.y()).uvLock(true).addModel()
                    .condition(net.minecraft.world.level.block.MultifaceBlock.getFaceProperty(f.dir()), true).end();
        }
        generatedItem("namek_rock_lichen", "namek_rock_lichen", null);
    }

    /** Los dos planos en cruz de la maceta de vanilla, sin tinte y un pelo por delante, para una capa de color fijo. */
    private net.neoforged.neoforge.client.model.generators.BlockModelBuilder pottedOverlay(String name, String texture) {
        var model = models().withExistingParent(name, mcLoc("block/block"))
                .texture("overlay", tex(texture)).texture("particle", tex(texture)).renderType("cutout").ao(false);
        model.element().from(2.6F, 4, 8.03F).to(13.4F, 16, 8.03F)
                .rotation().origin(8, 8, 8).axis(net.minecraft.core.Direction.Axis.Y).angle(45).rescale(true).end()
                .face(net.minecraft.core.Direction.NORTH).uvs(0, 0, 16, 16).texture("#overlay").end()
                .face(net.minecraft.core.Direction.SOUTH).uvs(0, 0, 16, 16).texture("#overlay").end();
        model.element().from(8.03F, 4, 2.6F).to(8.03F, 16, 13.4F)
                .rotation().origin(8, 8, 8).axis(net.minecraft.core.Direction.Axis.Y).angle(45).rescale(true).end()
                .face(net.minecraft.core.Direction.WEST).uvs(0, 0, 16, 16).texture("#overlay").end()
                .face(net.minecraft.core.Direction.EAST).uvs(0, 0, 16, 16).texture("#overlay").end();
        return model;
    }
}
