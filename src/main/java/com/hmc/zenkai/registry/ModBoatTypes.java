package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.common.asm.enumextension.EnumProxy;

import java.util.function.Supplier;

/**
 * Barcas de las dos maderas del mod. Son tipos nuevos del enum de vainilla ({@code META-INF/enumextensions.json} los crea a
 * partir de estos campos), así que entidad, modelo, textura y barca con cofre salen solos.
 */
public final class ModBoatTypes {
    private ModBoatTypes() {}

    public static final EnumProxy<Boat.Type> AJISA = new EnumProxy<>(Boat.Type.class,
            (Supplier<Block>) () -> ModBlocks.AJISA_PLANKS.get(), Zenkai.MOD_ID + ":ajisa",
            (Supplier<Item>) () -> ModItems.AJISA_BOAT.get(), (Supplier<Item>) () -> ModItems.AJISA_CHEST_BOAT.get(),
            (Supplier<Item>) () -> Items.STICK, false);

    public static final EnumProxy<Boat.Type> MIRE = new EnumProxy<>(Boat.Type.class,
            (Supplier<Block>) () -> ModBlocks.MIRE_PLANKS.get(), Zenkai.MOD_ID + ":mire",
            (Supplier<Item>) () -> ModItems.MIRE_BOAT.get(), (Supplier<Item>) () -> ModItems.MIRE_CHEST_BOAT.get(),
            (Supplier<Item>) () -> Items.STICK, false);
}
