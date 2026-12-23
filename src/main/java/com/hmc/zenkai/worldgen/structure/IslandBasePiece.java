package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModStructures;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;

import java.util.BitSet;

/** Base de una isla de {@link OceanIslandStructure}: un talud de arenisca y arena desde la plantilla hasta el fondo. */
public class IslandBasePiece extends StructurePiece {

    /** Cuánto se abre el talud fuera de la huella, y cuántos bloques baja por cada uno que se aleja. */
    private static final int SKIRT = 10;
    private static final double DROP = 1.5;

    private final BlockPos corner;   // esquina mínima de la plantilla
    private final int sizeX, sizeZ;
    private final BitSet footprint;  // columnas con suelo en la capa 0

    private IslandBasePiece(BlockPos corner, int sizeX, int sizeZ, BitSet footprint) {
        super(ModStructures.ISLAND_BASE.get(), 0, box(corner, sizeX, sizeZ));
        this.corner = corner;
        this.sizeX = sizeX;
        this.sizeZ = sizeZ;
        this.footprint = footprint;
    }

    public IslandBasePiece(StructurePieceSerializationContext context, CompoundTag tag) {
        super(ModStructures.ISLAND_BASE.get(), tag);
        this.corner = new BlockPos(tag.getInt("CX"), tag.getInt("CY"), tag.getInt("CZ"));
        this.sizeX = tag.getInt("SX");
        this.sizeZ = tag.getInt("SZ");
        this.footprint = BitSet.valueOf(tag.getLongArray("Foot"));
    }

    static IslandBasePiece of(TemplateTiles.Tiles tiles, BlockPos corner) {
        int sx = tiles.size().getX(), sz = tiles.size().getZ();
        BitSet foot = new BitSet(sx * sz);
        for (TemplateTiles.Tile tile : tiles.tiles()) {
            if (tile.offset().getY() != 0) continue;
            for (var block : new Block[]{Blocks.SANDSTONE, Blocks.SAND, Blocks.STONE, Blocks.DIRT}) {
                for (var info : tile.template().filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), block)) {
                    BlockPos p = info.pos().offset(tile.offset());
                    if (p.getY() == 0) foot.set(p.getX() + p.getZ() * sx);
                }
            }
        }
        return new IslandBasePiece(corner, sx, sz, foot);
    }

    private static BoundingBox box(BlockPos c, int sx, int sz) {
        return new BoundingBox(c.getX() - SKIRT, c.getY() - 40, c.getZ() - SKIRT,
                c.getX() + sx - 1 + SKIRT, c.getY() - 1, c.getZ() + sz - 1 + SKIRT);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        tag.putInt("CX", corner.getX());
        tag.putInt("CY", corner.getY());
        tag.putInt("CZ", corner.getZ());
        tag.putInt("SX", sizeX);
        tag.putInt("SZ", sizeZ);
        tag.putLongArray("Foot", footprint.toLongArray());
    }

    @Override
    public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                            RandomSource random, BoundingBox chunkBox, ChunkPos chunkPos, BlockPos pivot) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = Math.max(chunkBox.minX(), boundingBox.minX()); x <= Math.min(chunkBox.maxX(), boundingBox.maxX()); x++) {
            for (int z = Math.max(chunkBox.minZ(), boundingBox.minZ()); z <= Math.min(chunkBox.maxZ(), boundingBox.maxZ()); z++) {
                double d = distance(x - corner.getX(), z - corner.getZ());
                if (d > SKIRT) continue;
                int top = corner.getY() - 1 - (int) Math.ceil(d * DROP);
                for (int y = top; y >= boundingBox.minY(); y--) {
                    BlockState state = level.getBlockState(pos.set(x, y, z));
                    if (!state.canBeReplaced()) break;
                    BlockState fill = top - y < 2 ? Blocks.SAND.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();
                    // La arena sobre agua caería al primer aviso: solo se usa si debajo ya hay algo firme.
                    if (fill.is(Blocks.SAND) && level.getBlockState(pos.below()).canBeReplaced()) {
                        fill = Blocks.SANDSTONE.defaultBlockState();
                    }
                    level.setBlock(pos, fill, 2);
                }
            }
        }
    }

    /** Distancia horizontal a la columna de la huella más cercana. */
    private double distance(int x, int z) {
        int best = Integer.MAX_VALUE;
        for (int i = footprint.nextSetBit(0); i >= 0; i = footprint.nextSetBit(i + 1)) {
            int dx = i % sizeX - x, dz = i / sizeX - z;
            best = Math.min(best, dx * dx + dz * dz);
        }
        return Math.sqrt(best);
    }
}
