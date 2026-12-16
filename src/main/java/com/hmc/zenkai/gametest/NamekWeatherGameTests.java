package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.namekweather.NamekWeather;
import com.hmc.zenkai.feature.namekweather.NamekWeather.State;
import com.hmc.zenkai.registry.ModBiomes;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.EnumMap;
import java.util.List;

/**
 * Clima de Namek (1c). El servidor de gametests no carga la dimensión: se prueban la máquina de estados, el guardado y lo
 * que aportan los datos (sin precipitación en el bioma no llovería aunque el clima dijera que sí).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekWeatherGameTests {
    private NamekWeatherGameTests() {}

    private static final int MINUTE = 20 * 60;

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekWeatherAlternatesWithClear(GameTestHelper helper) {
        RandomSource random = RandomSource.create(8L);
        for (State s : List.of(State.RAIN, State.STORM, State.GREAT_STORM)) {
            for (int i = 0; i < 500; i++) {
                NamekWeather.Phase p = NamekWeather.next(s, random);
                helper.assertTrue(p.state() == State.CLEAR, "Tras " + s + " salió " + p.state());
                helper.assertTrue(p.ticks() >= 40 * MINUTE && p.ticks() <= 90 * MINUTE, "Despejado fuera de 40-90 min: " + p.ticks());
            }
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekWeatherMixAndDurations(GameTestHelper helper) {
        RandomSource random = RandomSource.create(1206L);
        EnumMap<State, Integer> count = new EnumMap<>(State.class);
        int rolls = 60_000;
        for (int i = 0; i < rolls; i++) {
            NamekWeather.Phase p = NamekWeather.next(State.CLEAR, random);
            count.merge(p.state(), 1, Integer::sum);
            int min = p.state() == State.GREAT_STORM ? 3 : 5;
            int max = p.state() == State.GREAT_STORM ? 5 : 10;
            helper.assertTrue(p.ticks() >= min * MINUTE && p.ticks() <= max * MINUTE, p.state() + " duró " + p.ticks());
        }
        helper.assertTrue(!count.containsKey(State.CLEAR), "Tras despejado salió otro despejado");
        double great = count.getOrDefault(State.GREAT_STORM, 0) / (double) rolls;
        double storm = count.getOrDefault(State.STORM, 0) / (double) (rolls - count.getOrDefault(State.GREAT_STORM, 0));
        helper.assertTrue(Math.abs(great - 1.0 / 15.0) < 0.01, "Gran tormenta: " + great);
        helper.assertTrue(Math.abs(storm - 0.25) < 0.015, "Tormenta con rayos: " + storm);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekWeatherSurvivesSaving(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        CompoundTag in = new CompoundTag();
        in.putInt("state", State.GREAT_STORM.ordinal());
        in.putInt("ticks", 1234);
        NamekWeather loaded = NamekWeather.load(in, registries);
        CompoundTag out = loaded.save(new CompoundTag(), registries);
        helper.assertTrue(loaded.state() == State.GREAT_STORM && loaded.ticks() == 1234, "No se leyó lo guardado");
        helper.assertTrue(out.equals(in), "Guardar no devuelve lo leído: " + out);
        in.putInt("state", 99);
        helper.assertTrue(NamekWeather.load(in, registries).state() == State.CLEAR, "Un estado desconocido debe caer a despejado");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void namekBiomesCanRain(GameTestHelper helper) {
        var biomes = helper.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        for (var key : List.of(ModBiomes.NAMEK_PLAINS, ModBiomes.NAMEK_FOREST, ModBiomes.NAMEK_HILLS, ModBiomes.NAMEK_SHORE,
                ModBiomes.NAMEK_OCEAN, ModBiomes.NAMEK_SPIRES, ModBiomes.NAMEK_SWAMP, ModBiomes.NAMEK_GIANT_FOREST,
                ModBiomes.NAMEK_CRYSTAL_CAVE, ModBiomes.NAMEK_SPIRE_CAVE, ModBiomes.NAMEK_FLOODED_CAVE, ModBiomes.NAMEK_NEST_CAVE)) {
            Biome biome = biomes.getOrThrow(key);
            helper.assertTrue(biome.hasPrecipitation(), key.location() + " sin precipitación");
            // Lo alto del mundo es el caso frío: ni ahí debe nevar.
            var top = new net.minecraft.core.BlockPos(0, 319, 0);
            helper.assertTrue(biome.getPrecipitationAt(top) == Biome.Precipitation.RAIN, key.location() + " nevaría a Y 319");
        }
        helper.succeed();
    }
}
