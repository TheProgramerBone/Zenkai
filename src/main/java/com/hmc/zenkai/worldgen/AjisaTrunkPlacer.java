package com.hmc.zenkai.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacer;
import net.minecraft.world.level.levelgen.feature.trunkplacers.TrunkPlacerType;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Tronco de la ajisa (2026-12-15, maqueta 1b): una columna FINA (1 bloque) que se desvía un bloque de lado cada pocos
 * bloques —conectado por cara, no en diagonal— y termina en UNA sola copa en bola. Con {@code branches > 0} sale además una
 * rama que sube en diagonal a media altura y lleva una segunda copa más pequeña (las ajisas grandes).
 *
 * <p>Por qué no el {@code BendingTrunkPlacer} de vanilla: pone una copa en CADA bloque de su curva y salían cápsulas y
 * bananas en vez de bolas; el {@code ForkingTrunkPlacer} sale recto. Este devuelve exactamente las copas que se pidan.
 */
public class AjisaTrunkPlacer extends TrunkPlacer {
    public static final MapCodec<AjisaTrunkPlacer> CODEC = RecordCodecBuilder.mapCodec(i ->
            trunkPlacerParts(i).and(com.mojang.serialization.Codec.intRange(0, 2).fieldOf("branches")
                    .forGetter(p -> p.branches)).apply(i, AjisaTrunkPlacer::new));

    private final int branches;

    public AjisaTrunkPlacer(int baseHeight, int heightRandA, int heightRandB, int branches) {
        super(baseHeight, heightRandA, heightRandB);
        this.branches = branches;
    }

    @Override
    protected TrunkPlacerType<?> type() {
        return ModTreePlacers.AJISA_TRUNK.get();
    }

    @Override
    public List<FoliagePlacer.FoliageAttachment> placeTrunk(LevelSimulatedReader level, BiConsumer<BlockPos, BlockState> setter,
                                                           RandomSource random, int height, BlockPos pos, TreeConfiguration config) {
        setDirtAt(level, setter, random, pos.below(), config);
        List<FoliagePlacer.FoliageAttachment> out = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x = pos.getX(), z = pos.getZ();
        // Un desvío cada 4-6 bloques, nunca en los 3 primeros ni en el último tramo (la copa se asienta sobre el tronco recto).
        int nextJog = 3 + random.nextInt(3);
        Direction lean = Direction.Plane.HORIZONTAL.getRandomDirection(random);
        int[] colX = new int[height], colZ = new int[height];
        for (int i = 0; i < height; i++) {
            int y = pos.getY() + i;
            if (i == nextJog && i < height - 3) {
                // el bloque del desvío se pone ANTES de mover la columna: así se unen por cara
                placeLog(level, setter, random, p.set(x, y, z), config);
                x += lean.getStepX();
                z += lean.getStepZ();
                nextJog += 4 + random.nextInt(3);
                if (random.nextInt(3) == 0) lean = Direction.Plane.HORIZONTAL.getRandomDirection(random);
            }
            placeLog(level, setter, random, p.set(x, y, z), config);
            colX[i] = x;
            colZ[i] = z;
        }
        int topX = x, topZ = z;
        out.add(new FoliagePlacer.FoliageAttachment(new BlockPos(topX, pos.getY() + height, topZ), 0, false));

        if (branches > 0 && height >= 12) {
            Direction side = lean.getOpposite();
            int startI = (int) (height * 0.55);
            int bx = colX[startI], bz = colZ[startI];
            int by = pos.getY() + startI;
            int len = 3 + random.nextInt(2);
            for (int s = 1; s <= len; s++) {
                bx += side.getStepX();
                bz += side.getStepZ();
                if (s % 2 == 0) by++;
                placeLog(level, setter, random, p.set(bx, by, bz), config);
                if (s % 2 == 1) { by++; placeLog(level, setter, random, p.set(bx, by, bz), config); }
            }
            out.add(new FoliagePlacer.FoliageAttachment(new BlockPos(bx, by + 1, bz), -2, false));
        }
        return out;
    }
}
