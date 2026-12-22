package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.race.RaceTextureUtil;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * Íconos de técnicas para GUI/HUD (overlay de combate, menú, barra de asignación).
 * Dos PNG de 20x20 por tipo (id = KiTechniqueType en minúsculas), en textures/gui/technique_ki/:
 *  - <id>.png: capa BASE en grises -> cada gris es un tono de la rampa del ki (KiRamp): contorno, medio, color y
 *    caliente. No se multiplica: con un ki casi negro el icono desaparecía (TintedIcons).
 *  - <id>_detail.png: capa de DETALLE, SIN teñir y encima de la base; puede llevar CUALQUIER
 *    color (la piel de unas manos, el negro de Goku), no solo blanco. Es OPCIONAL: si no existe,
 *    el icono es solo la base.
 * Antes eran un único PNG de 20x40 con las dos capas apiladas; se separaron para poder editar
 * cada capa por su cuenta sin acertar el desfase de fila.
 * Los PNG salen de tools/atlas_src/technique_icons.png con tools/split_technique_icons.py; ya NO
 * hay atlas en runtime ni ordinal() que mantener alineado: un tipo nuevo = un par de PNG nuevo.
 * Overload con tamaño: los íconos son 20x20 y las celdas de la barra de asignación también, así
 * que a tamaño natural ocupaban la celda ENTERA y se comían el marco y el número de la posición.
 * Se hereda el estado de blend explícito que ya tenía PhysicalIcons: setColor es GLOBAL y
 * cualquier widget anterior del frame puede haber dejado un alfa < 1 sin resetear.
 */
public final class TechniqueIcons {
    private TechniqueIcons() {}

    private static final int CELL = 20;

    private static final ResourceLocation[] LOCATIONS = new ResourceLocation[KiTechniqueType.values().length];
    private static final ResourceLocation[] DETAIL_LOCATIONS = new ResourceLocation[LOCATIONS.length];
    private static final boolean[] exists = new boolean[LOCATIONS.length];
    private static final boolean[] detailExists = new boolean[LOCATIONS.length];
    private static long nextCheckMs = 0L;

    private static ResourceLocation locationOf(KiTechniqueType type) {
        int i = type.ordinal();
        if (LOCATIONS[i] == null) {
            LOCATIONS[i] = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                    "textures/gui/technique_ki/" + type.id() + ".png");
        }
        return LOCATIONS[i];
    }

    private static ResourceLocation detailLocationOf(KiTechniqueType type) {
        int i = type.ordinal();
        if (DETAIL_LOCATIONS[i] == null) {
            DETAIL_LOCATIONS[i] = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                    "textures/gui/technique_ki/" + type.id() + "_detail.png");
        }
        return DETAIL_LOCATIONS[i];
    }

    /** Existencia cacheada y refrescada cada 2 s (resourceExists toca el ResourceManager). */
    private static boolean existsFor(KiTechniqueType type) {
        long now = System.currentTimeMillis();
        if (now >= nextCheckMs) {
            nextCheckMs = now + 2000;
            for (KiTechniqueType t : KiTechniqueType.values()) {
                exists[t.ordinal()] = RaceTextureUtil.resourceExists(locationOf(t));
                detailExists[t.ordinal()] = RaceTextureUtil.resourceExists(detailLocationOf(t));
            }
        }
        return exists[type.ordinal()];
    }

    /** Color del icono: el de la técnica para el jugador LOCAL (la Genki Dama de un malvado es otra). */
    private static int rgbOf(KiTechnique t) {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        return p == null ? t.rgb() : com.hmc.zenkai.feature.technique.EvilSpiritBomb.rgb(p, t);
    }

    public static void draw(GuiGraphics g, int x, int y, KiTechnique t) {
        draw(g, x, y, CELL, t);
    }

    public static void draw(GuiGraphics g, int x, int y, int size, KiTechnique t) {
        if (size <= 0) return;

        // Icono propio (TechniqueDef.icon, 0.3.0): sustituye la celda del atlas compartido por
        // completo, incluido el marco de efecto — una técnica con textura propia dibuja su
        // propia identidad entera, no se mezcla con el lenguaje visual del atlas base.
        String custom = t.type().icon();
        if (!custom.isEmpty() && drawCustom(g, x, y, size, custom, rgbOf(t))) return;

        if (!existsFor(t.type())) {
            int m1 = Math.max(1, size / 20);
            int m3 = Math.max(2, size * 3 / 20);
            if (t.effect().borderRgb() != 0) {
                g.fill(x, y, x + size, y + size, t.effect().borderRgb());
            }
            g.fill(x + m3, y + m3, x + size - m3, y + size - m3, 0xFF000000 | rgbOf(t));
            return;
        }

        RenderSystem.enableBlend();

        // El efecto ya NO se dibuja debajo del icono: la celda 8 la ocupa ahora el tipo
        // EXPLOSION. Va como marco de 1 px alrededor, que además funciona igual en el HUD, en
        // el menú y en la barra de asignación sin robarle sitio al icono.
        int border = t.effect().borderRgb();
        if (border != 0) {
            int w = Math.max(1, size / 20);
            g.fill(x, y, x + size, y + w, border);
            g.fill(x, y + size - w, x + size, y + size, border);
            g.fill(x, y + w, x + w, y + size - w, border);
            g.fill(x + size - w, y + w, x + size, y + size - w, border);
        }

        g.setColor(1f, 1f, 1f, 1f);
        blit(g, x, y, size, t.type(), rgbOf(t));

        RenderSystem.disableBlend();
    }

    /**
     * Icono propio de una técnica (TechniqueDef.icon), UNA sola capa (sin el detalle blanco
     * separado que sí tiene el atlas compartido) — el contrato para un addon es "un PNG de
     * 20x20 (mismo tamaño de celda que el atlas base), blanco/gris, se tiñe entero", más simple
     * que replicar el sistema de dos capas. false si el recurso no existe (cae al atlas normal).
     */
    private static boolean drawCustom(GuiGraphics g, int x, int y, int size, String iconId, int rgb) {
        ResourceLocation id = ResourceLocation.tryParse(iconId);
        if (id == null) return false;
        if (!RaceTextureUtil.resourceExists(id)) return false;
        RenderSystem.enableBlend();
        g.setColor(((rgb >> 16) & 0xFF) / 255f, ((rgb >> 8) & 0xFF) / 255f, (rgb & 0xFF) / 255f, 1f);
        g.blit(id, x, y, size, size, 0f, 0f, CELL, CELL, CELL, CELL);
        g.setColor(1f, 1f, 1f, 1f);
        RenderSystem.disableBlend();
        return true;
    }

    /**
     * Vista previa de un TIPO aún sin instancia (p. ej. una fila de MasterScreen antes de
     * comprarlo): sin KiTechnique no hay efecto ni color elegido todavía, así que dibuja solo
     * las dos capas base con el rgb que se le pase (para una técnica firma, el {@code rgb} es
     * fijo = {@code type.defaultRgb()}) y sin el marco de efecto.
     */
    public static void draw(GuiGraphics g, int x, int y, int size, KiTechniqueType type, int rgb) {
        if (size <= 0) return;

        String custom = type.icon();
        if (!custom.isEmpty() && drawCustom(g, x, y, size, custom, rgb)) return;

        if (!existsFor(type)) {
            int m3 = Math.max(2, size * 3 / 20);
            g.fill(x + m3, y + m3, x + size - m3, y + size - m3, 0xFF000000 | rgb);
            return;
        }

        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        blit(g, x, y, size, type, rgb);

        RenderSystem.disableBlend();
    }

    /** Píxeles del borde de la silueta de cada icono (x, y), leídos una vez del PNG. */
    private static final java.util.Map<ResourceLocation, java.util.List<int[]>> EDGES = new java.util.HashMap<>();

    /**
     * Icono a 20 px con el efecto pintado sobre el BORDE DE SU PROPIA SILUETA, sin salirse de ella. Para el editor,
     * donde el icono va suelto sobre el panel y el marco cuadrado de {@link #draw} sobresalía del dibujo; en las
     * casillas (HUD, barra, lista) el marco sigue siendo lo correcto.
     */
    public static void drawContoured(GuiGraphics g, int x, int y, KiTechnique t) {
        int color = t.effect().borderRgb();
        String custom = t.type().icon();
        ResourceLocation tex = custom.isEmpty() ? null : ResourceLocation.tryParse(custom);
        if (tex == null || !RaceTextureUtil.resourceExists(tex)) tex = existsFor(t.type()) ? locationOf(t.type()) : null;
        draw(g, x, y, CELL, t.type(), rgbOf(t));
        if (color == 0 || tex == null) return;
        for (int[] p : EDGES.computeIfAbsent(tex, TechniqueIcons::edgesOf)) {
            g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, color);
        }
    }

    /** Píxeles opacos con algún vecino transparente (o en el canto de la celda). */
    private static java.util.List<int[]> edgesOf(ResourceLocation tex) {
        java.util.List<int[]> out = new java.util.ArrayList<>();
        var resource = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(tex);
        if (resource.isEmpty()) return out;
        try (var in = resource.get().open(); var img = com.mojang.blaze3d.platform.NativeImage.read(in)) {
            for (int py = 0; py < img.getHeight(); py++) {
                for (int px = 0; px < img.getWidth(); px++) {
                    if (opaque(img, px, py) && !(opaque(img, px - 1, py) && opaque(img, px + 1, py)
                            && opaque(img, px, py - 1) && opaque(img, px, py + 1))) {
                        out.add(new int[]{px, py});
                    }
                }
            }
        } catch (java.io.IOException e) {
            Zenkai.LOGGER.warn("No se pudo leer el icono {}", tex, e);
        }
        return out;
    }

    private static boolean opaque(com.mojang.blaze3d.platform.NativeImage img, int x, int y) {
        return x >= 0 && y >= 0 && x < img.getWidth() && y < img.getHeight()
                && (img.getPixelRGBA(x, y) >>> 24) >= 128;
    }

    /** Iconos con una figura negra en el detalle: sobre una ranura oscura no se veía, así que lleva un filo claro. */
    private static final java.util.Set<KiTechniqueType> DARK_FIGURE = java.util.EnumSet.of(
            KiTechniqueType.BARRIER, KiTechniqueType.EXPLOSION, KiTechniqueType.SPIRIT_BOMB);

    /** Icono (20x20) con su color ya aplicado por {@link TintedIcons}, escalado a {@code size}. */
    private static void blit(GuiGraphics g, int x, int y, int size, KiTechniqueType type, int rgb) {
        ResourceLocation tex = TintedIcons.get(locationOf(type),
                detailExists[type.ordinal()] ? detailLocationOf(type) : null, DARK_FIGURE.contains(type), rgb);
        if (tex != null) g.blit(tex, x, y, size, size, 0f, 0f, CELL, CELL, CELL, CELL);
    }
}
