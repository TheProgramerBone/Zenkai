package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.util.TeleportUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.stream.StreamSupport;

/** Goku te lleva con la Transmisión Instantánea al sitio de tu última muerte (la posición la guarda vanilla). */
public final class LastDeath {
    private LastDeath() {}

    private static final int SEARCH_RADIUS = 8;

    /** Por qué no se puede ir, o null. */
    public static @Nullable Component lock(ServerPlayer sp) {
        GlobalPos death = sp.getLastDeathLocation().orElse(null);
        if (death == null) return Component.translatable("master.zenkai.goku.service.last_death.none");
        return death.dimension() == ModDimensions.OTHERWORLD_LEVEL || sp.server.getLevel(death.dimension()) == null
                ? Component.translatable("master.zenkai.goku.service.last_death.unreachable") : null;
    }

    /** Lleva al jugador; false (y lo dice) si no hay dónde pisar. */
    public static boolean travel(ServerPlayer sp) {
        GlobalPos death = sp.getLastDeathLocation().orElse(null);
        ServerLevel dest = death == null ? null : sp.server.getLevel(death.dimension());
        BlockPos spot = dest == null ? null : landing(dest, death.pos());
        if (spot == null) {
            MasterReply.say(sp, "goku", Component.translatable("messages.zenkai.goku.last_death.unsafe").withStyle(ChatFormatting.YELLOW));
            return false;
        }
        Vec3 to = TeleportUtil.footCenter(spot);
        sp.connection.send(new ClientboundContainerClosePacket(0));   // cierra la pantalla del maestro, que se queda atrás
        sp.level().playSound(null, sp.blockPosition(), ModSounds.TELEPORT.get(), SoundSource.PLAYERS, 0.4f, 1f);
        sp.teleportTo(dest, to.x, to.y, to.z, sp.getYRot(), sp.getXRot());
        if (sp.level() != dest) return false;   // otro mod canceló el cambio de dimensión
        sp.resetFallDistance();
        sp.setPortalCooldown();
        dest.playSound(null, spot, ModSounds.TELEPORT.get(), SoundSource.PLAYERS, 0.4f, 1f);
        MasterChat.send(sp, "goku", Component.translatable("messages.zenkai.goku.last_death").withStyle(ChatFormatting.GREEN));
        return true;
    }

    /** Suelo firme más cercano; si no hay (el fondo del mar), la superficie de esa columna. Null en el vacío o sobre lava. */
    public static @Nullable BlockPos landing(ServerLevel level, BlockPos death) {
        level.getChunkAt(death);
        BlockPos near = StreamSupport.stream(BlockPos.betweenClosed(death.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                        death.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS)).spliterator(), false)
                .map(BlockPos::immutable)
                .sorted(Comparator.comparingDouble(p -> p.distSqr(death)))
                .filter(p -> firm(level, p)).findFirst().orElse(null);
        if (near != null || level.dimensionType().hasCeiling()) return near;
        BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, death);
        if (top.getY() <= level.getMinBuildHeight()) return null;
        BlockState below = level.getBlockState(top.below());
        return firm(level, top) || below.getFluidState().is(FluidTags.WATER) ? top : null;
    }

    private static boolean firm(ServerLevel level, BlockPos pos) {
        BlockState floor = level.getBlockState(pos.below());
        return floor.isFaceSturdy(level, pos.below(), Direction.UP) && !floor.is(Blocks.MAGMA_BLOCK) && !floor.is(BlockTags.CAMPFIRES)
                && open(level, pos) && open(level, pos.above());
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.getCollisionShape(level, pos).isEmpty() && s.getFluidState().isEmpty() && !s.is(BlockTags.FIRE)
                && !s.is(BlockTags.PORTALS) && !s.is(Blocks.SWEET_BERRY_BUSH) && !s.is(Blocks.WITHER_ROSE);
    }
}
