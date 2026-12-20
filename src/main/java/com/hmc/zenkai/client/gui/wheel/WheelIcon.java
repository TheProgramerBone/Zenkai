package com.hmc.zenkai.client.gui.wheel;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.FaceThumbnails;
import com.hmc.zenkai.client.gui.screens.skilltree.FormIcons;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * Icono de un gajo de la rueda. {@code size} es 32 (rueda grande) o 16 (compacta): el doble o la mitad exacta del
 * arte, que no se suaviza. {@code bright} 1 = normal; menos = apagado (gajo sin uso).
 * Se reutiliza el arte que ya existe (árbol de transformaciones, habilidades, {@code icons.png}); lo único propio de la
 * rueda son la cola y la señal de «sin paso» ({@code tools/gen_wheel_icons.py}).
 */
@FunctionalInterface
public interface WheelIcon {

    void draw(GuiGraphics g, int cx, int cy, int size, float bright);

    /** Forma (o nodo del árbol) con su icono: propio del datapack, del atlas, prestado o «?» teñido. */
    static WheelIcon form(ResourceLocation id, int tint) {
        return (g, cx, cy, size, b) -> {
            g.setColor(b, b, b, 1f);
            FormIcons.draw(g, id, cx - size / 2, cy - size / 2, size, tint);
            g.setColor(1f, 1f, 1f, 1f);
        };
    }

    /** Icono de una habilidad ({@code skill_icons.png}). */
    static WheelIcon skill(String skillId) {
        return (g, cx, cy, size, b) -> {
            g.setColor(b, b, b, 1f);
            FormIcons.drawSkill(g, skillId, cx - size / 2, cy - size / 2, size);
            g.setColor(1f, 1f, 1f, 1f);
        };
    }

    /** Celda de {@code icons.png}: SIEMPRE a sus 20 px, también en la rueda compacta. */
    static WheelIcon atlas(int u, int v) {
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
        return (g, cx, cy, size, b) -> {
            RenderSystem.enableBlend();
            g.setColor(b, b, b, 1f);
            g.blit(tex, cx - 10, cy - 10, u, v, 20, 20, 256, 256);
            g.setColor(1f, 1f, 1f, 1f);
        };
    }

    /** Textura propia de 32x32 en {@code textures/gui/wheel/}. */
    static WheelIcon texture(String name) {
        ResourceLocation tex = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/wheel/" + name + ".png");
        return (g, cx, cy, size, b) -> {
            RenderSystem.enableBlend();
            g.setColor(b, b, b, 1f);
            g.blit(tex, cx - size / 2, cy - size / 2, size, size, 0, 0, 32, 32, 32, 32);
            g.setColor(1f, 1f, 1f, 1f);
        };
    }

    /** La cara del personaje tal como se ve: skin propia o cabeza de su raza, con sus rasgos y colores. */
    static WheelIcon face() {
        return (g, cx, cy, size, b) -> {
            var player = Minecraft.getInstance().player;
            if (player == null) return;
            int scale = size / FaceThumbnails.size(1);
            int x = cx - size / 2, y = cy - size / 2;
            FaceThumbnails.draw(g, player, null, null, x, y, scale);
            // La miniatura fija su propio color: para apagarla se le pone un velo encima (es un cuadrado exacto).
            if (b < 1f) g.fill(x, y, x + size, y + size, ((int) ((1f - b) * 255) << 24) | 0x101014);
        };
    }
}
