package com.hmc.zenkai.registry;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.worldgen.structure.BloodPondPiece;
import com.hmc.zenkai.worldgen.structure.BloodPondStructure;
import com.hmc.zenkai.worldgen.structure.FriezaCocoonPiece;
import com.hmc.zenkai.worldgen.structure.FriezaCocoonStructure;
import com.hmc.zenkai.worldgen.structure.IslandBasePiece;
import com.hmc.zenkai.worldgen.structure.OceanIslandStructure;
import com.hmc.zenkai.worldgen.structure.PieceVillagePiece;
import com.hmc.zenkai.worldgen.structure.PieceVillageStructure;
import com.hmc.zenkai.worldgen.structure.SegmentPiece;
import com.hmc.zenkai.worldgen.structure.SingleTemplateStructure;
import com.hmc.zenkai.worldgen.structure.TemplateTilePiece;
import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

public final class ModStructures {
    private ModStructures() {}

    public static final DeferredRegister<StructureType<?>> TYPES =
            DeferredRegister.create(Registries.STRUCTURE_TYPE, Zenkai.MOD_ID);

    public static final DeferredRegister<StructurePieceType> PIECES =
            DeferredRegister.create(Registries.STRUCTURE_PIECE, Zenkai.MOD_ID);

    /** Estructura de UNA plantilla .nbt de cualquier tamaño, definida por JSON. Ver {@link SingleTemplateStructure}. */
    public static final DeferredHolder<StructureType<?>, StructureType<SingleTemplateStructure>> SINGLE_TEMPLATE =
            TYPES.register("single_template", () -> () -> SingleTemplateStructure.CODEC);

    // Id histórico de la atalaya de Kami (antes KamiStructure, 22 segmentos de <=48). Desde 2026-12-03 Kami es una sola
    // plantilla con el tipo genérico de arriba; el id se mantiene registrado con el mismo codec para que un datapack que
    // aún lo nombre siga cargando (los ids de registro no se retiran).
    public static final DeferredHolder<StructureType<?>, StructureType<SingleTemplateStructure>> KAMI_PALACE =
            TYPES.register("kami_palace", () -> () -> SingleTemplateStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> SEGMENT =
            PIECES.register("segment", () -> (StructurePieceType.StructureTemplateType) SegmentPiece::new);

    /** Un trozo en memoria de una plantilla grande (ver TemplateTiles): lo que emite zenkai:single_template. */
    public static final DeferredHolder<StructurePieceType, StructurePieceType> TEMPLATE_TILE =
            PIECES.register("template_tile", () -> (StructurePieceType.StructureTemplateType) TemplateTilePiece::new);

    /** Aldea hecha con el motor de piezas (worldgen.piecegraph), definida por JSON. Ver {@link PieceVillageStructure}. */
    public static final DeferredHolder<StructureType<?>, StructureType<PieceVillageStructure>> PIECE_VILLAGE =
            TYPES.register("piece_village", () -> () -> PieceVillageStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> PIECE_VILLAGE_PIECE =
            PIECES.register("piece_village", () -> (StructurePieceType.StructureTemplateType) PieceVillagePiece::new);

    // Landmark del Blood Pond, Fase 6 del rework del HFIL (ver
    // .claude/docs/mundo/worldgen.md). BloodPondPiece NO es un
    // StructureTemplateType (no lee NBT, ver su javadoc) — usa el StructurePieceType genérico.
    public static final DeferredHolder<StructureType<?>, StructureType<BloodPondStructure>> BLOOD_POND =
            TYPES.register("blood_pond", () -> () -> BloodPondStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> BLOOD_POND_PIECE =
            PIECES.register("blood_pond", () -> BloodPondPiece::new);

    // El capullo de Freezer (propuesta H del HFIL, Dragon Ball Super). Pieza a mano, como el
    // Blood Pond: ver FriezaCocoonPiece.
    public static final DeferredHolder<StructureType<?>, StructureType<FriezaCocoonStructure>> FRIEZA_COCOON =
            TYPES.register("frieza_cocoon", () -> () -> FriezaCocoonStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> FRIEZA_COCOON_PIECE =
            PIECES.register("frieza_cocoon", () -> FriezaCocoonPiece::new);

    /** Plantilla asentada en mar abierto como isla (la Kame House). Ver {@link OceanIslandStructure}. */
    public static final DeferredHolder<StructureType<?>, StructureType<OceanIslandStructure>> OCEAN_ISLAND =
            TYPES.register("ocean_island", () -> () -> OceanIslandStructure.CODEC);

    public static final DeferredHolder<StructurePieceType, StructurePieceType> ISLAND_BASE =
            PIECES.register("island_base", () -> IslandBasePiece::new);

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        PIECES.register(bus);
    }
}