package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Iconos de técnica ya coloreados con {@link KiRamp}: los grises de la capa base se pasan por la rampa del ki (en vez de
 * multiplicarse) y encima va la capa de detalle con sus colores propios. Se hornea una textura por icono y color y se guardan
 * las últimas usadas: el selector de color del editor pide una nueva en cada paso del ratón.
 */
public final class TintedIcons {
    private TintedIcons() {}

    private static final int MAX = 128;
    /** Tonos de la capa base (0..1) en los que caen los puntos de la rampa. */
    private static final double L_MID = 0.42, L_BODY = 0.70, L_HOT = 0.97;
    /** Si más de esta parte del dibujo es blanco puro, ese blanco es el cuerpo y no un brillo: va al color, no al caliente. */
    private static final double HOT_MAX_SHARE = 0.45;

    private record Key(ResourceLocation base, int rgb) {}

    private static final LinkedHashMap<Key, ResourceLocation> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static int next;

    /**
     * @param detail capa sin teñir, o null
     * @param rim    filo claro alrededor de la figura negra del detalle (si no, desaparece sobre fondo oscuro)
     * @return la textura horneada, o null si la base no se pudo leer
     */
    public static ResourceLocation get(ResourceLocation base, ResourceLocation detail, boolean rim, int rgb) {
        Key key = new Key(base, rgb & 0xFFFFFF);
        if (CACHE.containsKey(key)) return CACHE.get(key);
        ResourceLocation out = null;
        try (NativeImage b = read(base); NativeImage d = detail == null ? null : read(detail)) {
            out = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "dynamic/ki_icon_" + next++);
            Minecraft.getInstance().getTextureManager().register(out, new DynamicTexture(bake(b, d, rim, KiRamp.of(rgb))));
        } catch (IOException e) {
            Zenkai.LOGGER.warn("No se pudo leer el icono {}", base, e);
        }
        CACHE.put(key, out);
        if (CACHE.size() > MAX) {
            var it = CACHE.entrySet().iterator();
            release(it.next().getValue());
            it.remove();
        }
        return out;
    }

    /** Al recargar recursos: los dibujos pueden haber cambiado. */
    public static void clear() {
        CACHE.values().forEach(TintedIcons::release);
        CACHE.clear();
    }

    private static void release(ResourceLocation tex) {
        if (tex != null) Minecraft.getInstance().getTextureManager().release(tex);
    }

    private static NativeImage read(ResourceLocation tex) throws IOException {
        try (var in = Minecraft.getInstance().getResourceManager().open(tex)) { return NativeImage.read(in); }
    }

    private static NativeImage bake(NativeImage base, NativeImage detail, boolean rim, KiRamp r) {
        int w = base.getWidth(), h = base.getHeight(), solid = 0, white = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if (alpha(base.getPixelRGBA(x, y)) == 0) continue;
            solid++;
            if (light(base.getPixelRGBA(x, y)) >= L_HOT) white++;
        }
        int top = white < solid * HOT_MAX_SHARE ? KiRamp.mix(r.color(), r.hot(), 0.55) : r.color();
        int[] stops = {KiRamp.dim(r.dark(), 0.8), KiRamp.dim(r.dark(), 1.1), KiRamp.dim(r.mid(), 1.1), r.color()};
        NativeImage out = new NativeImage(w, h, true);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = base.getPixelRGBA(x, y), a = alpha(p), argb = 0;
            if (a > 0) argb = (a << 24) | (tone(light(p), stops, top) & 0xFFFFFF);
            if (detail != null && x < detail.getWidth() && y < detail.getHeight()) {
                int q = detail.getPixelRGBA(x, y);
                if (alpha(q) > 0) { out.setPixelRGBA(x, y, q); continue; }
                if (rim && nearFigure(detail, x, y)) argb = r.hot();
            }
            out.setPixelRGBA(x, y, swap(argb));
        }
        return out;
    }

    private static int tone(double l, int[] s, int top) {
        if (l >= L_HOT) return top;
        if (l < L_MID) return KiRamp.mix(s[0], s[1], l / L_MID);
        if (l < L_BODY) return KiRamp.mix(s[1], s[2], (l - L_MID) / (L_BODY - L_MID));
        return KiRamp.mix(s[2], s[3], (l - L_BODY) / (1.0 - L_BODY));
    }

    private static boolean nearFigure(NativeImage d, int x, int y) {
        return figure(d, x - 1, y) || figure(d, x + 1, y) || figure(d, x, y - 1) || figure(d, x, y + 1);
    }

    /** Píxel de la silueta negra. */
    private static boolean figure(NativeImage d, int x, int y) {
        if (x < 0 || y < 0 || x >= d.getWidth() || y >= d.getHeight()) return false;
        int p = d.getPixelRGBA(x, y);
        return alpha(p) > 0 && Math.max(p & 255, Math.max((p >> 8) & 255, (p >> 16) & 255)) < 40;
    }

    private static int alpha(int p) { return p >>> 24; }

    private static double light(int p) { return ((p & 255) + ((p >> 8) & 255) + ((p >> 16) & 255)) / 765.0; }

    /** NativeImage guarda ABGR; el resto del código, ARGB. */
    private static int swap(int c) { return (c & 0xFF00FF00) | ((c & 255) << 16) | ((c >> 16) & 255); }
}
