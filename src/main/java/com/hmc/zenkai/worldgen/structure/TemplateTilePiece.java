package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.teleport.StructureAnchors;
import com.hmc.zenkai.registry.ModStructures;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.TemplateStructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.ProtectedBlockProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.List;

/**
 * Un trozo de una plantilla grande ({@link TemplateTiles}) como pieza de worldgen. {@link SingleTemplateStructure} emite
 * una por trozo no vacío; vainilla solo llama a {@code postProcess} de las piezas cuya caja toca el chunk, así que cada
 * chunk procesa solo sus trozos.
 *
 * <p>Se guarda con el id de la plantilla entera ({@code Template}), el índice del trozo ({@code TileX/Y/Z}) y la
 * posición del trozo ({@code TPX/Y/Z}). Al cargar se vuelve a pedir el trozo a {@link TemplateTiles}; el constructor
 * de vainilla carga mientras tanto una plantilla vacía ({@link #makeTemplateLocation}) para no meter la entera en la
 * caché del gestor. Si la plantilla cambió y el trozo ya no existe, la pieza queda vacía (no coloca nada).
 */
public class TemplateTilePiece extends TemplateStructurePiece {

    private static final ResourceLocation EMPTY = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "empty");

    private static final BlockIgnoreProcessor IGNORE = new BlockIgnoreProcessor(
            List.of(Blocks.STRUCTURE_VOID, Blocks.STRUCTURE_BLOCK, Blocks.JIGSAW));

    private static final ProtectedBlockProcessor PROTECTED =
            new ProtectedBlockProcessor(ModTags.Blocks.TEMPLATE_PROTECTED);

    private final int tx, ty, tz;
    /** Nivel del mar bajo el que el aire no se escribe (islas); {@code MIN_VALUE} en el resto. */
    private int seaLevel = Integer.MIN_VALUE;

    public TemplateTilePiece(StructureTemplateManager mgr, ResourceLocation id, TemplateTiles.Tile tile, BlockPos origin) {
        super(ModStructures.TEMPLATE_TILE.get(), 0, mgr, EMPTY, id.toString(), settings(), origin.offset(tile.offset()));
        this.tx = tile.tx();
        this.ty = tile.ty();
        this.tz = tile.tz();
        this.template = tile.template();
        this.boundingBox = this.template.getBoundingBox(this.placeSettings, this.templatePosition);
    }

    /** Constructor de carga desde disco. Lo referencia el StructurePieceType registrado. */
    public TemplateTilePiece(StructureTemplateManager mgr, CompoundTag tag) {
        super(ModStructures.TEMPLATE_TILE.get(), tag, mgr, id -> settings());
        this.tx = tag.getInt("TileX");
        this.ty = tag.getInt("TileY");
        this.tz = tag.getInt("TileZ");
        if (tag.contains("Sea")) keepWaterBelow(tag.getInt("Sea"));
        TemplateTiles.get(mgr, ResourceLocation.parse(this.templateName))
                .map(t -> t.tile(tx, ty, tz))
                .ifPresent(tile -> {
                    this.template = tile.template();
                    this.boundingBox = this.template.getBoundingBox(this.placeSettings, this.templatePosition);
                });
    }

    /** Esquina mínima de la plantilla ENTERA en el mundo (no la de este trozo). */
    public BlockPos structureOrigin() {
        return templatePosition.offset(-tx * TemplateTiles.TILE_XZ, -ty * TemplateTiles.TILE_Y, -tz * TemplateTiles.TILE_XZ);
    }

    TemplateTilePiece keepWaterBelow(int sea) {
        this.seaLevel = sea;
        this.placeSettings.addProcessor(new KeepWaterProcessor(sea));
        return this;
    }

    private static StructurePlaceSettings settings() {
        // knownShape: sin la pasada de shape-update del borde. Con trozos hay bordes DENTRO de la estructura, y un trozo
        // colocado antes que su vecino rompería lo que se apoya en él (antorchas, flores: updateShape devuelve aire si
        // falta el soporte, y nada lo devuelve después). Las formas guardadas ya son las correctas: se capturaron del
        // mundo. Mismo motivo que en StaticStructurePlacer.
        // PROTECTED: una plantilla que escribe tarde (top_layer_modification) y con aire borraría una esfera si se solapara.
        return new StructurePlaceSettings().addProcessor(IGNORE).addProcessor(PROTECTED)
                .addProcessor(SoftAirProcessor.INSTANCE).setKnownShape(true);
    }

    /** Solo lo usa el constructor de carga de vainilla: una plantilla vacía, el trozo real se pone después. */
    @Override
    protected ResourceLocation makeTemplateLocation() {
        return EMPTY;
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
        super.addAdditionalSaveData(context, tag);
        tag.putInt("TileX", tx);
        tag.putInt("TileY", ty);
        tag.putInt("TileZ", tz);
        if (seaLevel != Integer.MIN_VALUE) tag.putInt("Sea", seaLevel);
    }

    @Override
    protected void handleDataMarker(String name, BlockPos pos, ServerLevelAccessor level,
                                    RandomSource random, BoundingBox box) {
        // Marcador de datos -> punto de ancla nombrado (Instant Transmission). Ver StructureAnchors.
        StructureAnchors.capture(name, pos);
    }
}
