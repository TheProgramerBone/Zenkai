package com.hmc.zenkai.client.model;

import com.hmc.zenkai.Zenkai;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteResourceLoader;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.renderer.texture.atlas.sources.LazyLoadedImage;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Fuente del atlas de bloques que genera, AL CARGAR LOS RECURSOS, las piezas de textura conectada
 * ({@code _ct_h}, {@code _ct_v}, {@code _ct_corner}, {@code _ct_full}) de texturas que NO son nuestras: los
 * cristales vanilla (petición del usuario 2026-12-03). Se declara en {@code assets/minecraft/atlases/blocks.json}
 * (las listas de fuentes de los atlas se suman entre packs).
 *
 * <p>Por qué en tiempo de carga y no con {@code tools/gen_connected_textures.py} como las piezas de Zenkai:
 * así el mod no lleva píxeles de Mojang copiados (las texturas vanilla son de Mojang) y las piezas salen de
 * la textura que de verdad está puesta, también la de un resource pack.
 *
 * <p>Mismo algoritmo que el perfil «tile» del script: marco del mismo ancho en los cuatro lados (1/16 del
 * ancho de la textura: 1 px en vanilla, 2 px en un pack de 32x) y el hueco que deja el marco al quitarse se
 * rellena repitiendo el interior. Una textura animada usa solo su primer fotograma.
 */
public record ConnectedPieceSource(List<ResourceLocation> textures) implements SpriteSource {

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final MapCodec<ConnectedPieceSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.list(ResourceLocation.CODEC).fieldOf("textures").forGetter(ConnectedPieceSource::textures)
    ).apply(i, ConnectedPieceSource::new));

    public static final SpriteSourceType TYPE = new SpriteSourceType(CODEC);

    /** h, v, corner, full: en el orden que espera {@link ConnectedTextureModel}. */
    static final String[] SUFFIXES = {"_ct_h", "_ct_v", "_ct_corner", "_ct_full"};

    /** Id de la pieza generada: {@code zenkai:block/connected/<espacio>/<ruta sin block/><sufijo>}. */
    static ResourceLocation pieceId(ResourceLocation base, String suffix) {
        String path = base.getPath().startsWith("block/") ? base.getPath().substring(6) : base.getPath();
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                "block/connected/" + base.getNamespace() + "/" + path + suffix);
    }

    @Override
    public void run(ResourceManager resourceManager, Output output) {
        for (ResourceLocation tex : textures) {
            ResourceLocation file = TEXTURE_ID_CONVERTER.idToFile(tex);
            Optional<Resource> res = resourceManager.getResource(file);
            if (res.isEmpty()) {
                LOGGER.warn("[Zenkai] textura conectada: no existe {}", file);
                continue;
            }
            LazyLoadedImage image = new LazyLoadedImage(file, res.get(), SUFFIXES.length);
            for (int piece = 0; piece < SUFFIXES.length; piece++) {
                output.add(pieceId(tex, SUFFIXES[piece]), new PieceSupplier(image, piece, pieceId(tex, SUFFIXES[piece])));
            }
        }
    }

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    private record PieceSupplier(LazyLoadedImage image, int piece, ResourceLocation id) implements SpriteSupplier {
        @Override
        public @Nullable SpriteContents apply(SpriteResourceLoader loader) {
            try {
                NativeImage out = build(image.get(), piece);
                return new SpriteContents(id, new FrameSize(out.getWidth(), out.getHeight()), out, ResourceMetadata.EMPTY);
            } catch (IOException | RuntimeException e) {
                LOGGER.error("[Zenkai] textura conectada: no se pudo generar {}", id, e);
                return null;
            } finally {
                image.release();
            }
        }

        @Override
        public void discard() {
            image.release();
        }
    }

    /** 0 = h (sin columnas de marco), 1 = v (sin filas), 2 = esquina interior, 3 = sin marco. */
    static NativeImage build(NativeImage src, int piece) {
        int size = src.getWidth(); // cuadrada: si es una tira animada, el primer fotograma
        int f = Math.max(1, size / 16);
        int lo = f, hi = size - 1 - f, inner = hi - lo + 1;
        boolean keepRows = piece == 0, keepCols = piece == 1;
        NativeImage out = new NativeImage(size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                boolean inRow = y < lo || y > hi, inCol = x < lo || x > hi;
                int wx = inCol ? Math.floorMod(x - lo, inner) + lo : x;
                int wy = inRow ? Math.floorMod(y - lo, inner) + lo : y;
                int px;
                if (keepRows && inRow) px = src.getPixelRGBA(wx, y);        // fila de marco, continuada a lo largo
                else if (keepCols && inCol) px = src.getPixelRGBA(x, wy);   // columna de marco, continuada
                else px = src.getPixelRGBA(wx, wy);                          // interior repetido
                out.setPixelRGBA(x, y, px);
            }
        }
        if (piece == 2) {
            // Esquina interior: el píxel de la esquina pertenece a la línea de marco max(dx, dy) contando desde ella;
            // toma la columna si dx >= dy y la fila si no (las dos líneas giran en L, como en el script).
            int mid = size / 2;
            for (int cy : new int[]{0, size - 1}) {
                for (int cx : new int[]{0, size - 1}) {
                    int sx = cx == 0 ? 1 : -1, sy = cy == 0 ? 1 : -1;
                    for (int dy = 0; dy < f; dy++) {
                        for (int dx = 0; dx < f; dx++) {
                            int x = cx + sx * dx, y = cy + sy * dy;
                            out.setPixelRGBA(x, y, dx >= dy ? src.getPixelRGBA(x, mid) : src.getPixelRGBA(mid, y));
                        }
                    }
                }
            }
        }
        return out;
    }
}
