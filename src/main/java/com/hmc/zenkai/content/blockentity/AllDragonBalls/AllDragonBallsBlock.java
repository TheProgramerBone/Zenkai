package com.hmc.zenkai.content.blockentity.AllDragonBalls;

import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity;
import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.wishes.WishBroadcast;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Interaction;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public class AllDragonBallsBlock extends BaseEntityBlock implements SimpleWaterloggedBlock {
    public AllDragonBallsBlock(Properties properties) {
        super(properties);
    }

    public static final MapCodec<AllDragonBallsBlock> CODEC = simpleCodec(AllDragonBallsBlock::new);

    /** Deseos de la invocación (la variante de Namek da los suyos). */
    protected int wishCount() { return ServerConfig.shenlongWishCount(); }

    /** Qué dragón concede los deseos de ESTE bloque (filtra los deseos de addons, ver api/wish). */
    protected com.hmc.zenkai.api.wish.DragonKind dragonKind() { return com.hmc.zenkai.api.wish.DragonKind.SHENLONG; }

    /** Mensaje de la invocación, visto por los jugadores cercanos. */
    protected void announceSummon(Player player) {
        WishBroadcast.nearby(player, Component.translatable("messages.zenkai.shenron_summon"), true);
    }

    /** Las siete esferas que se devuelven al romper el bloque. */
    protected Block[] returnedBalls() {
        return new Block[]{ModBlocks.DRAGON_BALL_1.get(), ModBlocks.DRAGON_BALL_2.get(), ModBlocks.DRAGON_BALL_3.get(),
                ModBlocks.DRAGON_BALL_4.get(), ModBlocks.DRAGON_BALL_5.get(), ModBlocks.DRAGON_BALL_6.get(),
                ModBlocks.DRAGON_BALL_7.get()};
    }

    private static final VoxelShape SHAPE = Block.box(-8.0, 0.0, -8.0, 24.0, 8.0, 24.0);

    @Override
    protected @NotNull VoxelShape getShape(@NotNull BlockState state, @NotNull BlockGetter level, @NotNull BlockPos pos, @NotNull CollisionContext context) {
        return SHAPE;
    }

    @Override
    public @NotNull RenderShape getRenderShape(@NotNull BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(@NotNull BlockPos pos, @NotNull BlockState state) {
        return new AllDragonBallsEntity(pos, state);
    }

    @Override
    protected @NotNull MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(@NotNull BlockState state, Level level, @NotNull BlockPos pos, Player player, @NotNull BlockHitResult hitResult) {
        // Desde el servidor y para el mundo (player = null), no solo para quien lo usa: el ritual lo oye cualquiera cerca y el
        // sonido es mono, así que se atenúa con la distancia al bloque (antes playNotifySound: solo lo oía el que pulsaba).
        if (!level.isClientSide) level.playSound(null, pos, ModSounds.DRAGON_BALL_USE.get(), SoundSource.BLOCKS, 1f, 1f);
        if (!level.isClientSide && level instanceof ServerLevel serverLevel) {
            if (level.getBlockEntity(pos) instanceof AllDragonBallsEntity be && be.isBusy()) return InteractionResult.SUCCESS;
            // (8) Gamerule: invocación deshabilitada por el admin
            if (!ModGameRules.enableShenlongSummon(serverLevel.getServer())) {
                player.displayClientMessage(Component.translatable("messages.zenkai.summon_disabled"), true);
                return InteractionResult.SUCCESS;
            }
            // (1) Cooldown POR JUGADOR y por dragón
            PlayerStatsAttachment stats = PlayerStatsAttachment.get(player);
            long now = serverLevel.getGameTime();
            long cooldown = ServerConfig.summonCooldownTicks(dragonKind());
            long last = stats.getLastWishTick(dragonKind());
            if (cooldown > 0 && last != Long.MIN_VALUE && now - last < cooldown) {
                long remaining = cooldown - (now - last);
                // Días que faltan, redondeando hacia arriba (mínimo 1 si aún falta algo).
                int daysLeft = (int) Math.ceil(remaining / 24000.0);
                player.displayClientMessage(
                        Component.translatable("messages.zenkai.summon_cooldown", daysLeft), true);
                return InteractionResult.SUCCESS;
            }

            announceSummon(player);
            if (level.getBlockEntity(pos) instanceof AllDragonBallsEntity be) be.darkenSky(serverLevel);
            serverLevel.sendParticles(
                    ParticleTypes.ENCHANT,
                    pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5,
                    50,
                    0.5, 0.5, 0.5,
                    0.1
            );
            level.scheduleTick(pos, this, 20*4);
            summonShenron(level, pos, player);
            // (El cooldown NO se registra aquí: corre desde el último DESEO concedido, ver
            // WishFinalizer. Quien invoca por primera vez no tiene cooldown alguno.)
            int spacing = 6;
            int yOffset = 0;
            spawnLightningGrid(serverLevel, pos, spacing, yOffset);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    BlockPos offsetPos = pos.offset(dx, 0, dz);
                    Interaction barrier = new Interaction(EntityType.INTERACTION,level);
                    barrier.setPos(offsetPos.getX() + 0.5, offsetPos.getY() - 0.2, offsetPos.getZ() + 0.5);
                    barrier.setInvulnerable(true);
                    barrier.setCustomNameVisible(false);
                    barrier.setNoGravity(true);
                    barrier.addTag("dragon_barrier");
                    serverLevel.addFreshEntity(barrier);
                }
            }
            if (level.getBlockEntity(pos) instanceof AllDragonBallsEntity be) {
                be.setSummoned(true);
            }
        }
        return InteractionResult.SUCCESS;
    }

    private static void spawnLightningGrid(ServerLevel level, BlockPos center,
                                           int spacing, int yOffset) {
        // grid 3×3 centrado en 'center'
        for (int gx = -1; gx <= 1; gx++) {
            for (int gz = -1; gz <= 1; gz++) {
                int dx = gx * spacing;
                int dz = gz * spacing;
                BlockPos p = center.offset(dx, 0, dz);

                // Rayo visual
                LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
                if (bolt != null) {
                    bolt.moveTo(p.getX() + 0.5, p.getY() + yOffset, p.getZ() + 0.5);
                    bolt.setVisualOnly(true);
                    level.addFreshEntity(bolt);
                }
            }
        }
    }


    private void summonShenron(Level level, BlockPos pos, Player summoner) {
        EntityType<?> entityType = ModEntities.SHENLONG.get();
        var entity = entityType.create(level);
        if (entity != null) {
            entity.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 0, 0);
            // De cara a quien lo invoca: durante la salida no gira.
            float yaw = (float) Math.toDegrees(Math.atan2(summoner.getZ() - entity.getZ(), summoner.getX() - entity.getX())) - 90f;
            entity.setYRot(yaw);
            entity.setYBodyRot(yaw);
            entity.setYHeadRot(yaw);
            if (entity instanceof ShenLongEntity shenlong) {
                shenlong.setWishesRemaining(wishCount()); // (2) pool por invocación
                shenlong.setDragonKind(dragonKind());
                shenlong.beginEmerge();
            }
            level.addFreshEntity(entity);
        }
    }


    @Override
    public @NotNull BlockState playerWillDestroy(Level level, @NotNull BlockPos pos, @NotNull BlockState state, @NotNull Player player) {
        if (!level.isClientSide) {
            for (Block ball : returnedBalls()) dropItem(level, pos, ball.asItem());
        }
        super.playerWillDestroy(level, pos, state, player);
        return state;
    }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, @NotNull BlockState state, @NotNull BlockEntityType<T> type) {
        return level.isClientSide ? null : (lvl, pos, st, be) -> {
            if (be instanceof AllDragonBallsEntity entity) {
                ServerLevel serverLevel = (ServerLevel) lvl;
                if (entity.isAnimating(serverLevel)) {
                    entity.clearSky(serverLevel);
                    // Tras girar en lo alto salen disparadas (segundo 3 del clip «away»).
                    if (entity.animationAge(serverLevel) == 58)
                        serverLevel.playSound(null, pos.above(14), ModSounds.DRAGON_BALLS_SCATTER.get(), SoundSource.BLOCKS, 4f, 1f);
                    return;
                }
                if (entity.hasFinishedAnimation(serverLevel)) {
                    entity.stopAnimation();
                    lvl.removeBlock(pos, false);
                    List<Interaction> barriers = serverLevel.getEntitiesOfClass(Interaction.class,
                            new AABB(pos).inflate(5),
                            i -> i.getTags().contains("dragon_barrier"));
                    for (Interaction barrier : barriers) {
                        barrier.discard();
                    }
                    return;
                }
                if (!entity.isSummoned()) {
                    List<Interaction> barriers = serverLevel.getEntitiesOfClass(Interaction.class,
                            new AABB(pos).inflate(5),
                            i -> i.getTags().contains("dragon_barrier"));
                    for (Interaction barrier : barriers) {
                        barrier.discard();
                    }
                }
                boolean shenronNearby = !serverLevel.getEntitiesOfClass(
                        ShenLongEntity.class,
                        new AABB(pos).inflate(10)).isEmpty();
                if (entity.isSummoned()) {
                    if (!shenronNearby) {
                        entity.setSummoned(false);
                        entity.startAnimation(serverLevel);
                        serverLevel.playSound(null, pos, ModSounds.DRAGON_BALLS_GLOW.get(), SoundSource.BLOCKS, 3f, 1f);
                    }
                }
            }
        };
    }

    /** Roto con el dragón fuera (creativo, explosión, comando): la hora prestada se devuelve de golpe. */
    @Override
    protected void onRemove(@NotNull BlockState state, @NotNull Level level, @NotNull BlockPos pos, @NotNull BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level instanceof ServerLevel server
                && level.getBlockEntity(pos) instanceof AllDragonBallsEntity be) be.returnAllSky(server);
        super.onRemove(state, level, pos, next, moved);
    }

    private void dropItem(Level level, BlockPos pos, Item item) {
        Block.popResource(level, pos, new ItemStack(item));
    }
}