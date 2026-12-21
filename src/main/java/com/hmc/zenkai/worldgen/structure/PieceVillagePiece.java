package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.List;

/**
 * Una pieza de la aldea de {@link PieceVillageStructure}: una plantilla pequeña con su rotación (el motor de piezas la
 * eligió al encajarla). Aporta dos cosas que la colocación por comando de {@code PieceGraphPlacer#placeAll} no tenía:
 * <ul>
 *   <li><b>Cimientos</b>: bajo el suelo de la pieza ({@code boundingBox.minY()}), cada columna que cae en el aire o en el
 *   agua se rellena hacia abajo hasta el suelo real. Pilotes de madera de pantano cada 4 bloques (y en las esquinas) y,
 *   entre ellos, tierra solo si el hueco es corto y seco (hasta 3): un pozo hondo o con agua deja ver los pilotes. Es lo
 *   que hace que la misma aldea valga en llanura y en pantano.</li>
 *   <li><b>Marcadores de datos</b>: un bloque de estructura en modo DATA con metadatos {@code namekian} planta un
 *   Namekiano persistente en ese punto (una vez: solo en el chunk que contiene el marcador).</li>
 * </ul>
 * Se guarda con su plantilla y su rotación ({@code Rot}); las posiciones ya las guarda vainilla.
 */
public class PieceVillagePiece extends TemplateStructurePiece {

    /** Profundidad máxima de un cimiento: el motor ya descartó cajas más hondas, esto es solo el seguro. */
    private static final int MAX_FOUNDATION = 12;
    /** Hueco seco más hondo que se rellena con tierra entre pilotes. */
    private static final int MAX_FILL = 3;

    public PieceVillagePiece(StructureTemplateManager mgr, ResourceLocation id, BlockPos pos, Rotation rotation) {
        super(ModStructures.PIECE_VILLAGE_PIECE.get(), 0, mgr, id, id.toString(), settings(rotation), pos);
    }

    /** Constructor de carga desde disco. Lo referencia el StructurePieceType registrado. */
    public PieceVillagePiece(StructureTemplateManager mgr, CompoundTag tag) {
        super(ModStructures.PIECE_VILLAGE_PIECE.get(), tag, mgr, id -> settings(Rotation.valueOf(tag.getString("Rot"))));
    }

    private static StructurePlaceSettings settings(Rotation rotation) {
        // Mismo pivote que PieceGraphPlacer (el origen de la plantilla): la matemática de encaje depende de él. Los
        // conectores y los vacíos no se colocan; el bloque de estructura tampoco (se lee como marcador, no se pone).
        return new StructurePlaceSettings().setRotation(rotation).setMirror(Mirror.NONE).setRotationPivot(BlockPos.ZERO)
                .addProcessor(new BlockIgnoreProcessor(List.of(Blocks.STRUCTURE_VOID, Blocks.STRUCTURE_BLOCK,
                        Blocks.JIGSAW, ModBlocks.PIECE_CONNECTOR.get())))
                .setKnownShape(true);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putString("Rot", this.placeSettings.getRotation().name());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        super.postProcess(level, structures, generator, random, chunkBox, chunkPos, pivot);
        BoundingBox box = this.boundingBox;
        int floorY = box.minY();
        int x0 = Math.max(box.minX(), chunkBox.minX()), x1 = Math.min(box.maxX(), chunkBox.maxX());
        int z0 = Math.max(box.minZ(), chunkBox.minZ()), z1 = Math.min(box.maxZ(), chunkBox.maxZ());
        BlockState pillar = ModBlocks.MIRE_LOG.get().defaultBlockState();
        BlockState fill = ModBlocks.NAMEKIAN_DIRT.get().defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                // Solo columnas que el suelo de la pieza ocupa de verdad (un bloque que no es el vacío del borde).
                p.set(x, floorY, z);
                if (level.getBlockState(p).isAir()) continue;
                int depth = 0;
                boolean wet = false;
                for (int y = floorY - 1; y >= level.getMinBuildHeight() && depth < MAX_FOUNDATION; y--, depth++) {
                    p.set(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (!(s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced())) break;
                    if (!s.getFluidState().isEmpty()) wet = true;
                }
                if (depth == 0 || depth >= MAX_FOUNDATION) continue; // sin hueco, o sin suelo a la vista: no se cimienta
                boolean isPillar = (x - box.minX()) % 4 == 0 && (z - box.minZ()) % 4 == 0
                        || (x == box.minX() || x == box.maxX()) && (z == box.minZ() || z == box.maxZ());
                if (!isPillar && (wet || depth > MAX_FILL)) continue;
                BlockState state = isPillar ? pillar : fill;
                for (int y = floorY - 1; y >= floorY - depth; y--) {
                    p.set(x, y, z);
                    level.setBlock(p, state, 2);
                }
            }
        }
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox chunkBox) {
        if (!"namekian".equals(name) || !chunkBox.isInside(pos)) return;
        var villager = ModEntities.NAMEKIAN.get().create(level.getLevel());
        if (villager == null) return;
        villager.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, random.nextFloat() * 360F, 0F);
        villager.setPersistenceRequired();
        villager.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), MobSpawnType.STRUCTURE, null);
        level.addFreshEntityWithPassengers(villager);
    }
}
