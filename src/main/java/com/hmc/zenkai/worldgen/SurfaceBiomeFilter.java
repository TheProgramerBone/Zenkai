package com.hmc.zenkai.worldgen;

import com.hmc.zenkai.registry.ModWorldgenTypes;
import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;
import org.jetbrains.annotations.NotNull;

/**
 * Como {@code minecraft:biome}, pero pregunta por el bioma de SUPERFICIE de la columna en vez de por el del punto. Lo usan
 * las menas de Namek que cambian de un bioma a otro: bajo tierra el punto puede caer en una mancha de cueva, y con el filtro
 * de vanilla la mancha decidiría qué menas hay (regla: dentro de una cueva de bioma, las menas son las de arriba).
 */
public final class SurfaceBiomeFilter extends PlacementFilter {
    private static final SurfaceBiomeFilter INSTANCE = new SurfaceBiomeFilter();
    public static final MapCodec<SurfaceBiomeFilter> CODEC = MapCodec.unit(() -> INSTANCE);

    private SurfaceBiomeFilter() {}

    public static SurfaceBiomeFilter surfaceBiome() {
        return INSTANCE;
    }

    @Override
    protected boolean shouldPlace(PlacementContext context, RandomSource random, BlockPos pos) {
        var feature = context.topFeature()
                .orElseThrow(() -> new IllegalStateException("SurfaceBiomeFilter solo sirve en una placed feature de bioma"));
        // En lo alto del mundo la profundidad es negativa: ahí nunca hay bioma de cueva.
        var biome = context.getLevel().getBiome(pos.atY(context.getLevel().getMaxBuildHeight() - 1));
        return context.generator().getBiomeGenerationSettings(biome).hasFeature(feature);
    }

    @Override
    public @NotNull PlacementModifierType<?> type() {
        return ModWorldgenTypes.SURFACE_BIOME.get();
    }
}
