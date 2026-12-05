package com.hmc.zenkai.registry;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Escaleras y losas de bloques vanilla que Mojang no tiene: lana, terracota (la natural y las 16
 * teñidas) y concreto, 49 bases en total (pedido del usuario, 2026-12-04).
 *
 * Ids en el namespace de Zenkai con el nombre vanilla de la base ({@code zenkai:white_wool_stairs}).
 * Propiedades copiadas por completo del bloque vanilla (dureza, sonido, color de mapa, lava), así
 * que se rompen y suenan igual; la lana además arde como la lana (ver {@link #wool()} y
 * {@code Zenkai.commonSetup}). Los modelos apuntan a las texturas de Mojang: un resource pack que
 * cambie la lana cambia también sus escaleras.
 *
 * NO salen en la pestaña de Zenkai sino en «Bloques de colores» de vanilla, detrás del grupo de su
 * material (16 escaleras y luego 16 losas, para no partir las filas de colores de Mojang):
 * {@link #addToVanillaTab}. {@code ModCreativeModeTabs} las salta con {@link #items()}.
 *
 * Se registran en los mismos DeferredRegister que el resto ({@code ModBlocks.MOD_BLOCKS},
 * {@code ModItems.ITEMS}); {@link #init()} existe solo para forzar la carga de la clase antes de
 * que se disparen los eventos de registro.
 */
public final class VanillaColoredVariants {
    private VanillaColoredVariants() {}

    public enum Material { WOOL, TERRACOTTA, CONCRETE }

    /** Una base vanilla y sus dos piezas. {@code base}: id vanilla (p. ej. {@code white_wool}). */
    public record Variant(String base, Material material,
                          DeferredBlock<StairBlock> stairs, DeferredBlock<SlabBlock> slab) {
        public Block baseBlock() {
            return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(base));
        }
        public boolean wool() { return material == Material.WOOL; }
    }

    /** Orden de colores de las pestañas creativas de vanilla (no el de {@code DyeColor}). */
    public static final List<String> COLORS = List.of(
            "white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow",
            "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink");

    public static final List<Variant> ALL = new ArrayList<>();

    static {
        for (String c : COLORS) register(c + "_wool", Material.WOOL);
        register("terracotta", Material.TERRACOTTA);
        for (String c : COLORS) register(c + "_terracotta", Material.TERRACOTTA);
        for (String c : COLORS) register(c + "_concrete", Material.CONCRETE);
    }

    /** Fuerza la carga de la clase (y con ella el bloque {@code static}) desde ModBlocks.register. */
    public static void init() {}

    private static void register(String base, Material material) {
        ResourceLocation baseId = ResourceLocation.withDefaultNamespace(base);
        DeferredBlock<StairBlock> stairs = ModBlocks.MOD_BLOCKS.register(base + "_stairs", () -> {
            Block b = BuiltInRegistries.BLOCK.get(baseId);
            return new StairBlock(b.defaultBlockState(), BlockBehaviour.Properties.ofFullCopy(b));
        });
        DeferredBlock<SlabBlock> slab = ModBlocks.MOD_BLOCKS.register(base + "_slab",
                () -> new SlabBlock(BlockBehaviour.Properties.ofFullCopy(BuiltInRegistries.BLOCK.get(baseId))));
        ModItems.ITEMS.register(base + "_stairs", () -> new BlockItem(stairs.get(), new Item.Properties()));
        ModItems.ITEMS.register(base + "_slab", () -> new BlockItem(slab.get(), new Item.Properties()));
        ALL.add(new Variant(base, material, stairs, slab));
    }

    /** Los ítems de cada pieza, para que la pestaña de Zenkai no los repita. */
    public static Set<Item> items() {
        Set<Item> out = new HashSet<>();
        for (Variant v : ALL) {
            out.add(v.stairs().get().asItem());
            out.add(v.slab().get().asItem());
        }
        return out;
    }

    /** Las de lana, para darles la inflamabilidad de la lana vanilla. */
    public static List<Variant> wool() {
        return ALL.stream().filter(Variant::wool).toList();
    }

    /**
     * Pestaña «Bloques de colores»: detrás del último bloque de cada grupo vanilla (lana rosa,
     * terracota rosa, concreto rosa) van primero sus 16 (o 17) escaleras y luego sus losas.
     * Escuchado en el bus del mod desde el constructor de {@code Zenkai}.
     */
    public static void addToVanillaTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() != CreativeModeTabs.COLORED_BLOCKS) return;
        for (Material m : Material.values()) {
            List<Variant> group = ALL.stream().filter(v -> v.material() == m).toList();
            ItemStack anchor = new ItemStack(group.get(group.size() - 1).baseBlock());
            for (Variant v : group) anchor = insert(event, anchor, v.stairs().get());
            for (Variant v : group) anchor = insert(event, anchor, v.slab().get());
        }
    }

    private static ItemStack insert(BuildCreativeModeTabContentsEvent event, ItemStack after, Block block) {
        ItemStack stack = new ItemStack(block);
        event.insertAfter(after, stack, CreativeModeTab.TabVisibility.PARENT_AND_SEARCH_TABS);
        return stack;
    }
}
