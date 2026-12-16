package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.content.block.NamekMossVinesBlock;
import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecorator;
import net.minecraft.world.level.levelgen.feature.treedecorators.TreeDecoratorType;

/**
 * Cuelga moho de las hojas de un árbol (el moho colgante del pantano). Por cada hoja con aire debajo, con una probabilidad
 * baja, baja una hebra de 1 a {@code maxLength} bloques acabada en su punta. La punta se coloca con la edad máxima para que
 * no siga creciendo sola hasta el suelo (ver {@link NamekMossVinesBlock}).
 */
public class MossVinesDecorator extends TreeDecorator {
    public static final MapCodec<MossVinesDecorator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            com.mojang.serialization.Codec.floatRange(0f, 1f).fieldOf("probability").forGetter(d -> d.probability),
            com.mojang.serialization.Codec.intRange(1, 8).fieldOf("max_length").forGetter(d -> d.maxLength)
    ).apply(i, MossVinesDecorator::new));

    private final float probability;
    private final int maxLength;

    public MossVinesDecorator(float probability, int maxLength) {
        this.probability = probability;
        this.maxLength = maxLength;
    }

    @Override
    protected TreeDecoratorType<?> type() {
        return ModTreePlacers.MOSS_VINES.get();
    }

    @Override
    public void place(Context context) {
        BlockState body = ModBlocks.NAMEK_MOSS_VINES_PLANT.get().defaultBlockState();
        BlockState head = ModBlocks.NAMEK_MOSS_VINES.get().defaultBlockState().setValue(NamekMossVinesBlock.AGE, 25);
        for (BlockPos leaf : context.leaves()) {
            if (context.random().nextFloat() >= probability) continue;
            int length = 1 + context.random().nextInt(maxLength);
            BlockPos pos = leaf.below();
            int placed = 0;
            while (placed < length && context.isAir(pos)) {
                placed++;
                pos = pos.below();
            }
            // placed = bloques de aire libres que caben; las hebras de longitud 0 no se ponen.
            for (int k = 0; k < placed; k++) {
                context.setBlock(leaf.below(k + 1), k == placed - 1 ? head : body);
            }
        }
    }
}
