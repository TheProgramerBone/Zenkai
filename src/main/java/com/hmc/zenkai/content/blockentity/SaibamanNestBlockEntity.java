package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.content.block.SaibamanNestBlock;
import com.hmc.zenkai.content.entity.overworld.SaibamanEntity;
import net.minecraft.world.level.block.Block;
import com.hmc.zenkai.registry.ModBlockEntities;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.NotNull;

/**
 * Hace brotar un Saibaman cada {@link #PERIOD_TICKS} mientras haya un jugador cerca y menos de {@link #MAX_NEARBY} a la
 * redonda. Cifras fijas en código a propósito (son un tope contra granjas y contra el rendimiento).
 */
public class SaibamanNestBlockEntity extends BlockEntity {

    /** Etiqueta de entidad de los nacidos aquí: la loot table del Saibaman no les da semillas (anti-bucle). */
    public static final String NEST_BORN_TAG = "zenkai_nest_born";
    public static final int PERIOD_TICKS = 600;
    public static final int MAX_NEARBY = 4;
    public static final double RANGE = 16.0;
    private static final int STEP = 20;

    private int elapsed;

    public SaibamanNestBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.SAIBAMAN_NEST.get(), pos, state);
    }

    public void serverTick() {
        if (!(level instanceof ServerLevel server)) return;
        if (server.getGameTime() % STEP != 0) return;
        if (server.getDifficulty() == Difficulty.PEACEFUL) {
            showCharge(server, 0);
            return;
        }
        double x = worldPosition.getX() + 0.5, y = worldPosition.getY() + 0.5, z = worldPosition.getZ() + 0.5;
        if (!server.hasNearbyAlivePlayer(x, y, z, RANGE)) return;

        elapsed = Math.min(PERIOD_TICKS, elapsed + STEP);
        setChanged();
        // Lleno de Saibamen se ve dormido (no va a brotar); el reloj queda en el tope y brota en cuanto haya hueco.
        if (nearby(server) >= MAX_NEARBY) {
            showCharge(server, 0);
            return;
        }
        if (elapsed >= PERIOD_TICKS && hatch(server)) elapsed = 0;
        showCharge(server, chargeFor(elapsed));
    }

    /** Etapa visible según el reloj. La última dura el tercio final (10 s) para que dé tiempo a verla. */
    public static int chargeFor(int elapsed) {
        if (elapsed >= PERIOD_TICKS * 2 / 3) return 3;
        if (elapsed >= PERIOD_TICKS / 3) return 2;
        return elapsed > 0 ? 1 : 0;
    }

    private void showCharge(ServerLevel server, int charge) {
        BlockState state = getBlockState();
        if (state.getValue(SaibamanNestBlock.CHARGE) != charge) {
            server.setBlock(worldPosition, state.setValue(SaibamanNestBlock.CHARGE, charge), Block.UPDATE_CLIENTS);
        }
    }

    private int nearby(ServerLevel server) {
        return server.getEntitiesOfClass(SaibamanEntity.class, new AABB(worldPosition).inflate(RANGE),
                SaibamanEntity::isAlive).size();
    }

    /** Brota un Saibaman junto al nido. Público para el gametest. Falso si no hay sitio. */
    public boolean hatch(ServerLevel server) {
        // Dentro de una cúpula de barrera (0.7.2) el nido no brota: lo de una base protegida no se llena de Saibamen.
        if (com.hmc.zenkai.feature.barrier.BarrierFields.insideAny(server, net.minecraft.world.phys.Vec3.atCenterOf(worldPosition))) return false;
        SaibamanEntity mob = ModEntities.SAIBAMAN.get().create(server);
        if (mob == null) return false;
        var random = server.getRandom();
        for (int attempt = 0; attempt < 12; attempt++) {
            // El último intento es encima del propio nido: en un hueco estrecho es lo único libre.
            BlockPos p = attempt == 11 ? worldPosition.above()
                    : worldPosition.offset(random.nextInt(5) - 2, random.nextInt(3) - 1, random.nextInt(5) - 2);
            if (!server.getBlockState(p.below()).isFaceSturdy(server, p.below(), Direction.UP)) continue;
            mob.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, random.nextFloat() * 360f, 0f);
            if (!server.noCollision(mob)) continue;

            mob.addTag(NEST_BORN_TAG);
            EventHooks.finalizeMobSpawn(mob, server, server.getCurrentDifficultyAt(p), MobSpawnType.SPAWNER, null);
            server.addFreshEntity(mob);
            server.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 0.3, mob.getZ(), 12, 0.3, 0.2, 0.3, 0.02);
            server.playSound(null, p, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.BLOCKS, 1.0f, 0.7f);
            return true;
        }
        return false;
    }

    @Override
    protected void loadAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        super.loadAdditional(tag, registries);
        elapsed = tag.getInt("Elapsed");
    }

    @Override
    protected void saveAdditional(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putInt("Elapsed", elapsed);
    }
}
