package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;

public class ModBiomes {

    public static final ResourceKey<Biome> ROCKY_WASTELAND = register("rocky_wasteland");
    public static final ResourceKey<Biome> OTHERWORLD = register("otherworld");
    public static final ResourceKey<Biome> HFIL_BLOOD_SHORE = register("hfil_blood_shore");
    public static final ResourceKey<Biome> HFIL_NEEDLE_WASTES = register("hfil_needle_wastes");
    public static final ResourceKey<Biome> HFIL_CINDER_DUNES = register("hfil_cinder_dunes");
    /** Infierno helado (propuesta D, 2026-10-02): lagos de sangre congelada. */
    public static final ResourceKey<Biome> HFIL_FROZEN_LAKE = register("hfil_frozen_lake");
    /** Janemba Rift (2026-10-04): la grieta de maldad de Fusion Reborn; el bioma "peligroso". */
    public static final ResourceKey<Biome> HFIL_JANEMBA_RIFT = register("hfil_janemba_rift");
    public static final ResourceKey<Biome> NAMEK_PLAINS = register("namek_plains");
    // Biomas de cueva (1d): manchas bajo tierra, ver DimensionBiomeTables.caveUnder. La de agujas solo se distingue de la
    // de cristal por sus menas; aspecto y nombre son los mismos.
    public static final ResourceKey<Biome> NAMEK_CRYSTAL_CAVE = register("namek_crystal_cave");
    public static final ResourceKey<Biome> NAMEK_SPIRE_CAVE = register("namek_spire_cave");
    public static final ResourceKey<Biome> NAMEK_FLOODED_CAVE = register("namek_flooded_cave");
    public static final ResourceKey<Biome> NAMEK_NEST_CAVE = register("namek_nest_cave");
    public static final ResourceKey<Biome> NAMEK_HILLS  = register("namek_hills");
    public static final ResourceKey<Biome> NAMEK_OCEAN  = register("namek_ocean");
    public static final ResourceKey<Biome> NAMEK_SHORE  = register("namek_shore");
    public static final ResourceKey<Biome> NAMEK_FOREST = register("namek_forest");
    public static final ResourceKey<Biome> NAMEK_SPIRES = register("namek_spires");
    /** Franja baja y húmeda de tierra (islas y orillas); 2026-12-15, medida con la sonda de candidatos. */
    public static final ResourceKey<Biome> NAMEK_SWAMP = register("namek_swamp");
    /** Bosque de ajisas gigantes: el bosque húmedo de la banda de temperatura cálida. */
    public static final ResourceKey<Biome> NAMEK_GIANT_FOREST = register("namek_giant_forest");

        private static ResourceKey<Biome> register(String name)
        {
            return ResourceKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, name));
        }
}
