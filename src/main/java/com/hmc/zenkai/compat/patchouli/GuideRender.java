package com.hmc.zenkai.compat.patchouli;

import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.guide.GuideHover;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import vazkii.patchouli.api.IComponentRenderContext;

import java.util.ArrayList;
import java.util.List;

/**
 * Piezas comunes de las páginas propias del Manual técnico, con la paleta de la familia tecnológica (maqueta aprobada por el
 * usuario el 2026-11-30, variante B). Coordenadas de PÁGINA de Patchouli: 116 de ancho, la cabecera en y = 0, el contenido de
 * y = 16 a y = 138 (debajo viven las flechas de pasar página).
 *
 * Las máquinas se pintan SIN placa de fondo (pedido del usuario: nada de cuadros negros), solo el icono del bloque entre
 * flechas, como el catalizador de JEI. Las cifras van en placas oscuras como las de las pantallas de máquina; el color de un
 * tipo de Ki va en una muestra a la izquierda de la cifra, nunca en la cifra (regla de gui-tecnologia.md).
 */
final class GuideRender {
    private GuideRender() {}

    static final int W = 116;
    static final int TOP = 16;
    static final int BOTTOM = 138;
    static final int SLOT = 16;

    static final int TRAY = 0xFFC4C2BB;
    static final int SHADE = ZenkaiTechPalette.CHASSIS_SHADE;
    static final int HI = ZenkaiTechPalette.CHASSIS_HI;
    static final int LABEL = ZenkaiTechPalette.LABEL_ON_CHASSIS;
    static final int BODY = ZenkaiTechPalette.BODY_ON_CHASSIS;
    static final int MUTED = ZenkaiTechPalette.MUTED_ON_CHASSIS;
    static final int STEEL = ZenkaiTechPalette.STEEL;

    static Font font() {
        return Minecraft.getInstance().font;
    }

    static Component styled(IComponentRenderContext ctx, Component c) {
        return c.copy().withStyle(ctx.getFont());
    }

    /** Título centrado en la caja de la página y raya debajo, como en la maqueta. */
    static void header(GuiGraphics g, IComponentRenderContext ctx, Component title) {
        header(g, ctx, title, -1, -1);
    }

    /** Igual, recortado con «…» si no cabe (cruzaba el lomo con «Netherite Hoi-Poi Capsule»); el entero, en el tooltip. */
    static void header(GuiGraphics g, IComponentRenderContext ctx, Component title, int mouseX, int mouseY) {
        Component t = styled(ctx, title);
        int max = W - 4;
        int w = font().width(t);
        if (w > max) {
            String cut = font().plainSubstrByWidth(title.getString(), max - font().width("…")) + "…";
            t = styled(ctx, Component.literal(cut));
            w = font().width(t);
            if (ctx.isAreaHovered(mouseX, mouseY, (W - w) / 2, -1, w, 10)) ctx.setHoverTooltipComponents(List.of(title));
        }
        g.drawString(font(), t, (W - w) / 2, 0, LABEL, false);
        g.fill(8, 11, W - 8, 12, SHADE);
    }

    /** Texto recortado con «…» al ancho dado; si se recorta, el entero sale en el tooltip (regla «texto recortado = tooltip»). */
    static void fitText(GuiGraphics g, IComponentRenderContext ctx, Component text, int x, int y, int maxW, int color,
                        int mouseX, int mouseY) {
        Component t = styled(ctx, text);
        Font f = font();
        if (f.width(t) <= maxW) {
            g.drawString(f, t, x, y, color, false);
            return;
        }
        String cut = f.plainSubstrByWidth(text.getString(), maxW - f.width("…")) + "…";
        g.drawString(f, styled(ctx, Component.literal(cut)), x, y, color, false);
        if (ctx.isAreaHovered(mouseX, mouseY, x, y - 1, maxW, 10)) ctx.setHoverTooltipComponents(List.of(text));
    }

    static void centered(GuiGraphics g, IComponentRenderContext ctx, Component text, int y, int color) {
        Component t = styled(ctx, text);
        g.drawString(font(), t, (W - font().width(t)) / 2, y, color, false);
    }

    /** Ranura hundida: bandeja con sombra arriba/izquierda y luz abajo/derecha (el marco sobresale 1 px). */
    static void slot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, TRAY);
        g.fill(x - 1, y - 1, x + 17, y, SHADE);
        g.fill(x - 1, y - 1, x, y + 17, SHADE);
        g.fill(x - 1, y + 16, x + 17, y + 17, HI);
        g.fill(x + 16, y - 1, x + 17, y + 17, HI);
    }

    /** Hueco vacío (p. ej. «se evapora»): solo el contorno. */
    static void emptySlot(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y, SHADE);
        g.fill(x - 1, y + 16, x + 17, y + 17, SHADE);
        g.fill(x - 1, y - 1, x, y + 17, SHADE);
        g.fill(x + 16, y - 1, x + 17, y + 17, SHADE);
    }

    /** Flecha de 7 px centrada en {@code cy}. */
    static void arrow(GuiGraphics g, int x, int cy) {
        g.fill(x, cy, x + 6, cy + 1, STEEL);
        for (int i = 0; i < 3; i++) g.fill(x + 6 - i, cy - i, x + 7 - i, cy + i + 1, STEEL);
    }

    /** Objeto con su tooltip de Patchouli; apunta el objeto bajo el ratón para JEI (R / U). */
    static void item(GuiGraphics g, IComponentRenderContext ctx, ItemStack s, int x, int y, int mouseX, int mouseY) {
        if (s.isEmpty()) return;
        ctx.renderItemStack(g, x, y, mouseX, mouseY, s);
        if (ctx.isAreaHovered(mouseX, mouseY, x, y, SLOT, SLOT)) GuideHover.set(s.copyWithCount(1), ctx.getGui());
    }

    static int chipWidth(String s, boolean swatch) {
        return font().width(s) + (swatch ? 7 : 0);
    }

    /**
     * Cifra sobre el papel, sin placa (el usuario rechazó las placas negras el 2026-11-30: «se ven muy feos»). Ocupa 11 px
     * de alto como antes para no mover la maquetación; {@code swatch} = color del tipo de Ki, una muestra de 5×5 delante.
     */
    static int chip(GuiGraphics g, int x, int y, String s, @Nullable Integer swatch) {
        int w = chipWidth(s, swatch != null);
        int tx = x;
        if (swatch != null) {
            g.fill(x, y + 2, x + 5, y + 7, swatch);
            g.fill(x, y + 7, x + 5, y + 8, SHADE);   // sombra de 1 px para que el amarillo del Súper se lea sobre el papel
            tx += 7;
        }
        g.drawString(font(), s, tx, y + 1, BODY, false);
        return w;
    }

    /** Número de paso en el color de acento, sin placa. */
    static void badge(GuiGraphics g, int x, int y, int n) {
        g.drawString(font(), n + ".", x, y + 1, ZenkaiTechPalette.ACCENT_ON_CHASSIS, false);
    }

    /** Pieza de una fila centrada: ancho y cómo dibujarla en una x. */
    record Part(int width, java.util.function.IntConsumer draw) {}

    /** Dibuja las piezas centradas en la caja de 116 con separación fija (el píxel sobrante va a la derecha). */
    static void row(List<Part> parts, int gap) {
        // Si no cabe con la separación pedida, se aprieta hasta 2 px de margen a cada lado (las cifras de la infusora
        // llegaban al borde de la página).
        int sum = 0;
        for (Part p : parts) sum += p.width();
        if (parts.size() > 1 && sum + gap * (parts.size() - 1) > W - 4) {
            gap = Math.max(2, (W - 4 - sum) / (parts.size() - 1));
        }
        int total = -gap;
        for (Part p : parts) total += p.width() + gap;
        int x = (W - total) / 2;
        for (Part p : parts) {
            p.draw().accept(x);
            x += p.width() + gap;
        }
    }

    static List<Part> parts() {
        return new ArrayList<>();
    }

    /** Navegación interna «‹ 1/3 ›» en y; devuelve true y cambia la página si el clic cae en una flecha. */
    static void nav(GuiGraphics g, IComponentRenderContext ctx, int y, int page, int pages) {
        String s = (page + 1) + "/" + pages;
        int w = font().width(s);
        int x = (W - w) / 2;
        g.drawString(font(), styled(ctx, Component.literal(s)), x, y, MUTED, false);
        int lc = page > 0 ? STEEL : SHADE, rc = page < pages - 1 ? STEEL : SHADE;
        int ax = x - 12, bx = x + w + 6, cy = y + 3;
        for (int i = 0; i < 4; i++) g.fill(ax + i, cy - i, ax + i + 1, cy + i + 1, lc);
        for (int i = 0; i < 4; i++) g.fill(bx + 3 - i, cy - i, bx + 4 - i, cy + i + 1, rc);
    }

    /**
     * -1 flecha izquierda, +1 derecha, 0 nada. Con {@code ctx.isAreaHovered}, como los tooltips: Patchouli NO pasa el ratón en
     * coordenadas de página (le falta restar la esquina del libro, que resta dentro de isAreaHovered), así que comparar a mano
     * fallaba con el ratón real («no me deja pasar de página», 2026-11-30). Vale igual al pintar y en mouseClicked.
     */
    static int navHit(IComponentRenderContext ctx, double mx, double my, int y, int pages, int page) {
        String s = (page + 1) + "/" + pages;
        int w = font().width(s);
        int x = (W - w) / 2;
        int imx = (int) Math.floor(mx), imy = (int) Math.floor(my);
        if (ctx.isAreaHovered(imx, imy, x - 16, y - 3, 12, 14)) return -1;
        if (ctx.isAreaHovered(imx, imy, x + w + 3, y - 3, 12, 14)) return 1;
        return 0;
    }
}
