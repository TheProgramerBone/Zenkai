package com.hmc.zenkai.content.block;

import com.hmc.zenkai.compat.create.CopycatSymmetry;
import com.hmc.zenkai.content.blockentity.CopycatSheetBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.util.StringRepresentable;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FlowingFluid;
import com.hmc.zenkai.registry.ModFluids;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Lámina imitadora (petición del usuario 2026-12-05): una lámina de 1 px, como una alfombra, que se pega a
 * cualquier cara (piso, techo o pared) y copia la textura de un bloque. MULTICARA, como el liquen brillante: un solo
 * bloque (una copia, una luz, un fluido) puede llevar lámina en cualquier combinación de sus 6 lados (esquina de dos
 * muros, muro + piso…). Se añade una cara con clic derecho con otra lámina contra el otro lado del mismo hueco
 * ({@link #canBeReplaced}); al romperla suelta una lámina por cara.
 *
 * <ul>
 *   <li><b>Copiar:</b> clic derecho con un bloque en la mano sobre una lámina VACÍA (el bloque no se gasta). Solo
 *       cubos completos sin block entity. Sobre una lámina ya copiada el clic coloca el bloque como siempre (así
 *       se puede construir encima de un suelo de láminas sin cambiarle la textura por accidente); para cambiarla,
 *       primero se limpia.</li>
 *   <li><b>Limpiar:</b> cualquier llave (la del mod o el tag {@code c:tools/wrench}, en cualquier modo; {@code WrenchEvents}) o Shift + clic con la mano vacía.</li>
 *   <li><b>Luz:</b> si el bloque copiado emite luz, la lámina emite la misma. Va en el {@code AuxiliaryLightManager}
 *       de NeoForge (lo escribe el block entity, como los copycats de Create) y no en el estado: con las 6 caras, una
 *       propiedad de luz de 16 valores llevaba el bloque a más de 36 000 estados.</li>
 *   <li><b>Fluidos:</b> anegable con agua, lava o cualquier fluido del mod, uno a la vez ({@link #FLUID}); {@code forceSolidOn} hace que ningún fluido la arrastre
 *       (una alfombra se rompe porque no «bloquea el movimiento»). Solo anegan las FUENTES; el fluido que corre ni entra ni la rompe.</li>
 *   <li>Al romperse suelta la lámina limpia (la copia no viaja en el ítem).</li>
 * </ul>
 */
public class CopycatSheetBlock extends Block implements EntityBlock, LiquidBlockContainer, BucketPickup {

    /**
     * Lado de la celda al que va pegada cada lámina: DOWN = en el piso, UP = en el techo, horizontal = en esa pared. Son
     * las mismas propiedades que el liquen ({@code PipeBlock.PROPERTY_BY_DIRECTION}), así la tabla de botín por caras
     * de vanilla ({@code createMultifaceBlockDrops}) las reconoce. Al menos una siempre está activa.
     */
    public static final Map<Direction, BooleanProperty> FACES = PipeBlock.PROPERTY_BY_DIRECTION;
    /**
     * Fluido que anega la lámina (petición del usuario 2026-12-05): agua, lava y los seis fluidos del mod. UNA sola
     * propiedad y no un booleano por fluido: así son excluyentes por construcción (el juego lee el fluido de una posición
     * con {@code getFluidState} del estado, y un estado da un solo fluido). Solo la lámina; los slabs y escaleras siguen
     * con el agua de vanilla.
     */
    public static final EnumProperty<SheetFluid> FLUID = EnumProperty.create("fluid", SheetFluid.class);
    /**
     * ¿Tapa la cara del bloque de apoyo (y los cantos de las láminas vecinas)? Sí con la plantilla y con una copia
     * opaca; no con cristal, hojas o hielo, que dejan ver lo de detrás. En el ESTADO y no en el block entity porque
     * la oclusión de caras de vanilla solo mira el estado (y lo cachea por estado). Ahorro pedido por el usuario
     * 2026-12-05: sin esto, debajo de cada lámina se dibujaba también la cara del suelo (casi el doble de caras en un
     * piso de láminas). El atajo de NeoForge ({@code hidesNeighborFace}) no sirve: solo deja tapar caras de bloques que
     * NO están en la capa sólida ({@code supportsExternalFaceHiding}), y el apoyo casi siempre lo está.
     */
    public static final BooleanProperty OPAQUE = BooleanProperty.create("opaque");
    /**
     * Copia de lana (o de cualquier bloque con los tags de vibración, p. ej. lana de otros mods), petición del usuario
     * 2026-12-05: la lámina hace lo que la lana contra el warden y los sensores de sculk —pisarla no vibra
     * ({@code DAMPENS_VIBRATIONS}, en {@link CopycatSheetEvents}) y corta la vibración que la atraviesa
     * ({@code OCCLUDES_VIBRATION_SIGNALS}, {@code mixin/VibrationOcclusionMixin}). NO arde, ni con lana copiada
     * (preferencia del usuario: la lámina es un revestimiento). En el ESTADO:
     * los tags son por bloque y la oclusión de vibraciones solo recibe el estado.
     */
    public static final BooleanProperty MUFFLED = BooleanProperty.create("muffled");

    /** Grosor de la lámina: 1 px, como una alfombra. */
    public static final double THICKNESS = 1.0 / 16.0;

    /** Forma de cada lámina según el lado al que va pegada. */
    private static final Map<Direction, VoxelShape> FACE_SHAPES = new EnumMap<>(Direction.class);
    /** Unión por máscara de caras (bit = {@code Direction.get3DDataValue()}). */
    private static final VoxelShape[] SHAPES = new VoxelShape[64];
    static {
        double t = THICKNESS * 16;
        FACE_SHAPES.put(Direction.DOWN, Block.box(0, 0, 0, 16, t, 16));
        FACE_SHAPES.put(Direction.UP, Block.box(0, 16 - t, 0, 16, 16, 16));
        FACE_SHAPES.put(Direction.NORTH, Block.box(0, 0, 0, 16, 16, t));
        FACE_SHAPES.put(Direction.SOUTH, Block.box(0, 0, 16 - t, 16, 16, 16));
        FACE_SHAPES.put(Direction.WEST, Block.box(0, 0, 0, t, 16, 16));
        FACE_SHAPES.put(Direction.EAST, Block.box(16 - t, 0, 0, 16, 16, 16));
        for (int m = 0; m < 64; m++) {
            VoxelShape shape = Shapes.empty();
            for (Direction d : Direction.values()) {
                if ((m & (1 << d.get3DDataValue())) != 0) shape = Shapes.or(shape, FACE_SHAPES.get(d));
            }
            SHAPES[m] = shape;
        }
    }

    public CopycatSheetBlock(Properties props) {
        super(props);
        BlockState def = stateDefinition.any();
        for (BooleanProperty p : FACES.values()) def = def.setValue(p, false);
        registerDefaultState(def.setValue(FACES.get(Direction.DOWN), true)
                .setValue(FLUID, SheetFluid.NONE).setValue(OPAQUE, true).setValue(MUFFLED, false));
    }

    /** ¿Lleva lámina pegada al lado {@code side}? */
    public static boolean hasFace(BlockState state, Direction side) {
        return state.getValue(FACES.get(side));
    }

    private static int faceMask(BlockState state) {
        int m = 0;
        for (Direction d : Direction.values()) {
            if (hasFace(state, d)) m |= 1 << d.get3DDataValue();
        }
        return m;
    }

    public static Properties sheetProperties() {
        // Se mina como una alfombra (0,1, a mano y soltando el ítem: cómodo para remodelar, pedido del usuario
        // 2026-12-05) pero aguanta explosiones como la piedra (6). forceSolidOn: los fluidos no la arrastran.
        // Ocluye según OPAQUE (getOcclusionShape): con cristal copiado el bloque de detrás se sigue viendo.
        return Properties.of()
                .strength(0.1f, 6.0f)
                .sound(SoundType.STONE)
                .forceSolidOn()
                // Luz del fluido de dentro (lava 15, Ki 12); la del bloque copiado va en getLightEmission.
                .lightLevel(s -> s.getValue(FLUID).light());
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACES.values().toArray(new BooleanProperty[0]));
        builder.add(FLUID, OPAQUE, MUFFLED);
    }

    // ── Luz del bloque copiado (AuxiliaryLightManager) ───────────────────────

    @Override
    public boolean hasDynamicLightEmission(BlockState state) {
        return true;
    }

    /** La mayor entre la del bloque copiado (la guarda el block entity en el gestor de luz) y la del fluido. */
    @Override
    public int getLightEmission(BlockState state, BlockGetter level, BlockPos pos) {
        int fluid = state.getValue(FLUID).light();
        var aux = level.getAuxLightManager(pos);
        return aux == null ? fluid : Math.max(fluid, aux.getLightAt(pos));
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES[faceMask(state)];
    }

    /** Forma de oclusión: las láminas enteras si son opacas; vacía si copia algo transparente. */
    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPAQUE) ? SHAPES[faceMask(state)] : Shapes.empty();
    }

    /**
     * Cantos entre láminas del mismo plano: nunca se dibujan, como las caras entre dos bloques de cristal. Con una copia
     * opaca ya los quita la oclusión, pero con cristal la oclusión es vacía y el canto vecino se veía A TRAVÉS de la cara
     * de arriba como una raya oscura en cada costura (cruz en un 2x2 de cristal con textura conectada, visto por el
     * usuario el 2026-12-05). Sin nivel aquí no se puede comparar la copia: basta con las mismas caras. En la dirección
     * {@code dir} se dibujan los cantos de las láminas perpendiculares y la espalda de la lámina pegada a ese lado: se
     * salta si no hay lámina pegada a ese lado y la vecina tiene, al menos, cada lámina perpendicular de esta.
     */
    @Override
    protected boolean skipRendering(BlockState state, BlockState adjacent, Direction dir) {
        if (adjacent.getBlock() == this && !hasFace(state, dir)) {
            boolean covered = true;
            for (Direction a : Direction.values()) {
                if (a.getAxis() != dir.getAxis() && hasFace(state, a) && !hasFace(adjacent, a)) { covered = false; break; }
            }
            if (covered) return true;
        }
        return super.skipRendering(state, adjacent, dir);
    }

    // ── Colocar y añadir caras ───────────────────────────────────────────────

    /**
     * Lado de la celda al que irá la lámina: el de la cara clicada (clic en el techo del bloque de abajo → piso). Agachado
     * sobre una PARED (petición del usuario 2026-12-05), como un slab: la mitad de arriba del clic la pone en el techo
     * del hueco y la de abajo en el piso; así se cubre un piso o un techo pegado a un muro sin bloque debajo ni encima.
     */
    private static Direction attachSide(BlockPlaceContext ctx) {
        Direction clicked = ctx.getClickedFace();
        if (clicked.getAxis().isHorizontal() && ctx.getPlayer() != null && ctx.getPlayer().isSecondaryUseActive()) {
            double y = ctx.getClickLocation().y - ctx.getClickedPos().getY();
            return y > 0.5 ? Direction.UP : Direction.DOWN;
        }
        return clicked.getOpposite();
    }

    /**
     * Con otra lámina en la mano, el hueco se «reemplaza» (se le añade una cara) si le falta la lámina de ese lado. La
     * comprobación de igualdad descarta la llamada que hace el constructor de {@code BlockPlaceContext} sobre el bloque
     * CLICADO (con la posición del vecino todavía): sin ella, clicar el canto de una lámina le añadiría una cara a ella.
     */
    @Override
    protected boolean canBeReplaced(BlockState state, BlockPlaceContext ctx) {
        if (!ctx.getItemInHand().is(asItem())) return false;
        if (ctx.getLevel().getBlockState(ctx.getClickedPos()) != state) return false;
        return !hasFace(state, attachSide(ctx));
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction side = attachSide(ctx);
        BlockState here = ctx.getLevel().getBlockState(ctx.getClickedPos());
        if (here.is(this)) {
            // Cara nueva en una lámina existente: misma copia, luz y fluido (es el mismo bloque).
            return hasFace(here, side) ? null : here.setValue(FACES.get(side), true);
        }
        BlockState state = defaultBlockState().setValue(FACES.get(Direction.DOWN), false);
        return state.setValue(FACES.get(side), true)
                .setValue(FLUID, SheetFluid.of(ctx.getLevel().getFluidState(ctx.getClickedPos()).getType()));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        Fluid fluid = state.getValue(FLUID).fluid();
        if (fluid != Fluids.EMPTY) level.scheduleTick(pos, fluid, fluid.getTickDelay(level));
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        Fluid fluid = state.getValue(FLUID).fluid();
        return fluid instanceof FlowingFluid flowing ? flowing.getSource(false) : super.getFluidState(state);
    }

    // ── Fluidos (anegar y vaciar con cubo) ───────────────────────────────────

    /** Solo una fuente de la lista y solo si está vacía: una lámina con lava no acepta agua (sin mezclas). */
    @Override
    public boolean canPlaceLiquid(@Nullable Player player, BlockGetter level, BlockPos pos, BlockState state, Fluid fluid) {
        return state.getValue(FLUID) == SheetFluid.NONE && SheetFluid.of(fluid) != SheetFluid.NONE;
    }

    @Override
    public boolean placeLiquid(LevelAccessor level, BlockPos pos, BlockState state, FluidState fluidState) {
        SheetFluid f = SheetFluid.of(fluidState.getType());
        if (state.getValue(FLUID) != SheetFluid.NONE || f == SheetFluid.NONE) return false;
        if (!level.isClientSide()) {
            level.setBlock(pos, state.setValue(FLUID, f), Block.UPDATE_ALL);
            level.scheduleTick(pos, fluidState.getType(), fluidState.getType().getTickDelay(level));
        }
        return true;
    }

    @Override
    public ItemStack pickupBlock(@Nullable Player player, LevelAccessor level, BlockPos pos, BlockState state) {
        Fluid fluid = state.getValue(FLUID).fluid();
        if (fluid == Fluids.EMPTY) return ItemStack.EMPTY;
        level.setBlock(pos, state.setValue(FLUID, SheetFluid.NONE), Block.UPDATE_ALL);
        if (!state.canSurvive(level, pos)) level.destroyBlock(pos, true);
        return new ItemStack(fluid.getBucket());
    }

    @Override
    public Optional<SoundEvent> getPickupSound() {
        return Fluids.WATER.getPickupSound();
    }

    @Override
    public Optional<SoundEvent> getPickupSound(BlockState state) {
        return state.getValue(FLUID).fluid().getPickupSound();
    }

    /**
     * Fluidos que caben en la lámina. La luz va fija aquí y no se lee del {@code FluidType}: la luz de cada estado se
     * calcula al construir el bloque, antes de que existan los fluidos del mod (el Ki da 12, como su {@code FluidType}).
     * El fluido de dentro es inerte para las reacciones de {@code FluidReactions} (las hace el bloque de fluido); lo que
     * se derrama de la lámina sí reacciona.
     */
    public enum SheetFluid implements StringRepresentable {
        NONE("none", 0, () -> Fluids.EMPTY),
        WATER("water", 0, () -> Fluids.WATER),
        LAVA("lava", 15, () -> Fluids.LAVA),
        HEALING_WATER("healing_water", 0, () -> ModFluids.HEALING_WATER.get()),
        BOILING_WATER("boiling_water", 0, () -> ModFluids.HFIL_BOILING_WATER.get()),
        KI_BASE("ki_base", 12, () -> ModFluids.KI_BASE.source().get()),
        KI_SUPER("ki_super", 12, () -> ModFluids.KI_SUPER.source().get()),
        KI_DIVINE("ki_divine", 12, () -> ModFluids.KI_DIVINE.source().get()),
        KI_LEGENDARY("ki_legendary", 12, () -> ModFluids.KI_LEGENDARY.source().get());

        private final String name;
        private final int light;
        private final Supplier<Fluid> fluid;

        SheetFluid(String name, int light, Supplier<Fluid> fluid) {
            this.name = name;
            this.light = light;
            this.fluid = fluid;
        }

        public Fluid fluid() {
            return fluid.get();
        }

        public int light() {
            return light;
        }

        /** Solo FUENTES (como el agua en vanilla: el agua que corre no anega); NONE si no está en la lista. */
        public static SheetFluid of(Fluid f) {
            if (f == Fluids.EMPTY) return NONE;
            for (SheetFluid s : values()) {
                if (s != NONE && s.fluid() == f) return s;
            }
            return NONE;
        }

        @Override
        public String getSerializedName() {
            return name;
        }
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        BlockState out = state;
        for (Direction d : Direction.Plane.HORIZONTAL) out = out.setValue(FACES.get(rot.rotate(d)), hasFace(state, d));
        return out;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState out = state;
        for (Direction d : Direction.Plane.HORIZONTAL) out = out.setValue(FACES.get(mirror.mirror(d)), hasFace(state, d));
        return out;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CopycatSheetBlockEntity(pos, state);
    }

    // ── Copiar y limpiar ─────────────────────────────────────────────────────

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof BlockItem item)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(level.getBlockEntity(pos) instanceof CopycatSheetBlockEntity be) || be.copied() != null) {
            // Ya copiada: el bloque de la mano se coloca como siempre.
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        BlockState target = item.getBlock().defaultBlockState();
        if (!canCopy(target, level, pos)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            copyInto(level, pos, be, target, player);
            // Varita de simetría de Create: la misma copia en las láminas VACÍAS de las posiciones espejo.
            for (BlockPos m : CopycatSymmetry.mirrored(level, player, pos, state)) {
                if (level.getBlockState(m).getBlock() instanceof CopycatSheetBlock
                        && level.getBlockEntity(m) instanceof CopycatSheetBlockEntity other && other.copied() == null
                        && canCopy(target, level, m)) {
                    copyInto(level, m, other, target, player);
                }
            }
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void copyInto(Level level, BlockPos pos, CopycatSheetBlockEntity be, BlockState target, Player player) {
        BlockState state = level.getBlockState(pos);
        level.setBlock(pos, state.setValue(OPAQUE, target.isSolidRender(level, pos))
                .setValue(MUFFLED, muffles(target)), Block.UPDATE_ALL);
        be.setCopied(target);
        SoundType sound = target.getSoundType(level, pos, player);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        return clear(level, pos, player) ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
    }

    /**
     * Devuelve la lámina a su plantilla, y con la varita de simetría de Create también las láminas espejo. ¿Tenía algo
     * copiado? (también en el cliente, para el resultado del clic).
     */
    public static boolean clear(Level level, BlockPos pos, @Nullable Player player) {
        if (!(level.getBlockEntity(pos) instanceof CopycatSheetBlockEntity be) || be.copied() == null) return false;
        if (level.isClientSide) return true;
        if (player != null) {
            for (BlockPos m : CopycatSymmetry.mirrored(level, player, pos, level.getBlockState(pos))) {
                if (level.getBlockState(m).getBlock() instanceof CopycatSheetBlock) clearOne(level, m);
            }
        }
        clearOne(level, pos);
        return true;
    }

    private static void clearOne(Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof CopycatSheetBlockEntity be) || be.copied() == null) return;
        BlockState old = be.copied();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof CopycatSheetBlock) {
            level.setBlock(pos, state.setValue(OPAQUE, true).setValue(MUFFLED, false), Block.UPDATE_ALL);
        }
        be.setCopied(null);
        SoundType sound = old.getSoundType(level, pos, null);
        level.playSound(null, pos, sound.getBreakSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1f) / 2f, sound.getPitch() * 0.8f);
    }

    /**
     * Solo cubos completos que se dibujan con modelo y sin block entity (un cofre, una máquina o una cama no
     * tienen una cara que copiar), y nunca otra lámina.
     */
    public static boolean canCopy(BlockState target, BlockGetter level, BlockPos pos) {
        if (target.isAir() || target.getBlock() instanceof CopycatSheetBlock) return false;
        if (target.hasBlockEntity() || target.getRenderShape() != RenderShape.MODEL) return false;
        return Block.isShapeFullBlock(target.getShape(level, pos));
    }

    /** ¿El bloque copiado amortigua vibraciones como la lana? */
    public static boolean muffles(BlockState target) {
        return target.is(BlockTags.OCCLUDES_VIBRATION_SIGNALS) || target.is(BlockTags.DAMPENS_VIBRATIONS);
    }

    /** Lámina de lana que amortigua vibraciones ({@link #MUFFLED}). */
    public static boolean isMuffled(BlockState state) {
        return state.getBlock() instanceof CopycatSheetBlock && state.getValue(MUFFLED);
    }

    /** El sonido del bloque copiado (pisar, romper). */
    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        if (level.getBlockEntity(pos) instanceof CopycatSheetBlockEntity be && be.copied() != null) {
            return be.copied().getSoundType(level, pos, entity);
        }
        return super.getSoundType(state, level, pos, entity);
    }
}
