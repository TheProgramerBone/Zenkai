package com.hmc.zenkai.datagen;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.DimensionBiomeTables;
import net.minecraft.data.CachedOutput;
import net.minecraft.data.DataProvider;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Escribe {@code data/zenkai/dimension/namek.json} y {@code otherworld.json} desde {@link DimensionBiomeTables}. Esos dos
 * archivos ya NO viven en {@code src/main/resources} (una copia allí duplicaría el recurso: los dos directorios se montan
 * juntos). {@code htc.json} sigue a mano: es {@code minecraft:fixed}, no hay reparto que tabular.
 */
public class DimensionBiomeTableProvider implements DataProvider {
    private final PackOutput.PathProvider path;

    public DimensionBiomeTableProvider(PackOutput output) {
        this.path = output.createPathProvider(PackOutput.Target.DATA_PACK, "dimension");
    }

    @Override
    public @NotNull CompletableFuture<?> run(@NotNull CachedOutput cache) {
        List<CompletableFuture<?>> out = new ArrayList<>();
        for (DimensionBiomeTables.Dimension dim : DimensionBiomeTables.ALL) {
            out.add(DataProvider.saveStable(cache, DimensionBiomeTables.toJson(dim),
                    path.json(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, dim.name()))));
        }
        return CompletableFuture.allOf(out.toArray(CompletableFuture[]::new));
    }

    @Override
    public @NotNull String getName() {
        return "Zenkai dimension biome tables";
    }
}
