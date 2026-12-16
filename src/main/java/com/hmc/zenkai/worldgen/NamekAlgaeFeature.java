package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * Alga de Namek en el fondo del mar y el pantano. Copia {@code SeagrassFeature} de vainilla, que es la que sabe poner una
 * planta de dos bloques BAJO el agua: {@code SimpleBlockFeature} no vale porque exige aire encima de la mitad baja. Un
 * intento por llamada, con el desplazamiento de vainilla (±8); se llama varias veces por chunk desde el placed feature.
 */
public class NamekAlgaeFeature extends Feature<NoneFeatureConfiguration> {
    /** En cueva el punto lo da el placed feature: el heightmap señalaría el fondo del mar de arriba. */
    private final boolean atOrigin;

    public NamekAlgaeFeature(Codec<NoneFeatureConfiguration> codec) {
        this(codec, false);
    }

    public NamekAlgaeFeature(Codec<NoneFeatureConfiguration> codec, boolean atOrigin) {
        super(codec);
        this.atOrigin = atOrigin;
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> ctx) {
        RandomSource random = ctx.random();
        WorldGenLevel level = ctx.level();
        BlockPos origin = ctx.origin();
        int dx = random.nextInt(8) - random.nextInt(8);
        int dz = random.nextInt(8) - random.nextInt(8);
        int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, origin.getX() + dx, origin.getZ() + dz);
        BlockPos pos = atOrigin ? origin : new BlockPos(origin.getX() + dx, y, origin.getZ() + dz);
        if (!level.getBlockState(pos).is(Blocks.WATER)) return false;
        BlockState lower = ModBlocks.NAMEK_ALGAE.get().defaultBlockState();
        BlockPos up = pos.above();
        if (!lower.canSurvive(level, pos) || !level.getBlockState(up).is(Blocks.WATER)) return false;
        level.setBlock(pos, lower, 2);
        level.setBlock(up, lower.setValue(DoublePlantBlock.HALF, DoubleBlockHalf.UPPER), 2);
        return true;
    }
}
