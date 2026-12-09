package com.hmc.zenkai.content.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Base de las máquinas de DOS alturas con puerta en las que se mete un ocupante de pie (0.7.2: sacada de la cámara de
 * contención de ki al hacer el tanque de recuperación, para no copiar sus ~150 líneas de colocación y colisión). La mitad
 * inferior lleva el block entity; la superior ocupa su celda, da la colisión de arriba y presta sus caras (las
 * capabilities se registran por BLOQUE y cada mitad busca la de abajo con {@link #lowerPos}). El candado
 * (MachineLockEvents) y la telemetría (MachineReadouts) también leen la mitad de abajo a través de esta clase.
 *
 * Colocación y rotura de las dos mitades con el patrón de DoorBlock. PUERTA en OPEN (las dos mitades).
 *
 * COLISIÓN. Cerrada: bloque macizo para quien está fuera y HUECO para quien ya está dentro de su columna (al ocupante lo
 * sujeta el block entity, no las paredes: las formas con escala no caben en un hueco de paredes finas y el empuje de
 * «estás dentro de un bloque» las expulsaría). Abierta: solo los dos costados y la espalda, sin suelo ni techo, para que
 * un jugador de 1,8 o una vaca de 0,9 entren andando a ras del suelo.
 */
public abstract class TwoTallMachineBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

    /** Paredes con la puerta abierta, por orientación del frente. Costados de medio píxel: una vaca mide 0,9. */
    private static final java.util.Map<Direction, VoxelShape> OPEN_SHAPES = new java.util.EnumMap<>(Direction.class);
    static {
        VoxelShape west = Block.box(0, 0, 0, 0.5, 16, 16), east = Block.box(15.5, 0, 0, 16, 16, 16);
        VoxelShape north = Block.box(0, 0, 0, 16, 16, 0.5), south = Block.box(0, 0, 15.5, 16, 16, 16);
        OPEN_SHAPES.put(Direction.NORTH, Shapes.or(west, east, Block.box(0, 0, 15, 16, 16, 16)));
        OPEN_SHAPES.put(Direction.SOUTH, Shapes.or(west, east, Block.box(0, 0, 0, 16, 16, 1)));
        OPEN_SHAPES.put(Direction.WEST, Shapes.or(north, south, Block.box(15, 0, 0, 16, 16, 16)));
        OPEN_SHAPES.put(Direction.EAST, Shapes.or(north, south, Block.box(0, 0, 0, 1, 16, 16)));
    }

    protected TwoTallMachineBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(HALF, DoubleBlockHalf.LOWER)
                .setValue(OPEN, false));
    }

    /** Las subclases que añadan propiedades llaman a super y luego añaden las suyas. */
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, HALF, OPEN);
    }

    /** Posición de la mitad inferior (la del block entity) a partir de cualquiera de las dos. */
    public static BlockPos lowerPos(BlockState state, BlockPos pos) {
        return state.getValue(HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos;
    }

    /** ¿Es la mitad de abajo (la que tiene block entity y ticker)? */
    public static boolean isLower(BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    // ── Colocación y rotura de las dos mitades (patrón de DoorBlock) ─────────

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        Level level = ctx.getLevel();
        if (pos.getY() >= level.getMaxBuildHeight() - 1 || !level.getBlockState(pos.above()).canBeReplaced(ctx)) {
            return null;
        }
        // getOpposite: el frente (la puerta de cristal) mira AL jugador que la coloca.
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    /** Estado de la mitad superior al colocar (las subclases apagan aquí sus propiedades de la de abajo). */
    protected BlockState upperState(BlockState lower) {
        return lower.setValue(HALF, DoubleBlockHalf.UPPER);
    }

    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable LivingEntity placer, @NotNull ItemStack stack) {
        level.setBlock(pos.above(), upperState(state), 3);
    }

    /** Si desaparece una mitad, la otra se va con ella. */
    @Override
    protected @NotNull BlockState updateShape(@NotNull BlockState state, @NotNull Direction dir,
                                              @NotNull BlockState neighbor, @NotNull LevelAccessor level,
                                              @NotNull BlockPos pos, @NotNull BlockPos neighborPos) {
        DoubleBlockHalf half = state.getValue(HALF);
        boolean towardsOther = dir.getAxis() == Direction.Axis.Y
                && (half == DoubleBlockHalf.LOWER) == (dir == Direction.UP);
        if (towardsOther && !(neighbor.is(this) && neighbor.getValue(HALF) != half)) {
            return Blocks.AIR.defaultBlockState();
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    @Override
    protected boolean canSurvive(@NotNull BlockState state, @NotNull LevelReader level, @NotNull BlockPos pos) {
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER) return true;
        BlockState below = level.getBlockState(pos.below());
        return below.is(this) && below.getValue(HALF) == DoubleBlockHalf.LOWER;
    }

    /**
     * Rompiendo la mitad SUPERIOR en creativo, la inferior se quita sin soltar el ítem (lo que hace vanilla con puertas y
     * plantas altas). En supervivencia la tabla de botín solo suelta por la mitad inferior, que cae sola por updateShape.
     */
    @Override
    public @NotNull BlockState playerWillDestroy(@NotNull Level level, @NotNull BlockPos pos,
                                                 @NotNull BlockState state, @NotNull Player player) {
        if (!level.isClientSide && player.isCreative() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos below = pos.below();
            BlockState lower = level.getBlockState(below);
            if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
                level.setBlock(below, Blocks.AIR.defaultBlockState(), 35);
                level.levelEvent(player, 2001, below, Block.getId(lower));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected @NotNull BlockState rotate(@NotNull BlockState state, @NotNull Rotation rot) {
        return state.setValue(FACING, rot.rotate(state.getValue(FACING)));
    }

    @Override
    protected @NotNull BlockState mirror(@NotNull BlockState state, @NotNull Mirror mirror) {
        Direction facing = state.getValue(FACING);
        return state.setValue(FACING, mirror.getRotation(facing).rotate(facing));
    }

    // ── Forma ────────────────────────────────────────────────────────────────

    @Override
    protected @NotNull VoxelShape getCollisionShape(@NotNull BlockState state, @NotNull BlockGetter level,
                                                    @NotNull BlockPos pos, @NotNull CollisionContext ctx) {
        if (state.getValue(OPEN)) return OPEN_SHAPES.get(state.getValue(FACING));
        if (ctx instanceof EntityCollisionContext ecc && ecc.getEntity() != null
                && isInsideColumn(ecc.getEntity(), lowerPos(state, pos))) {
            return Shapes.empty();
        }
        return Shapes.block();
    }

    /** ¿El centro de la entidad está dentro de la columna de dos bloques de la máquina? */
    public static boolean isInsideColumn(Entity e, BlockPos lower) {
        AABB column = new AABB(lower.getX(), lower.getY(), lower.getZ(),
                lower.getX() + 1.0, lower.getY() + 2.0, lower.getZ() + 1.0);
        return column.contains(e.getX(), e.getY() + 0.01, e.getZ());
    }

    /** El cristal deja pasar la luz: sin esto el ocupante se vería a oscuras. */
    @Override
    protected boolean propagatesSkylightDown(@NotNull BlockState state, @NotNull BlockGetter level,
                                             @NotNull BlockPos pos) {
        return true;
    }

    @Override
    protected float getShadeBrightness(@NotNull BlockState state, @NotNull BlockGetter level,
                                       @NotNull BlockPos pos) {
        return 1.0f;
    }

    /** El ítem que se suelta lleva el estado de la máquina ({@code MachineState}). */
    @Override
    protected @org.jetbrains.annotations.NotNull java.util.List<net.minecraft.world.item.ItemStack> getDrops(
            @org.jetbrains.annotations.NotNull net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.level.storage.loot.LootParams.@org.jetbrains.annotations.NotNull Builder params) {
        return com.hmc.zenkai.feature.machinestate.MachineState.stamp(this, super.getDrops(state, params),
                params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY));
    }
}
