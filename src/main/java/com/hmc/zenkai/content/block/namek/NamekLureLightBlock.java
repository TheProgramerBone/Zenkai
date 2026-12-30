package com.hmc.zenkai.content.block.namek;

import com.hmc.zenkai.content.entity.namek.NamekNautilusEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;

/**
 * La luz del farol del nautilo de techo: un bloque invisible, porque una entidad no puede iluminar. Se borra solo en cuanto
 * no queda cerca un nautilo colgado y encendido (muerte, caída, descarga del chunk o cierre a medias), así que no deja luces
 * huérfanas.
 */
public class NamekLureLightBlock extends Block {
    private static final int CHECK = 10;

    public NamekLureLightBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onPlace(@NotNull BlockState state, Level level, @NotNull BlockPos pos, @NotNull BlockState old, boolean moved) {
        level.scheduleTick(pos, this, CHECK);
    }

    @Override
    protected void tick(@NotNull BlockState state, ServerLevel level, @NotNull BlockPos pos, @NotNull RandomSource random) {
        boolean used = !level.getEntitiesOfClass(NamekNautilusEntity.class, new AABB(pos).inflate(1.5),
                n -> n.isAlive() && n.isHanging() && n.isLit()).isEmpty();
        if (used) level.scheduleTick(pos, this, CHECK);
        else level.removeBlock(pos, false);
    }

    @Override
    protected @NotNull RenderShape getRenderShape(@NotNull BlockState state) { return RenderShape.INVISIBLE; }

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos,
                                           @NotNull CollisionContext context) {
        return Shapes.empty();
    }
}
