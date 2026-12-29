package com.hmc.zenkai.worldgen.structure;

import com.hmc.zenkai.registry.ModStructures;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;

import java.util.Optional;

/**
 * Estructura de worldgen hecha de UNA sola plantilla .nbt, del tamaño que sea, definida entera por JSON
 * ({@code "type": "zenkai:single_template"}). Para una construcción grande nueva basta con guardarla con
 * {@code /zenkai struct save} y escribir su JSON: sin Java y sin partirla en segmentos de 48.
 *
 * <p>Se coloca por trozos en memoria ({@link TemplateTiles}, una {@link TemplateTilePiece} por trozo): con una sola pieza,
 * vainilla procesaría la plantilla entera en cada chunk que toca.
 *
 * <p>El tope de 48 por eje era del bloque de estructura (la herramienta que guarda), nunca del formato: el juego coloca
 * una plantilla de cualquier tamaño y la recorta por chunk al generar. El único tope real es horizontal: vainilla solo
 * coloca piezas hasta unos 8 chunks del chunk de origen, así que la plantilla debe caber en ~±128 bloques alrededor del
 * ancla (en vertical no hay más tope que la altura del mundo). Para algo más ancho, el motor de piezas
 * ({@code worldgen.piecegraph}).
 *
 * <p>Colocación: barre anclas dentro del chunk y se queda con la más plana bajo una huella de {@code foot_size}
 * (sin agua encima salvo con {@code on_water}, desnivel {@code <= max_slope}, base {@code >= min_base_y} y con altura libre para la plantilla
 * entera). Ancla al MÍNIMO de la huella: en el peor caso el pie se entierra {@code max_slope} bloques, mucho menos visible
 * que flotar lo mismo. La plantilla se coloca en {@code ancla + offset}: el offset dice dónde cae la esquina mínima de la
 * plantilla respecto a la esquina del pie (la atalaya de Kami: pie en el origen, plataforma que sobresale 46 por cada
 * lado, offset -46,0,-46).
 */
public class SingleTemplateStructure extends Structure {

    public static final MapCodec<SingleTemplateStructure> CODEC = RecordCodecBuilder.mapCodec(inst -> inst.group(
            settingsCodec(inst),
            ResourceLocation.CODEC.fieldOf("template").forGetter(s -> s.template),
            BlockPos.CODEC.optionalFieldOf("offset", BlockPos.ZERO).forGetter(s -> s.offset),
            Codec.intRange(1, 160).optionalFieldOf("foot_size", 16).forGetter(s -> s.footSize),
            Codec.intRange(0, 64).optionalFieldOf("max_slope", 2).forGetter(s -> s.maxSlope),
            Codec.INT.optionalFieldOf("min_base_y", 58).forGetter(s -> s.minBaseY),
            Codec.intRange(2, 16).optionalFieldOf("foot_samples", 4).forGetter(s -> s.footSamples),
            Codec.BOOL.optionalFieldOf("centered_foot", false).forGetter(s -> s.centeredFoot),
            Codec.BOOL.optionalFieldOf("on_water", false).forGetter(s -> s.onWater)
    ).apply(inst, SingleTemplateStructure::new));

    /** Paso del barrido de anclas candidatas dentro del chunk. */
    private static final int SCAN_STEP = 4;
    private final ResourceLocation template;
    private final BlockPos offset;
    private final int footSize;
    private final int maxSlope;
    private final int minBaseY;
    /** Columnas muestreadas por lado de la huella (incluye los dos bordes). */
    private final int footSamples;
    /** La huella se mide centrada en el ancla (patas en las esquinas de una plantilla ancha), no desde ella. */
    private final boolean centeredFoot;
    /** El agua cuenta como suelo: se posa sobre la superficie del mar en vez de descartar el sitio. */
    private final boolean onWater;

    public SingleTemplateStructure(StructureSettings settings, ResourceLocation template, BlockPos offset,
                                   int footSize, int maxSlope, int minBaseY, int footSamples, boolean centeredFoot,
                                   boolean onWater) {
        super(settings);
        this.template = template;
        this.offset = offset;
        this.footSize = footSize;
        this.maxSlope = maxSlope;
        this.minBaseY = minBaseY;
        this.footSamples = footSamples;
        this.centeredFoot = centeredFoot;
        this.onWater = onWater;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext ctx) {
        StructureTemplateManager mgr = ctx.structureTemplateManager();
        // Una plantilla que no existe o no tiene nada: no se genera, en vez de colocar un hueco.
        TemplateTiles.Tiles tiles = TemplateTiles.get(mgr, template).orElse(null);
        if (tiles == null || tiles.isEmpty()) return Optional.empty();
        Vec3i size = tiles.size();

        if (!biomeFits(ctx)) return Optional.empty();
        BlockPos base = findFlatBase(ctx, offset.getY() + size.getY());
        if (base == null) return Optional.empty();

        // Un trozo por pieza (TemplateTiles): cada chunk procesa solo los trozos que pisa, no la plantilla entera.
        BlockPos origin = base.offset(offset);
        return Optional.of(new GenerationStub(base, builder -> {
            for (TemplateTiles.Tile tile : tiles.tiles()) {
                builder.addPiece(new TemplateTilePiece(mgr, template, tile, origin));
            }
        }));
    }

    /**
     * Descarte barato antes de medir el terreno: vainilla mira el bioma del ancla DESPUÉS, y medir un chunk son cientos de
     * columnas (0,4 s; buscar el Palacio de Kami no pasaba de 2 anillos). Si ningún ancla posible cae en un bioma válido, el
     * resultado iba a ser vacío igualmente. Se mira arriba del mundo, donde manda el bioma de superficie y nunca uno de cueva,
     * y a nivel del mar por los generadores de otros mods que repartan biomas por altura.
     */
    private boolean biomeFits(GenerationContext ctx) {
        ChunkPos chunk = ctx.chunkPos();
        int top = ctx.heightAccessor().getMaxBuildHeight() - 1, sea = ctx.chunkGenerator().getSeaLevel();
        for (int ox = 0; ox < 16; ox += SCAN_STEP) {
            for (int oz = 0; oz < 16; oz += SCAN_STEP) {
                int qx = (chunk.getMinBlockX() + ox) >> 2, qz = (chunk.getMinBlockZ() + oz) >> 2;
                for (int y : new int[]{top, sea}) {
                    if (ctx.validBiome().test(ctx.biomeSource().getNoiseBiome(qx, y >> 2, qz, ctx.randomState().sampler()))) return true;
                }
            }
        }
        return false;
    }

    private BlockPos findFlatBase(GenerationContext ctx, int height) {
        ChunkPos chunk = ctx.chunkPos();
        int maxBaseY = ctx.heightAccessor().getMaxBuildHeight() - height;
        int footStep = Math.max(1, footSize / (footSamples - 1));

        BlockPos best = null;
        int bestSlope = Integer.MAX_VALUE;

        for (int ox = 0; ox < 16; ox += SCAN_STEP) {
            for (int oz = 0; oz < 16; oz += SCAN_STEP) {
                int bx = chunk.getMinBlockX() + ox;
                int bz = chunk.getMinBlockZ() + oz;

                int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
                boolean water = false, tooSteep = false;

                int shift = centeredFoot ? -footSize / 2 : 0;
                for (int x = 0; x <= footSize && !water && !tooSteep; x += footStep) {
                    for (int z = 0; z <= footSize; z += footStep) {
                        int surface = ctx.chunkGenerator().getBaseHeight(bx + shift + x, bz + shift + z,
                                Heightmap.Types.WORLD_SURFACE_WG, ctx.heightAccessor(), ctx.randomState());
                        int floor = ctx.chunkGenerator().getBaseHeight(bx + shift + x, bz + shift + z,
                                Heightmap.Types.OCEAN_FLOOR_WG, ctx.heightAccessor(), ctx.randomState());
                        if (!onWater && surface != floor) { water = true; break; }   // columna de agua encima
                        int ground = onWater ? surface : floor;
                        lo = Math.min(lo, ground);
                        hi = Math.max(hi, ground);
                        if (hi - lo > maxSlope) { tooSteep = true; break; }   // ya no vale: no medir el resto
                    }
                }
                if (water || tooSteep) continue;

                int slope = hi - lo;
                if (slope > maxSlope) continue;
                if (lo < minBaseY || lo > maxBaseY) continue;

                if (slope < bestSlope) {
                    bestSlope = slope;
                    best = new BlockPos(bx, lo, bz);
                }
            }
        }
        return best;
    }

    @Override
    public StructureType<?> type() {
        return ModStructures.SINGLE_TEMPLATE.get();
    }
}
