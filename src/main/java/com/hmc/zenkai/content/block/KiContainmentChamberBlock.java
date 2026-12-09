package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Cámara de contención de ki: bloque de DOS alturas (como una puerta) con modelo GeckoLib. Colocación, puerta y
 * colisión de las dos mitades en {@link TwoTallMachineBlock} (sacadas de aquí en la 0.7.2 para el tanque de recuperación).
 * La mitad inferior lleva el block entity y dibuja el modelo entero; la superior existe para
 * ocupar su celda, dar la colisión de arriba y prestar sus caras a tuberías y cables (delega en
 * la inferior, ver Zenkai.registerCapabilities).
 *
 * ACTIVE vive en el blockstate por lo mismo que WORKING en el banco: el cliente se entera por la
 * sincronización normal de bloques y el controlador de animación lo lee sin paquete propio.
 *
 * PUERTA (OPEN, en las dos mitades): clic derecho la abre o la cierra; se cierra sola cuando
 * alguien entra (lo detecta el block entity). Agachado + clic derecho abre la pantalla.
 *
 * COLISIÓN. Cerrada: bloque macizo para quien está fuera y HUECO para quien ya está dentro de su
 * columna (al ocupante lo sujeta el block entity, no las paredes: las formas con escala no caben
 * en un hueco de paredes finas y el empuje de «estás dentro de un bloque» las expulsaría).
 * Abierta: solo los dos costados y la espalda, sin suelo ni techo, para que un jugador de 1,8 o
 * una vaca de 0,9 entren andando a ras del suelo.
 */
public class KiContainmentChamberBlock extends TwoTallMachineBlock {

    public static final MapCodec<KiContainmentChamberBlock> CODEC = simpleCodec(KiContainmentChamberBlock::new);

    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");



    public KiContainmentChamberBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(ACTIVE);
    }

    @Override
    protected @NotNull MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }


    /** La mitad de arriba nace apagada (ACTIVE solo lo enciende el block entity de abajo). */
    @Override
    protected BlockState upperState(BlockState lower) {
        return super.upperState(lower).setValue(ACTIVE, false);
    }

    /** Al quitar el bloque se cierra la sesión: el jugador de dentro deja de estar «en la cámara». */
    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                            @NotNull BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())
                && level.getBlockEntity(pos) instanceof KiContainmentChamberBlockEntity be) {
            be.endSession();
            if (!com.hmc.zenkai.feature.machinestate.MachineState.kept(be)) be.dropContents();   // mejoras y batería no se evaporan con el bloque
        }
        super.onRemove(state, level, pos, newState, moved);
    }



    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }


    // ── Block entity ─────────────────────────────────────────────────────────

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER
                ? new KiContainmentChamberBlockEntity(pos, state) : null;
    }


    @Override
    public void animateTick(@org.jetbrains.annotations.NotNull net.minecraft.world.level.block.state.BlockState state,
                            @org.jetbrains.annotations.NotNull net.minecraft.world.level.Level level,
                            @org.jetbrains.annotations.NotNull net.minecraft.core.BlockPos pos,
                            @org.jetbrains.annotations.NotNull net.minecraft.util.RandomSource random) {
        // Quien llega con la máquina ya en marcha no recibió el paquete de arranque: aquí se le arranca el bucle.
        if (state.getValue(KiContainmentChamberBlock.HALF) != net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER) return;
        com.hmc.zenkai.client.sound.MachineLoops.ensure(level, pos, state, com.hmc.zenkai.feature.machinesound.MachineSounds.CONTAINMENT);
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide || state.getValue(HALF) != DoubleBlockHalf.LOWER) return null;
        return createTickerHelper(type, ModBlockEntities.KI_CONTAINMENT_CHAMBER.get(),
                KiContainmentChamberBlockEntity::serverTick);
    }

    /** Cebo: clic derecho con comida de animales lo deja en el suelo de la máquina. Con un mob atado manda la correa. */
    @Override
    protected @NotNull net.minecraft.world.ItemInteractionResult useItemOn(
            @NotNull net.minecraft.world.item.ItemStack stack, @NotNull BlockState state, @NotNull Level level,
            @NotNull BlockPos pos, @NotNull Player player, @NotNull net.minecraft.world.InteractionHand hand,
            @NotNull BlockHitResult hit) {
        if (player.isShiftKeyDown() || !KiContainmentChamberBlockEntity.isBaitItem(stack)
                || !KiContainmentChamberBlockEntity.leashedBy(player).isEmpty()) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // Con alguien dentro el clic es «abrir la puerta» (ver useWithoutItem): el cebo no se toca.
        if (level.getBlockEntity(lowerPos(state, pos)) instanceof KiContainmentChamberBlockEntity be && !be.isFree()) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) return net.minecraft.world.ItemInteractionResult.SUCCESS;
        if (level.getBlockEntity(lowerPos(state, pos)) instanceof KiContainmentChamberBlockEntity be
                && player instanceof ServerPlayer sp && be.useBait(sp, stack)) {
            return net.minecraft.world.ItemInteractionResult.CONSUME;
        }
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level,
                                                        @NotNull BlockPos pos, @NotNull Player player,
                                                        @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (level.getBlockEntity(lowerPos(state, pos)) instanceof KiContainmentChamberBlockEntity be
                && player instanceof ServerPlayer sp) {
            // Dos gestos, sin tecla propia: clic derecho = puerta (abre, cierra, o libera a quien
            // esté dentro); agachado = pantalla. El rayo de quien está DENTRO sí da en este bloque
            // (VoxelShape.clip devuelve impacto cuando el origen ya está en la forma), y como el
            // ocupante no puede agacharse (está sujeto), su clic siempre es «abrir la puerta».
            if (sp.isShiftKeyDown()) be.openMenuFor(sp);
            else if (be.captureLeashed(sp)) { /* correa: metió a un mob atado */ }
            else be.toggleDoor();
        }
        return InteractionResult.CONSUME;
    }
}
