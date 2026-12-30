package com.hmc.zenkai.client.model;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;
import net.neoforged.neoforge.registries.DeferredBlock;

import java.util.function.BiPredicate;
import java.util.function.Predicate;

/**
 * Bloques con textura conectada ({@link ConnectedTextureModel}): piedra sagrada pulida, katchin cortado y
 * las cinco piedras pulidas del HFIL, el concreto estructural en sus 17 colores (2026-12-05)
 * y los cristales vanilla con sus paneles (elegidos por el usuario el 2026-12-03; los
 * bloques de cristal de energía y de Namek se probaron y se descartaron: ningún relleno convenció). En las
 * piedras pulidas y el concreto estructural, bloque, slab y escaleras del mismo material (o color) se unen entre sí
 * por su forma real ({@link #connectShapes}). En el katchin cortado cada pieza se une SOLO consigo misma: el bloque
 * con el bloque, el slab con slabs del mismo tipo y las escaleras con escaleras ({@link #connectStairs}). Los muros
 * de estas texturas no se unen, pero llevan el marco entero en el poste y en la cabeza de los brazos ({@link #frameWall}).
 *
 * <p>Las piezas de textura salen de {@code tools/gen_connected_textures.py} (un perfil por textura: ancho
 * del marco por lado y relleno). Para conectar otro bloque: añadir su perfil allí, ejecutarlo y añadir
 * aquí una llamada a {@link #connect}; el atlas de bloques ya incluye cualquier PNG de {@code textures/block/}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ConnectedTextureModels {
    private ConnectedTextureModels() {}

    @SubscribeEvent
    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        // Piedras pulidas y concreto: dentro de un material (o color), bloque, slab y escaleras forman un grupo.
        connectShapes(event, "polished_sacred_stone", ModBlocks.POLISHED_SACRED_STONE.get(),
                ModBlocks.POLISHED_SACRED_STONE_SLAB.get(), ModBlocks.POLISHED_SACRED_STONE_STAIRS.get(), false);
        frameWall(event, "polished_sacred_stone", ModBlocks.POLISHED_SACRED_STONE_WALL.get());
        connect(event, "cut_katchin", ModBlocks.CUT_KATCHIN.get(), ModBlocks.CUT_KATCHIN_SLAB.get(), false);
        connectStairs(event, "cut_katchin", ModBlocks.CUT_KATCHIN_STAIRS.get(), false);
        frameWall(event, "cut_katchin", ModBlocks.CUT_KATCHIN_WALL.get());
        // HFIL: las dos piedras con ruido rellenan repitiendo su interior; las tres brillantes redibujan el
        // brillo en diagonal y llevan además la pieza «none» (ver gen_connected_textures.py).
        connectFamily(event, ModBlocks.POLISHED_HFIL_PALE_STONE, false);
        connectFamily(event, ModBlocks.POLISHED_HFIL_SCORCHED_STONE, false);
        connectFamily(event, ModBlocks.POLISHED_HFIL_VOID_STONE, true);
        connectFamily(event, ModBlocks.POLISHED_HFIL_CORRUPTED_FLESH, true);
        connectFamily(event, ModBlocks.POLISHED_HFIL_JANEMBA_BLUE_MASS, true);
        // Concreto estructural (2026-12-05): panel liso con marco de 2 px en los 17 colores; cada color por separado.
        for (ModBlocks.ConcreteFamily fam : ModBlocks.STRUCTURAL_CONCRETE_FAMILIES) {
            connectFamily(event, fam, false);
        }
        connectVanillaGlass(event);
        connectLamp(event);
        // Nácar de Namek: el pulido se une solo consigo mismo; nácar y costilla van por posición (NacreModel).
        ResourceLocation polishedNacre = baseTexture("namek_polished_nacre");
        wrap(event, ModBlocks.NAMEK_POLISHED_NACRE.get(), polishedNacre, pieces(polishedNacre, false),
                (self, other) -> other.is(ModBlocks.NAMEK_POLISHED_NACRE.get()), (s, d) -> true, false, false);
        nacre(event, ModBlocks.NAMEK_NACRE.get(), "namek_nacre", false);
        nacre(event, ModBlocks.NAMEK_NACRE_RIB.get(), "namek_nacre_rib", true);
    }

    private static void nacre(ModelEvent.ModifyBakingResult event, Block block, String name, boolean edged) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = event.getModels().get(key);
            if (baked != null && !(baked instanceof NacreModel)) {
                event.getModels().put(key, new NacreModel(baked, block, baseTexture(name), edged));
            }
        }
    }

    private static final String[] LAMP_MODELS = {"namekian_lamp_bricks", "namekian_lamp_bricks_off",
            "namekian_lamp_polished", "namekian_lamp_polished_off"};

    private static ModelResourceLocation extra(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "block/" + name));
    }

    /** Los modelos de la lámpara con piedra vecina no salen de ningún blockstate: hay que pedir que se horneen. */
    @SubscribeEvent
    public static void onRegisterAdditional(ModelEvent.RegisterAdditional event) {
        for (String name : LAMP_MODELS) event.register(extra(name));
    }

    private static void connectLamp(ModelEvent.ModifyBakingResult event) {
        for (BlockState state : ModBlocks.NAMEKIAN_LAMP.get().getStateDefinition().getPossibleStates()) {
            String off = state.getValue(com.hmc.zenkai.content.block.NamekianLampBlock.LIT) ? "" : "_off";
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel plain = event.getModels().get(key);
            BakedModel bricks = event.getModels().get(extra("namekian_lamp_bricks" + off));
            BakedModel polished = event.getModels().get(extra("namekian_lamp_polished" + off));
            if (plain == null || bricks == null || polished == null) continue;
            ResourceLocation base = baseTexture("namekian_lamp_polished" + off);
            // La unión la decide NamekianLampStyle.bridges, que necesita el mundo: aquí ningún grupo por estado.
            event.getModels().put(key, new NamekianLampModel(plain, bricks, new ConnectedTextureModel(polished, base,
                    pieces(base, false), (self, other) -> false, (s, d) -> true, false)));
        }
    }

    /** Tipo de fuente de atlas que genera las piezas de los cristales vanilla ({@link ConnectedPieceSource}). */
    @SubscribeEvent
    public static void onRegisterSpriteSources(RegisterSpriteSourceTypesEvent event) {
        event.register(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "connected_pieces"), ConnectedPieceSource.TYPE);
    }

    /**
     * Continuity ya une el cristal vanilla con su pack por defecto: con él instalado
     * se lo dejamos a él (dos envoltorios sobre el mismo modelo pintarían el marco dos veces o a medias).
     */
    private static final String[] CTM_MODS = {"continuity"};

    /**
     * Cristal, cristal tintado y los 16 cristales teñidos (petición del usuario 2026-12-03). Cada uno se une solo
     * consigo mismo, como los bloques de Zenkai. Las piezas NO están en el mod: las genera
     * {@link ConnectedPieceSource} al cargar el atlas desde la textura vanilla (o la del resource pack); la
     * lista de texturas está en {@code assets/minecraft/atlases/blocks.json} y debe coincidir con esta.
     * Los paneles usan las piezas del bloque de su color con otra regla de unión ({@link PaneConnectedTextureModel}).
     */
    private static void connectVanillaGlass(ModelEvent.ModifyBakingResult event) {
        for (String mod : CTM_MODS) {
            if (ModList.get().isLoaded(mod)) return;
        }
        Block[] glass = {Blocks.GLASS, Blocks.TINTED_GLASS,
                Blocks.WHITE_STAINED_GLASS, Blocks.ORANGE_STAINED_GLASS, Blocks.MAGENTA_STAINED_GLASS,
                Blocks.LIGHT_BLUE_STAINED_GLASS, Blocks.YELLOW_STAINED_GLASS, Blocks.LIME_STAINED_GLASS,
                Blocks.PINK_STAINED_GLASS, Blocks.GRAY_STAINED_GLASS, Blocks.LIGHT_GRAY_STAINED_GLASS,
                Blocks.CYAN_STAINED_GLASS, Blocks.PURPLE_STAINED_GLASS, Blocks.BLUE_STAINED_GLASS,
                Blocks.BROWN_STAINED_GLASS, Blocks.GREEN_STAINED_GLASS, Blocks.RED_STAINED_GLASS,
                Blocks.BLACK_STAINED_GLASS};
        for (Block block : glass) {
            ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
            ResourceLocation base = id.withPrefix("block/");
            ResourceLocation[] variants = new ResourceLocation[ConnectedPieceSource.SUFFIXES.length];
            for (int i = 0; i < variants.length; i++) variants[i] = ConnectedPieceSource.pieceId(base, ConnectedPieceSource.SUFFIXES[i]);
            wrap(event, block, base, variants, (self, other) -> other.is(block), (s, d) -> true, false, false);
        }
        // Paneles: cada uno con la textura del bloque de su color (el tintado no tiene panel).
        Block[][] panes = {{Blocks.GLASS_PANE, Blocks.GLASS},
                {Blocks.WHITE_STAINED_GLASS_PANE, Blocks.WHITE_STAINED_GLASS},
                {Blocks.ORANGE_STAINED_GLASS_PANE, Blocks.ORANGE_STAINED_GLASS},
                {Blocks.MAGENTA_STAINED_GLASS_PANE, Blocks.MAGENTA_STAINED_GLASS},
                {Blocks.LIGHT_BLUE_STAINED_GLASS_PANE, Blocks.LIGHT_BLUE_STAINED_GLASS},
                {Blocks.YELLOW_STAINED_GLASS_PANE, Blocks.YELLOW_STAINED_GLASS},
                {Blocks.LIME_STAINED_GLASS_PANE, Blocks.LIME_STAINED_GLASS},
                {Blocks.PINK_STAINED_GLASS_PANE, Blocks.PINK_STAINED_GLASS},
                {Blocks.GRAY_STAINED_GLASS_PANE, Blocks.GRAY_STAINED_GLASS},
                {Blocks.LIGHT_GRAY_STAINED_GLASS_PANE, Blocks.LIGHT_GRAY_STAINED_GLASS},
                {Blocks.CYAN_STAINED_GLASS_PANE, Blocks.CYAN_STAINED_GLASS},
                {Blocks.PURPLE_STAINED_GLASS_PANE, Blocks.PURPLE_STAINED_GLASS},
                {Blocks.BLUE_STAINED_GLASS_PANE, Blocks.BLUE_STAINED_GLASS},
                {Blocks.BROWN_STAINED_GLASS_PANE, Blocks.BROWN_STAINED_GLASS},
                {Blocks.GREEN_STAINED_GLASS_PANE, Blocks.GREEN_STAINED_GLASS},
                {Blocks.RED_STAINED_GLASS_PANE, Blocks.RED_STAINED_GLASS},
                {Blocks.BLACK_STAINED_GLASS_PANE, Blocks.BLACK_STAINED_GLASS}};
        for (Block[] pair : panes) {
            ResourceLocation base = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(pair[1]).withPrefix("block/");
            ResourceLocation[] variants = new ResourceLocation[ConnectedPieceSource.SUFFIXES.length];
            for (int i = 0; i < variants.length; i++) variants[i] = ConnectedPieceSource.pieceId(base, ConnectedPieceSource.SUFFIXES[i]);
            for (BlockState state : pair[0].getStateDefinition().getPossibleStates()) {
                ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
                BakedModel baked = event.getModels().get(key);
                if (baked != null && !(baked instanceof ConnectedTextureModel)) {
                    event.getModels().put(key, new PaneConnectedTextureModel(baked, base, variants));
                }
            }
        }
    }

    /** La familia de construcción ({@code buildingFamilies}) de ese bloque: su grupo y su muro. */
    private static void connectFamily(ModelEvent.ModifyBakingResult event, DeferredBlock<Block> block, boolean redrawnInside) {
        for (ModBlocks.ConcreteFamily fam : ModBlocks.buildingFamilies()) {
            if (fam.block() == block) {
                connectFamily(event, fam, redrawnInside);
                return;
            }
        }
    }

    private static void connectFamily(ModelEvent.ModifyBakingResult event, ModBlocks.ConcreteFamily fam,
                                      boolean redrawnInside) {
        connectShapes(event, fam.name(), fam.block().get(), fam.slab().get(), fam.stairs().get(), redrawnInside);
        frameWall(event, fam.name(), fam.wall().get());
    }

    /**
     * Ancho del marco de cada textura, {arriba, derecha, abajo, izquierda}: debe coincidir con su perfil de
     * {@code tools/gen_connected_textures.py}.
     */
    private static int[] frameWidths(String name) {
        return switch (name) {
            case "cut_katchin" -> new int[]{3, 3, 3, 3};
            case "polished_hfil_pale_stone", "polished_hfil_scorched_stone",
                 "polished_hfil_janemba_blue_mass" -> new int[]{1, 1, 1, 1};
            case "polished_hfil_void_stone" -> new int[]{1, 1, 2, 2};
            case "polished_hfil_corrupted_flesh" -> new int[]{1, 1, 2, 1};
            default -> new int[]{2, 2, 2, 2}; // piedra sagrada pulida y concreto estructural
        };
    }

    private static ResourceLocation baseTexture(String name) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, com.hmc.zenkai.util.AssetPaths.block(name));
    }

    private static ResourceLocation[] pieces(ResourceLocation base, boolean redrawnInside) {
        String[] suffix = redrawnInside
                ? new String[]{"_ct_h", "_ct_v", "_ct_corner", "_ct_full", "_ct_none"}
                : new String[]{"_ct_h", "_ct_v", "_ct_corner", "_ct_full"};
        ResourceLocation[] variants = new ResourceLocation[suffix.length];
        for (int i = 0; i < suffix.length; i++) variants[i] = base.withSuffix(suffix[i]);
        return variants;
    }

    /**
     * Escaleras que se unen solo entre sí (katchin cortado, petición del usuario 2026-12-05): el marco sigue la
     * forma real de cada superficie, con cualquier escalera del mismo bloque (recta, de esquina, invertida) cuya cara
     * quede en el mismo plano ({@link ShapeConnectedTextureModel}).
     */
    private static void connectStairs(ModelEvent.ModifyBakingResult event, String name, Block stairs,
                                      boolean redrawnInside) {
        ResourceLocation base = baseTexture(name);
        wrapShape(event, stairs, base, pieces(base, redrawnInside), state -> state.is(stairs), true, frameWidths(name));
    }

    /**
     * Piedras pulidas y concreto estructural: bloque, slab y escaleras del MISMO material o color se unen entre sí
     * allí donde su superficie sigue en el mismo plano; otro material o color, igual que cualquier otro bloque, deja el marco. Como en las escaleras, el marco
     * va solo por las aristas salientes (tampoco entre un suelo y una pared del mismo color).
     */
    private static void connectShapes(ModelEvent.ModifyBakingResult event, String name, Block block, Block slab,
                                      Block stairs, boolean redrawnInside) {
        ResourceLocation base = baseTexture(name);
        ResourceLocation[] variants = pieces(base, redrawnInside);
        int[] frame = frameWidths(name);
        Predicate<BlockState> group = state -> state.is(block) || state.is(slab) || state.is(stairs);
        // El bloque entero sin caras parciales: la lámina imitadora lo copia y sus cantos de 1 px no se remapean.
        wrapShape(event, block, base, variants, group, false, frame);
        wrapShape(event, slab, base, variants, group, true, frame);
        wrapShape(event, stairs, base, variants, group, true, frame);
    }

    private static void wrapShape(ModelEvent.ModifyBakingResult event, Block block, ResourceLocation base,
                                  ResourceLocation[] variants, Predicate<BlockState> group, boolean framedParts,
                                  int[] frame) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = event.getModels().get(key);
            if (baked != null && !(baked instanceof ConnectedTextureModel)) {
                event.getModels().put(key, new ShapeConnectedTextureModel(baked, base, variants, group, framedParts, frame));
            }
        }
    }

    /**
     * Muro de una textura con marco (petición del usuario 2026-12-05: el muro vanilla recorta el centro de la
     * textura y el marco salía cortado o no salía). No se une con vecinos: el poste y la cabeza de cada brazo
     * llevan su marco entero y los brazos son una banda continua con marco arriba y abajo
     * ({@link ConnectedTextureModel} con caras parciales enmarcadas y uniones por geometría).
     */
    private static void frameWall(ModelEvent.ModifyBakingResult event, String name, Block wall) {
        ResourceLocation base = baseTexture(name);
        // Sin piezas «none»: en una cara sin vecinos unidos los cuadrantes sueltos usan la base.
        ResourceLocation[] variants = pieces(base, false);
        int[] frame = frameWidths(name);
        for (BlockState state : wall.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = event.getModels().get(key);
            if (baked != null && !(baked instanceof ConnectedTextureModel)) {
                event.getModels().put(key, new WallConnectedTextureModel(baked, base, variants, frame));
            }
        }
    }

    /** El bloque se une con el bloque; el slab con slabs del mismo tipo (y sin unirse en vertical salvo el doble). */
    private static void connect(ModelEvent.ModifyBakingResult event, String name, Block block, Block slab,
                                boolean redrawnInside) {
        ResourceLocation base = baseTexture(name);
        ResourceLocation[] variants = pieces(base, redrawnInside);
        wrap(event, block, base, variants, (self, other) -> other.is(block), (s, d) -> true, false, false);
        wrap(event, slab, base, variants,
                (self, other) -> other.is(slab) && other.getValue(SlabBlock.TYPE) == self.getValue(SlabBlock.TYPE),
                // Un slab suelto no se une en vertical: entre dos slabs inferiores apilados queda medio bloque de hueco.
                (s, d) -> d.getAxis() != Direction.Axis.Y || s.getValue(SlabBlock.TYPE) == SlabType.DOUBLE,
                // Lateral con el marco arriba y abajo (ConnectedTextureModel#framedParts).
                true, false);
    }

    private static void wrap(ModelEvent.ModifyBakingResult event, Block block, ResourceLocation base,
                             ResourceLocation[] variants, BiPredicate<BlockState, BlockState> connects,
                             BiPredicate<BlockState, Direction> allowsDirection, boolean framedParts,
                             boolean geometricJoins) {
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            ModelResourceLocation key = BlockModelShaper.stateToModelLocation(state);
            BakedModel baked = event.getModels().get(key);
            if (baked != null && !(baked instanceof ConnectedTextureModel)) {
                event.getModels().put(key, new ConnectedTextureModel(baked, base, variants, connects, allowsDirection,
                        framedParts, geometricJoins));
            }
        }
    }
}
