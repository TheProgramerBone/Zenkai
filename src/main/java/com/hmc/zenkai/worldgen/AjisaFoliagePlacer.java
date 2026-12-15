package com.hmc.zenkai.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.level.LevelSimulatedReader;
import net.minecraft.world.level.levelgen.feature.configurations.TreeConfiguration;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacer;
import net.minecraft.world.level.levelgen.feature.foliageplacers.FoliagePlacerType;

/**
 * Copa de la ajisa: una BOLA de verdad (2026-12-15, maqueta 1b) con algún hueco en el borde. El {@code FancyFoliagePlacer} de
 * vanilla pone el mismo radio en todas las capas intermedias (un cilindro con tapas) y no sale redonda. El radio de cada
 * capa sale del círculo; {@code offset} sube el centro sobre la punta del tronco; el {@code radiusOffset} de la copa
 * (negativo en la copa lateral de las ajisas grandes) encoge la bola.
 */
public class AjisaFoliagePlacer extends FoliagePlacer {
    public static final MapCodec<AjisaFoliagePlacer> CODEC = RecordCodecBuilder.mapCodec(i ->
            foliagePlacerParts(i).and(com.mojang.serialization.Codec.intRange(20, 100)
                    .optionalFieldOf("vertical_percent", 100).forGetter(p -> p.verticalPercent))
                    .apply(i, AjisaFoliagePlacer::new));

    /** 100 = bola; menos = elipsoide aplastado (la copa ancha y baja del árbol de pantano). */
    private final int verticalPercent;

    public AjisaFoliagePlacer(IntProvider radius, IntProvider offset) {
        this(radius, offset, 100);
    }

    public AjisaFoliagePlacer(IntProvider radius, IntProvider offset, int verticalPercent) {
        super(radius, offset);
        this.verticalPercent = verticalPercent;
    }

    @Override
    protected FoliagePlacerType<?> type() {
        return ModTreePlacers.AJISA_FOLIAGE.get();
    }

    @Override
    protected void createFoliage(LevelSimulatedReader level, FoliageSetter setter, RandomSource random, TreeConfiguration config,
                                 int maxFreeTreeHeight, FoliageAttachment attachment, int foliageHeight, int foliageRadius, int offset) {
        int r = Math.max(1, foliageRadius + attachment.radiusOffset());
        double vr = Math.max(1.0, r * verticalPercent / 100.0);
        int vy = (int) Math.floor(vr + 0.5);
        for (int dy = -vy; dy <= vy; dy++) {
            // radio de esta capa: la elipse (r*r + r/2 de holgura para que la bola no saque «orejas» en el ecuador)
            double t = (double) dy / (vr + 0.5);
            int range = (int) Math.round(Math.sqrt(Math.max(0.0, r * r + r * 0.5 - t * t * (r * r + r * 0.5))));
            if (range <= 0) continue;
            placeLeavesRow(level, setter, random, config, attachment.pos(), range, offset + dy, attachment.doubleTrunk());
        }
    }

    @Override
    public int foliageHeight(RandomSource random, int height, TreeConfiguration config) {
        return 2;
    }

    @Override
    protected boolean shouldSkipLocation(RandomSource random, int dx, int y, int dz, int range, boolean large) {
        int d2 = dx * dx + dz * dz;
        if (d2 > range * range + range) return true;
        // huecos sueltos solo en el borde
        return d2 >= (range - 1) * (range - 1) + 1 && range >= 3 && random.nextInt(14) == 0;
    }
}
