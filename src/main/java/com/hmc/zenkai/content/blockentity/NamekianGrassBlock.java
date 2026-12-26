package com.hmc.zenkai.content.blockentity;

import com.hmc.zenkai.content.block.NamekGrassBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.SpreadingSnowyDirtBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.RandomPatchConfiguration;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/** Césped de Namek: se extiende sobre su tierra y, con harina de hueso, da su propia vegetación. */
public class NamekianGrassBlock extends SpreadingSnowyDirtBlock implements BonemealableBlock {
    public static final MapCodec<NamekianGrassBlock> CODEC =
            simpleCodec(props -> new NamekianGrassBlock(props, () -> Blocks.DIRT));

    private final Supplier<Block> dirtBlock;

    public NamekianGrassBlock(Properties props, Supplier<Block> dirtBlock) {
        super(props.randomTicks());
        this.dirtBlock = dirtBlock;
    }

    @Override
    protected MapCodec<? extends SpreadingSnowyDirtBlock> codec() {
        return CODEC;
    }

    @Override
    public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource rng) {
        if (!canStayGrass(level, pos)) {
            level.setBlockAndUpdate(pos, dirtBlock.get().defaultBlockState());
        }

        if (level.getMaxLocalRawBrightness(pos.above()) >= 9) {
            // Intenta unas cuantas veces por tick (4 es el número típico vanilla)
            for (int i = 0; i < 4; ++i) {
                BlockPos target = pos.offset(
                        rng.nextInt(3) - 1,     // x: -1..1
                        rng.nextInt(5) - 3,     // y: -3..1 (algo hacia abajo también)
                        rng.nextInt(3) - 1      // z: -1..1
                );

                if (canSpreadTo(level, target)) {
                    level.setBlockAndUpdate(target, this.defaultBlockState());
                }
            }
        }
    }

    private static boolean canStayGrass(LevelReader level, BlockPos pos) {
        BlockPos abovePos = pos.above();
        BlockState above = level.getBlockState(abovePos);

        if (above.getFluidState().isSource()) return false;

        int opacity = above.getLightBlock(level, abovePos);
        if (opacity >= level.getMaxLightLevel()) return false;

        int brightness = level.getMaxLocalRawBrightness(abovePos);
        return brightness >= 4;
    }

    private boolean canSpreadTo(LevelReader level, BlockPos targetPos) {
        if (!level.getBlockState(targetPos).is(ModBlocks.NAMEKIAN_DIRT.get())) return false;

        BlockPos abovePos = targetPos.above();
        BlockState above = level.getBlockState(abovePos);

        if (above.getFluidState().isSource()) return false;

        if (above.getLightBlock(level, abovePos) >= level.getMaxLightLevel()) return false;

        return level.getMaxLocalRawBrightness(abovePos) >= 4;
    }

    // ── Harina de hueso ──────────────────────────────────────────────────────

    /** Intentos y proporciones de {@code GrassBlock.performBonemeal} de vainilla. */
    private static final int BONEMEAL_TRIES = 128, FLOWER_ONE_IN = 8, GROW_ONE_IN = 10;
    /** Parte de hierba corta de vainilla en la mezcla (la misma que la generación: {@code NAMEK_GRASS_PATCH}). */
    private static final int VANILLA_GRASS_PCT = 15;

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state) {
        return level.getBlockState(pos.above()).isAir();
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        return true;
    }

    /**
     * El reparto del césped de vainilla con la flora de Namek: mata de rocío y algo de hierba corta, una de cada ocho veces la
     * flor del bioma, y la mata que ya estaba puede crecer a tallo. No reutiliza el de vainilla porque pone siempre
     * {@code short_grass}, y solo avanza por bloques iguales a este.
     */
    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        BlockPos above = pos.above();
        for (int i = 0; i < BONEMEAL_TRIES; i++) {
            BlockPos spot = wander(level, random, above, i / 16);
            if (spot == null) continue;

            BlockState there = level.getBlockState(spot);
            if (there.getBlock() instanceof NamekGrassBlock grass && random.nextInt(GROW_ONE_IN) == 0
                    && grass.isValidBonemealTarget(level, spot, there)) {
                grass.performBonemeal(level, random, spot, there);
            }
            if (!there.isAir()) continue;

            if (random.nextInt(FLOWER_ONE_IN) == 0) {
                var flowers = level.getBiome(spot).value().getGenerationSettings().getFlowerFeatures();
                if (flowers.isEmpty() || !(flowers.get(random.nextInt(flowers.size())).config() instanceof RandomPatchConfiguration patch)) continue;
                patch.feature().value().place(level, level.getChunkSource().getGenerator(), random, spot);
            } else {
                Block plant = random.nextInt(100) < VANILLA_GRASS_PCT ? Blocks.SHORT_GRASS : ModBlocks.NAMEK_DEW_TUFT.get();
                BlockState placed = plant.defaultBlockState();
                if (placed.canSurvive(level, spot)) level.setBlock(spot, placed, Block.UPDATE_ALL);
            }
        }
    }

    /** Paseo al azar de {@code steps} pasos sobre este césped; null si se sale de él o choca con un bloque entero. */
    @Nullable
    private BlockPos wander(ServerLevel level, RandomSource random, BlockPos from, int steps) {
        BlockPos p = from;
        for (int j = 0; j < steps; j++) {
            p = p.offset(random.nextInt(3) - 1, (random.nextInt(3) - 1) * random.nextInt(3) / 2, random.nextInt(3) - 1);
            if (!level.getBlockState(p.below()).is(this) || level.getBlockState(p).isCollisionShapeFullBlock(level, p)) return null;
        }
        return p;
    }

    @Override
    public BonemealableBlock.Type getType() {
        return BonemealableBlock.Type.NEIGHBOR_SPREADER;
    }
}
