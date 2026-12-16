package com.hmc.zenkai.content.block;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Fallable;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;

/**
 * Cristal colgante de las cuevas de Namek: se comporta como la estalactita de vanilla. Cae si pierde su apoyo, si le da un
 * proyectil o ki, o si le alcanza una explosión; hace daño al caer y se hace añicos sin soltar nada. No da cristal namek
 * (es la moneda) ni energético (es el de las máquinas): decisión del usuario, 2026-12-16.
 *
 * <p>Solo los que generó el mundo ({@link #NATURAL}) devuelven ki al romperse. Uno colocado por un jugador nace sin la marca:
 * si la llevara, poner uno y tirarlo sería ki infinito.
 */
public class NamekHangingCrystalBlock extends Block implements Fallable {
    public enum Part implements StringRepresentable {
        BASE, MIDDLE, TIP;

        @Override
        public @NotNull String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final BooleanProperty NATURAL = BooleanProperty.create("natural");

    private static final VoxelShape FULL = Block.box(4.0, 0.0, 4.0, 12.0, 16.0, 12.0);
    private static final VoxelShape TIP_SHAPE = Block.box(5.0, 1.0, 5.0, 11.0, 16.0, 11.0);
    /** Fracción del ki máximo que devuelve un colgante natural al romperse, y a qué distancia alcanza. */
    private static final double KI_FRACTION = 0.04;
    private static final double KI_RADIUS = 6.0;

    public NamekHangingCrystalBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(PART, Part.TIP).setValue(NATURAL, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, NATURAL);
    }

    @Override
    protected @NotNull VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PART) == Part.TIP ? TIP_SHAPE : FULL;
    }

    private Part partAt(LevelReader level, BlockPos pos) {
        if (!level.getBlockState(pos.below()).is(this)) return Part.TIP;
        return level.getBlockState(pos.above()).is(this) ? Part.MIDDLE : Part.BASE;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState state = defaultBlockState().setValue(PART, partAt(ctx.getLevel(), ctx.getClickedPos()));
        return state.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? state : null;
    }

    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        return above.is(this) || above.isFaceSturdy(level, pos.above(), Direction.DOWN);
    }

    @Override
    protected @NotNull BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
                                              BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.UP && !state.canSurvive(level, pos)) level.scheduleTick(pos, this, 2);
        return direction.getAxis().isVertical() ? state.setValue(PART, partAt(level, pos)) : state;
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.canSurvive(level, pos)) release(level, pos);
    }

    /** Suelta este tramo y los que cuelgan de él. */
    public static void release(ServerLevel level, BlockPos pos) {
        List<BlockPos> column = new ArrayList<>();
        List<BlockState> states = new ArrayList<>();
        BlockPos.MutableBlockPos p = pos.mutable();
        while (level.getBlockState(p).getBlock() instanceof NamekHangingCrystalBlock) {
            column.add(p.immutable());
            states.add(level.getBlockState(p));
            p.move(Direction.DOWN);
        }
        // Los estados se leen antes de quitar nada: al quitar uno, los vecinos recalculan su parte.
        for (int i = 0; i < column.size(); i++) {
            FallingBlockEntity falling = FallingBlockEntity.fall(level, column.get(i), states.get(i));
            falling.disableDrop();
            if (states.get(i).getValue(PART) == Part.TIP) falling.setHurtsEntities(2.0F, 16);
        }
    }

    @Override
    protected void onProjectileHit(Level level, BlockState state, BlockHitResult hit, Projectile projectile) {
        if (level instanceof ServerLevel server && projectile.mayInteract(server, hit.getBlockPos())) {
            release(server, hit.getBlockPos());
        }
    }

    @Override
    protected void onExplosionHit(BlockState state, Level level, BlockPos pos, Explosion explosion,
                                  BiConsumer<ItemStack, BlockPos> dropConsumer) {
        Explosion.BlockInteraction mode = explosion.getBlockInteraction();
        if (level instanceof ServerLevel server
                && (mode == Explosion.BlockInteraction.DESTROY || mode == Explosion.BlockInteraction.DESTROY_WITH_DECAY)) {
            release(server, pos);
            return;
        }
        super.onExplosionHit(state, level, pos, explosion, dropConsumer);
    }

    @Override
    public DamageSource getFallDamageSource(Entity entity) {
        return entity.damageSources().fallingStalactite(entity);
    }

    @Override
    public void onBrokenAfterFall(Level level, BlockPos pos, FallingBlockEntity entity) {
        if (!(level instanceof ServerLevel server)) return;
        BlockState state = entity.getBlockState();
        server.levelEvent(2001, pos, Block.getId(state));
        // Una vez por columna: la paga la punta.
        if (!state.getValue(NATURAL) || state.getValue(PART) != Part.TIP) return;
        for (Player player : server.players()) {
            if (player.isSpectator() || player.distanceToSqr(pos.getCenter()) > KI_RADIUS * KI_RADIUS) continue;
            PlayerStatsAttachment att = PlayerStatsAttachment.get(player);
            if (att.isRaceChosen()) att.addKi(Math.max(1.0, att.getEnergyMax() * KI_FRACTION));
        }
    }
}
