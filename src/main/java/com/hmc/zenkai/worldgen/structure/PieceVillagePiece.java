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

    /** Los caminos no llevan cimientos: se pegan al terreno columna a columna, como las calles de la aldea de vainilla. */
    private boolean isPath() {
        return this.templateName.contains("village_path");
    }

    /** Cuánto puede subir o bajar un tramo de camino respecto al suelo de su pieza para seguir el terreno. */
    private static final int MAX_PATH_SHIFT = 3;
    /** Marca de columna que no se pega al suelo (agua, hueco hondo): se cimienta como cualquier pieza. */
    private static final int RIGID = Integer.MIN_VALUE;

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BoundingBox box = this.boundingBox;
        int floorY = box.minY();
        int topY = Math.min(box.maxY(), level.getMaxBuildHeight() - 1);
        int x0 = Math.max(box.minX(), chunkBox.minX()), x1 = Math.min(box.maxX(), chunkBox.maxX());
        int z0 = Math.max(box.minZ(), chunkBox.minZ()), z1 = Math.min(box.maxZ(), chunkBox.maxZ());
        if (x0 > x1 || z0 > z1) { super.postProcess(level, structures, generator, random, chunkBox, chunkPos, pivot); return; }
        boolean path = isPath();

        // 1) Suelo real de cada columna del camino, ANTES de tocar nada (después ya estaría la pieza encima).
        int[][] shift = path ? scanGround(level, x0, x1, z0, z1, floorY) : null;

        // 2) Despejar el volumen de la pieza (de su suelo al techo): lo que no escriba la plantilla queda en aire, así una
        //    colina no se mete dentro de una casa ni quedan hojas o hierba alta en mitad de la sala. La plantilla se coloca
        //    después y pisa este aire; los vacíos de estructura (structure_void) de la plantilla siguen sin tocar nada.
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        BlockState air = Blocks.AIR.defaultBlockState();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                for (int y = floorY; y <= topY; y++) {
                    p.set(x, y, z);
                    if (!level.getBlockState(p).isAir()) level.setBlock(p, air, 2);
                }
            }
        }

        super.postProcess(level, structures, generator, random, chunkBox, chunkPos, pivot);

        // 3) Camino: cada columna sube o baja hasta el terreno. El resto de piezas: cimientos hacia abajo.
        BlockState fill = ModBlocks.NAMEKIAN_DIRT.get().defaultBlockState();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int d = path ? shift[x - x0][z - z0] : RIGID;
                if (d == RIGID) foundation(level, box, floorY, x, z, p);
                else if (d != 0) shiftColumn(level, x, z, floorY, topY, d, fill, p);
            }
        }
    }

    /**
     * Desplazamiento vertical de cada columna de un camino: {@code suelo del terreno - suelo de la pieza}, acotado a
     * ±{@link #MAX_PATH_SHIFT}. {@link #RIGID} si la columna es de agua o no tiene suelo a la vista (ahí valen los cimientos).
     */
    private int[][] scanGround(WorldGenLevel level, int x0, int x1, int z0, int z1, int floorY) {
        int[][] out = new int[x1 - x0 + 1][z1 - z0 + 1];
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                int res = RIGID;
                for (int y = floorY + MAX_PATH_SHIFT + 2; y >= floorY - MAX_PATH_SHIFT - 2; y--) {
                    p.set(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (!s.getFluidState().isEmpty()) break;
                    if (s.isAir() || s.canBeReplaced() || s.is(net.minecraft.tags.BlockTags.LEAVES)
                            || s.is(net.minecraft.tags.BlockTags.LOGS)) continue;
                    int d = y - floorY;
                    if (d >= -MAX_PATH_SHIFT && d <= MAX_PATH_SHIFT) res = d;
                    break;
                }
                out[x - x0][z - z0] = res;
            }
        }
        return out;
    }

    /** Mueve la columna de la pieza {@code d} bloques; lo que queda bajo el nuevo suelo se rellena con tierra. */
    private static void shiftColumn(WorldGenLevel level, int x, int z, int floorY, int topY, int d,
                                    BlockState fill, BlockPos.MutableBlockPos p) {
        int h = topY - floorY;
        BlockState[] col = new BlockState[h + 1];
        for (int k = 0; k <= h; k++) col[k] = level.getBlockState(p.set(x, floorY + k, z));
        int from = Math.min(floorY, floorY + d), to = Math.min(level.getMaxBuildHeight() - 1, floorY + h + Math.max(0, d));
        for (int y = from; y <= to; y++) {
            int k = y - d - floorY;
            BlockState st = k < 0 ? fill : k > h ? Blocks.AIR.defaultBlockState() : col[k];
            p.set(x, y, z);
            if (!level.getBlockState(p).equals(st)) level.setBlock(p, st, 2);
        }
    }

    /** Cimientos de una columna (ver la nota de la clase). */
    private static void foundation(WorldGenLevel level, BoundingBox box, int floorY, int x, int z, BlockPos.MutableBlockPos p) {
        BlockState pillar = ModBlocks.MIRE_LOG.get().defaultBlockState();
        BlockState fill = ModBlocks.NAMEKIAN_DIRT.get().defaultBlockState();
        // Solo columnas que el suelo de la pieza ocupa de verdad (un bloque que no es el vacío del borde).
        p.set(x, floorY, z);
        if (level.getBlockState(p).isAir()) return;
        int depth = 0;
        boolean wet = false;
        for (int y = floorY - 1; y >= level.getMinBuildHeight() && depth < MAX_FOUNDATION; y--, depth++) {
            p.set(x, y, z);
            BlockState s = level.getBlockState(p);
            if (!(s.isAir() || !s.getFluidState().isEmpty() || s.canBeReplaced())) break;
            if (!s.getFluidState().isEmpty()) wet = true;
        }
        if (depth == 0 || depth >= MAX_FOUNDATION) return; // sin hueco, o sin suelo a la vista: no se cimienta
        boolean isPillar = (x - box.minX()) % 4 == 0 && (z - box.minZ()) % 4 == 0
                || (x == box.minX() || x == box.maxX()) && (z == box.minZ() || z == box.maxZ());
        if (!isPillar && (wet || depth > MAX_FILL)) return;
        BlockState state = isPillar ? pillar : fill;
        for (int y = floorY - 1; y >= floorY - depth; y--) {
            p.set(x, y, z);
            level.setBlock(p, state, 2);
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
