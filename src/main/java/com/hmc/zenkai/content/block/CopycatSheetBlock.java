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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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
 * cualquier cara (piso, techo o pared) y copia la textura de un bloque.
 *
 * <ul>
 *   <li><b>Copiar:</b> clic derecho con un bloque en la mano sobre una lámina VACÍA (el bloque no se gasta). Solo
 *       cubos completos sin block entity. Sobre una lámina ya copiada el clic coloca el bloque como siempre (así
 *       se puede construir encima de un suelo de láminas sin cambiarle la textura por accidente); para cambiarla,
 *       primero se limpia.</li>
 *   <li><b>Limpiar:</b> cualquier llave (la del mod o el tag {@code c:tools/wrench}, en cualquier modo; {@code WrenchEvents}) o Shift + clic con la mano vacía.</li>
 *   <li><b>Luz:</b> si el bloque copiado emite luz, la lámina emite la misma ({@link #LIGHT}, en el estado y no
 *       en el block entity: el motor de luz lee el estado).</li>
 *   <li><b>Fluidos:</b> anegable con agua, como un slab; {@code forceSolidOn} hace que ningún fluido la arrastre
 *       (una alfombra se rompe porque no «bloquea el movimiento»). La lava y el Ki no entran ni la rompen.</li>
 *   <li>Al romperse suelta la lámina limpia (la copia no viaja en el ítem).</li>
 * </ul>
 */
public class CopycatSheetBlock extends Block implements EntityBlock, SimpleWaterloggedBlock {

    /** Hacia dónde mira la cara vista: UP = en el piso, DOWN = en el techo, horizontal = en una pared. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** Luz del bloque copiado (0 sin copia). */
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 15);
    /**
     * ¿Tapa la cara del bloque de apoyo (y los cantos de las láminas vecinas)? Sí con la plantilla y con una copia
     * opaca; no con cristal, hojas o hielo, que dejan ver lo de detrás. En el ESTADO y no en el block entity porque
     * la oclusión de caras de vanilla solo mira el estado (y lo cachea por estado). Ahorro pedido por el usuario
     * 2026-12-05: sin esto, debajo de cada lámina se dibujaba también la cara del suelo (casi el doble de caras en un
     * piso de láminas). El atajo de NeoForge ({@code hidesNeighborFace}) no sirve: solo deja tapar caras de bloques que
     * NO están en la capa sólida ({@code supportsExternalFaceHiding}), y el apoyo casi siempre lo está.
     */
    public static final BooleanProperty OPAQUE = BooleanProperty.create("opaque");

    /** Grosor de la lámina: 1 px, como una alfombra. */
    public static final double THICKNESS = 1.0 / 16.0;

    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<>(Direction.class);
    static {
        double t = THICKNESS * 16;
        SHAPES.put(Direction.UP, Block.box(0, 0, 0, 16, t, 16));
        SHAPES.put(Direction.DOWN, Block.box(0, 16 - t, 0, 16, 16, 16));
        SHAPES.put(Direction.SOUTH, Block.box(0, 0, 0, 16, 16, t));
        SHAPES.put(Direction.NORTH, Block.box(0, 0, 16 - t, 16, 16, 16));
        SHAPES.put(Direction.EAST, Block.box(0, 0, 0, t, 16, 16));
        SHAPES.put(Direction.WEST, Block.box(16 - t, 0, 0, 16, 16, 16));
    }

    public CopycatSheetBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.UP).setValue(WATERLOGGED, false).setValue(LIGHT, 0).setValue(OPAQUE, true));
    }

    public static Properties sheetProperties() {
        // Se mina como una alfombra (0,1, a mano y soltando el ítem: cómodo para remodelar, pedido del usuario
        // 2026-12-05) pero aguanta explosiones como la piedra (6). forceSolidOn: los fluidos no la arrastran.
        // Ocluye según OPAQUE (getOcclusionShape): con cristal copiado el bloque de detrás se sigue viendo.
        return Properties.of()
                .strength(0.1f, 6.0f)
                .sound(SoundType.STONE)
                .forceSolidOn()
                .lightLevel(s -> s.getValue(LIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, WATERLOGGED, LIGHT, OPAQUE);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPES.get(state.getValue(FACING));
    }

    /** Forma de oclusión: la lámina entera si es opaca; vacía si copia algo transparente. */
    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(OPAQUE) ? SHAPES.get(state.getValue(FACING)) : Shapes.empty();
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        // La lámina queda contra la cara clicada, mirando hacia fuera de ella.
        return defaultBlockState()
                .setValue(FACING, ctx.getClickedFace())
                .setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).getType() == Fluids.WATER);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction dir, BlockState neighbor, LevelAccessor level,
                                     BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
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
        level.setBlock(pos, state.setValue(LIGHT, Math.min(15, target.getLightEmission(level, pos)))
                .setValue(OPAQUE, target.isSolidRender(level, pos)), Block.UPDATE_ALL);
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
        if (state.hasProperty(LIGHT)) level.setBlock(pos, state.setValue(LIGHT, 0).setValue(OPAQUE, true), Block.UPDATE_ALL);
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

    /** El sonido del bloque copiado (pisar, romper). */
    @Override
    public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
        if (level.getBlockEntity(pos) instanceof CopycatSheetBlockEntity be && be.copied() != null) {
            return be.copied().getSoundType(level, pos, entity);
        }
        return super.getSoundType(state, level, pos, entity);
    }
}
