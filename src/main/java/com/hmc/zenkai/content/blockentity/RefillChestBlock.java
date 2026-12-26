package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.network.OpenRefillChestPayload;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** Cofre que se rellena solo ({@link RefillChestBlockEntity}). Dos juntos se unen como los de vanilla. */
public class RefillChestBlock extends ChestBlock {

    public static final MapCodec<RefillChestBlock> CODEC = simpleCodec(RefillChestBlock::new);
    /** Queda botín: cierre turquesa; si no, gris. */
    public static final BooleanProperty FULL = BooleanProperty.create("full");

    public RefillChestBlock(Properties props) {
        super(props, ModBlockEntities.REFILL_CHEST::get);
        registerDefaultState(defaultBlockState().setValue(FULL, true));
    }

    @Override
    public @NotNull MapCodec<? extends ChestBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.@NotNull Builder<Block, BlockState> b) {
        super.createBlockStateDefinition(b);
        b.add(FULL);
    }

    /**
     * Como el de vanilla, pero con {@code override} en el servidor cada mitad va por su cuenta: así lo piden las tolvas, y el
     * contenedor doble de vanilla no pregunta a {@code canTakeItem} de sus mitades.
     */
    @Override
    public DoubleBlockCombiner.@NotNull NeighborCombineResult<? extends ChestBlockEntity> combine(
            @NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, boolean override) {
        if (override && !level.isClientSide && level.getBlockEntity(pos) instanceof RefillChestBlockEntity half) {
            return new DoubleBlockCombiner.NeighborCombineResult.Single<>(half);
        }
        return super.combine(state, level, pos, override);
    }

    /** Agachado y con la mano vacía, quien puede tocar bloques de mapa abre el editor en vez del cofre. */
    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos,
                                                        @NotNull Player player, @NotNull BlockHitResult hit) {
        if (!player.isSecondaryUseActive() || !player.canUseGameMasterBlocks()) return super.useWithoutItem(state, level, pos, player, hit);
        if (player instanceof ServerPlayer sp && level.getBlockEntity(pos) instanceof RefillChestBlockEntity be) {
            PacketDistributor.sendToPlayer(sp, new OpenRefillChestPayload(pos, be.refillTable().location().toString(), be.refillTicks(), be.perPlayer()));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** La ventana propia (solo sacar) también para el doble, que en vanilla abre la normal. */
    @Override
    protected @Nullable MenuProvider getMenuProvider(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos) {
        return combine(state, level, pos, false).apply(new DoubleBlockCombiner.Combiner<ChestBlockEntity, Optional<MenuProvider>>() {
            @Override
            public @NotNull Optional<MenuProvider> acceptDouble(@NotNull ChestBlockEntity a, @NotNull ChestBlockEntity b) {
                return Optional.of(RefillChestBlockEntity.doubleMenu(a, b));
            }

            @Override
            public @NotNull Optional<MenuProvider> acceptSingle(@NotNull ChestBlockEntity one) { return Optional.of(one); }

            @Override
            public @NotNull Optional<MenuProvider> acceptNone() { return Optional.empty(); }
        }).orElse(null);
    }

    @Override
    public BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) { return new RefillChestBlockEntity(pos, state); }

    @Override
    @SuppressWarnings("unchecked")
    public @Nullable <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        if (level.isClientSide) return super.getTicker(level, state, type);
        return type != ModBlockEntities.REFILL_CHEST.get() ? null
                : (l, p, s, be) -> RefillChestBlockEntity.serverTick(l, p, s, (RefillChestBlockEntity) be);
    }
}
