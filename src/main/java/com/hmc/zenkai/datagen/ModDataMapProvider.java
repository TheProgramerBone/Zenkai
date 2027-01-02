package com.hmc.zenkai.datagen;

import net.minecraft.core.registries.BuiltInRegistries;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModDataMaps;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.data.DataMapProvider;
import net.neoforged.neoforge.registries.datamaps.builtin.NeoForgeDataMaps;
import net.neoforged.neoforge.registries.datamaps.builtin.Strippable;
import org.jetbrains.annotations.NotNull;

import java.util.concurrent.CompletableFuture;

public class ModDataMapProvider extends DataMapProvider {
    protected ModDataMapProvider(PackOutput packOutput, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(packOutput, lookupProvider);
    }

    @Override
    protected void gather(HolderLookup.@NotNull Provider provider) {

        // ── Desbastado con hacha ─────────────────────────────────────────────
        builder(NeoForgeDataMaps.STRIPPABLES)
                .add(ModBlocks.AJISA_LOG.getKey(),  new Strippable(ModBlocks.STRIPPED_AJISA_LOG.get()), false)
                .add(ModBlocks.AJISA_WOOD.getKey(), new Strippable(ModBlocks.STRIPPED_AJISA_WOOD.get()), false)
                .add(ModBlocks.MIRE_LOG.getKey(),  new Strippable(ModBlocks.STRIPPED_MIRE_LOG.get()), false)
                .add(ModBlocks.MIRE_WOOD.getKey(), new Strippable(ModBlocks.STRIPPED_MIRE_WOOD.get()), false);

        // ── Combustibles de horno ────────────────────────────────────────────
        // El aceite de pez cuece 16 objetos, el doble que un carbón.
        builder(NeoForgeDataMaps.FURNACE_FUELS)
                .add(ModItems.NAMEK_FISH_LIVER, new net.neoforged.neoforge.registries.datamaps.builtin.FurnaceFuel(3200), false)
                .add(BuiltInRegistries.ITEM.getKey(ModBlocks.AJISA_ROOT.get().asItem()),
                        new net.neoforged.neoforge.registries.datamaps.builtin.FurnaceFuel(100), false);

        // ── Compostables: la flora de Namek, con las probabilidades de su equivalente de vainilla.
        var compost = builder(NeoForgeDataMaps.COMPOSTABLES);
        for (ItemLike low : new ItemLike[]{ModBlocks.NAMEK_DEW_TUFT.get(), ModItems.NAMEK_BERRY.get(),
                ModBlocks.MIRE_SAPLING.get(), ModBlocks.MIRE_LEAVES.get(), ModBlocks.NAMEK_ALGAE.get(), ModBlocks.MIRE_ROOTS.get()}) {
            compost.add(BuiltInRegistries.ITEM.getKey(low.asItem()), new net.neoforged.neoforge.registries.datamaps.builtin.Compostable(0.3f), false);
        }
        for (ItemLike mid : new ItemLike[]{ModBlocks.NAMEK_CYAN_STALK.get(), ModBlocks.NAMEK_BLUE_RUSH.get(),
                ModBlocks.NAMEK_MOSS_VINES.get(), ModBlocks.NAMEK_ROCK_LICHEN.get()}) {
            compost.add(BuiltInRegistries.ITEM.getKey(mid.asItem()), new net.neoforged.neoforge.registries.datamaps.builtin.Compostable(0.5f), false);
        }
        for (ItemLike high : new ItemLike[]{ModBlocks.NAMEK_SPIRAL_FERN.get(), ModBlocks.NAMEK_STAR_FLOWER.get(),
                ModBlocks.NAMEK_BELLFLOWER.get(), ModBlocks.NAMEK_LAMP_MUSHROOM.get(), ModBlocks.AJISA_POD.get()}) {
            compost.add(BuiltInRegistries.ITEM.getKey(high.asItem()), new net.neoforged.neoforge.registries.datamaps.builtin.Compostable(0.65f), false);
        }

        // ── Créditos de modelos y texturas ───────────────────────────────────
        credit(ModItems.ARCOSIAN_RACE_HELMET.get(), "Kirbro", "All Arcosian Model and Texture");
        credit(ModItems.ARCOSIAN_RACE_CHESTPLATE.get(), "Kirbro", "All Arcosian Model and Texture");
        credit(ModItems.ARCOSIAN_RACE_LEGGINGS.get(), "Kirbro", "All Arcosian Model and Texture");
        credit(ModItems.ARCOSIAN_RACE_BOOTS.get(), "Kirbro", "All Arcosian Model and Texture");
        credit(ModItems.FREEZER_SPAWN_EGG.get(), "Kirbro", "All Arcosian Model and Texture");
        credit(ModBlocks.DRAGON_BALL_1.get(), "Kirbro", "Texture");
        credit(ModBlocks.DRAGON_BALL_2.get(), "Kirbro", "Texture");
        credit(ModBlocks.DRAGON_BALL_3.get(), "Kirbro", "Texture");
        credit(ModBlocks.DRAGON_BALL_4.get(), "Kirbro", "Texture");
        credit(ModBlocks.DRAGON_BALL_5.get(), "Kirbro", "Texture");
        credit(ModBlocks.DRAGON_BALL_6.get(), "Kirbro", "Texture");
        credit(ModBlocks.DRAGON_BALL_7.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_1.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_2.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_3.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_4.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_5.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_6.get(), "Kirbro", "Texture");
        credit(ModBlocks.NAMEK_DRAGON_BALL_7.get(), "Kirbro", "Texture");
        credit(ModItems.SHENLONG_SPAWN_EGG, "Kirbro", "Entity Model");
        credit(ModItems.ISAAC_SPAWN_EGG, "Kirbro", "Entity Model");
        // Skins/texturas de entidad de gnocchisskins (2026-10-02, petición del usuario: el
        // Saibaman aparecía como suyo por defecto; los ogros son skins de gnocchisskins).
        credit(ModItems.SAIBAMAN_SPAWN_EGG, "gnocchisskins", "Entity Texture");
        credit(ModItems.RED_OGRE_SPAWN_EGG, "gnocchisskins", "Entity Texture");
        credit(ModItems.BLUE_OGRE_SPAWN_EGG, "gnocchisskins", "Entity Texture");
        credit(ModBlocks.NAMEKIAN_GRASS_BLOCK,"IxWolxz","Texture");
        credit(ModItems.SCOUTER,"IxWolxz","Texture");
    }

    /** Registra el crédito de un item o del BlockItem de un bloque. */
    private void credit(ItemLike itemLike, String author, String detail) {
        Item item = itemLike.asItem();
        builder(ModDataMaps.MODEL_CREDITS)
                .add(BuiltInRegistries.ITEM.getKey(item), new ModDataMaps.ModelCredit(author, detail), false);
    }
}