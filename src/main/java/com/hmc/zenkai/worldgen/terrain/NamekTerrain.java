package com.hmc.zenkai.worldgen.terrain;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBiomes;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.DensityFunctions;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.Noises;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.placement.CaveSurface;
import net.minecraft.world.level.levelgen.synth.NormalNoise;

/**
 * El relieve de Namek (2026-12-14, silueta del anime): mucho mar salpicado de islas, llanuras onduladas y mesetas de
 * paredes cortadas. Las agujas sueltas son una feature ({@code NamekSpireFeature}). Ruidos propios: la forma ya no copia
 * la del Overworld de la misma seed. Para retocar: cambiar aquí, {@code runData} y mirar {@code runDimensionMaps}.
 */
public final class NamekTerrain {
    private NamekTerrain() {}

    public static final int SEA_LEVEL = 63;

    public static final ResourceKey<NoiseGeneratorSettings> SETTINGS =
            ResourceKey.create(Registries.NOISE_SETTINGS, id("namek_noise"));

    private static final ResourceKey<NormalNoise.NoiseParameters> CONTINENT = noise("continent");
    private static final ResourceKey<NormalNoise.NoiseParameters> ISLANDS = noise("islands");
    private static final ResourceKey<NormalNoise.NoiseParameters> MESA = noise("mesa");
    private static final ResourceKey<NormalNoise.NoiseParameters> ROLLING = noise("rolling");
    private static final ResourceKey<NormalNoise.NoiseParameters> ROUGH = noise("rough");
    private static final ResourceKey<NormalNoise.NoiseParameters> TEMPERATURE = noise("temperature");
    private static final ResourceKey<NormalNoise.NoiseParameters> HUMIDITY = noise("humidity");
    /** Manchas de los biomas de cueva: va en el eje de rareza, que no interviene en la forma. */
    private static final ResourceKey<NormalNoise.NoiseParameters> CAVES = noise("caves");

    /** «Continentalidad»: tierra o mar. La misma función reparte los biomas, así que una isla es tierra también en bioma. */
    private static final ResourceKey<DensityFunction> CONTINENTS = function("continents");
    /** «Erosión»: cuanto más baja, meseta. El mismo valor elige el bioma de las mesetas. */
    private static final ResourceKey<DensityFunction> EROSION = function("erosion");
    private static final ResourceKey<DensityFunction> HEIGHT = function("height");
    private static final ResourceKey<DensityFunction> LOW_HEIGHT = function("low_height");

    public static void noises(BootstrapContext<NormalNoise.NoiseParameters> ctx) {
        // primer octavo -N: una onda de unos 2^N bloques.
        ctx.register(CONTINENT, new NormalNoise.NoiseParameters(-9, 1.0, 1.0, 0.5, 0.25));
        ctx.register(ISLANDS, new NormalNoise.NoiseParameters(-7, 1.0, 0.5, 0.25));
        ctx.register(MESA, new NormalNoise.NoiseParameters(-8, 1.0, 0.5, 0.25));
        ctx.register(ROLLING, new NormalNoise.NoiseParameters(-7, 1.0, 0.6, 0.3));
        ctx.register(ROUGH, new NormalNoise.NoiseParameters(-5, 1.0, 0.8));
        ctx.register(TEMPERATURE, new NormalNoise.NoiseParameters(-9, 1.0, 0.5));
        // Humedad con onda de ~1024 bloques (antes -8, ~256): con -8 el bosque, el bosque gigante y el pantano salían en
        // motas de pocos cientos de bloques. Medido con NamekCandidateGameTests (variante n2, seed 62890840): parches pequeños
        // del bosque 42 % → 29 %, del bosque gigante 43 % → 23 %, y el reparto de áreas casi igual.
        ctx.register(HUMIDITY, new NormalNoise.NoiseParameters(-10, 1.0, 0.5));
        ctx.register(CAVES, new NormalNoise.NoiseParameters(-8, 1.0, 0.5));
    }

    public static void functions(BootstrapContext<DensityFunction> ctx) {
        TerrainKit kit = kit(ctx);
        // Continente grande + islas pequeñas, algo inclinado hacia el mar.
        ctx.register(CONTINENTS, DensityFunctions.flatCache(DensityFunctions.add(
                DensityFunctions.constant(-0.08),
                DensityFunctions.add(
                        DensityFunctions.mul(DensityFunctions.constant(0.75), kit.noise2d(CONTINENT)),
                        DensityFunctions.mul(DensityFunctions.constant(0.6), kit.noise2d(ISLANDS))))));
        ctx.register(EROSION, kit.noise2d(MESA));
        // Sin mesetas: fondo del mar, costa, llanura y ondulación. La usa la superficie preliminar.
        ctx.register(LOW_HEIGHT, DensityFunctions.cache2d(DensityFunctions.add(base(kit), rolling(kit))));
        // Dos escalones de meseta (+28 y +56), solo sobre tierra.
        ctx.register(HEIGHT, DensityFunctions.cache2d(DensityFunctions.add(
                kit.function(LOW_HEIGHT),
                DensityFunctions.mul(
                        kit.curve(EROSION,
                                -0.48, 56.0, -0.455, 30.0, -0.285, 28.0, -0.262, 0.0),
                        kit.curve(CONTINENTS, -0.11, 0.0, 0.02, 1.0)))));
    }

    /** Fondo del mar → orilla → interior, en bloques. Los cortes -0.19 y -0.11 son los de la tabla de biomas. */
    private static DensityFunction base(TerrainKit kit) {
        return kit.curve(CONTINENTS,
                -0.80, 30.0,
                -0.45, 42.0,
                -0.22, 57.0,
                -0.15, 63.0,
                -0.08, 67.0,
                0.20, 70.0,
                0.70, 76.0);
    }

    /** Ondulación: fuerte en tierra, apenas en el fondo del mar. */
    private static DensityFunction rolling(TerrainKit kit) {
        return DensityFunctions.mul(kit.noise2d(ROLLING), kit.curve(CONTINENTS, -0.20, 5.0, 0.05, 18.0));
    }

    public static void settings(BootstrapContext<NoiseGeneratorSettings> ctx) {
        TerrainKit kit = new TerrainKit(ctx.lookup(Registries.DENSITY_FUNCTION), ctx.lookup(Registries.NOISE));
        DensityFunction preliminary = DensityFunctions.add(kit.function(LOW_HEIGHT), DensityFunctions.constant(-8.0));
        ctx.register(SETTINGS, kit.build(
                kit.function(HEIGHT),
                DensityFunctions.mul(DensityFunctions.constant(3.0), kit.noise3d(ROUGH, 1.0, 1.0)),
                preliminary,
                kit.function(CONTINENTS),
                kit.function(EROSION),
                kit.noise2d(TEMPERATURE),
                kit.noise2d(HUMIDITY),
                DensityFunctions.flatCache(new NamekCavePatchesFunction(
                        new DensityFunction.NoiseHolder(ctx.lookup(Registries.NOISE).getOrThrow(CAVES)),
                        kit.function(CONTINENTS), kit.function(EROSION), kit.noise2d(TEMPERATURE), kit.noise2d(HUMIDITY))),
                ModBlocks.NAMEKIAN_STONE.get().defaultBlockState(),
                Blocks.WATER.defaultBlockState(),
                surface(),
                SEA_LEVEL));
    }

    private static TerrainKit kit(BootstrapContext<DensityFunction> ctx) {
        return new TerrainKit(ctx.lookup(Registries.DENSITY_FUNCTION), ctx.lookup(Registries.NOISE));
    }

    private static SurfaceRules.RuleSource surface() {
        SurfaceRules.RuleSource stone = block(ModBlocks.NAMEKIAN_STONE.get());
        SurfaceRules.RuleSource dirt = block(ModBlocks.NAMEKIAN_DIRT.get());
        SurfaceRules.RuleSource sand = block(ModBlocks.NAMEKIAN_SAND.get());
        SurfaceRules.RuleSource gravel = block(ModBlocks.NAMEKIAN_GRAVEL.get());
        SurfaceRules.RuleSource grass = block(ModBlocks.NAMEKIAN_GRASS_BLOCK.get());

        SurfaceRules.ConditionSource floor = SurfaceRules.stoneDepthCheck(0, true, CaveSurface.FLOOR);
        SurfaceRules.ConditionSource under = SurfaceRules.stoneDepthCheck(0, true, 4, CaveSurface.FLOOR);
        SurfaceRules.ConditionSource deeper = SurfaceRules.stoneDepthCheck(0, true, 6, CaveSurface.FLOOR);

        SurfaceRules.RuleSource ocean = SurfaceRules.ifTrue(SurfaceRules.isBiome(ModBiomes.NAMEK_OCEAN),
                SurfaceRules.ifTrue(floor, SurfaceRules.sequence(
                        SurfaceRules.ifTrue(SurfaceRules.noiseCondition(Noises.GRAVEL, -2.0, -0.55), stone),
                        SurfaceRules.ifTrue(SurfaceRules.noiseCondition(Noises.GRAVEL, -0.55, -0.12), gravel),
                        sand)));
        SurfaceRules.RuleSource shore = SurfaceRules.ifTrue(SurfaceRules.isBiome(ModBiomes.NAMEK_SHORE),
                SurfaceRules.sequence(
                        SurfaceRules.ifTrue(floor, sand),
                        SurfaceRules.ifTrue(deeper, dirt)));
        // Fondo somero de los campos de agujas: arena, como el océano.
        SurfaceRules.RuleSource spireSea = SurfaceRules.ifTrue(SurfaceRules.isBiome(ModBiomes.NAMEK_SPIRES),
                SurfaceRules.ifTrue(SurfaceRules.not(SurfaceRules.waterBlockCheck(-1, 0)),
                        SurfaceRules.ifTrue(floor, sand)));
        // Pantano: hierba sobre tierra firme y tierra (no arena) bajo el agua, aunque la orilla baja quede bajo Y 66.
        SurfaceRules.RuleSource swamp = SurfaceRules.ifTrue(SurfaceRules.isBiome(ModBiomes.NAMEK_SWAMP),
                SurfaceRules.sequence(
                        // waterBlockCheck es verdadero EN SECO: con un not() delante salía hierba bajo el agua y tierra fuera.
                        SurfaceRules.ifTrue(SurfaceRules.waterBlockCheck(-1, 0),
                                SurfaceRules.ifTrue(SurfaceRules.stoneDepthCheck(0, false, CaveSurface.FLOOR), grass)),
                        SurfaceRules.ifTrue(under, dirt)));
        // Paredes de meseta en roca desnuda; las cimas y los escalones siguen con hierba. Van incluidas las tres cuevas: una
        // pared a más de ~25 bloques de la cima cae en la mancha que haya debajo y sin ellas saldría con hierba.
        SurfaceRules.RuleSource cliffs = SurfaceRules.ifTrue(SurfaceRules.isBiome(ModBiomes.NAMEK_HILLS, ModBiomes.NAMEK_CRYSTAL_CAVE,
                        ModBiomes.NAMEK_FLOODED_CAVE, ModBiomes.NAMEK_NEST_CAVE),
                SurfaceRules.ifTrue(SurfaceRules.steep(), stone));
        SurfaceRules.RuleSource underwater = SurfaceRules.ifTrue(
                SurfaceRules.not(SurfaceRules.waterBlockCheck(-1, 0)),
                SurfaceRules.ifTrue(under, dirt));
        SurfaceRules.RuleSource beach = SurfaceRules.ifTrue(
                SurfaceRules.not(SurfaceRules.yBlockCheck(VerticalAnchor.absolute(66), 0)),
                SurfaceRules.ifTrue(SurfaceRules.not(SurfaceRules.waterBlockCheck(0, 0)),
                        SurfaceRules.sequence(
                                SurfaceRules.ifTrue(floor, sand),
                                SurfaceRules.ifTrue(deeper, dirt))));
        SurfaceRules.RuleSource land = SurfaceRules.sequence(
                SurfaceRules.ifTrue(SurfaceRules.stoneDepthCheck(0, false, CaveSurface.FLOOR), grass),
                SurfaceRules.ifTrue(under, dirt));

        return SurfaceRules.sequence(
                SurfaceRules.ifTrue(SurfaceRules.verticalGradient("minecraft:bedrock_floor",
                        VerticalAnchor.bottom(), VerticalAnchor.aboveBottom(5)), block(Blocks.BEDROCK)),
                SurfaceRules.ifTrue(SurfaceRules.abovePreliminarySurface(),
                        SurfaceRules.sequence(ocean, shore, spireSea, swamp, cliffs, underwater, beach, land)));
    }

    private static SurfaceRules.RuleSource block(Block block) {
        return SurfaceRules.state(block.defaultBlockState());
    }

    private static ResourceKey<NormalNoise.NoiseParameters> noise(String name) {
        return ResourceKey.create(Registries.NOISE, id("namek/" + name));
    }

    private static ResourceKey<DensityFunction> function(String name) {
        return ResourceKey.create(Registries.DENSITY_FUNCTION, id("namek/" + name));
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }
}
