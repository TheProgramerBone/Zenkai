package com.hmc.zenkai.client.gui.buttons;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Pestaña con ícono del atlas textures/gui/icons.png (270x270), sin texto.
 * El nombre de la pestaña va como tooltip (setTooltip desde fuera si se quiere).
 * Estados: seleccionada -> marcador inferior + ícono pleno; hover -> velo claro;
 * normal -> ícono ligeramente atenuado (para qué la activa destaque).
 */
public class TabIconButton extends AbstractButton {

    private static final ResourceLocation ATLAS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
    private static final int ATLAS_W = 256;
    private static final int ATLAS_H = 256;

    private final int u, v;               // esquina del ícono dentro del atlas
    private final int iconSize;           // celda cuadrada (px en el atlas y en pantalla)
    private final Supplier<Boolean> selected;
    private final Runnable onClick;
    /** Icono de otra textura (null = celda de icons.png): se pinta 1:1 centrado en la celda de la pestaña. */
    private ResourceLocation ownTex;
    private int ownU, ownV, ownW, ownH, ownTexW, ownTexH;

    public TabIconButton(int x, int y, int iconSize, int u, int v,
                         Component name, Supplier<Boolean> selected, Runnable onClick) {
        super(x, y, iconSize, iconSize, name);
        this.iconSize = iconSize;
        this.u = u;
        this.v = v;
        this.selected = selected;
        this.onClick = Objects.requireNonNull(onClick);
    }

    /** Usa un icono de otra textura (p. ej. la gota de las presas) en vez de la celda del atlas. */
    public TabIconButton ownIcon(ResourceLocation tex, int u, int v, int w, int h, int texW, int texH) {
        this.ownTex = tex; this.ownU = u; this.ownV = v; this.ownW = w; this.ownH = h; this.ownTexW = texW; this.ownTexH = texH;
        return this;
    }

    @Override
    public void onPress() {
        onClick.run();
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (ownTex != null) {
            g.blit(ownTex, getX() + (iconSize - ownW) / 2, getY() + (iconSize - ownH) / 2, ownU, ownV, ownW, ownH, ownTexW, ownTexH);
        } else {
            g.blit(ATLAS, getX(), getY(), u, v, iconSize, iconSize, ATLAS_W, ATLAS_H);
        }

        if (!selected.get() && isHoveredOrFocused()) {
            // Hover: velo claro.
            g.fill(getX(), getY(), getX() + iconSize, getY() + iconSize, ZenkaiPalette.HOVER_VEIL);
        }

        if (selected.get()) {
            // Marcador bajo la pestaña activa.
            g.fill(getX(), getY() + iconSize + 1, getX() + iconSize, getY() + iconSize + 2,
                    ZenkaiPalette.TEXT);
        }
    }
    @Override
    protected void updateWidgetNarration(@NotNull NarrationElementOutput out) {
    }
}