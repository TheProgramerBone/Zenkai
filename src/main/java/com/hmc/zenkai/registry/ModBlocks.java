package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.block.*;
import com.hmc.zenkai.content.blockentity.AllDragonBalls.AllDragonBallsBlock;
import com.hmc.zenkai.content.blockentity.DragonBalls.DragonBalls;
import com.hmc.zenkai.content.blockentity.DragonBalls.NamekDragonBalls;
import com.hmc.zenkai.content.blockentity.NamekianGrassBlock;
import com.hmc.zenkai.content.item.UpgradeBenchBlockItem;
import net.minecraft.util.ColorRGBA;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

public class ModBlocks {
    public static final DeferredRegister.Blocks MOD_BLOCKS =
            DeferredRegister.createBlocks(Zenkai.MOD_ID);

    private static <T extends Block> DeferredBlock<T> registerBlock(String name, Supplier<T> block) {
        DeferredBlock<T> toReturn = MOD_BLOCKS.register(name,block);
        registerBlockItem(name,toReturn);
        return toReturn;
    }

    private static <T extends Block> void registerBlockItem(String name, DeferredBlock<T> block) {
        ModItems.ITEMS.register(name,()->new BlockItem(block.get(),new Item.Properties()));
    }

    /** Cofre que se rellena solo: ni se rompe ni suelta nada. */
    public static final DeferredBlock<com.hmc.zenkai.content.blockentity.RefillChestBlock> REFILL_CHEST = registerBlock("refill_chest",
            () -> new com.hmc.zenkai.content.blockentity.RefillChestBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0f, 3600000.0f)
                    .noLootTable()
                    .sound(SoundType.WOOD)
                    .mapColor(MapColor.QUARTZ)),
            b -> new com.hmc.zenkai.content.item.ServerToolItem(b.get(), new Item.Properties()));

    public static final DeferredBlock<Block> DRAGON_BALL_STONE = registerBlock("dragon_ball_stone",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .noOcclusion()
                    .strength(0f,100f)
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)));

    public static final DeferredBlock<Block> DRAGON_BALL_1 = registerBlock("dragon_ball_1",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .noOcclusion()
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> DRAGON_BALL_2 = registerBlock("dragon_ball_2",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> DRAGON_BALL_3 = registerBlock("dragon_ball_3",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> DRAGON_BALL_4 = registerBlock("dragon_ball_4",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> DRAGON_BALL_5 = registerBlock("dragon_ball_5",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> DRAGON_BALL_6 = registerBlock("dragon_ball_6",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> DRAGON_BALL_7 = registerBlock("dragon_ball_7",
            ()-> new DragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> ALL_DRAGON_BALLS = MOD_BLOCKS.register("all_dragon_balls",
            () -> new AllDragonBallsBlock(BlockBehaviour.Properties.of()
                    .noOcclusion()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    /** Las 7 esferas de Namek fundidas. Invoca a Shenlong con los deseos de namek_dragon_wishes hasta que Porunga tenga modelo. */
    public static final DeferredBlock<Block> NAMEK_ALL_DRAGON_BALLS = MOD_BLOCKS.register("namek_all_dragon_balls",
            () -> new com.hmc.zenkai.content.blockentity.AllDragonBalls.NamekAllDragonBallsBlock(BlockBehaviour.Properties.of()
                    .noOcclusion()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_STONE = registerBlock("namek_dragon_ball_stone",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .noOcclusion()
                    .strength(0f,100f)
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_1 = registerBlock("namek_dragon_ball_1",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_2 = registerBlock("namek_dragon_ball_2",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_3 = registerBlock("namek_dragon_ball_3",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_4 = registerBlock("namek_dragon_ball_4",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_5 = registerBlock("namek_dragon_ball_5",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_6 = registerBlock("namek_dragon_ball_6",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    public static final DeferredBlock<Block> NAMEK_DRAGON_BALL_7 = registerBlock("namek_dragon_ball_7",
            ()-> new NamekDragonBalls(BlockBehaviour.Properties.of()
                    .lightLevel(state -> 15)
                    .strength(0f,100f)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_ORANGE)));

    // Katchin
    // Resistencia 1200 (obsidiana) por si algo se salta el tag de inmunidad al ki, y
    // requiresCorrectToolForDrops porque el permiso lo da el TIER DEL PICO: ver
    // ModBlockTagProvider, donde entran en NEEDS_DIAMOND_TOOL.
    // Durezas calcadas a la escoria antigua (30) y al bloque de netherita (50): es el
    // referente correcto para "lo más duro que hay", y ya está balanceado por vainilla.

    public static final DeferredBlock<Block> KATCHIN_ORE = registerBlock("katchin_ore",
            ()-> new DropExperienceBlock(UniformInt.of(3,7),
                    BlockBehaviour.Properties.of()
                            .strength(30f, 1200f)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.NETHERITE_BLOCK)
                            .mapColor(MapColor.STONE)));

    public static final DeferredBlock<Block> DEEPSLATE_KATCHIN_ORE = registerBlock("deepslate_katchin_ore",
            ()-> new DropExperienceBlock(UniformInt.of(3,7),
                    BlockBehaviour.Properties.of()
                            .strength(35f, 1200f)
                            .requiresCorrectToolForDrops()
                            .sound(SoundType.NETHERITE_BLOCK)
                            .mapColor(MapColor.DEEPSLATE)));

    public static final DeferredBlock<Block> KATCHIN_BLOCK = registerBlock("katchin_block",
            ()-> new Block(katchinProps().strength(50f, 3600000f)));

    /**
     * Bloque de katchin infundido, uno por nivel (rework del 2026-11-23): 4 lingotes del mismo nivel en 2×2 ↔ 4 lingotes,
     * como el normal. Al ser bloques propios la infusión ya no se pierde al colocarlos (antes la receta se rechazaba).
     * Textura animada: vetas que pulsan en el color del fluido del nivel (tools/gen_infused_katchin_textures.py).
     */
    public static final java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredBlock<Block>> INFUSED_KATCHIN_BLOCKS =
            infusedKatchinBlocks();

    private static java.util.Map<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredBlock<Block>> infusedKatchinBlocks() {
        var map = new java.util.EnumMap<com.hmc.zenkai.feature.kichamber.KiEnergyType, DeferredBlock<Block>>(
                com.hmc.zenkai.feature.kichamber.KiEnergyType.class);
        for (var t : com.hmc.zenkai.feature.kichamber.KiEnergyType.values()) {
            // Luz propia por nivel (pedido del usuario 2026-11-23, al pasar a un solo sprite: la caja translúcida que brillaba
            // se quitó): 7 Normal, 9 Súper, 11 Divino, 13 Legendario. Más tenue que una antorcha (14) salvo el Legendario.
            int light = 7 + 2 * t.ordinal();
            map.put(t, registerBlock(t.fluidName() + "_katchin_block",
                    () -> new Block(katchinProps().strength(50f, 3600000f).lightLevel(s -> light))));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

    public static final DeferredBlock<Block> CUT_KATCHIN =registerBlock("cut_katchin",
            ()-> new Block(katchinProps()));
    public static final DeferredBlock<Block> CUT_KATCHIN_STAIRS = registerBlock("cut_katchin_stairs",
            ()-> new StairBlock(CUT_KATCHIN.get().defaultBlockState(), katchinProps()));
    public static final DeferredBlock<Block> CUT_KATCHIN_SLAB = registerBlock("cut_katchin_slab",
            ()-> new SlabBlock(katchinProps()));
    public static final DeferredBlock<Block> CUT_KATCHIN_WALL = registerBlock("cut_katchin_wall",
            ()-> new WallBlock(katchinProps()));
    public static final DeferredBlock<Block> KATCHIN_PILLAR = registerBlock("katchin_pillar",
            ()-> new RotatedPillarBlock(katchinProps()));

    /** Una variante de concreto estructural con sus tres piezas de construcción. */
    public record ConcreteFamily(String name,
                                 DeferredBlock<Block> block,
                                 DeferredBlock<StairBlock> stairs,
                                 DeferredBlock<SlabBlock> slab,
                                 DeferredBlock<WallBlock> wall) {}

    /** El conjunto de variantes, en orden de registro. El datagen itera sobre esto en vez de
     *  listar 68 constantes a mano: añadir un color nuevo solo toca este archivo. */
    public static final List<ConcreteFamily> STRUCTURAL_CONCRETE_FAMILIES = new ArrayList<>();

    private static BlockBehaviour.Properties concreteProps(MapColor color) {
        return BlockBehaviour.Properties.of()
                .strength(3f, 100f)
                .requiresCorrectToolForDrops()
                .sound(SoundType.STONE)
                .mapColor(color);
    }

    /** Registra base + escaleras + losa + muro y devuelve la base (para la constante pública). */
    private static DeferredBlock<Block> structuralConcrete(String color, MapColor mapColor) {
        String base = "structural_concrete_" + color;
        DeferredBlock<Block> block = registerBlock(base,
                () -> new Block(concreteProps(mapColor)));
        DeferredBlock<StairBlock> stairs = registerBlock(base + "_stairs",
                () -> new StairBlock(block.get().defaultBlockState(), concreteProps(mapColor)));
        DeferredBlock<SlabBlock> slab = registerBlock(base + "_slab",
                () -> new SlabBlock(concreteProps(mapColor)));
        DeferredBlock<WallBlock> wall = registerBlock(base + "_wall",
                () -> new WallBlock(concreteProps(mapColor)));
        STRUCTURAL_CONCRETE_FAMILIES.add(new ConcreteFamily(base, block, stairs, slab, wall));
        return block;
    }

    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_BLACK      = structuralConcrete("black", MapColor.COLOR_BLACK);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_BLUE       = structuralConcrete("blue", MapColor.COLOR_BLUE);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_BROWN      = structuralConcrete("brown", MapColor.COLOR_BROWN);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_CYAN       = structuralConcrete("cyan", MapColor.COLOR_CYAN);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_DARK_GREEN = structuralConcrete("dark_green", MapColor.TERRACOTTA_GREEN);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_DARK_RED   = structuralConcrete("dark_red", MapColor.NETHER);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_GRAY       = structuralConcrete("gray", MapColor.COLOR_GRAY);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_GREEN      = structuralConcrete("green", MapColor.COLOR_GREEN);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_LIGHT_BLUE = structuralConcrete("light_blue", MapColor.COLOR_LIGHT_BLUE);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_LIGHT_GRAY = structuralConcrete("light_gray", MapColor.COLOR_LIGHT_GRAY);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_MAGENTA    = structuralConcrete("magenta", MapColor.COLOR_MAGENTA);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_ORANGE     = structuralConcrete("orange", MapColor.COLOR_ORANGE);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_PINK       = structuralConcrete("pink", MapColor.COLOR_PINK);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_PURPLE     = structuralConcrete("purple", MapColor.COLOR_PURPLE);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_RED        = structuralConcrete("red", MapColor.COLOR_RED);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_WHITE      = structuralConcrete("white", MapColor.TERRACOTTA_WHITE);
    public static final DeferredBlock<Block> STRUCTURAL_CONCRETE_YELLOW     = structuralConcrete("yellow", MapColor.COLOR_YELLOW);

    public static final DeferredBlock<Block> ROCKY_BLOCK = registerBlock("rocky_block",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.SAND)));

    /** Nido de Saibaman: hace brotar Saibamen (ver SaibamanNestBlockEntity). */
    public static final DeferredBlock<Block> SAIBAMAN_NEST = registerBlock("saibaman_nest",
            () -> new com.hmc.zenkai.content.block.SaibamanNestBlock(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.ROOTED_DIRT)
                    .mapColor(MapColor.SAND)));

    // ══ HFIL ═══════════════════════════════════════════════════════════════════════════════
    // El ORDEN de esta sección es el del menú creativo (ModCreativeModeTabs sigue el orden de
    // registro): cada roca va seguida de sus variantes de construcción y de sus menas, luego los
    // bloques del paisaje y al final el Janemba Rift con sus familias (reordenado 2026-10-06 a
    // petición del usuario; antes las menas y las variantes salían sueltas entre otros bloques).

    /** Variantes de construcción (base + escaleras + losa + muro), con el mismo record que el
     *  concreto estructural para que el datagen las recorra igual (ver {@link #buildingFamilies()}).
     *  Propiedades copiadas del bloque natural. Las listas tienen que declararse ANTES que los
     *  bloques que las llenan: los inicializadores estáticos corren en orden. */
    public static final List<ConcreteFamily> HFIL_STONE_FAMILIES = new ArrayList<>();
    /** Piedra y adoquín de Namek: el bloque base se registra aparte y aquí van sus piezas. */
    public static final List<ConcreteFamily> NAMEK_STONE_FAMILIES = new ArrayList<>();
    public static final List<ConcreteFamily> NAMEK_NACRE_FAMILIES = new ArrayList<>();
    /** Las del Janemba Rift (pedido del usuario, 2026-10-05). */
    public static final List<ConcreteFamily> JANEMBA_FAMILIES = new ArrayList<>();

    /** Familias de construcción (base + escaleras + losa + muro) que el datagen recorre entero:
     *  concreto estructural y variantes del HFIL. Añadir una familia nueva no toca el datagen. */
    public static List<ConcreteFamily> buildingFamilies() {
        List<ConcreteFamily> all = new ArrayList<>(STRUCTURAL_CONCRETE_FAMILIES);
        all.addAll(JANEMBA_FAMILIES);
        all.addAll(HFIL_STONE_FAMILIES);
        all.addAll(NAMEK_STONE_FAMILIES);
        all.addAll(NAMEK_NACRE_FAMILIES);
        return all;
    }

    /** {@code piece}: prefijo de escaleras/losa/muro. Para los ladrillos va en singular, como en
     *  vanilla (stone_brick_stairs, no stone_bricks_stairs). */
    private static DeferredBlock<Block> family(List<ConcreteFamily> into, String name, String piece,
                                               Supplier<BlockBehaviour.Properties> props) {
        DeferredBlock<Block> block = registerBlock(name, () -> new Block(props.get()));
        pieces(into, block, name, piece, props);
        return block;
    }

    /** Escaleras, losa y muro de un bloque ya registrado, apuntados en su lista de familias. */
    private static void pieces(List<ConcreteFamily> into, DeferredBlock<Block> block, String name, String piece,
                               Supplier<BlockBehaviour.Properties> props) {
        DeferredBlock<StairBlock> stairs = registerBlock(piece + "_stairs",
                () -> new StairBlock(block.get().defaultBlockState(), props.get()));
        DeferredBlock<SlabBlock> slab = registerBlock(piece + "_slab", () -> new SlabBlock(props.get()));
        DeferredBlock<WallBlock> wall = registerBlock(piece + "_wall", () -> new WallBlock(props.get()));
        into.add(new ConcreteFamily(name, block, stairs, slab, wall));
    }

    private static DeferredBlock<Block> janembaFamily(String name, String piece, Supplier<BlockBehaviour.Properties> props) {
        return family(JANEMBA_FAMILIES, name, piece, props);
    }

    /** Menas propias del HFIL de una roca (ver HfilOres). Propiedades copiadas de la mena vanilla;
     *  id y color de mapa, de la piedra. Cada roca registra las suyas justo detrás de sus variantes
     *  para que salgan juntas en el creativo; {@link #HFIL_ORES} las reúne al final. */
    private static java.util.Map<HfilOres.Type, DeferredBlock<Block>> registerHfilOres(HfilOres.Stone stone) {
        var byType = new java.util.EnumMap<HfilOres.Type, DeferredBlock<Block>>(HfilOres.Type.class);
        for (HfilOres.Type type : HfilOres.Type.values()) {
            byType.put(type, registerBlock(HfilOres.id(stone, type), () -> {
                BlockBehaviour.Properties p = BlockBehaviour.Properties.ofFullCopy(type.vanilla.get())
                        .mapColor(stone.mapColor);
                // La redstone conserva su clase (se ilumina al tocarla); el resto suelta
                // experiencia como su mena vanilla.
                return type == HfilOres.Type.REDSTONE ? new RedStoneOreBlock(p) : new DropExperienceBlock(type.xp, p);
            }));
        }
        return java.util.Collections.unmodifiableMap(byType);
    }

    // ── Piedra calcinada ──────────────────────────────────────────────────────
    // Rediseño HFIL (Guía: mundo/worldgen.md, fase 1). Roca base
    // CÁLIDA: sustituye a minecraft:stone como default_block del Otherworld
    // (otherworld_noise.json) — arregla de paso la "mancha de piedra" (pendiente #2):
    // si algo se escapa del gate above_preliminary_surface, lo que se ve ya no es piedra gris
    // vainilla fuera de lugar, es roca calcinada propia del bioma.
    public static final DeferredBlock<Block> HFIL_SCORCHED_STONE = registerBlock("hfil_scorched_stone",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.NETHERRACK)
                    .mapColor(MapColor.NETHER)));

    // Variantes de las rocas naturales (pedido del usuario, 2026-10-06), mismo esquema que el Rift.
    // Texturas: tools/gen_hfil_building.py. Recetas en ModRecipeProvider (riftChain + las de la
    // arenisca, como la vanilla).
    public static final DeferredBlock<Block> POLISHED_HFIL_SCORCHED_STONE = family(HFIL_STONE_FAMILIES,
            "polished_hfil_scorched_stone", "polished_hfil_scorched_stone",
            () -> BlockBehaviour.Properties.ofFullCopy(HFIL_SCORCHED_STONE.get()));
    public static final DeferredBlock<Block> HFIL_SCORCHED_STONE_BRICKS = family(HFIL_STONE_FAMILIES,
            "hfil_scorched_stone_bricks", "hfil_scorched_stone_brick",
            () -> BlockBehaviour.Properties.ofFullCopy(HFIL_SCORCHED_STONE.get()));
    private static final java.util.Map<HfilOres.Type, DeferredBlock<Block>> SCORCHED_ORES =
            registerHfilOres(HfilOres.Stone.SCORCHED);

    // ── Piedra pálida ─────────────────────────────────────────────────────────
    // Roca BLANCA-azulada del suelo de hfil_needle_wastes (2026-10-02, decisión del usuario):
    // las referencias del infierno de DBZ pintan los pinchos sobre suelo blanco/"nevado", no
    // sobre el ocre de antes. Roca y no nieve a propósito: no se derrite junto a lava ni
    // antorchas y no suelta bolas de nieve. Textura: tools/gen_hfil_pale_stone.py.
    public static final DeferredBlock<Block> HFIL_PALE_STONE = registerBlock("hfil_pale_stone",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(1.5f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.CALCITE)
                    .mapColor(MapColor.SNOW)));
    public static final DeferredBlock<Block> POLISHED_HFIL_PALE_STONE = family(HFIL_STONE_FAMILIES,
            "polished_hfil_pale_stone", "polished_hfil_pale_stone",
            () -> BlockBehaviour.Properties.ofFullCopy(HFIL_PALE_STONE.get()));
    public static final DeferredBlock<Block> HFIL_PALE_STONE_BRICKS = family(HFIL_STONE_FAMILIES,
            "hfil_pale_stone_bricks", "hfil_pale_stone_brick",
            () -> BlockBehaviour.Properties.ofFullCopy(HFIL_PALE_STONE.get()));
    private static final java.util.Map<HfilOres.Type, DeferredBlock<Block>> PALE_ORES =
            registerHfilOres(HfilOres.Stone.PALE);

    // ── Ceniza ────────────────────────────────────────────────────────────────
    // Rediseño HFIL, Fase 4 (Guía: mundo/worldgen.md) —
    // hfil_dunes -> hfil_cinder_dunes: reemplaza red_sand/red_sandstone vainilla por ceniza
    // propia. HFIL_CINDER_SAND cae como arena de verdad (ColoredFallingBlock, mismo patrón que
    // NAMEKIAN_SAND) — es la capa de superficie. HFIL_CINDER_SANDSTONE es la capa compactada
    // debajo (mismo rol que red_sandstone en la surface_rule), sólida, sin gravedad.
    public static final DeferredBlock<Block> HFIL_CINDER_SAND = registerBlock("hfil_cinder_sand",
            ()-> new ColoredFallingBlock(new ColorRGBA(9013641), BlockBehaviour.Properties.of()
                    .strength(0.5f)
                    .sound(SoundType.SAND)
                    .mapColor(MapColor.COLOR_GRAY)));

    public static final DeferredBlock<Block> HFIL_CINDER_SANDSTONE = registerBlock("hfil_cinder_sandstone",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(0.8f)
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.COLOR_GRAY)));
    // La arenisca sigue a la vanilla: lisa y cortada en vez de pulida y ladrillos.
    public static final DeferredBlock<Block> SMOOTH_HFIL_CINDER_SANDSTONE = family(HFIL_STONE_FAMILIES,
            "smooth_hfil_cinder_sandstone", "smooth_hfil_cinder_sandstone",
            () -> BlockBehaviour.Properties.ofFullCopy(HFIL_CINDER_SANDSTONE.get()));
    /** Cara de arriba = la de la arenisca, como cut_sandstone (columna en ModBlockStateProvider). */
    public static final DeferredBlock<Block> CUT_HFIL_CINDER_SANDSTONE = family(HFIL_STONE_FAMILIES,
            "cut_hfil_cinder_sandstone", "cut_hfil_cinder_sandstone",
            () -> BlockBehaviour.Properties.ofFullCopy(HFIL_CINDER_SANDSTONE.get()));
    private static final java.util.Map<HfilOres.Type, DeferredBlock<Block>> CINDER_ORES =
            registerHfilOres(HfilOres.Stone.CINDER);

    /** Menas propias del HFIL: [piedra][mena] → bloque (24). Ver HfilOres. */
    public static final java.util.Map<HfilOres.Stone, java.util.Map<HfilOres.Type, DeferredBlock<Block>>> HFIL_ORES =
            java.util.Collections.unmodifiableMap(new java.util.EnumMap<>(java.util.Map.of(
                    HfilOres.Stone.SCORCHED, SCORCHED_ORES,
                    HfilOres.Stone.PALE, PALE_ORES,
                    HfilOres.Stone.CINDER, CINDER_ORES)));

    // ── Roca de pinchos ───────────────────────────────────────────────────────
    // Roca FRÍA (azul-grisácea/violeta), solo para las formaciones de pinchos
    // (HfilSpikeFeature) — el contraste frío/cálido contra HFIL_SCORCHED_STONE replica las
    // siluetas de pinchos de las 4 imágenes de referencia de la sesión de diseño.
    public static final DeferredBlock<Block> HFIL_SPIKE_ROCK = registerBlock("hfil_spike_rock",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3.5f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.BASALT)
                    .mapColor(MapColor.COLOR_BLACK)));

    // ── Paisaje: hielo de sangre, azufre y pozas ──────────────────────────────
    /** Sangre congelada del hfil_frozen_lake (propuesta D, 2026-10-02): el Blood Pond helado.
     *  Como el hielo compacto: resbala, NO se derrite (no es IceBlock: ni luz ni calor lo
     *  convierten en agua), solo se recoge con toque de seda. Textura: tools/gen_hfil_frozen.py. */
    public static final DeferredBlock<Block> HFIL_BLOOD_ICE = registerBlock("hfil_blood_ice",
            () -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_RED)
                    .instrument(NoteBlockInstrument.CHIME)
                    .friction(0.98f)
                    .strength(0.5f)
                    .sound(SoundType.GLASS)));

    /** Costra de azufre de los campos de Osorezan (propuesta E). Pisarla da náusea. Es el
     *  concepto (el azufre), no la obra: su amarillo es el color del concepto, como el agua azul
     *  de las pozas. Texturas: tools/gen_hfil_sulfur.py. */
    public static final DeferredBlock<Block> HFIL_SULFUR_CRUST = registerBlock("hfil_sulfur_crust",
            () -> new HfilSulfurBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_YELLOW)
                    .strength(0.8f)
                    .sound(SoundType.TUFF), false));

    /** Fumarola de azufre (propuesta E): humo continuo; encima, náusea y veneno leve. */
    public static final DeferredBlock<Block> HFIL_FUMAROLE = registerBlock("hfil_fumarole",
            () -> new HfilSulfurBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_YELLOW)
                    .strength(1.5f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.TUFF), true));

    // Pozas del HFIL inspiradas en los "infiernos" reales de Beppu (2026-10-02, ver
    // Guía: mundo/worldgen.md, propuesta A). Texturas: tools/gen_hfil_springs.py.
    /** Barro gris hirviendo (Oniishibozu Jigoku). Ver HfilBoilingMudBlock. */
    public static final DeferredBlock<Block> HFIL_BOILING_MUD = registerBlock("hfil_boiling_mud",
            () -> new HfilBoilingMudBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.MUD)
                    .mapColor(MapColor.COLOR_GRAY)));

    /** Géiser (Tatsumaki Jigoku). Ver HfilGeyserBlock. randomTicks: red de seguridad de su ciclo. */
    public static final DeferredBlock<Block> HFIL_GEYSER = registerBlock("hfil_geyser",
            () -> new HfilGeyserBlock(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .randomTicks()
                    .sound(SoundType.CALCITE)
                    .mapColor(MapColor.SNOW)));

    /** Agua hirviendo azul (Umi Jigoku). Sin item de bloque, como HEALING_WATER_BLOCK; tipado
     *  como su clase concreta por el mismo motivo (BaseFlowingFluid.Properties.block). */
    public static final DeferredBlock<HfilBoilingWaterBlock> HFIL_BOILING_WATER_BLOCK = MOD_BLOCKS.register("hfil_boiling_water",
            () -> new HfilBoilingWaterBlock(ModFluids.HFIL_BOILING_WATER.get(), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_BLUE)
                    .replaceable()
                    .noCollission()
                    .strength(100f)
                    .liquid()
                    .sound(SoundType.EMPTY)
                    .pushReaction(PushReaction.DESTROY)
                    .noLootTable()));

    // ── Janemba Rift ──────────────────────────────────────────────────────────
    // Janemba Rift (2026-10-04): la grieta de maldad que se libera de la máquina purificadora.
    // Texturas: tools/gen_hfil_janemba.py.
    // Paleta de la referencia de Fusion Reborn (Notas: referencias/imagenes/personajes/referencia_janemba.png): terreno
    // púrpura/rosa, suave y orgánico; NADA de estética Nether (sin lava, obsidiana ni piedra negra).
    // Cada material va seguido de su pulido y sus ladrillos. Cadena de recetas (ver
    // ModRecipeProvider.riftChain): natural → pulido → ladrillos, y el cantero salta pasos.
    /** Carne orgánica rosa/púrpura: la superficie del Janemba Rift (surface_rule de otherworld_noise.json). */
    public static final DeferredBlock<Block> HFIL_CORRUPTED_FLESH = registerBlock("hfil_corrupted_flesh",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(2f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.CORAL_BLOCK)
                    .mapColor(MapColor.COLOR_MAGENTA)));
    public static final DeferredBlock<Block> POLISHED_HFIL_CORRUPTED_FLESH = janembaFamily("polished_hfil_corrupted_flesh",
            "polished_hfil_corrupted_flesh", () -> BlockBehaviour.Properties.ofFullCopy(HFIL_CORRUPTED_FLESH.get()));
    public static final DeferredBlock<Block> HFIL_CORRUPTED_FLESH_BRICKS = janembaFamily("hfil_corrupted_flesh_bricks",
            "hfil_corrupted_flesh_brick", () -> BlockBehaviour.Properties.ofFullCopy(HFIL_CORRUPTED_FLESH.get()));

    /** Piedra violeta: el subsuelo del Janemba Rift y el material de sus columnas y curvas. */
    public static final DeferredBlock<Block> HFIL_VOID_STONE = registerBlock("hfil_void_stone",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(3.5f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_PURPLE)));
    public static final DeferredBlock<Block> POLISHED_HFIL_VOID_STONE = janembaFamily("polished_hfil_void_stone",
            "polished_hfil_void_stone", () -> BlockBehaviour.Properties.ofFullCopy(HFIL_VOID_STONE.get()));
    public static final DeferredBlock<Block> HFIL_VOID_STONE_BRICKS = janembaFamily("hfil_void_stone_bricks",
            "hfil_void_stone_brick", () -> BlockBehaviour.Properties.ofFullCopy(HFIL_VOID_STONE.get()));

    /** Masa azul: las grandes formas curvas azules de la referencia (lomos, olas, la torre). */
    public static final DeferredBlock<Block> HFIL_JANEMBA_BLUE_MASS = registerBlock("hfil_janemba_blue_mass",
            () -> new Block(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.CALCITE)
                    .mapColor(MapColor.COLOR_BLUE)));
    public static final DeferredBlock<Block> POLISHED_HFIL_JANEMBA_BLUE_MASS = janembaFamily("polished_hfil_janemba_blue_mass",
            "polished_hfil_janemba_blue_mass", () -> BlockBehaviour.Properties.ofFullCopy(HFIL_JANEMBA_BLUE_MASS.get()));
    public static final DeferredBlock<Block> HFIL_JANEMBA_BLUE_MASS_BRICKS = janembaFamily("hfil_janemba_blue_mass_bricks",
            "hfil_janemba_blue_mass_brick", () -> BlockBehaviour.Properties.ofFullCopy(HFIL_JANEMBA_BLUE_MASS.get()));

    /** Gelatina de las esferas flotantes: translúcida, sin marco, teñida por color (ver la clase).
     *  Luz baja para que las esferas "brillen" sin ser lámparas. Se rompe como el cristal. */
    public static final DeferredBlock<Block> HFIL_JANEMBA_BUBBLE = registerBlock("hfil_janemba_bubble",
            () -> new JanembaBubbleBlock(BlockBehaviour.Properties.of()
                    .strength(0.3f)
                    .noOcclusion()
                    .lightLevel(s -> 5)
                    .isValidSpawn(Blocks::never)
                    .isRedstoneConductor((s, l, p) -> false)
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)
                    .sound(SoundType.HONEY_BLOCK)
                    .mapColor(MapColor.COLOR_PINK)));
    // ══ fin HFIL ═══════════════════════════════════════════════════════════════════════════

    public static final DeferredBlock<Block> UPGRADE_BENCH = registerBlock("upgrade_bench",
            () -> new UpgradeBenchBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()),
            b -> new UpgradeBenchBlockItem(b.get(), new Item.Properties()));

    public static final DeferredBlock<Block> ENERGY_GENERATOR = registerBlock("energy_generator",
            () -> new EnergyGeneratorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    // La luz sale del blockstate: apagado no ilumina, encendido sí.
                    .lightLevel(s -> s.getValue(EnergyGeneratorBlock.LIT) ? 13 : 0)));

    // ── Transporte: cables, tuberías y tanques (0.7.0). Una sola clase, ver TransportBlock ──
    public static final DeferredBlock<Block> ENERGY_CABLE = registerBlock("energy_cable",
            () -> new com.hmc.zenkai.content.block.TransportBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(1.5f, 6f).requiresCorrectToolForDrops().noOcclusion(),
                    com.hmc.zenkai.content.block.TransportBlock.Kind.ENERGY, true));
    public static final DeferredBlock<Block> FLUID_PIPE = registerBlock("fluid_pipe",
            () -> new com.hmc.zenkai.content.block.TransportBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(1.5f, 6f).requiresCorrectToolForDrops().noOcclusion(),
                    com.hmc.zenkai.content.block.TransportBlock.Kind.FLUID, true));
    public static final DeferredBlock<Block> ITEM_PIPE = registerBlock("item_pipe",
            () -> new com.hmc.zenkai.content.block.TransportBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(1.5f, 6f).requiresCorrectToolForDrops().noOcclusion(),
                    com.hmc.zenkai.content.block.TransportBlock.Kind.ITEM, true));
    public static final DeferredBlock<Block> ENERGY_TANK = registerBlock("energy_tank",
            () -> new com.hmc.zenkai.content.block.TransportBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(3.5f, 6f).requiresCorrectToolForDrops(),
                    com.hmc.zenkai.content.block.TransportBlock.Kind.ENERGY, false),
            b -> new com.hmc.zenkai.content.item.TransportBlockItem(
                    (com.hmc.zenkai.content.block.TransportBlock) b.get(), new Item.Properties()));
    /** Energía infinita, solo creativo: sin receta ni botín. */
    public static final DeferredBlock<Block> CREATIVE_ENERGY_TANK = registerBlock("creative_energy_tank",
            () -> new com.hmc.zenkai.content.block.CreativeEnergyTankBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(3.5f, 6f).noLootTable()));
    public static final DeferredBlock<Block> FLUID_TANK = registerBlock("fluid_tank",
            () -> new com.hmc.zenkai.content.block.TransportBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL).sound(SoundType.METAL)
                    .strength(3.5f, 6f).requiresCorrectToolForDrops(),
                    com.hmc.zenkai.content.block.TransportBlock.Kind.FLUID, false),
            b -> new com.hmc.zenkai.content.item.TransportBlockItem(
                    (com.hmc.zenkai.content.block.TransportBlock) b.get(), new Item.Properties()));

    /** Cámara de contención de ki (0.7.0, Fase 2a): dos bloques de alto, modelo GeckoLib.
     *  noOcclusion por el cristal; la luz sale del blockstate ACTIVE (apagada no ilumina). */
    public static final DeferredBlock<Block> KI_CONTAINMENT_CHAMBER = registerBlock("ki_containment_chamber",
            () -> new com.hmc.zenkai.content.block.KiContainmentChamberBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.KiContainmentChamberBlock.ACTIVE) ? 10 : 0)),
            b -> new BlockItem(b.get(), new Item.Properties()));

    /** Tanque de recuperación (0.7.2): dos bloques de alto con puerta de cristal; cura body y stamina con FE y agua.
     *  Arte por modelos de bloque y blockstate multipart (tools/gen_recovery_tank_models.py). */
    public static final DeferredBlock<Block> RECOVERY_TANK = registerBlock("recovery_tank",
            () -> new com.hmc.zenkai.content.block.RecoveryTankBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)));

    /** Generador de barrera (0.7.2): cúpula que frena hostiles y proyectiles de ki de fuera; radio según su lente. Arte provisional. */
    public static final DeferredBlock<Block> BARRIER_GENERATOR = registerBlock("barrier_generator",
            () -> new com.hmc.zenkai.content.block.BarrierGeneratorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.BarrierGeneratorBlock.LIT) ? 10 : 0)));

    /** Torreta de ki (0.7.2): dispara a los hostiles cercanos con fluido de Ki; daño según su lente. Arte provisional. */
    public static final DeferredBlock<Block> KI_TURRET = registerBlock("ki_turret",
            () -> new com.hmc.zenkai.content.block.KiTurretBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()));

    /** Baliza de Transmisión Instantánea (0.7.2): destino propio en el Overworld, coste según su lente. Arte provisional. */
    public static final DeferredBlock<Block> TRANSMISSION_BEACON = registerBlock("transmission_beacon",
            () -> new com.hmc.zenkai.content.block.TransmissionBeaconBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.0f, 6f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .lightLevel(s -> 7)));

    /** Fabricadora de armaduras (0.7.0, Fase 5b): fabrica piezas y duplica plantillas. */
    public static final DeferredBlock<Block> ARMOR_FABRICATOR = registerBlock("armor_fabricator",
            () -> new com.hmc.zenkai.content.block.ArmorFabricatorBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.ArmorFabricatorBlock.LIT) ? 10 : 0)));

    /** Triturador (0.7.0, Fase 5d): menas, reciclaje de armaduras, polvos y sangre de materiales de mob. */
    public static final DeferredBlock<Block> CRUSHER = registerBlock("crusher",
            () -> new com.hmc.zenkai.content.block.CrusherBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.CrusherBlock.LIT) ? 10 : 0)));

    /** Estación de imbuido (0.7.0, 2026-11-23): pestañas Atributos e Infundir, separadas de la fabricadora. */
    public static final DeferredBlock<Block> IMBUING_STATION = registerBlock("imbuing_station",
            () -> new com.hmc.zenkai.content.block.ImbuingStationBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.ImbuingStationBlock.LIT) ? 10 : 0)));

    /** Infusora de Ki (0.7.0, Fase 5c): infunde lingotes de katchin con el fluido de Ki del tanque. */
    public static final DeferredBlock<Block> KI_CONDENSER = registerBlock("ki_condenser",
            () -> new com.hmc.zenkai.content.block.KiCondenserBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.KiCondenserBlock.LIT) ? 10 : 0)));

    public static final DeferredBlock<Block> KI_REFINER = registerBlock("ki_refiner",
            () -> new com.hmc.zenkai.content.block.KiRefinerBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.KiRefinerBlock.LIT) ? 10 : 0)));

    public static final DeferredBlock<Block> KI_INFUSER = registerBlock("ki_infuser",
            () -> new com.hmc.zenkai.content.block.KiInfuserBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.KiInfuserBlock.LIT) ? 10 : 0)));

    /** Motor de Ki (0.7.0): convierte FE y fluido de Ki en rotación de Create y al revés. Compat OPCIONAL:
     *  el bloque se registra siempre, pero sin Create es inerte y se oculta (ver KiMotorFactory). */
    public static final DeferredBlock<Block> KI_MOTOR = registerBlock("ki_motor",
            () -> com.hmc.zenkai.compat.create.KiMotorFactory.block(BlockBehaviour.Properties.of()
                    // La boca del eje va hundida: ocluyendo, sus caras y el eje se iluminaban con la luz de dentro (negro).
                    .noOcclusion()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)));

    /** Consola de la cámara de gravedad (0.7.0, Fase 3): va en el CENTRO del suelo de una sala
     *  esférica cerrada. Modelo de pedestal, no ocupa el bloque entero (noOcclusion). */
    public static final DeferredBlock<Block> GRAVITY_CHAMBER = registerBlock("gravity_chamber",
            () -> new com.hmc.zenkai.content.block.GravityChamberBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()
                    .noOcclusion()
                    .lightLevel(s -> s.getValue(com.hmc.zenkai.content.block.GravityChamberBlock.ACTIVE) ? 9 : 0)));

    /** Puerto de energía de la cámara de gravedad: bloque de pared que pasa la FE de fuera a la consola. */
    public static final DeferredBlock<Block> GRAVITY_CHAMBER_PORT = registerBlock("gravity_chamber_port",
            () -> new com.hmc.zenkai.content.block.GravityChamberPortBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .strength(3.5f, 6f)
                    .requiresCorrectToolForDrops()));

    /**
     * Cápsula Hoi-Poi colocada (Fase 6). SIN ítem propio: la coloca CapsuleItem y suelta su stack al romperse. Se rompe de un
     * golpe, sin colisión y sin bloquear la luz, como una antorcha.
     */
    public static final DeferredBlock<com.hmc.zenkai.content.block.CapsuleBlock> CAPSULE = MOD_BLOCKS.register("capsule",
            () -> new com.hmc.zenkai.content.block.CapsuleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .instabreak()
                    .noOcclusion()
                    .noCollission()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    /** Cápsula de la nave comunitaria puesta de pie, con su holograma. Sin ítem propio: la coloca y la devuelve CapsuleShipItem. */
    public static final DeferredBlock<com.hmc.zenkai.content.block.ShipCapsuleBlock> SHIP_CAPSULE = MOD_BLOCKS.register("ship_capsule",
            () -> new com.hmc.zenkai.content.block.ShipCapsuleBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.METAL)
                    .sound(SoundType.METAL)
                    .instabreak()
                    .noOcclusion()
                    .noCollission()
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    public static final DeferredBlock<Block> NAMEKIAN_DIRT = registerBlock("namekian_dirt",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(0.5f)
                    .sound(SoundType.GRAVEL)
                    .mapColor(MapColor.DIRT)));

    public static final DeferredBlock<Block> NAMEKIAN_DIRT_PATH = registerBlock("namekian_dirt_path",
            ()-> new NamekianDirtPathBlock(BlockBehaviour.Properties.of()
                    .strength(0.65f)
                    .sound(SoundType.GRASS)
                    .mapColor(MapColor.DIRT)
                    .isViewBlocking((s, l, p) -> true)
                    .isSuffocating((s, l, p) -> true)));

    public static final DeferredBlock<Block> NAMEKIAN_GRASS_BLOCK = registerBlock("namekian_grass_block",
            ()-> new NamekianGrassBlock(Block.Properties.of()
                    .strength(0.5f)
                    .sound(SoundType.GRAVEL)
                    .mapColor(MapColor.DIRT),
                    ModBlocks.NAMEKIAN_DIRT));

    public static final DeferredBlock<Block> NAMEKIAN_STONE = registerBlock("namekian_stone",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.SAND)));

    public static final DeferredBlock<Block> NAMEKIAN_COBBLESTONE = registerBlock("namekian_cobblestone",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.SAND)));

    static {
        for (DeferredBlock<Block> base : List.of(NAMEKIAN_STONE, NAMEKIAN_COBBLESTONE)) {
            String name = base.getId().getPath();
            pieces(NAMEK_STONE_FAMILIES, base, name, name, () -> BlockBehaviour.Properties.of()
                    .strength(3f).requiresCorrectToolForDrops().sound(SoundType.STONE).mapColor(MapColor.SAND));
        }
    }

    public static final DeferredBlock<Block> NAMEKIAN_SAND = registerBlock("namekian_sand",
            ()-> new ColoredFallingBlock(new ColorRGBA(12109722), BlockBehaviour.Properties.of()
                    .strength(0.5f)
                    .sound(SoundType.SAND)
                    .mapColor(MapColor.SAND)));

    public static final DeferredBlock<Block> NAMEKIAN_GRAVEL = registerBlock("namekian_gravel",
            ()-> new ColoredFallingBlock(new ColorRGBA(8030834), BlockBehaviour.Properties.of()
                    .strength(0.6f)
                    .sound(SoundType.GRAVEL)
                    .mapColor(MapColor.STONE)));

    public static final DeferredBlock<Block> NAMEKIAN_COAL_ORE = registerBlock("namekian_coal_ore",
            ()-> new DropExperienceBlock(UniformInt.of(0, 2), oreProps()));

    public static final DeferredBlock<Block> NAMEKIAN_IRON_ORE = registerBlock("namekian_iron_ore",
            ()-> new Block(oreProps()));

    public static final DeferredBlock<Block> NAMEKIAN_COPPER_ORE = registerBlock("namekian_copper_ore",
            ()-> new Block(oreProps()));

    public static final DeferredBlock<Block> NAMEKIAN_GOLD_ORE = registerBlock("namekian_gold_ore",
            ()-> new Block(oreProps()));

    public static final DeferredBlock<Block> NAMEKIAN_REDSTONE_ORE = registerBlock("namekian_redstone_ore",
            ()-> new DropExperienceBlock(UniformInt.of(1, 5), oreProps()));

    public static final DeferredBlock<Block> NAMEKIAN_LAPIS_ORE = registerBlock("namekian_lapis_ore",
            ()-> new DropExperienceBlock(UniformInt.of(2, 5), oreProps()));

    public static final DeferredBlock<Block> NAMEKIAN_DIAMOND_ORE = registerBlock("namekian_diamond_ore",
            ()-> new DropExperienceBlock(UniformInt.of(3, 7), oreProps()));

    // ── Ajisa (madera de Namek) ──────────────────────────────────────────────

    /** Generador del sapling. La ConfiguredFeature se registra en la fase 2b; hasta
     *  entonces el hueso no hace nada, pero el bloque ya es válido. */
    public static final TreeGrower AJISA_GROWER = new TreeGrower(
            Zenkai.MOD_ID + ":ajisa",
            Optional.empty(),
            Optional.of(ModConfiguredFeatures.AJISA_TREE),
            Optional.empty());

    public static final DeferredBlock<Block> AJISA_LOG = registerBlock("ajisa_log",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> AJISA_WOOD = registerBlock("ajisa_wood",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> STRIPPED_AJISA_LOG = registerBlock("stripped_ajisa_log",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> STRIPPED_AJISA_WOOD = registerBlock("stripped_ajisa_wood",
            ()-> new RotatedPillarBlock(logProps()));

    // ── Cueva de raíces (modelos y texturas: tools/gen_namek_roots.py) ───────
    public static final DeferredBlock<Block> AJISA_ROOT = registerBlock("ajisa_root",
            ()-> new com.hmc.zenkai.content.block.AjisaRootBlock(logProps().noOcclusion()));

    /** Madera de raíz: los troncos de la cueva. Cuenta como tronco de ajisa (tablas). */
    public static final DeferredBlock<Block> AJISA_ROOTWOOD = registerBlock("ajisa_rootwood",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> AJISA_POD = registerBlock("ajisa_pod",
            ()-> new com.hmc.zenkai.content.block.AjisaPodBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GREEN)
                    .strength(0.3F)
                    .noOcclusion()
                    .lightLevel(s -> 12)
                    .sound(SoundType.SHROOMLIGHT)
                    .pushReaction(PushReaction.DESTROY)),
            // Se come (apuntando a un sitio donde no pueda colgar) y deja ver a oscuras un rato; también es comida de saurópodo.
            b -> new BlockItem(b.get(), new Item.Properties().food(new net.minecraft.world.food.FoodProperties.Builder()
                    .nutrition(4).saturationModifier(0.5F).effect(() -> new net.minecraft.world.effect.MobEffectInstance(
                            net.minecraft.world.effect.MobEffects.NIGHT_VISION, 900), 1.0F).build())));

    public static final DeferredBlock<Block> NAMEK_ROOT_MOSS = registerBlock("namek_root_moss",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_NYLIUM)
                    .strength(0.4F)
                    .sound(SoundType.MOSS)));

    public static final DeferredBlock<Block> NAMEK_ROOT_MOSS_CARPET = registerBlock("namek_root_moss_carpet",
            ()-> new net.minecraft.world.level.block.CarpetBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WARPED_NYLIUM)
                    .strength(0.1F)
                    .sound(SoundType.MOSS_CARPET)
                    .pushReaction(PushReaction.DESTROY)));

    public static final DeferredBlock<Block> AJISA_PLANKS = registerBlock("ajisa_planks",
            ()-> new Block(plankProps()));

    public static final DeferredBlock<Block> AJISA_LEAVES = registerBlock("ajisa_leaves",
            ()-> new LeavesBlock(BlockBehaviour.Properties.of()
                    .strength(0.2f)
                    .randomTicks()
                    .sound(SoundType.GRASS)
                    .noOcclusion()
                    .isValidSpawn((s, l, p, e) -> false)
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)
                    .mapColor(MapColor.PLANT)));

    public static final DeferredBlock<Block> AJISA_SAPLING = registerBlock("ajisa_sapling",
            ()-> new SaplingBlock(AJISA_GROWER, BlockBehaviour.Properties.of()
                    .noCollission()
                    .randomTicks()
                    .instabreak()
                    .sound(SoundType.GRASS)
                    .pushReaction(PushReaction.DESTROY)
                    .mapColor(MapColor.PLANT)));

    public static final DeferredBlock<Block> AJISA_SLAB = registerBlock("ajisa_slab",
            ()-> new SlabBlock(plankProps()));

    public static final DeferredBlock<Block> AJISA_STAIRS = registerBlock("ajisa_stairs",
            ()-> new StairBlock(AJISA_PLANKS.get().defaultBlockState(), plankProps()));

    public static final DeferredBlock<Block> AJISA_FENCE = registerBlock("ajisa_fence",
            ()-> new FenceBlock(plankProps()));

    public static final DeferredBlock<Block> AJISA_FENCE_GATE = registerBlock("ajisa_fence_gate",
            ()-> new FenceGateBlock(ModWoodTypes.AJISA, plankProps()));

    public static final DeferredBlock<Block> AJISA_DOOR = registerBlock("ajisa_door",
            ()-> new DoorBlock(ModWoodTypes.AJISA_SET, plankProps().noOcclusion()));

    public static final DeferredBlock<Block> AJISA_TRAPDOOR = registerBlock("ajisa_trapdoor",
            ()-> new TrapDoorBlock(ModWoodTypes.AJISA_SET, plankProps().noOcclusion()));

    public static final DeferredBlock<Block> AJISA_BUTTON = registerBlock("ajisa_button",
            ()-> new ButtonBlock(ModWoodTypes.AJISA_SET, 30,
                    BlockBehaviour.Properties.of().noCollission().strength(0.5f).sound(SoundType.WOOD)));

    public static final DeferredBlock<Block> AJISA_PRESSURE_PLATE = registerBlock("ajisa_pressure_plate",
            ()-> new PressurePlateBlock(ModWoodTypes.AJISA_SET,
                    BlockBehaviour.Properties.of().noCollission().strength(0.5f).sound(SoundType.WOOD)));

    // ── Mire (madera del árbol de pantano de Namek) ───────────────────────────

    /** Generador del sapling del árbol de pantano (un tronco 2×2 que sale de un solo sapling). */
    public static final TreeGrower MIRE_GROWER = new TreeGrower(
            Zenkai.MOD_ID + ":mire",
            Optional.empty(),
            Optional.of(ModConfiguredFeatures.MIRE_TREE),
            Optional.empty());

    public static final DeferredBlock<Block> MIRE_LOG = registerBlock("mire_log",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> MIRE_WOOD = registerBlock("mire_wood",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> STRIPPED_MIRE_LOG = registerBlock("stripped_mire_log",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> STRIPPED_MIRE_WOOD = registerBlock("stripped_mire_wood",
            ()-> new RotatedPillarBlock(logProps()));

    public static final DeferredBlock<Block> MIRE_PLANKS = registerBlock("mire_planks",
            ()-> new Block(plankProps()));

    public static final DeferredBlock<Block> MIRE_LEAVES = registerBlock("mire_leaves",
            ()-> new LeavesBlock(BlockBehaviour.Properties.of()
                    .strength(0.2f)
                    .randomTicks()
                    .sound(SoundType.GRASS)
                    .noOcclusion()
                    .isValidSpawn((s, l, p, e) -> false)
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)
                    .mapColor(MapColor.PLANT)));

    public static final DeferredBlock<Block> MIRE_SAPLING = registerBlock("mire_sapling",
            ()-> new SaplingBlock(MIRE_GROWER, BlockBehaviour.Properties.of()
                    .noCollission()
                    .randomTicks()
                    .instabreak()
                    .sound(SoundType.GRASS)
                    .pushReaction(PushReaction.DESTROY)
                    .mapColor(MapColor.PLANT)));

    public static final DeferredBlock<Block> MIRE_SLAB = registerBlock("mire_slab",
            ()-> new SlabBlock(plankProps()));

    public static final DeferredBlock<Block> MIRE_STAIRS = registerBlock("mire_stairs",
            ()-> new StairBlock(MIRE_PLANKS.get().defaultBlockState(), plankProps()));

    public static final DeferredBlock<Block> MIRE_FENCE = registerBlock("mire_fence",
            ()-> new FenceBlock(plankProps()));

    public static final DeferredBlock<Block> MIRE_FENCE_GATE = registerBlock("mire_fence_gate",
            ()-> new FenceGateBlock(ModWoodTypes.MIRE, plankProps()));

    public static final DeferredBlock<Block> MIRE_DOOR = registerBlock("mire_door",
            ()-> new DoorBlock(ModWoodTypes.MIRE_SET, plankProps().noOcclusion()));

    public static final DeferredBlock<Block> MIRE_TRAPDOOR = registerBlock("mire_trapdoor",
            ()-> new TrapDoorBlock(ModWoodTypes.MIRE_SET, plankProps().noOcclusion()));

    public static final DeferredBlock<Block> MIRE_BUTTON = registerBlock("mire_button",
            ()-> new ButtonBlock(ModWoodTypes.MIRE_SET, 30,
                    BlockBehaviour.Properties.of().noCollission().strength(0.5f).sound(SoundType.WOOD)));

    public static final DeferredBlock<Block> MIRE_PRESSURE_PLATE = registerBlock("mire_pressure_plate",
            ()-> new PressurePlateBlock(ModWoodTypes.MIRE_SET,
                    BlockBehaviour.Properties.of().noCollission().strength(0.5f).sound(SoundType.WOOD)));

    // ── Vegetación de Namek ──────────────────────────────────────────────────

    public static final DeferredBlock<Block> AJISA_FLOWER = registerBlock("ajisa_flower",
            ()-> new com.hmc.zenkai.content.block.AjisaFlowerBlock(MobEffects.REGENERATION, 8, BlockBehaviour.Properties.of()
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.GRASS)
                    .pushReaction(PushReaction.DESTROY)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .mapColor(MapColor.PLANT)));

    // Plantas propias de Namek (1b, 2026-12-15). Las cuatro de tierra se tiñen con la hierba del bioma (NamekTintColors).
    private static BlockBehaviour.Properties namekPlantProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.PLANT)
                .replaceable()
                .noCollission()
                .instabreak()
                .sound(SoundType.GRASS)
                .ignitedByLava()
                .pushReaction(PushReaction.DESTROY);
    }

    /** Mata de rocío: hierba corta; con abono crece a tallo cian. */
    public static final DeferredBlock<Block> NAMEK_DEW_TUFT = registerBlock("namek_dew_tuft",
            ()-> new com.hmc.zenkai.content.block.NamekGrassBlock(
                    namekPlantProps().offsetType(BlockBehaviour.OffsetType.XYZ),
                    () -> (net.minecraft.world.level.block.DoublePlantBlock) ModBlocks.NAMEK_CYAN_STALK.get()));

    /** Tallo cian: planta alta de dos bloques. */
    public static final DeferredBlock<Block> NAMEK_CYAN_STALK = registerBlock("namek_cyan_stalk",
            ()-> new net.minecraft.world.level.block.DoublePlantBlock(
                    namekPlantProps().offsetType(BlockBehaviour.OffsetType.XZ)));

    /** Helecho espiral: no crece con abono. */
    public static final DeferredBlock<Block> NAMEK_SPIRAL_FERN = registerBlock("namek_spiral_fern",
            ()-> new com.hmc.zenkai.content.block.NamekGrassBlock(
                    namekPlantProps().offsetType(BlockBehaviour.OffsetType.XYZ), null));

    /** Junco azul: dos bloques de alto, cerca del agua. A diferencia de la caña de azúcar no crece solo. */
    public static final DeferredBlock<Block> NAMEK_BLUE_RUSH = registerBlock("namek_blue_rush",
            ()-> new net.minecraft.world.level.block.DoublePlantBlock(
                    namekPlantProps().offsetType(BlockBehaviour.OffsetType.XZ)));

    /** Hongo lámpara: luz 7 con cualquier luz de ambiente. */
    public static final DeferredBlock<Block> NAMEK_LAMP_MUSHROOM = registerBlock("namek_lamp_mushroom",
            ()-> new com.hmc.zenkai.content.block.NamekLampMushroomBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.GRASS)
                    .lightLevel(state -> 7)
                    .offsetType(BlockBehaviour.OffsetType.XZ)
                    .pushReaction(PushReaction.DESTROY)));

    /** Alga de Namek: dos bloques de alto bajo el agua. */
    public static final DeferredBlock<Block> NAMEK_ALGAE = registerBlock("namek_algae",
            ()-> new com.hmc.zenkai.content.block.NamekAlgaeBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WATER)
                    .replaceable()
                    .noCollission()
                    .instabreak()
                    .sound(SoundType.WET_GRASS)
                    .pushReaction(PushReaction.DESTROY)));

    // ── Plantas propias de Namek, segunda tanda (1b) ─────────────────────────

    /** Arbusto de baya (4 etapas). SIN ítem de bloque: se planta con la baya ({@code ModItems.NAMEK_BERRY}). */
    public static final DeferredBlock<Block> NAMEK_BERRY_BUSH = MOD_BLOCKS.register("namek_berry_bush",
            ()-> new com.hmc.zenkai.content.block.NamekBerryBushBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.PLANT)
                    .randomTicks()
                    .noCollission()
                    .sound(SoundType.SWEET_BERRY_BUSH)
                    .pushReaction(PushReaction.DESTROY)));

    public static final DeferredBlock<Block> NAMEK_BELLFLOWER = registerBlock("namek_bellflower",
            ()-> new FlowerBlock(MobEffects.WATER_BREATHING, 6, namekFlowerProps()));

    public static final DeferredBlock<Block> NAMEK_STAR_FLOWER = registerBlock("namek_star_flower",
            ()-> new FlowerBlock(MobEffects.NIGHT_VISION, 5, namekFlowerProps()));

    private static BlockBehaviour.Properties namekFlowerProps() {
        return BlockBehaviour.Properties.of()
                .noCollission()
                .instabreak()
                .sound(SoundType.GRASS)
                .pushReaction(PushReaction.DESTROY)
                .offsetType(BlockBehaviour.OffsetType.XZ)
                .mapColor(MapColor.PLANT);
    }

    /**
     * Macetas con las flores y los brotes propios. No tienen ítem: se llenan usando la planta sobre la maceta de
     * vanilla, y el enlace se declara en {@code Zenkai.commonSetup}. Una planta nueva que quepa en maceta va aquí.
     */
    public static final java.util.List<DeferredBlock<Block>> POTTED_PLANTS = java.util.stream.Stream.of(
                    AJISA_FLOWER, NAMEK_BELLFLOWER, NAMEK_STAR_FLOWER, AJISA_SAPLING, MIRE_SAPLING,
                    NAMEK_SPIRAL_FERN, NAMEK_LAMP_MUSHROOM, NAMEK_CYAN_STALK)
            .map(ModBlocks::registerPotted)
            .toList();

    private static DeferredBlock<Block> registerPotted(DeferredBlock<Block> plant) {
        return MOD_BLOCKS.register("potted_" + plant.getId().getPath(),
                () -> new FlowerPotBlock(() -> (FlowerPotBlock) Blocks.FLOWER_POT, plant,
                        BlockBehaviour.Properties.of()
                                .instabreak()
                                .noOcclusion()
                                // El hongo lámpara sigue alumbrando en la maceta, con la misma luz que plantado.
                                .lightLevel(state -> plant == NAMEK_LAMP_MUSHROOM ? 7 : 0)
                                .pushReaction(PushReaction.DESTROY)));
    }

    /** Punta del moho colgante (la que tiene ítem); el cuerpo no. */
    public static final DeferredBlock<Block> NAMEK_MOSS_VINES = registerBlock("namek_moss_vines",
            ()-> new com.hmc.zenkai.content.block.NamekMossVinesBlock(mossProps()));

    public static final DeferredBlock<Block> NAMEK_MOSS_VINES_PLANT = MOD_BLOCKS.register("namek_moss_vines_plant",
            ()-> new com.hmc.zenkai.content.block.NamekMossVinesPlantBlock(mossProps()));

    private static BlockBehaviour.Properties mossProps() {
        return BlockBehaviour.Properties.of()
                .mapColor(MapColor.PLANT)
                .noCollission()
                .instabreak()
                .sound(SoundType.WEEPING_VINES)
                .pushReaction(PushReaction.DESTROY);
    }

    /** Raíz zancuda del árbol de pantano: como las del manglar (con agua, atravesable a la vista). */
    public static final DeferredBlock<Block> MIRE_ROOTS = registerBlock("mire_roots",
            ()-> new net.minecraft.world.level.block.MangroveRootsBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.WOOD)
                    .strength(0.7f)
                    .sound(SoundType.MANGROVE_ROOTS)
                    .noOcclusion()
                    .isSuffocating((s, l, p) -> false)
                    .isViewBlocking((s, l, p) -> false)
                    .ignitedByLava()));

    /** Liquen de roca: capa fina sobre las caras de la piedra namek. Sin luz. */
    public static final DeferredBlock<Block> NAMEK_ROCK_LICHEN = registerBlock("namek_rock_lichen",
            ()-> new net.minecraft.world.level.block.GlowLichenBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)
                    .replaceable()
                    .noCollission()
                    .strength(0.2f)
                    .sound(SoundType.GLOW_LICHEN)
                    .pushReaction(PushReaction.DESTROY)));

    // ── Cuevas de Namek ──────────────────────────────────────────────────────

    /** Roca agrietada: tapa escondites. No se pica en supervivencia (dureza -1); la abren el ki y las explosiones. */
    public static final DeferredBlock<Block> NAMEK_CRACKED_STONE = registerBlock("namek_cracked_stone",
            ()-> new com.hmc.zenkai.content.block.NamekCrackedStoneBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(-1.0F, 6.0F)
                    .sound(SoundType.STONE)));

    public static final DeferredBlock<Block> NAMEK_SHELL_STONE = registerBlock("namek_shell_stone",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .requiresCorrectToolForDrops()
                    .strength(1.5F, 6.0F)
                    .sound(SoundType.STONE)));

    /** Nácar de la cámara del nido. No da luz a propósito: el nido lo iluminan los huevos. */
    public static final DeferredBlock<Block> NAMEK_NACRE = registerBlock("namek_nacre",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PINK)
                    .requiresCorrectToolForDrops()
                    .strength(1.5F, 6.0F)
                    .sound(SoundType.CALCITE)));

    public static final DeferredBlock<Block> NAMEK_NACRE_RIB = registerBlock("namek_nacre_rib",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.TERRACOTTA_PINK)
                    .requiresCorrectToolForDrops()
                    .strength(1.5F, 6.0F)
                    .sound(SoundType.CALCITE)));

    /** Nácar pulido (textura conectada): solo de fabricación, el nido no lo genera. */
    public static final DeferredBlock<Block> NAMEK_POLISHED_NACRE = registerBlock("namek_polished_nacre",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PINK)
                    .requiresCorrectToolForDrops()
                    .strength(1.5F, 6.0F)
                    .sound(SoundType.CALCITE)));

    static {
        for (DeferredBlock<Block> base : List.of(NAMEK_NACRE, NAMEK_POLISHED_NACRE)) {
            String name = base.getId().getPath();
            pieces(NAMEK_NACRE_FAMILIES, base, name, name, () -> BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PINK).requiresCorrectToolForDrops().strength(1.5F, 6.0F).sound(SoundType.CALCITE));
        }
    }

    /** Concha enterrada del nido: se cepilla (loot_table/archaeology/namek_buried_shell). Romperla no da nada. */
    public static final DeferredBlock<Block> NAMEK_BURIED_SHELL = registerBlock("namek_buried_shell",
            ()-> new com.hmc.zenkai.content.block.namek.NamekBuriedShellBlock(NAMEK_SHELL_STONE.get(), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.STONE)
                    .strength(0.6F)
                    .sound(SoundType.SUSPICIOUS_GRAVEL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    /** Luz invisible del farol del nautilo colgado. Sin ítem ni loot. */
    public static final DeferredBlock<Block> NAMEK_LURE_LIGHT = MOD_BLOCKS.register("namek_lure_light",
            () -> new com.hmc.zenkai.content.block.namek.NamekLureLightBlock(BlockBehaviour.Properties.of()
                    .noCollission().instabreak().noOcclusion().noLootTable().replaceable()
                    .lightLevel(s -> 11)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    /** Lámpara perla: nácar alrededor de una glándula de nautilo. */
    public static final DeferredBlock<Block> NAMEK_PEARL_LAMP = registerBlock("namek_pearl_lamp",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PINK)
                    .strength(0.6F)
                    .lightLevel(s -> 15)
                    .sound(SoundType.GLASS)));

    public static final DeferredBlock<Block> NAMEK_JELLYFISH_JAR = registerBlock("namek_jellyfish_jar",
            ()-> new com.hmc.zenkai.content.block.namek.NamekJellyfishJarBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.DIAMOND)
                    .strength(0.3F)
                    .lightLevel(s -> 12)
                    .noOcclusion()
                    .sound(SoundType.GLASS)));

    /** Huevos de rana namek. Sin ítem ni loot: solo los pone una rana. */
    public static final DeferredBlock<com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock> NAMEK_FROGSPAWN = MOD_BLOCKS.register("namek_frogspawn",
            () -> new com.hmc.zenkai.content.block.namek.NamekFrogspawnBlock(BlockBehaviour.Properties.of()
                    .noCollission().instabreak().noOcclusion()
                    .sound(SoundType.FROGSPAWN)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    public static final DeferredBlock<com.hmc.zenkai.content.block.namek.NamekMantaEggBlock> NAMEK_MANTA_EGG = MOD_BLOCKS.register("namek_manta_egg",
            () -> new com.hmc.zenkai.content.block.namek.NamekMantaEggBlock(BlockBehaviour.Properties.of()
                    .strength(0.5f).noOcclusion()
                    .sound(SoundType.METAL)
                    .pushReaction(net.minecraft.world.level.material.PushReaction.DESTROY)));

    public static final DeferredBlock<Block> NAMEK_PEARL_EGGS = registerBlock("namek_pearl_eggs",
            ()-> new com.hmc.zenkai.content.block.NamekPearlEggsBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_PINK)
                    .noOcclusion()
                    .strength(0.4F)
                    .sound(SoundType.FROGSPAWN)
                    .lightLevel(s -> 14)
                    .pushReaction(PushReaction.DESTROY)));

    // ── Menas exclusivas de Namek ────────────────────────────────────────────

    public static final DeferredBlock<Block> NAMEK_CRYSTAL_ORE = registerBlock("namek_crystal_ore",
            ()-> new DropExperienceBlock(UniformInt.of(2, 5), oreProps()));

    /** Emite luz 6 apagada: en una cueva a oscuras se insinúa a lo lejos sin iluminar la sala.
     *  Al golpearla, pisarla o clicarla sube a 12 y se apaga sola con el random tick.
     *  randomTicks() es obligatorio aunque isRandomlyTicking esté sobreescrito: sin él la
     *  sección del chunk puede no entrar en el sorteo de ticks aleatorios. */
    public static final DeferredBlock<Block> ENERGY_CRYSTAL_ORE = registerBlock("energy_crystal_ore",
            ()-> new EnergyCrystalOreBlock(oreProps()
                    .randomTicks()
                    .lightLevel(s -> s.getValue(EnergyCrystalOreBlock.LIT) ? 12 : 6)));

    /** Racimo de cristal de Namek: afloramiento visible en agujas y paredes de mesetas. Es el racimo de amatista de vanilla
     *  (direccional, se cae sin soporte, anegable) con nuestra textura y una luz suave. */
    public static final DeferredBlock<Block> NAMEK_CRYSTAL_CLUSTER = registerBlock("namek_crystal_cluster",
            ()-> new net.minecraft.world.level.block.AmethystClusterBlock(7.0F, 3.0F, BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GREEN)
                    .forceSolidOn()
                    .noOcclusion()
                    .strength(1.5F)
                    .sound(SoundType.AMETHYST_CLUSTER)
                    .lightLevel(s -> 6)
                    .pushReaction(PushReaction.DESTROY)));

    /** Cristal germinal: del que vuelven a brotar los racimos. No suelta nada (ni con toque de seda) ni se deja mover. */
    public static final DeferredBlock<Block> BUDDING_NAMEK_CRYSTAL = registerBlock("budding_namek_crystal",
            ()-> new com.hmc.zenkai.content.block.BuddingNamekCrystalBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_LIGHT_GREEN)
                    .randomTicks()
                    .strength(1.5F)
                    .sound(SoundType.AMETHYST)
                    .requiresCorrectToolForDrops()
                    .pushReaction(PushReaction.DESTROY)));

    private static DeferredBlock<Block> namekCrystalBud(String name, float height, float offset, int light, SoundType sound) {
        return registerBlock(name, ()-> new net.minecraft.world.level.block.AmethystClusterBlock(height, offset,
                BlockBehaviour.Properties.of()
                        .mapColor(MapColor.COLOR_LIGHT_GREEN)
                        .forceSolidOn()
                        .noOcclusion()
                        .strength(1.5F)
                        .sound(sound)
                        .lightLevel(s -> light)
                        .pushReaction(PushReaction.DESTROY)));
    }

    public static final DeferredBlock<Block> SMALL_NAMEK_CRYSTAL_BUD =
            namekCrystalBud("small_namek_crystal_bud", 3.0F, 4.0F, 3, SoundType.SMALL_AMETHYST_BUD);
    public static final DeferredBlock<Block> MEDIUM_NAMEK_CRYSTAL_BUD =
            namekCrystalBud("medium_namek_crystal_bud", 4.0F, 3.0F, 4, SoundType.MEDIUM_AMETHYST_BUD);
    public static final DeferredBlock<Block> LARGE_NAMEK_CRYSTAL_BUD =
            namekCrystalBud("large_namek_crystal_bud", 5.0F, 3.0F, 5, SoundType.LARGE_AMETHYST_BUD);

    public static final DeferredBlock<Block> SACRED_STONE_ORE = registerBlock("sacred_stone_ore",
            ()-> new DropExperienceBlock(UniformInt.of(1, 3), oreProps()));

    // ── Bloques de almacenamiento ────────────────────────────────────────────

    /** Altar del santuario (NamekShrineAltarBlock): es de la estructura, no se pica ni explota. */
    public static final DeferredBlock<Block> NAMEK_SHRINE_ALTAR = registerBlock("namek_shrine_altar",
            ()-> new com.hmc.zenkai.content.block.NamekShrineAltarBlock(BlockBehaviour.Properties.of()
                    .strength(-1.0F, 3600000.0F)
                    .noLootTable()
                    .lightLevel(s -> 9)
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.QUARTZ)));

    public static final DeferredBlock<Block> NAMEK_CRYSTAL_BLOCK = registerBlock("namek_crystal_block",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3f, 6f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST)
                    .mapColor(MapColor.COLOR_LIGHT_BLUE)));

    public static final DeferredBlock<Block> ENERGY_CRYSTAL_BLOCK = registerBlock("energy_crystal_block",
            ()-> new Block(BlockBehaviour.Properties.of()
                    .strength(3f, 6f)
                    .requiresCorrectToolForDrops()
                    .sound(SoundType.AMETHYST)
                    .lightLevel(s -> 10)
                    .mapColor(MapColor.COLOR_CYAN)));

    // ── Piedra Sagrada (set de construcción de templos) ──────────────────────

    public static final DeferredBlock<Block> SACRED_STONE_BLOCK = registerBlock("sacred_stone_block",
            ()-> new Block(sacredProps()));
    public static final DeferredBlock<Block> SACRED_STONE_STAIRS = registerBlock("sacred_stone_stairs",
            ()-> new StairBlock(SACRED_STONE_BLOCK.get().defaultBlockState(), sacredProps()));
    public static final DeferredBlock<Block> SACRED_STONE_SLAB = registerBlock("sacred_stone_slab",
            ()-> new SlabBlock(sacredProps()));
    public static final DeferredBlock<Block> SACRED_STONE_WALL = registerBlock("sacred_stone_wall",
            ()-> new WallBlock(sacredProps()));

    public static final DeferredBlock<Block> POLISHED_SACRED_STONE = registerBlock("polished_sacred_stone",
            ()-> new Block(sacredProps()));
    public static final DeferredBlock<Block> POLISHED_SACRED_STONE_STAIRS = registerBlock("polished_sacred_stone_stairs",
            ()-> new StairBlock(POLISHED_SACRED_STONE.get().defaultBlockState(), sacredProps()));
    public static final DeferredBlock<Block> POLISHED_SACRED_STONE_SLAB = registerBlock("polished_sacred_stone_slab",
            ()-> new SlabBlock(sacredProps()));
    public static final DeferredBlock<Block> POLISHED_SACRED_STONE_WALL = registerBlock("polished_sacred_stone_wall",
            ()-> new WallBlock(sacredProps()));

    public static final DeferredBlock<Block> SACRED_STONE_BRICKS = registerBlock("sacred_stone_bricks",
            ()-> new Block(sacredProps()));
    public static final DeferredBlock<Block> SACRED_STONE_BRICK_STAIRS = registerBlock("sacred_stone_brick_stairs",
            ()-> new StairBlock(SACRED_STONE_BRICKS.get().defaultBlockState(), sacredProps()));
    public static final DeferredBlock<Block> SACRED_STONE_BRICK_SLAB = registerBlock("sacred_stone_brick_slab",
            ()-> new SlabBlock(sacredProps()));
    public static final DeferredBlock<Block> SACRED_STONE_BRICK_WALL = registerBlock("sacred_stone_brick_wall",
            ()-> new WallBlock(sacredProps()));

    /** Lámpara namekiana: luz 15, la iluminación de las aldeas. Se apaga con click derecho. */
    public static final DeferredBlock<Block> NAMEKIAN_LAMP = registerBlock("namekian_lamp",
            ()-> new NamekianLampBlock(BlockBehaviour.Properties.of()
                    .strength(1.5f, 6.0f)
                    .requiresCorrectToolForDrops()
                    .lightLevel(s -> s.getValue(NamekianLampBlock.LIT) ? 15 : 0)
                    .sound(SoundType.STONE)
                    .mapColor(MapColor.QUARTZ)));

    /** Hierba medicinal namekiana. Se registra SIN item de bloque: se planta con la semilla,
     *  igual que las zanahorias o el trigo. */
    public static final DeferredBlock<Block> NAMEKIAN_HERB_CROP = MOD_BLOCKS.register("namekian_herb_crop",
            ()-> new NamekianHerbCropBlock(BlockBehaviour.Properties.of()
                    .noCollission()
                    .randomTicks()
                    .instabreak()
                    .sound(SoundType.CROP)
                    .pushReaction(PushReaction.DESTROY)));

    public static final DeferredBlock<Block> OTHERWORLD_CLOUD = registerBlock("otherworld_cloud",
            () -> new OtherworldCloudBlock(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_YELLOW)
                    .sound(SoundType.WOOL)
                    .strength(-1.0f, 3600000)
                    .noCollission()
                    .noLootTable()));

    public static final DeferredBlock<Block> HTC_BLOCK = registerBlock("htc_block",
            ()  -> new Block(BlockBehaviour.Properties.of()
                    .mapColor(MapColor.SNOW)
                    .sound(SoundType.STONE)
                    .strength(-1f,3600000)
                    .noLootTable()));

    public static final DeferredBlock<Block> HTC_PORTAL = registerBlock("htc_portal",
            ()-> new HtcPortalBlock(BlockBehaviour.Properties.of()
                    .strength(50f, 1200f)
                    .sound(SoundType.WOOD)
                    .noLootTable()
                    .lightLevel(s -> 10)
                    .noOcclusion()),
            b -> new com.hmc.zenkai.content.item.ServerToolItem(b.get(), new Item.Properties()));

    public static final DeferredBlock<Block> NPC_MARKER = registerBlock("npc_marker",
            () -> new NpcMarkerBlock(NpcMarkerBlock.markerProperties()),
            b -> new com.hmc.zenkai.content.item.ServerToolItem(b.get(), new Item.Properties()));

    /** Escalera invisible para estructuras (ver InvisibleLadderBlock); va en el tag minecraft:climbable. */
    public static final DeferredBlock<Block> INVISIBLE_LADDER = registerBlock("invisible_ladder",
            () -> new com.hmc.zenkai.content.block.InvisibleLadderBlock(
                    com.hmc.zenkai.content.block.InvisibleLadderBlock.ladderProperties()),
            b -> new com.hmc.zenkai.content.item.ServerToolItem(b.get(), new Item.Properties()));

    /** Lámina imitadora: lámina de 1 px que copia la textura de un bloque (ver CopycatSheetBlock). */
    public static final DeferredBlock<CopycatSheetBlock> COPYCAT_SHEET = registerBlock("copycat_sheet",
            () -> new CopycatSheetBlock(CopycatSheetBlock.sheetProperties()),
            b -> new com.hmc.zenkai.content.item.CopycatSheetItem(b.get(), new Item.Properties()));

    /** El "jigsaw" propio — ver el javadoc de PieceConnectorBlock y worldgen.piecegraph. */
    public static final DeferredBlock<Block> PIECE_CONNECTOR = registerBlock("piece_connector",
            () -> new PieceConnectorBlock(PieceConnectorBlock.connectorProperties()),
            b -> new com.hmc.zenkai.content.item.ServerToolItem(b.get(), new Item.Properties()));

    /** Agua curativa. Se registra SIN item de bloque, igual que NAMEKIAN_HERB_CROP: un
     *  fluido no se coloca desde el inventario como bloque, solo desde su cubo. Tipado como
     *  DeferredBlock&lt;HealingWaterBlock&gt; (no &lt;Block&gt;) a propósito: ModFluids lo pasa a
     *  BaseFlowingFluid.Properties.block(...), que exige Supplier&lt;? extends LiquidBlock&gt;. */
    public static final DeferredBlock<HealingWaterBlock> HEALING_WATER_BLOCK = MOD_BLOCKS.register("healing_water",
            () -> new HealingWaterBlock(ModFluids.HEALING_WATER.get(), BlockBehaviour.Properties.of()
                    .mapColor(MapColor.COLOR_CYAN)
                    .replaceable()
                    .noCollission()
                    .strength(100f)
                    .liquid()
                    .sound(SoundType.EMPTY)
                    .pushReaction(PushReaction.DESTROY)
                    .noLootTable()));

    // ── Fluidos de Ki derramados (0.7.0): bloque de cada fluido, sin ítem de bloque (se colocan
    // con su cubo), como HEALING_WATER_BLOCK. Efectos al tocarlos en KiFluidBlock. ──
    public static final DeferredBlock<com.hmc.zenkai.content.block.KiFluidBlock> KI_BASE_BLOCK =
            kiFluidBlock("ki_base", com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE, MapColor.COLOR_BLUE, 10);
    public static final DeferredBlock<com.hmc.zenkai.content.block.KiFluidBlock> KI_SUPER_BLOCK =
            kiFluidBlock("ki_super", com.hmc.zenkai.feature.kichamber.KiEnergyType.SUPER, MapColor.GOLD, 12);
    public static final DeferredBlock<com.hmc.zenkai.content.block.KiFluidBlock> KI_DIVINE_BLOCK =
            kiFluidBlock("ki_divine", com.hmc.zenkai.feature.kichamber.KiEnergyType.DIVINE, MapColor.CRIMSON_NYLIUM, 15);
    public static final DeferredBlock<com.hmc.zenkai.content.block.KiFluidBlock> KI_LEGENDARY_BLOCK =
            kiFluidBlock("ki_legendary", com.hmc.zenkai.feature.kichamber.KiEnergyType.LEGENDARY, MapColor.COLOR_LIGHT_GREEN, 12);

    private static DeferredBlock<com.hmc.zenkai.content.block.KiFluidBlock> kiFluidBlock(
            String name, com.hmc.zenkai.feature.kichamber.KiEnergyType type, MapColor color, int light) {
        return MOD_BLOCKS.register(name, () -> new com.hmc.zenkai.content.block.KiFluidBlock(
                type.fluid().source().get(), type, BlockBehaviour.Properties.of()
                        .mapColor(color)
                        .replaceable()
                        .noCollission()
                        .strength(100f)
                        .lightLevel(st -> light)
                        .liquid()
                        .sound(SoundType.EMPTY)
                        .pushReaction(PushReaction.DESTROY)
                        .noLootTable()));
    }

    public static void register(IEventBus eventBus) {
        // Escaleras y losas de lana/terracota/concreto vanilla: viven en su propia clase.
        VanillaColoredVariants.init();
        // Id de los primeros días de desarrollo: sin esto, un mundo de montaje perdería sus cofres al cargar y al volver a guardar la casa.
        var old = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "htc_chest");
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "refill_chest");
        MOD_BLOCKS.addAlias(old, id);
        ModItems.ITEMS.addAlias(old, id);
        ModBlockEntities.BLOCK_ENTITIES.addAlias(old, id);
        // Banco de mejoras (0.8.0): se llamó scouter_bench desde la 0.2.0, cuando solo mejoraba el scouter. Con el alias, los bancos
        // colocados o guardados conservan lo que llevan dentro.
        var scouterBench = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "scouter_bench");
        var upgradeBench = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "upgrade_bench");
        MOD_BLOCKS.addAlias(scouterBench, upgradeBench);
        ModItems.ITEMS.addAlias(scouterBench, upgradeBench);
        ModBlockEntities.BLOCK_ENTITIES.addAlias(scouterBench, upgradeBench);
        MOD_BLOCKS.register(eventBus);
    }

    private static BlockBehaviour.Properties oreProps() {
        return BlockBehaviour.Properties.of()
                .strength(3f, 3f)
                .requiresCorrectToolForDrops()
                .sound(SoundType.STONE)
                .mapColor(MapColor.SAND);
    }

    private static BlockBehaviour.Properties sacredProps() {
        return BlockBehaviour.Properties.of()
                .strength(2.0f, 6.0f)
                .requiresCorrectToolForDrops()
                .sound(SoundType.STONE)
                .mapColor(MapColor.QUARTZ);
    }

    private static BlockBehaviour.Properties logProps() {
        return BlockBehaviour.Properties.of()
                .strength(2.0f)
                .sound(SoundType.WOOD)
                .instrument(NoteBlockInstrument.BASS)
                .ignitedByLava()
                .mapColor(MapColor.PLANT);
    }

    // Carteles de ajisa: sin BlockItem propio, los ponen los ítems de cartel de ModItems.
    public static final DeferredBlock<StandingSignBlock> AJISA_SIGN = MOD_BLOCKS.register("ajisa_sign",
            () -> new StandingSignBlock(ModWoodTypes.AJISA, signProps()));
    public static final DeferredBlock<WallSignBlock> AJISA_WALL_SIGN = MOD_BLOCKS.register("ajisa_wall_sign",
            () -> new WallSignBlock(ModWoodTypes.AJISA, signProps().dropsLike(AJISA_SIGN.get())));
    public static final DeferredBlock<CeilingHangingSignBlock> AJISA_HANGING_SIGN = MOD_BLOCKS.register("ajisa_hanging_sign",
            () -> new CeilingHangingSignBlock(ModWoodTypes.AJISA, signProps()));
    public static final DeferredBlock<WallHangingSignBlock> AJISA_WALL_HANGING_SIGN = MOD_BLOCKS.register("ajisa_wall_hanging_sign",
            () -> new WallHangingSignBlock(ModWoodTypes.AJISA, signProps().dropsLike(AJISA_HANGING_SIGN.get())));

    // Carteles de mire: sin BlockItem propio, los ponen los ítems de cartel de ModItems.
    public static final DeferredBlock<StandingSignBlock> MIRE_SIGN = MOD_BLOCKS.register("mire_sign",
            () -> new StandingSignBlock(ModWoodTypes.MIRE, signProps()));
    public static final DeferredBlock<WallSignBlock> MIRE_WALL_SIGN = MOD_BLOCKS.register("mire_wall_sign",
            () -> new WallSignBlock(ModWoodTypes.MIRE, signProps().dropsLike(MIRE_SIGN.get())));
    public static final DeferredBlock<CeilingHangingSignBlock> MIRE_HANGING_SIGN = MOD_BLOCKS.register("mire_hanging_sign",
            () -> new CeilingHangingSignBlock(ModWoodTypes.MIRE, signProps()));
    public static final DeferredBlock<WallHangingSignBlock> MIRE_WALL_HANGING_SIGN = MOD_BLOCKS.register("mire_wall_hanging_sign",
            () -> new WallHangingSignBlock(ModWoodTypes.MIRE, signProps().dropsLike(MIRE_HANGING_SIGN.get())));

    private static BlockBehaviour.Properties signProps() {
        return plankProps().forceSolidOn().noCollission().strength(1.0F);
    }

    private static BlockBehaviour.Properties plankProps() {
        return BlockBehaviour.Properties.of()
                .strength(2.0f, 3.0f)
                .sound(SoundType.WOOD)
                .instrument(NoteBlockInstrument.BASS)
                .ignitedByLava()
                .mapColor(MapColor.PLANT);
    }

    private static BlockBehaviour.Properties katchinProps() {
        return BlockBehaviour.Properties.of()
                // 15 y no 30: el set tallado se coloca a puñados y se remodela. Con la dureza
                // de la mena, rehacer una pared del dojo son 5,6 s por bloque y el jugador
                // deja de construir con él. Sigue siendo inmune al ki, que es para lo que se pone.
                .strength(15f, 1200f)
                .requiresCorrectToolForDrops()
                .sound(SoundType.NETHERITE_BLOCK)
                .mapColor(MapColor.COLOR_BLACK);
    }

    /** Variante para bloques cuyo ítem no es un BlockItem normal — hoy solo el banco de
     *  scouter, que necesita ser GeoItem para poder enseñar su modelo 3D. */
    private static <T extends Block> DeferredBlock<T> registerBlock(
            String name, Supplier<T> block, Function<DeferredBlock<T>, Item> itemFactory) {
        DeferredBlock<T> toReturn = MOD_BLOCKS.register(name, block);
        ModItems.ITEMS.register(name, () -> itemFactory.apply(toReturn));
        return toReturn;
    }
}
