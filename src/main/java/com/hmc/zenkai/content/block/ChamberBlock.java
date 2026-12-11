package com.hmc.zenkai.content.block;

import com.hmc.zenkai.feature.chamber.ChamberFormation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Base de las CÁMARAS MULTIBLOQUE en las que se mete un ocupante de pie: la cámara de contención de ki y el tanque de
 * recuperación (0.7.2; diseño del usuario del 2026-12-09, §3.8 de pendientes-0.7.0). Sustituye a la antigua base de dos
 * mitades: ahora cada bloque es una PIEZA de 1x1x1 y las piezas iguales pegadas forman prismas de base cuadrada 1x1 a 3x3
 * y 2 a 4 de alto ({@link ChamberFormation}). Una pieza suelta, o lo que no cuadra, es inerte. La 1x1x2 es la cámara de
 * siempre: las ya colocadas (mitad de abajo y de arriba) cargan como dos piezas apiladas y se vuelven a formar solas.
 *
 * <b>Estado de bloque.</b> FACING (el frente de cristal, que es la puerta entera), OPEN y seis booleanos de unión: north,
 * east… = «la pieza de ese lado es de la MISMA cámara» (semántica de las vallas de vanilla: suelta, todo false). Los pone
 * la formación del servidor, así que el cliente sabe sin paquetes propios dónde está el bloque guía (la esquina de
 * abajo, oeste y norte: {@link #controllerPos}) y el tamaño ({@link #sizeAt}). Formada ⇔ unida arriba o abajo (el alto
 * mínimo es 2): no hace falta una propiedad más.
 *
 * <b>Colisión.</b> Cerrada: bloque macizo para quien está fuera y HUECO para quien ya está dentro de una cámara formada
 * (al ocupante lo sujeta el block entity, no las paredes: las formas con escala no caben entre paredes finas y el empuje
 * de «estás dentro de un bloque» las expulsaría). Abierta: solo las paredes de fuera que no son el frente (costados de
 * medio píxel: una vaca mide 0,9; espalda de 1 px), sin suelo ni techo, para entrar andando a ras del suelo.
 */
public abstract class ChamberBlock extends BaseEntityBlock {

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;

    private static final Map<Direction, BooleanProperty> JOIN = new EnumMap<>(Direction.class);
    static {
        JOIN.put(Direction.NORTH, NORTH);
        JOIN.put(Direction.EAST, EAST);
        JOIN.put(Direction.SOUTH, SOUTH);
        JOIN.put(Direction.WEST, WEST);
        JOIN.put(Direction.UP, UP);
        JOIN.put(Direction.DOWN, DOWN);
    }

    /** Pared de fuera, por lado, con la puerta abierta. La espalda (el lado opuesto al frente) es de 1 px. */
    private static final Map<Direction, VoxelShape> SIDE_WALL = new EnumMap<>(Direction.class);
    private static final Map<Direction, VoxelShape> BACK_WALL = new EnumMap<>(Direction.class);
    static {
        SIDE_WALL.put(Direction.NORTH, Block.box(0, 0, 0, 16, 16, 0.5));
        SIDE_WALL.put(Direction.SOUTH, Block.box(0, 0, 15.5, 16, 16, 16));
        SIDE_WALL.put(Direction.WEST, Block.box(0, 0, 0, 0.5, 16, 16));
        SIDE_WALL.put(Direction.EAST, Block.box(15.5, 0, 0, 16, 16, 16));
        BACK_WALL.put(Direction.NORTH, Block.box(0, 0, 0, 16, 16, 1));
        BACK_WALL.put(Direction.SOUTH, Block.box(0, 0, 15, 16, 16, 16));
        BACK_WALL.put(Direction.WEST, Block.box(0, 0, 0, 1, 16, 16));
        BACK_WALL.put(Direction.EAST, Block.box(15, 0, 0, 16, 16, 16));
    }

    protected ChamberBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH).setValue(OPEN, false)
                .setValue(NORTH, false).setValue(EAST, false).setValue(SOUTH, false)
                .setValue(WEST, false).setValue(UP, false).setValue(DOWN, false));
    }

    /** Las subclases que añadan propiedades llaman a super y luego añaden las suyas. */
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(FACING, OPEN, NORTH, EAST, SOUTH, WEST, UP, DOWN);
    }

    public static BooleanProperty joinProperty(Direction d) { return JOIN.get(d); }

    /** ¿La pieza de ese lado es de la misma cámara? */
    public static boolean joined(BlockState state, Direction d) {
        return state.getBlock() instanceof ChamberBlock && state.getValue(JOIN.get(d));
    }

    /** ¿Es parte de una cámara formada? (alto mínimo 2: unida arriba o abajo). */
    public static boolean isFormed(BlockState state) {
        return state.getBlock() instanceof ChamberBlock && (state.getValue(UP) || state.getValue(DOWN));
    }

    /**
     * Bloque guía de la cámara a la que pertenece {@code pos}: la esquina de abajo, oeste y norte (la que guarda tanque,
     * mejoras y sesión). Pieza suelta o inerte: ella misma. Vale en servidor y cliente: solo lee estados de bloque.
     */
    public static BlockPos controllerPos(BlockGetter level, BlockPos pos) {
        BlockPos p = pos;
        for (Direction d : new Direction[]{Direction.DOWN, Direction.WEST, Direction.NORTH}) {
            for (int i = 0; i < 4 && joined(level.getBlockState(p), d); i++) p = p.relative(d);
        }
        return p;
    }

    /** {ancho, alto} de la cámara cuyo bloque guía es {@code controller}; {1, 1} si es una pieza suelta. */
    public static int[] sizeAt(BlockGetter level, BlockPos controller) {
        int w = 1, h = 1;
        while (w < ChamberFormation.MAX_WIDTH && joined(level.getBlockState(controller.east(w - 1)), Direction.EAST)) w++;
        while (h < ChamberFormation.MAX_HEIGHT && joined(level.getBlockState(controller.above(h - 1)), Direction.UP)) h++;
        return new int[]{w, h};
    }

    /** Clic en una pieza suelta o sobrante: aviso de error (P6.1) con lo que hace falta para formar la cámara. */
    protected static void notifyIncomplete(net.minecraft.server.level.ServerPlayer sp) {
        com.hmc.zenkai.feature.notice.NoticePacket.send(sp,
                net.minecraft.network.chat.Component.translatable("messages.zenkai.chamber.incomplete"));
    }

    /**
     * Con un BLOQUE en la mano el clic derecho es «colocar», nunca «abrir la puerta»: sin esto una pieza no se podía poner
     * encima de otra porque el clic en la cámara lo consumía la puerta antes de que el ítem llegara a colocarse
     * (0.7.2, petición del usuario 2026-12-09). {@code SKIP_DEFAULT_BLOCK_INTERACTION} salta también {@code useWithoutItem},
     * y el ítem sigue su flujo normal de colocación. Las subclases llaman a esto ANTES de sus gestos con ítem (el cebo).
     */
    @Override
    protected net.minecraft.world.@NotNull ItemInteractionResult useItemOn(
            net.minecraft.world.item.@NotNull ItemStack stack, @NotNull BlockState state, @NotNull Level level,
            @NotNull BlockPos pos, net.minecraft.world.entity.player.@NotNull Player player,
            net.minecraft.world.@NotNull InteractionHand hand, net.minecraft.world.phys.@NotNull BlockHitResult hit) {
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem) {
            return net.minecraft.world.ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        return super.useItemOn(stack, state, level, pos, player, hand, hit);
    }

    /**
     * Clic derecho en una pieza que no es parte de una cámara formada: intenta ARMARLA (como el controlador de Oritech
     * con sus módulos). Con éxito suena y avisa del tamaño; si no, el aviso de qué falta.
     */
    protected static void tryAssemble(net.minecraft.server.level.ServerPlayer sp, Level level, BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece piece
                && ChamberFormation.assemble(piece)) {
            com.hmc.zenkai.feature.chamber.ChamberGroup g = piece.chamberGroup();
            level.playSound(null, pos, net.minecraft.sounds.SoundEvents.IRON_TRAPDOOR_CLOSE,
                    net.minecraft.sounds.SoundSource.BLOCKS, 1.0f, 0.8f);
            sp.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "messages.zenkai.chamber.assembled", g.width(), g.width(), g.height()), true);
        } else {
            notifyIncomplete(sp);
        }
    }

    /** La pieza puesta por un jugador espera al clic de armado (ver ChamberPiece#chamberManual). */
    @Override
    public void setPlacedBy(@NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState state,
                            @Nullable net.minecraft.world.entity.LivingEntity placer,
                            net.minecraft.world.item.@NotNull ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece p) {
            p.setChamberManual(true);
        }
    }

    // ── Colocación ───────────────────────────────────────────────────────────

    /**
     * El frente mira AL jugador que la coloca; pegada a otra pieza igual, copia su frente para que la cámara que se
     * forme mire hacia donde ya miraba (la formación usa además el del bloque guía, así que esto es solo comodidad).
     */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        for (Direction d : Direction.values()) {
            BlockState n = ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d));
            if (n.is(this)) { facing = n.getValue(FACING); break; }
        }
        return defaultBlockState().setValue(FACING, facing);
    }

    /**
     * Al quitar una pieza su cámara se deshace (ver {@link ChamberFormation#pieceRemoved}: se cierra la sesión, la pieza
     * se queda con SU parte del fluido y la FE, y si era el bloque guía las mejoras pasan a la siguiente pieza) y lo que
     * quede se vuelve a formar en el siguiente tick. Su parte del fluido y la FE pasa a otra pieza de la cámara. Después, lo
     * que la pieza tenga en sus ranuras cae al suelo, salvo que viaje dentro de su ítem ({@code MachineState}).
     */
    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                            @NotNull BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && !level.isClientSide
                && level.getBlockEntity(pos) instanceof com.hmc.zenkai.feature.chamber.ChamberPiece piece) {
            ChamberFormation.pieceRemoved(piece);
            if (!com.hmc.zenkai.feature.machinestate.MachineState.kept(piece.self())) piece.chamberDropContents();
        }
        super.onRemove(state, level, pos, newState, moved);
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
        if (state.getValue(OPEN)) {
            Direction front = state.getValue(FACING), back = front.getOpposite();
            VoxelShape shape = Shapes.empty();
            for (Direction d : Direction.Plane.HORIZONTAL) {
                if (d == front || state.getValue(JOIN.get(d))) continue;
                shape = Shapes.or(shape, d == back ? BACK_WALL.get(d) : SIDE_WALL.get(d));
            }
            return shape;
        }
        if (ctx instanceof EntityCollisionContext ecc && ecc.getEntity() != null
                && isInsideChamber(ecc.getEntity(), level, this)) {
            return Shapes.empty();
        }
        return Shapes.block();
    }

    /** ¿El centro de la entidad (a ras de sus pies) está dentro de una pieza formada de este bloque? */
    public static boolean isInsideChamber(Entity e, BlockGetter level, Block block) {
        BlockPos feet = BlockPos.containing(e.getX(), e.getY() + 0.01, e.getZ());
        BlockState st = level.getBlockState(feet);
        return st.is(block) && isFormed(st);
    }

    /**
     * La tapa de la cámara (la pieza sin otra encima, {@code UP} = false) corta la luz directa del cielo; las de debajo la
     * dejan pasar. Pedido del usuario (2026-12-09): de día, un zombi dentro ardía porque «veía el cielo» a través del
     * cristal (Mob#isSunBurnTick → canSeeSky = luz de cielo 15 en sus ojos). Con la tapa así, dentro llega 14 (13, 12 más
     * abajo): el ocupante se sigue viendo bien iluminado y ya no arde. Antes devolvía true siempre (sin luz se veía a oscuras;
     * con 14 no). Va por ESTADO y no por posición a propósito: el juego cachea este valor por estado de bloque
     * (BlockStateBase.Cache lo calcula con EmptyBlockGetter) y una consulta del bloque de arriba no se vería nunca.
     */
    @Override
    protected boolean propagatesSkylightDown(@NotNull BlockState state, @NotNull BlockGetter level,
                                             @NotNull BlockPos pos) {
        return state.getValue(UP);
    }

    @Override
    protected float getShadeBrightness(@NotNull BlockState state, @NotNull BlockGetter level,
                                       @NotNull BlockPos pos) {
        return 1.0f;
    }

    /**
     * El ítem que se suelta lleva el estado de la pieza ({@code MachineState}) solo si guarda fluido o FE: la de una cámara
     * formada ya cedió su parte a otra pieza ({@link ChamberFormation#pieceRemoved}) y sale limpia, apilable.
     */
    @Override
    protected @NotNull java.util.List<net.minecraft.world.item.ItemStack> getDrops(
            @NotNull BlockState state, net.minecraft.world.level.storage.loot.LootParams.@NotNull Builder params) {
        return com.hmc.zenkai.feature.machinestate.MachineState.stamp(this, super.getDrops(state, params),
                params.getOptionalParameter(net.minecraft.world.level.storage.loot.parameters.LootContextParams.BLOCK_ENTITY));
    }
}
