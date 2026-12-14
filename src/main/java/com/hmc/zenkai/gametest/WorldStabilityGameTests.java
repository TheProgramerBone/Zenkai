package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.mojang.serialization.Lifecycle;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Sin aviso de «ajustes experimentales» por culpa del mod (mixins *StabilityMixin): ninguna entrada de datos de
 * Zenkai puede quedar como experimental, ni tampoco el registro de dimensiones.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldStabilityGameTests {
    private WorldStabilityGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ownWorldDataIsNotExperimental(GameTestHelper helper) {
        RegistryAccess access = helper.getLevel().getServer().registryAccess();
        List<String> bad = new ArrayList<>();
        int[] seen = {0};
        access.registries().forEach(entry -> collect(entry.value(), bad, seen));

        helper.assertTrue(seen[0] > 0, "no se encontró ninguna entrada de datos de Zenkai que comprobar");
        helper.assertTrue(bad.isEmpty(), "entradas de Zenkai experimentales: " + bad);
        helper.assertTrue(access.registryOrThrow(Registries.LEVEL_STEM).registryLifecycle() == Lifecycle.stable(),
                "el registro de dimensiones sigue como experimental");
        helper.succeed();
    }

    /** Entradas del namespace del mod, de registros de datos (los fijos del juego ya son estables). */
    private static <T> void collect(Registry<T> registry, List<String> bad, int[] seen) {
        for (ResourceKey<T> key : registry.registryKeySet()) {
            if (!Zenkai.MOD_ID.equals(key.location().getNamespace())) continue;
            registry.registrationInfo(key).ifPresent(info -> {
                seen[0]++;
                if (info.lifecycle() != Lifecycle.stable()) bad.add(registry.key().location() + " / " + key.location());
            });
        }
    }
}
