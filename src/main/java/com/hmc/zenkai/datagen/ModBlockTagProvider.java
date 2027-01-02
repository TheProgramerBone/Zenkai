package com.hmc.zenkai.datagen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.tags.BlockTags;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.BlockTagsProvider;
import net.neoforged.neoforge.common.data.ExistingFileHelper;
import org.jetbrains.annotations.NotNull;

import javax.annotation.Nullable;
import java.util.concurrent.CompletableFuture;

public class ModBlockTagProvider extends BlockTagsProvider {

    public ModBlockTagProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider, @Nullable ExistingFileHelper existingFileHelper) {
        super(output, lookupProvider, Zenkai.MOD_ID, existingFileHelper);
    }

    @Override
    protected void addTags(HolderLookup.@NotNull Provider provider) {

        // ==========================================
        // 1. HERRAMIENTAS Y HERRAMIENTAS REQUERIDAS
        // ==========================================

        tag(BlockTags.MINEABLE_WITH_PICKAXE).add(
                ModBlocks.NAMEK_SHELL_STONE.get(), ModBlocks.NAMEK_NACRE.get(), ModBlocks.NAMEK_NACRE_RIB.get(), ModBlocks.NAMEK_POLISHED_NACRE.get(), ModBlocks.NAMEK_BURIED_SHELL.get(),
                ModBlocks.NAMEK_CRYSTAL_CLUSTER.get(), ModBlocks.BUDDING_NAMEK_CRYSTAL.get(),
                ModBlocks.SMALL_NAMEK_CRYSTAL_BUD.get(), ModBlocks.MEDIUM_NAMEK_CRYSTAL_BUD.get(), ModBlocks.LARGE_NAMEK_CRYSTAL_BUD.get(),
                // Bloques base y de construcción
                ModBlocks.ROCKY_BLOCK.get(),
                ModBlocks.SAIBAMAN_NEST.get(),
                ModBlocks.HFIL_SCORCHED_STONE.get(),
                ModBlocks.HFIL_SPIKE_ROCK.get(),
                ModBlocks.HFIL_PALE_STONE.get(),
                ModBlocks.HFIL_GEYSER.get(),
                ModBlocks.HFIL_BLOOD_ICE.get(),
                ModBlocks.HFIL_SULFUR_CRUST.get(),
                ModBlocks.HFIL_FUMAROLE.get(),
                ModBlocks.HFIL_CINDER_SANDSTONE.get(),
                ModBlocks.HFIL_CORRUPTED_FLESH.get(),
                ModBlocks.HFIL_VOID_STONE.get(),
                ModBlocks.HFIL_JANEMBA_BLUE_MASS.get(),
                ModBlocks.NAMEKIAN_STONE.get(),
                ModBlocks.NAMEKIAN_COBBLESTONE.get(),
                ModBlocks.UPGRADE_BENCH.get(),
                ModBlocks.ENERGY_GENERATOR.get(),
                ModBlocks.ARMOR_FABRICATOR.get(),
                ModBlocks.IMBUING_STATION.get(),
                ModBlocks.CRUSHER.get(),
                ModBlocks.KI_INFUSER.get(),
                ModBlocks.KI_CONDENSER.get(),
                ModBlocks.KI_REFINER.get(),
                ModBlocks.ENERGY_CABLE.get(),
                ModBlocks.FLUID_PIPE.get(),
                ModBlocks.ITEM_PIPE.get(),
                ModBlocks.ENERGY_TANK.get(),
                ModBlocks.CREATIVE_ENERGY_TANK.get(),
                ModBlocks.FLUID_TANK.get(),
                ModBlocks.KI_CONTAINMENT_CHAMBER.get(),
                ModBlocks.RECOVERY_TANK.get(),
                ModBlocks.TRANSMISSION_BEACON.get(),
                ModBlocks.KI_TURRET.get(),
                ModBlocks.BARRIER_GENERATOR.get(),
                ModBlocks.GRAVITY_CHAMBER.get(),
                ModBlocks.GRAVITY_CHAMBER_PORT.get(),

                // Minerales de Namek
                ModBlocks.NAMEKIAN_COAL_ORE.get(),
                ModBlocks.NAMEKIAN_IRON_ORE.get(),
                ModBlocks.NAMEKIAN_COPPER_ORE.get(),
                ModBlocks.NAMEKIAN_GOLD_ORE.get(),
                ModBlocks.NAMEKIAN_REDSTONE_ORE.get(),
                ModBlocks.NAMEKIAN_LAPIS_ORE.get(),
                ModBlocks.NAMEKIAN_DIAMOND_ORE.get(),

                // Cristal y Piedra Sagrada
                ModBlocks.NAMEK_CRYSTAL_ORE.get(),
                ModBlocks.ENERGY_CRYSTAL_ORE.get(),
                ModBlocks.SACRED_STONE_ORE.get(),
                ModBlocks.NAMEK_CRYSTAL_BLOCK.get(),
                ModBlocks.ENERGY_CRYSTAL_BLOCK.get(),
                ModBlocks.SACRED_STONE_BLOCK.get(),
                ModBlocks.SACRED_STONE_STAIRS.get(),
                ModBlocks.SACRED_STONE_SLAB.get(),
                ModBlocks.SACRED_STONE_WALL.get(),
                ModBlocks.POLISHED_SACRED_STONE.get(),
                ModBlocks.POLISHED_SACRED_STONE_STAIRS.get(),
                ModBlocks.POLISHED_SACRED_STONE_SLAB.get(),
                ModBlocks.POLISHED_SACRED_STONE_WALL.get(),
                ModBlocks.SACRED_STONE_BRICKS.get(),
                ModBlocks.SACRED_STONE_BRICK_STAIRS.get(),
                ModBlocks.SACRED_STONE_BRICK_SLAB.get(),
                ModBlocks.SACRED_STONE_BRICK_WALL.get(),
                ModBlocks.NAMEKIAN_LAMP.get()
        );

        tag(BlockTags.MINEABLE_WITH_SHOVEL).add(
                ModBlocks.HFIL_BOILING_MUD.get(),
                ModBlocks.NAMEKIAN_DIRT.get(),
                ModBlocks.NAMEKIAN_DIRT_PATH.get(),
                ModBlocks.NAMEKIAN_GRASS_BLOCK.get(),
                ModBlocks.NAMEKIAN_SAND.get(),
                ModBlocks.NAMEKIAN_GRAVEL.get(),
                ModBlocks.HFIL_CINDER_SAND.get()
        );

        tag(BlockTags.MINEABLE_WITH_AXE).add(
                ModBlocks.AJISA_ROOT.get(),
                ModBlocks.AJISA_ROOTWOOD.get(),
                ModBlocks.AJISA_POD.get(),
                ModBlocks.AJISA_LOG.get(),
                ModBlocks.AJISA_WOOD.get(),
                ModBlocks.STRIPPED_AJISA_LOG.get(),
                ModBlocks.STRIPPED_AJISA_WOOD.get(),
                ModBlocks.AJISA_PLANKS.get(),
                ModBlocks.AJISA_SLAB.get(),
                ModBlocks.AJISA_STAIRS.get(),
                ModBlocks.AJISA_FENCE.get(),
                ModBlocks.AJISA_FENCE_GATE.get(),
                ModBlocks.AJISA_DOOR.get(),
                ModBlocks.AJISA_TRAPDOOR.get(),
                ModBlocks.AJISA_BUTTON.get(),
                ModBlocks.AJISA_PRESSURE_PLATE.get(),
                ModBlocks.MIRE_LOG.get(),
                ModBlocks.MIRE_WOOD.get(),
                ModBlocks.STRIPPED_MIRE_LOG.get(),
                ModBlocks.STRIPPED_MIRE_WOOD.get(),
                ModBlocks.MIRE_PLANKS.get(),
                ModBlocks.MIRE_SLAB.get(),
                ModBlocks.MIRE_STAIRS.get(),
                ModBlocks.MIRE_FENCE.get(),
                ModBlocks.MIRE_FENCE_GATE.get(),
                ModBlocks.MIRE_DOOR.get(),
                ModBlocks.MIRE_TRAPDOOR.get(),
                ModBlocks.MIRE_BUTTON.get(),
                ModBlocks.MIRE_PRESSURE_PLATE.get()
        );

        tag(BlockTags.MINEABLE_WITH_HOE).add(
                ModBlocks.AJISA_LEAVES.get(),
                ModBlocks.MIRE_LEAVES.get()
        );

        // ==========================================
        // 2. NIVELES DE HERRAMIENTA (TIERS)
        // ==========================================

        tag(BlockTags.NEEDS_STONE_TOOL).add(
                ModBlocks.NAMEKIAN_IRON_ORE.get(),
                ModBlocks.NAMEKIAN_COPPER_ORE.get(),
                ModBlocks.NAMEKIAN_LAPIS_ORE.get(),
                ModBlocks.SACRED_STONE_ORE.get()
        );

        tag(BlockTags.NEEDS_IRON_TOOL).add(

                ModBlocks.NAMEKIAN_GOLD_ORE.get(),
                ModBlocks.NAMEKIAN_REDSTONE_ORE.get(),
                ModBlocks.NAMEKIAN_DIAMOND_ORE.get(),
                ModBlocks.NAMEK_CRYSTAL_ORE.get(),
                ModBlocks.NAMEK_CRYSTAL_BLOCK.get()
        );

        tag(BlockTags.NEEDS_DIAMOND_TOOL).add(
                ModBlocks.KATCHIN_ORE.get(),
                ModBlocks.DEEPSLATE_KATCHIN_ORE.get(),
                ModBlocks.KATCHIN_BLOCK.get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE).get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER).get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE).get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.LEGENDARY).get(),
                ModBlocks.CUT_KATCHIN.get(),
                ModBlocks.CUT_KATCHIN_STAIRS.get(),
                ModBlocks.CUT_KATCHIN_SLAB.get(),
                ModBlocks.CUT_KATCHIN_WALL.get(),
                ModBlocks.KATCHIN_PILLAR.get(),
                ModBlocks.ENERGY_CRYSTAL_ORE.get(),
                ModBlocks.ENERGY_CRYSTAL_BLOCK.get()
        );

        // ==========================================
        // 3. SET DE MADERA DE AJISA Y VEGETACIÓN
        // ==========================================

        tag(BlockTags.MINEABLE_WITH_HOE).add(ModBlocks.NAMEK_ROOT_MOSS.get(), ModBlocks.NAMEK_ROOT_MOSS_CARPET.get());
        // Como el musgo de vainilla: las plantas bajas de Namek se sostienen sobre él.
        tag(BlockTags.DIRT).add(ModBlocks.NAMEK_ROOT_MOSS.get());

        tag(BlockTags.LOGS_THAT_BURN).add(
                ModBlocks.AJISA_ROOTWOOD.get(),
                ModBlocks.AJISA_LOG.get(),
                ModBlocks.AJISA_WOOD.get(),
                ModBlocks.STRIPPED_AJISA_LOG.get(),
                ModBlocks.STRIPPED_AJISA_WOOD.get()
        );

        tag(BlockTags.PLANKS).add(ModBlocks.AJISA_PLANKS.get());
        tag(BlockTags.LEAVES).add(ModBlocks.AJISA_LEAVES.get());
        tag(BlockTags.SAPLINGS).add(ModBlocks.AJISA_SAPLING.get());
        tag(BlockTags.WOODEN_SLABS).add(ModBlocks.AJISA_SLAB.get());
        tag(BlockTags.WOODEN_STAIRS).add(ModBlocks.AJISA_STAIRS.get());
        tag(BlockTags.WOODEN_FENCES).add(ModBlocks.AJISA_FENCE.get());
        tag(BlockTags.FENCE_GATES).add(ModBlocks.AJISA_FENCE_GATE.get());
        tag(BlockTags.WOODEN_DOORS).add(ModBlocks.AJISA_DOOR.get());
        tag(BlockTags.STANDING_SIGNS).add(ModBlocks.AJISA_SIGN.get());
        tag(BlockTags.WALL_SIGNS).add(ModBlocks.AJISA_WALL_SIGN.get());
        tag(BlockTags.CEILING_HANGING_SIGNS).add(ModBlocks.AJISA_HANGING_SIGN.get());
        tag(BlockTags.WALL_HANGING_SIGNS).add(ModBlocks.AJISA_WALL_HANGING_SIGN.get());
        tag(BlockTags.STANDING_SIGNS).add(ModBlocks.MIRE_SIGN.get());
        tag(BlockTags.WALL_SIGNS).add(ModBlocks.MIRE_WALL_SIGN.get());
        tag(BlockTags.CEILING_HANGING_SIGNS).add(ModBlocks.MIRE_HANGING_SIGN.get());
        tag(BlockTags.WALL_HANGING_SIGNS).add(ModBlocks.MIRE_WALL_HANGING_SIGN.get());
        tag(BlockTags.WOODEN_TRAPDOORS).add(ModBlocks.AJISA_TRAPDOOR.get());
        tag(BlockTags.WOODEN_BUTTONS).add(ModBlocks.AJISA_BUTTON.get());
        tag(BlockTags.WOODEN_PRESSURE_PLATES).add(ModBlocks.AJISA_PRESSURE_PLATE.get());
        tag(BlockTags.LOGS_THAT_BURN).add(
                ModBlocks.MIRE_LOG.get(),
                ModBlocks.MIRE_WOOD.get(),
                ModBlocks.STRIPPED_MIRE_LOG.get(),
                ModBlocks.STRIPPED_MIRE_WOOD.get()
        );

        tag(BlockTags.PLANKS).add(ModBlocks.MIRE_PLANKS.get());
        tag(BlockTags.LEAVES).add(ModBlocks.MIRE_LEAVES.get());
        tag(BlockTags.SAPLINGS).add(ModBlocks.MIRE_SAPLING.get());
        tag(BlockTags.WOODEN_SLABS).add(ModBlocks.MIRE_SLAB.get());
        tag(BlockTags.WOODEN_STAIRS).add(ModBlocks.MIRE_STAIRS.get());
        tag(BlockTags.WOODEN_FENCES).add(ModBlocks.MIRE_FENCE.get());
        tag(BlockTags.FENCE_GATES).add(ModBlocks.MIRE_FENCE_GATE.get());
        tag(BlockTags.WOODEN_DOORS).add(ModBlocks.MIRE_DOOR.get());
        tag(BlockTags.WOODEN_TRAPDOORS).add(ModBlocks.MIRE_TRAPDOOR.get());
        tag(BlockTags.WOODEN_BUTTONS).add(ModBlocks.MIRE_BUTTON.get());
        tag(BlockTags.WOODEN_PRESSURE_PLATES).add(ModBlocks.MIRE_PRESSURE_PLATE.get());
        tag(BlockTags.SMALL_FLOWERS).add(ModBlocks.AJISA_FLOWER.get());
        ModBlocks.POTTED_PLANTS.forEach(pot -> tag(BlockTags.FLOWER_POTS).add(pot.get()));

        // Plantas de Namek (1b): se pisan al construir/plantar árboles y se cortan rápido con espada, como la hierba.
        tag(BlockTags.REPLACEABLE_BY_TREES).add(ModBlocks.NAMEK_DEW_TUFT.get(), ModBlocks.NAMEK_SPIRAL_FERN.get(),
                ModBlocks.NAMEK_CYAN_STALK.get(), ModBlocks.NAMEK_BLUE_RUSH.get());
        // Segunda tanda: flores pequeñas, raíces con hacha, el moho se pisa al plantar árboles.
        tag(BlockTags.SMALL_FLOWERS).add(ModBlocks.NAMEK_BELLFLOWER.get(), ModBlocks.NAMEK_STAR_FLOWER.get());
        tag(BlockTags.MINEABLE_WITH_AXE).add(ModBlocks.MIRE_ROOTS.get());
        // (el moho colgante es trepable: va en data/minecraft/tags/block/climbable.json, que ya existe a mano)
        tag(BlockTags.SWORD_EFFICIENT).add(ModBlocks.NAMEK_BERRY_BUSH.get(), ModBlocks.NAMEK_ROCK_LICHEN.get());
        tag(BlockTags.SWORD_EFFICIENT).add(ModBlocks.NAMEK_DEW_TUFT.get(), ModBlocks.NAMEK_SPIRAL_FERN.get(),
                ModBlocks.NAMEK_CYAN_STALK.get(), ModBlocks.NAMEK_BLUE_RUSH.get(), ModBlocks.NAMEK_ALGAE.get());

        // ==========================================
        // 4. BLOQUES DE CONSTRUCCIÓN Y ESTRUCTURALES
        // ==========================================

        tag(BlockTags.DIRT).add(
                ModBlocks.NAMEKIAN_DIRT.get(),
                ModBlocks.NAMEKIAN_GRASS_BLOCK.get()
        );

        tag(Tags.Blocks.SANDS).add(
                ModBlocks.NAMEKIAN_SAND.get(),
                ModBlocks.HFIL_CINDER_SAND.get()
        );

        tag(Tags.Blocks.GRAVELS).add(
                ModBlocks.NAMEKIAN_GRAVEL.get()
        );

        tag(Tags.Blocks.STONES).add(
                ModBlocks.NAMEKIAN_STONE.get()
        );

        tag(Tags.Blocks.COBBLESTONES).add(
                ModBlocks.NAMEKIAN_COBBLESTONE.get()
        );

        tag(BlockTags.WALLS).add(
                ModBlocks.SACRED_STONE_WALL.get(),
                ModBlocks.POLISHED_SACRED_STONE_WALL.get(),
                ModBlocks.SACRED_STONE_BRICK_WALL.get(),
                ModBlocks.CUT_KATCHIN_WALL.get()
        );

        tag(BlockTags.STAIRS).add(
                ModBlocks.SACRED_STONE_STAIRS.get(),
                ModBlocks.POLISHED_SACRED_STONE_STAIRS.get(),
                ModBlocks.SACRED_STONE_BRICK_STAIRS.get(),
                ModBlocks.CUT_KATCHIN_STAIRS.get()
        );

        tag(BlockTags.SLABS).add(
                ModBlocks.SACRED_STONE_SLAB.get(),
                ModBlocks.POLISHED_SACRED_STONE_SLAB.get(),
                ModBlocks.SACRED_STONE_BRICK_SLAB.get(),
                ModBlocks.CUT_KATCHIN_SLAB.get()
        );

        tag(BlockTags.SLABS).add(
                ModBlocks.SACRED_STONE_SLAB.get(),
                ModBlocks.POLISHED_SACRED_STONE_SLAB.get(),
                ModBlocks.SACRED_STONE_BRICK_SLAB.get()
        );

        tag(Tags.Blocks.ORES_COAL).add(
                ModBlocks.NAMEKIAN_COAL_ORE.get()
        );

        tag(Tags.Blocks.ORES_IRON).add(
                ModBlocks.NAMEKIAN_IRON_ORE.get()
        );

        tag(Tags.Blocks.ORES_LAPIS).add(
                ModBlocks.NAMEKIAN_LAPIS_ORE.get()
        );

        tag(Tags.Blocks.ORES_REDSTONE).add(
                ModBlocks.NAMEKIAN_REDSTONE_ORE.get()
        );

        tag(Tags.Blocks.ORES_COPPER).add(
                ModBlocks.NAMEKIAN_COPPER_ORE.get()
        );

        tag(Tags.Blocks.ORES_GOLD).add(
                ModBlocks.NAMEKIAN_GOLD_ORE.get()
        );

        tag(Tags.Blocks.ORES_DIAMOND).add(
                ModBlocks.NAMEKIAN_DIAMOND_ORE.get()
        );

        // Concreto estructural: pico obligatorio (lo pide requiresCorrectToolForDrops) y
        // tags de familia para que funcionen recetas, cantero y mods de construcción.
        for (var fam : ModBlocks.buildingFamilies()) {
            tag(BlockTags.MINEABLE_WITH_PICKAXE).add(
                    fam.block().get(), fam.stairs().get(), fam.slab().get(), fam.wall().get());
            tag(BlockTags.STAIRS).add(fam.stairs().get());
            tag(BlockTags.SLABS).add(fam.slab().get());
            tag(BlockTags.WALLS).add(fam.wall().get());
        }
        // Escaleras/losas de bloques vanilla. La lana no lleva pico (como su base).
        for (var v : com.hmc.zenkai.registry.VanillaColoredVariants.ALL) {
            tag(BlockTags.STAIRS).add(v.stairs().get());
            tag(BlockTags.SLABS).add(v.slab().get());
            if (!v.wool()) tag(BlockTags.MINEABLE_WITH_PICKAXE).add(v.stairs().get(), v.slab().get());
            // Tag de BLOQUE minecraft:wool: la regla de las tijeras (×5, como la lana) y amortiguar
            // vibraciones (dampens_vibrations la incluye). La tag de ÍTEM no: se colaría en recetas.
            else tag(BlockTags.WOOL).add(v.stairs().get(), v.slab().get());
        }

        // ==========================================
        // 5. GENERACIÓN DE MUNDO Y ENTORNO
        // ==========================================

        tag(BlockTags.SCULK_REPLACEABLE).add(
                ModBlocks.ROCKY_BLOCK.get(),
                ModBlocks.NAMEKIAN_GRASS_BLOCK.get(),
                ModBlocks.NAMEKIAN_STONE.get(),
                ModBlocks.NAMEKIAN_COBBLESTONE.get(),
                ModBlocks.NAMEKIAN_DIRT.get()
        );

        tag(BlockTags.CROPS).add(
                ModBlocks.NAMEKIAN_HERB_CROP.get());

        tag(BlockTags.DEAD_BUSH_MAY_PLACE_ON).add(
                ModBlocks.ROCKY_BLOCK.get()
        );

        tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES).add(
                ModBlocks.NAMEK_SHELL_STONE.get(), ModBlocks.NAMEK_NACRE.get(), ModBlocks.NAMEK_NACRE_RIB.get(), ModBlocks.NAMEK_POLISHED_NACRE.get(), ModBlocks.NAMEK_BURIED_SHELL.get(),
                ModBlocks.NAMEKIAN_STONE.get(),
                ModBlocks.NAMEKIAN_DIRT.get(),
                ModBlocks.NAMEKIAN_GRASS_BLOCK.get(),
                ModBlocks.NAMEKIAN_SAND.get(),
                ModBlocks.NAMEKIAN_GRAVEL.get()
        );

        // ==========================================
        // 6. TAGS PERSONALIZADOS DEL MOD (ZENKAI)
        // ==========================================

        tag(ModTags.Blocks.KI_INDESTRUCTIBLE).add(
                ModBlocks.KATCHIN_ORE.get(),
                ModBlocks.DEEPSLATE_KATCHIN_ORE.get(),
                ModBlocks.KATCHIN_BLOCK.get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE).get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER).get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE).get(),
                ModBlocks.INFUSED_KATCHIN_BLOCKS.get(com.hmc.zenkai.feature.kichamber.KiEnergyType.LEGENDARY).get(),
                ModBlocks.CUT_KATCHIN.get(),
                ModBlocks.CUT_KATCHIN_STAIRS.get(),
                ModBlocks.CUT_KATCHIN_SLAB.get(),
                ModBlocks.CUT_KATCHIN_WALL.get(),
                ModBlocks.KATCHIN_PILLAR.get()
        );

        tag(ModTags.Blocks.NAMEK_CRAB_EGGS).add(ModBlocks.NAMEK_PEARL_EGGS.get());

        tag(ModTags.Blocks.NAMEKIAN_ORE_REPLACEABLES).add(
                ModBlocks.NAMEKIAN_STONE.get()
        );

        // CRÍTICO: HFIL_SCORCHED_STONE pasa a ser el default_block de otherworld_noise.json
        // (el relleno subterráneo entero del Otherworld, no solo una veneer de superficie como
        // ROCKY_BLOCK). Los ores vanilla del HFIL (BiomeDefaultFeatures.addDefaultOres) Y el
        // Katchin propio (KATCHIN_ORE_HFIL, ver ModConfiguredFeatures) buscan bloque objetivo
        // vía este mismo tag — sin esta entrada, NINGÚN ore del HFIL encontraría dónde
        // generarse, exactamente el bug ya documentado (Guía: mundo/worldgen.md; ronda 6, ahí fue solo
        // Katchin porque el default_block seguía siendo minecraft:stone; aquí sería TODOS).
        tag(BlockTags.STONE_ORE_REPLACEABLES).add(
                ModBlocks.HFIL_SCORCHED_STONE.get()
        );

        // IGUAL DE CRÍTICO y encontrado tarde (bug reportado en juego, "no hay cuevas, nada
        // está cubierto por scorched stone"): los carvers (cave/cave_extra_underground/canyon,
        // vía BiomeDefaultFeatures.addDefaultCarversAndLakes en ModBiomeGen.hfilBase) solo
        // pueden tallar aire en bloques listados en este tag — es el mismo mecanismo que
        // STONE_ORE_REPLACEABLES arriba pero para EXCAVAR en vez de para generar menas. Sin
        // esta entrada, un carver que se topa con HFIL_SCORCHED_STONE simplemente no lo toca:
        // el hueco de la cueva nunca se abre, aunque el carver "pase por ahí" con normalidad.
        tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES).add(
                ModBlocks.HFIL_SCORCHED_STONE.get()
        );

        // HFIL_CINDER_SANDSTONE (Fase 4 del rework, hfil_cinder_dunes) SÍ lleva estos dos tags,
        // a diferencia de la decisión original — la capa sólida bajo la arena de las dunas
        // (~6-7 bloques, ver la surface_rule de otherworld_noise.json) es la MISMA profundidad
        // estructural que HFIL_SCORCHED_STONE en blood_shore, pero sin el tag no era ni minable
        // (ningún ore, ni vanilla ni Katchin, la reemplaza) ni excavable por carvers — una franja
        // "muerta" cerca de la superficie de cinder_dunes que no existía en los otros dos biomas.
        // HFIL_CINDER_SAND (la capa de arriba, la que cae de verdad) se queda FUERA de ambos
        // tags a propósito, igual que minecraft:red_sand tampoco los lleva en vainilla — solo la
        // roca sólida debajo debe ser minable/excavable, no la arena suelta.
        tag(BlockTags.STONE_ORE_REPLACEABLES).add(
                ModBlocks.HFIL_CINDER_SANDSTONE.get()
        );
        tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES).add(
                ModBlocks.HFIL_CINDER_SANDSTONE.get()
        );

        // HFIL_PALE_STONE (suelo blanco de hfil_needle_wastes, 2026-10-02): misma lección que
        // las dos de arriba, aplicada ANTES de que salga en juego. Ocupa la superficie y ~6
        // bloques de profundidad (surface_rule de otherworld_noise.json); sin estos tags esa
        // franja quedaría sin menas y sin bocas de cueva ni cañones, solo en este bioma.
        tag(BlockTags.STONE_ORE_REPLACEABLES).add(
                ModBlocks.HFIL_PALE_STONE.get()
        );
        tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES).add(
                ModBlocks.HFIL_PALE_STONE.get()
        );

        // Menas del HFIL (HfilOres): las mismas etiquetas que su mena vanilla — pico y nivel de
        // herramienta, la etiqueta vanilla (#minecraft:iron_ores...; la usan, p. ej., los
        // piglins con el oro) y las comunes (#c:ores/...) para compatibilidad con otros mods.
        // Y carvers: una cueva que atraviesa una veta la corta igual que la roca de alrededor.
        ModBlocks.HFIL_ORES.values().forEach(m -> m.forEach((type, ore) -> {
            tag(BlockTags.MINEABLE_WITH_PICKAXE).add(ore.get());
            if (type.toolTag != null) tag(type.toolTag).add(ore.get());
            if (type.vanillaBlockTag != null) tag(type.vanillaBlockTag).add(ore.get());
            // Solo #c:ores/<mena>: el #c:ores general ya incluye esas subetiquetas (NeoForge), y
            // generarlo aquí chocaría con el data/c/tags/block/ores.json escrito a mano. El
            // Katchin no lleva commonBlockTag: su #c:ores/katchin también está escrito a mano.
            if (type.commonBlockTag != null) tag(type.commonBlockTag).add(ore.get());
            type.extraBlockTags.forEach(t -> tag(t).add(ore.get()));
            tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES).add(ore.get());
        }));
        // El barro y el géiser de las pozas (propuesta A) NO llevan estos dos tags a propósito: los
        // pone una feature (paso LAKES), que corre DESPUÉS de los carvers — nunca llegan a verlos
        // — y antes de las menas, que sí podrían alcanzarlos pero no deben convertir una poza en
        // mineral (igual que minecraft:mud no está en STONE_ORE_REPLACEABLES). HFIL_PALE_STONE sí
        // los necesita porque la pinta la surface_rule, que corre antes que ambos.

        // ==========================================
        // 5b. USO DE LOS BLOQUES DEL HFIL (2026-10-04, petición del usuario: que no se queden en
        //     "mineable y ya", que cuenten como lo que son para vanilla y para otros mods)
        // ==========================================

        // Piedras: cuentan como piedra para recetas y mods (#c:stones, que NeoForge copia a los
        // objetos), y el sculk las infecta como a cualquier roca.
        // PROHIBIDO añadir bloques del HFIL a BASE_STONE_OVERWORLD (error de 2026-10-04): las
        // vetas de variedad del subsuelo vanilla (addDefaultUndergroundVariety: grava, granito,
        // diorita, andesita, toba, calcita...) usan ese tag como "dónde generarme", y el Otherworld
        // se llenó de piedra vanilla. Mismo riesgo con cualquier tag que miren las features vanilla.
        tag(Tags.Blocks.STONES).add(
                ModBlocks.HFIL_SCORCHED_STONE.get(),
                ModBlocks.HFIL_PALE_STONE.get(),
                ModBlocks.HFIL_SPIKE_ROCK.get()
        );
        tag(Tags.Blocks.SANDSTONE_BLOCKS).add(ModBlocks.HFIL_CINDER_SANDSTONE.get());
        tag(BlockTags.SCULK_REPLACEABLE).add(
                ModBlocks.HFIL_SCORCHED_STONE.get(),
                ModBlocks.HFIL_PALE_STONE.get(),
                ModBlocks.HFIL_SPIKE_ROCK.get(),
                ModBlocks.HFIL_CINDER_SANDSTONE.get(),
                ModBlocks.HFIL_CINDER_SAND.get()
        );

        // Janemba Rift: la carne corrupta (superficie) y la piedra del vacío (subsuelo) los pone la
        // surface_rule, que corre ANTES que menas y carvers: sin estos dos tags esa franja sería
        // maciza y sin menas ni cuevas — el mismo "bache" ya pagado con la arenisca y la pálida.
        // Son sustrato (BASE_STONE) y la piedra del vacío cuenta además como piedra común. La
        // masa azul y la gelatina de las esferas (2026-10-05) NO: solo las colocan features,
        // así que no van en ningún tag que lea la generación.
        tag(BlockTags.STONE_ORE_REPLACEABLES).add(
                ModBlocks.HFIL_CORRUPTED_FLESH.get(),
                ModBlocks.HFIL_VOID_STONE.get()
        );
        tag(BlockTags.OVERWORLD_CARVER_REPLACEABLES).add(
                ModBlocks.HFIL_CORRUPTED_FLESH.get(),
                ModBlocks.HFIL_VOID_STONE.get()
        );
        // OJO: NUNCA BASE_STONE_OVERWORLD (ver la nota de arriba).
        tag(Tags.Blocks.STONES).add(ModBlocks.HFIL_VOID_STONE.get());
        tag(BlockTags.SCULK_REPLACEABLE).add(
                ModBlocks.HFIL_CORRUPTED_FLESH.get(),
                ModBlocks.HFIL_VOID_STONE.get()
        );

        // Arena de ceniza: arena de verdad (cactus y caña de azúcar se plantan sobre #sand, los
        // camellos suenan distinto al pisarla, y el arbusto seco prende en ella).
        tag(BlockTags.SAND).add(ModBlocks.HFIL_CINDER_SAND.get(), ModBlocks.NAMEKIAN_SAND.get());
        tag(BlockTags.CAMEL_SAND_STEP_SOUND_BLOCKS).add(ModBlocks.HFIL_CINDER_SAND.get());

        // Sangre congelada: es hielo (#ice: lo miran, p. ej., las heladas y los mobs que patinan).
        // No admite capas de nieve encima, igual que el hielo vanilla.
        tag(BlockTags.ICE).add(ModBlocks.HFIL_BLOOD_ICE.get());
        tag(BlockTags.SNOW_LAYER_CANNOT_SURVIVE_ON).add(ModBlocks.HFIL_BLOOD_ICE.get());

        tag(ModTags.Blocks.DRAGON_BALLS_BLOCK).add(
                ModBlocks.DRAGON_BALL_1.get(),
                ModBlocks.DRAGON_BALL_2.get(),
                ModBlocks.DRAGON_BALL_3.get(),
                ModBlocks.DRAGON_BALL_4.get(),
                ModBlocks.DRAGON_BALL_5.get(),
                ModBlocks.DRAGON_BALL_6.get(),
                ModBlocks.DRAGON_BALL_7.get(),
                ModBlocks.NAMEK_DRAGON_BALL_1.get(),
                ModBlocks.NAMEK_DRAGON_BALL_2.get(),
                ModBlocks.NAMEK_DRAGON_BALL_3.get(),
                ModBlocks.NAMEK_DRAGON_BALL_4.get(),
                ModBlocks.NAMEK_DRAGON_BALL_5.get(),
                ModBlocks.NAMEK_DRAGON_BALL_6.get(),
                ModBlocks.NAMEK_DRAGON_BALL_7.get(),
                ModBlocks.ALL_DRAGON_BALLS.get(),
                ModBlocks.NAMEK_ALL_DRAGON_BALLS.get()
        );
    }
}
