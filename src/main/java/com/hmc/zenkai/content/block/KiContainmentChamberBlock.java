package com.hmc.zenkai.content.block;

import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Cámara de contención de ki: pieza de cámara MULTIBLOQUE ({@link ChamberBlock}; desde la 0.7.2, antes un bloque de dos
 * mitades) con modelo GeckoLib. Cada pieza tiene block entity, pero con la cámara formada solo trabaja y se dibuja el del
 * bloque guía; las demás le delegan el clic, la pantalla y las capabilities. Una pieza suelta es inerte y lo avisa.
 *
 * ACTIVE vive en el blockstate (del guía) por lo mismo que WORKING en el banco: el cliente se entera por la
 * sincronización normal de bloques y el controlador de animación lo lee sin paquete propio.
 *
 * PUERTA (OPEN, en cada pieza; el frente entero es la puerta): clic derecho la abre o la cierra; se cierra sola cuando
 * alguien entra (lo detecta el block entity). Agachado + clic derecho abre la pantalla.
 */
public class KiContainmentChamberBlock extends ChamberBlock {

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

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    // ── Block entity ─────────────────────────────────────────────────────────

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new KiContainmentChamberBlockEntity(pos, state);
    }

    @Override
    public void animateTick(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                            @NotNull net.minecraft.util.RandomSource random) {
        // Quien llega con la máquina ya en marcha no recibió el paquete de arranque: aquí se le arranca el bucle.
        if (!isFormed(state) || !controllerPos(level, pos).equals(pos)) return;
        com.hmc.zenkai.client.sound.MachineLoops.ensure(level, pos, state, com.hmc.zenkai.feature.machinesound.MachineSounds.CONTAINMENT);
    }

    /** Cada pieza tickea en el servidor (para formarse); el block entity sale enseguida si no es el guía. */
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            @NotNull Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return null;
        return createTickerHelper(type, ModBlockEntities.KI_CONTAINMENT_CHAMBER.get(),
                KiContainmentChamberBlockEntity::serverTick);
    }

    /** El guía de la cámara de esta pieza (servidor), o null si la pieza está suelta. */
    @Nullable
    private static KiContainmentChamberBlockEntity leader(Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof KiContainmentChamberBlockEntity be
                && be.chamberLeader() instanceof KiContainmentChamberBlockEntity l ? l : null;
    }

    /** Cebo: clic derecho con comida de animales lo deja en el suelo de la máquina. Con un mob atado manda la correa. */
    @Override
    protected @NotNull net.minecraft.world.ItemInteractionResult useItemOn(
            @NotNull net.minecraft.world.item.ItemStack stack, @NotNull BlockState state, @NotNull Level level,
            @NotNull BlockPos pos, @NotNull Player player, @NotNull net.minecraft.world.InteractionHand hand,
            @NotNull BlockHitResult hit) {
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem) {
            return super.useItemOn(stack, state, level, pos, player, hand, hit); // colocar manda sobre la puerta
        }
        if (player.isShiftKeyDown() || !KiContainmentChamberBlockEntity.isBaitItem(stack)
                || !KiContainmentChamberBlockEntity.leashedBy(player).isEmpty()) {
            return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) return net.minecraft.world.ItemInteractionResult.SUCCESS;
        KiContainmentChamberBlockEntity be = leader(level, pos);
        // Suelta, o con alguien dentro (el clic es «abrir la puerta», ver useWithoutItem): el cebo no se toca.
        if (be == null || !be.isFree()) return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (player instanceof ServerPlayer sp && be.useBait(sp, stack)) {
            return net.minecraft.world.ItemInteractionResult.CONSUME;
        }
        return net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level,
                                                        @NotNull BlockPos pos, @NotNull Player player,
                                                        @NotNull BlockHitResult hit) {
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.CONSUME;
        KiContainmentChamberBlockEntity be = leader(level, pos);
        if (be == null) {
            tryAssemble(sp, level, pos);
            return InteractionResult.CONSUME;
        }
        // Dos gestos, sin tecla propia: clic derecho = puerta (abre, cierra, o libera a quien esté dentro); agachado =
        // pantalla. El rayo de quien está DENTRO sí da en una pieza (VoxelShape.clip devuelve impacto cuando el origen ya
        // está en la forma), y como el ocupante no puede agacharse (está sujeto), su clic siempre es «abrir la puerta».
        if (sp.isShiftKeyDown()) be.openMenuFor(sp);
        else if (be.captureLeashed(sp)) { /* correa: metió a un mob atado */ }
        else be.toggleDoor(sp);
        return InteractionResult.CONSUME;
    }
}
