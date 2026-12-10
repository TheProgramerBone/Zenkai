package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.menu.KiMachineMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.function.Consumer;

/**
 * Pestaña de MEJORAS de las máquinas (tira A, 2026-12-09): ranuras en vertical dentro de la bandeja lateral; el icono es el
 * engranaje de icons.png (220, 40). Las ranuras son del menú (en (260, 52), paso 20) y solo existen con la tira abierta
 * ({@code onOpen} avisa al menú); aquí solo se pinta el pozo de cada una, copiado de la bandeja del inventario del propio
 * fondo (así lleva siempre el relieve de esa máquina).
 */
public final class UpgradeSideTab implements TechPanelScreen.SideTab {

    private final Consumer<Boolean> onOpen;
    private final ResourceLocation background;
    private final int count;

    public UpgradeSideTab(Consumer<Boolean> onOpen, ResourceLocation background, int count) {
        this.onOpen = onOpen;
        this.background = background;
        this.count = count;
    }

    @Override public int bodyW() { return 26; }
    @Override public int bodyH() { return (count - 1) * KiMachineMenu.STRIP_STEP + 16; }
    @Override public Component title() { return Component.translatable("screen.zenkai.upgrades.title"); }

    @Override
    public void drawBody(GuiGraphics g, int x, int y, int mx, int my) {
        for (int i = 0; i < count; i++) {
            g.blit(background, x - 1, y + i * KiMachineMenu.STRIP_STEP - 1, 46, 169, 18, 18, 256, 256);
        }
    }

    @Override
    public void openChanged(boolean open) { onOpen.accept(open); }
}
