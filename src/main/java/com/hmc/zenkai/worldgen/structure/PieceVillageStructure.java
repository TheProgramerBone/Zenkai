package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModStructures;
import com.hmc.zenkai.worldgen.piecegraph.PieceCatalog;
import com.hmc.zenkai.worldgen.piecegraph.PieceGraphPlacer;
import com.hmc.zenkai.worldgen.piecegraph.PieceTemplate;
import com.hmc.zenkai.worldgen.piecegraph.PlacedPiece;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Estructura de worldgen que envuelve el motor de piezas ({@code worldgen.piecegraph}): una aldea que sale sola, definida
 * por JSON ({@code "type": "zenkai:piece_village"}). Las piezas se descubren solas por sus conectores
 * ({@link PieceTemplate}); el JSON solo dice cuál es la inicial, cuáles hay, con qué peso y con qué cupos.
 *
 * <p><b>Terreno.</b> La plaza se asienta en el punto más alto de su huella (con agua encima, un bloque por encima del agua) y
 * cada pieza que cuelga de ella sigue el relieve de SU huella con un tope de 1 bloque de diferencia respecto al hueco al que
 * se engancha ({@link #adjust}): la aldea sube y baja en escalones. Si el terreno queda más de {@code max_rise} por encima
 * (se enterraría) o más de {@code max_drop} por debajo (cimiento demasiado largo), no cabe y el motor prueba otra. Los
 * cimientos los pone {@link PieceVillagePiece}.
 *
 * <p><b>Cupos.</b> {@code max} lo respeta el motor; {@code min} se comprueba aquí: si faltan piezas obligatorias se repite
 * la generación con otra semilla (hasta {@link #ATTEMPTS}) y, si no sale, no hay aldea en ese punto.
 *
 * <p><b>Ancla.</b> Si el JSON da {@code anchor} (la plantilla del pedestal de una esfera), la posición de la estructura es la
 * de esa pieza, no la de la plaza: el radar de dragón da la esfera, y su comprobación de «saqueada» mira 32 bloques.
 */
public class PieceVillageStructure extends Structure {

    /** Una pieza del catálogo de la aldea, tal como la escribe el JSON. */
    public record PieceSpec(ResourceLocation template, int weight, int min, int max) {
        static final Codec<PieceSpec> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.fieldOf("template").forGetter(PieceSpec::template),
                Codec.intRange(1, 100).optionalFieldOf("weight", 1).forGetter(PieceSpec::weight),
                Codec.intRange(0, 64).optionalFieldOf("min", 0).forGetter(PieceSpec::min),
                Codec.intRange(0, 64).optionalFieldOf("max", 64).forGetter(PieceSpec::max)
        ).apply(i, PieceSpec::new));
    }

    public static final MapCodec<PieceVillageStructure> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            settingsCodec(inst),
            ResourceLocation.CODEC.fieldOf("start").forGetter(s -> s.start),
            PieceSpec.CODEC.listOf().fieldOf("pieces").forGetter(s -> s.pieces),
            Codec.intRange(2, 64).optionalFieldOf("max_pieces", 28).forGetter(s -> s.maxPieces),
            Codec.intRange(1, 16).optionalFieldOf("max_depth", 7).forGetter(s -> s.maxDepth),
            Codec.floatRange(0f, 1f).optionalFieldOf("terminate_chance", 0.1f).forGetter(s -> s.terminateChance),
            Codec.intRange(1, 64).optionalFieldOf("min_pieces", 8).forGetter(s -> s.minPieces),
            Codec.intRange(16, 100).optionalFieldOf("radius", 56).forGetter(s -> s.radius),
            Codec.intRange(0, 16).optionalFieldOf("max_drop", 8).forGetter(s -> s.maxDrop),
            Codec.intRange(0, 8).optionalFieldOf("max_rise", 2).forGetter(s -> s.maxRise),
            ResourceLocation.CODEC.optionalFieldOf("anchor").forGetter(s -> s.anchor)
    ).apply(inst, PieceVillageStructure::new));

    /** Generaciones que se prueban con semillas distintas antes de rendirse en ese punto. */
    private static final int ATTEMPTS = 6;
    /** Separación de la rejilla con que se muestrea el terreno bajo una pieza. */
    private static final int SAMPLE_STEP = 3;

    private final ResourceLocation start;
    private final List<PieceSpec> pieces;
    private final int maxPieces, maxDepth, minPieces, radius, maxDrop, maxRise;
    private final float terminateChance;
    private final Optional<ResourceLocation> anchor;

    public PieceVillageStructure(StructureSettings settings, ResourceLocation start, List<PieceSpec> pieces,
                                 int maxPieces, int maxDepth, float terminateChance, int minPieces, int radius,
                                 int maxDrop, int maxRise, Optional<ResourceLocation> anchor) {
        super(settings);
        this.start = start;
        this.pieces = pieces;
        this.maxPieces = maxPieces;
        this.maxDepth = maxDepth;
        this.terminateChance = terminateChance;
        this.minPieces = minPieces;
        this.radius = radius;
        this.maxDrop = maxDrop;
        this.maxRise = maxRise;
        this.anchor = anchor;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        StructureTemplateManager mgr = ctx.structureTemplateManager();
        PieceTemplate startTpl = PieceTemplate.scan(mgr, start).orElse(null);
        StructureTemplate startTemplate = mgr.get(start).orElse(null);
        if (startTpl == null || startTemplate == null) return Optional.empty();
        PieceCatalog catalog = PieceCatalog.scanSpecs(mgr, pieces.stream()
                .map(p -> new PieceCatalog.Spec(p.template(), p.weight(), p.min(), p.max())).toList());

        ChunkPos chunk = ctx.chunkPos();
        int cx = chunk.getMiddleBlockX(), cz = chunk.getMiddleBlockZ();
        Map<Long, Integer> floors = new HashMap<>();

        for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
            RandomSource random = ctx.random();
            Rotation rot = Rotation.getRandom(random);
            StructurePlaceSettings ps = new StructurePlaceSettings().setRotation(rot).setMirror(Mirror.NONE)
                    .setRotationPivot(BlockPos.ZERO);
            BoundingBox local = startTemplate.getBoundingBox(ps, BlockPos.ZERO);
            // Plaza centrada en el chunk; el suelo, el más alto de su huella.
            int ox = cx - (local.minX() + local.maxX()) / 2;
            int oz = cz - (local.minZ() + local.maxZ()) / 2;
            BoundingBox startBox = startTemplate.getBoundingBox(ps, new BlockPos(ox, 0, oz));
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (int x = startBox.minX(); x <= startBox.maxX() + SAMPLE_STEP - 1; x += SAMPLE_STEP) {
                for (int z = startBox.minZ(); z <= startBox.maxZ() + SAMPLE_STEP - 1; z += SAMPLE_STEP) {
                    int f = floorAt(ctx, floors, Math.min(x, startBox.maxX()), Math.min(z, startBox.maxZ()));
                    lo = Math.min(lo, f);
                    hi = Math.max(hi, f);
                }
            }
            // Una plaza sobre una pendiente fuerte o en pleno mar no se asienta.
            if (hi - lo > maxDrop || hi + 12 > ctx.heightAccessor().getMaxBuildHeight() || hi < ctx.chunkGenerator().getSeaLevel() - 4) {
                continue;
            }
            BlockPos startPos = new BlockPos(ox, hi, oz);
            PieceGraphPlacer.Config cfg = new PieceGraphPlacer.Config(maxPieces, maxDepth, terminateChance, 6);
            List<PlacedPiece> result = PieceGraphPlacer.generateTerrain(mgr, random, startTpl, startPos, rot, catalog, cfg,
                    (PieceGraphPlacer.Terrain) box -> adjust(ctx, floors, box, cx, cz));
            if (result.size() < minPieces) continue;
            boolean ok = true;
            for (PieceCatalog.Entry e : catalog.all()) {
                if (PieceGraphPlacer.count(result, e.piece().nbt()) < e.min()) { ok = false; break; }
            }
            if (!ok) continue;

            BlockPos stubPos = startPos;
            if (anchor.isPresent()) {
                for (PlacedPiece p : result) {
                    if (p.nbt().equals(anchor.get())) {
                        stubPos = p.templatePosition();
                        break;
                    }
                }
            }
            List<PlacedPiece> finalPieces = result;
            return Optional.of(new GenerationStub(stubPos, builder -> {
                for (PlacedPiece p : finalPieces) {
                    builder.addPiece(new PieceVillagePiece(mgr, p.nbt(), p.templatePosition(), p.rotation()));
                }
            }));
        }
        return Optional.empty();
    }

    /**
     * ¿Cabe la caja y a qué altura? Dentro del radio; el suelo de la pieza sigue el relieve de su huella (su punto más
     * alto) pero NUNCA se aparta más de 1 bloque de la altura del hueco al que se engancha, así que cada unión es un
     * escalón que se sube andando y la aldea completa sube y baja en cadena (casas a distintas alturas). Con la altura ya
     * elegida, el terreno de la huella debe quedar entre {@code floor - max_drop} y {@code floor + max_rise}; si no, se
     * rechaza y el motor prueba otra pieza. Devuelve el desplazamiento vertical, o null si no cabe.
     */
    private Integer adjust(GenerationContext ctx, Map<Long, Integer> floors, BoundingBox box, int cx, int cz) {
        if (Math.abs(box.minX() - cx) > radius || Math.abs(box.maxX() - cx) > radius
                || Math.abs(box.minZ() - cz) > radius || Math.abs(box.maxZ() - cz) > radius) return null;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (int x = box.minX(); x <= box.maxX() + SAMPLE_STEP - 1; x += SAMPLE_STEP) {
            for (int z = box.minZ(); z <= box.maxZ() + SAMPLE_STEP - 1; z += SAMPLE_STEP) {
                int f = floorAt(ctx, floors, Math.min(x, box.maxX()), Math.min(z, box.maxZ()));
                lo = Math.min(lo, f);
                hi = Math.max(hi, f);
            }
        }
        int dy = Math.max(-1, Math.min(1, hi - box.minY()));
        int floorY = box.minY() + dy;
        if (hi > floorY + maxRise || lo < floorY - maxDrop) return null;
        return dy;
    }

    /** Fila de suelo de una columna: sustituye el bloque de superficie, o va un bloque sobre el agua. Con caché por generación. */
    private static int floorAt(GenerationContext ctx, Map<Long, Integer> cache, int x, int z) {
        return cache.computeIfAbsent(BlockPos.asLong(x, 0, z), k -> {
            int top = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.WORLD_SURFACE_WG,
                    ctx.heightAccessor(), ctx.randomState());
            int floor = ctx.chunkGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                    ctx.heightAccessor(), ctx.randomState());
            return top != floor ? top : top - 1;
        });
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.PIECE_VILLAGE.get();
    }
}
