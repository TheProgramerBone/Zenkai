package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Submenú de un maestro: mismo fondo y retrato que {@link MasterScreen}, de la que sale y a la que vuelve, con «Volver» y un
 * botón de acción abajo. La respuesta del maestro se lee ya en la pantalla de vuelta.
 */
abstract class MasterSubScreen extends Screen {

    protected static final int BUTTON_H = 15, BUTTON_GAP = 4, GAP = 5;

    protected final MasterScreen parent;

    protected MasterSubScreen(MasterScreen parent, Component title) {
        super(title);
        this.parent = parent;
    }

    /** Etiqueta del botón de la derecha. */
    protected abstract Component acceptLabel();

    /** ¿Está encendido? */
    protected boolean canAccept() { return true; }

    /** Lo que hace el botón de la derecha, antes de volver. */
    protected abstract void accept();

    protected abstract void renderContent(GuiGraphics g, int mouseX, int mouseY);

    @Override
    protected void init() {
        if (minecraft != null) parent.init(minecraft, width, height);   // la geometría y el retrato son los suyos
    }

    protected int listLeft()   { return parent.listLeft(); }
    protected int areaRight()  { return parent.areaRight(); }
    protected int contentTop() { return parent.top() + 24; }
    protected int buttonsTop() { return parent.bottom() - BUTTON_H; }

    private int buttonW()     { return (areaRight() - listLeft() + 2 - BUTTON_GAP) / 2; }
    private int buttonX(int i) { return listLeft() - 2 + i * (buttonW() + BUTTON_GAP); }

    private int buttonAt(double mx, double my) {
        if (my < buttonsTop() || my >= buttonsTop() + BUTTON_H) return -1;
        for (int i = 0; i < 2; i++) if (mx >= buttonX(i) && mx < buttonX(i) + buttonW()) return i;
        return -1;
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        parent.renderBackground(g, mouseX, mouseY, partialTick);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        parent.renderMaster(g, mouseX, mouseY);
        PanelText.onDark(g, font, PanelText.fit(font, ScreenTitle.styled(title), areaRight() - listLeft()), listLeft(),
                parent.contentTop(), ZenkaiPalette.GOLD);
        int over = buttonAt(mouseX, mouseY);
        button(g, 0, Component.translatable("screen.zenkai.gui.back"), true, over == 0);
        button(g, 1, acceptLabel(), canAccept(), over == 1);
        renderContent(g, mouseX, mouseY);
    }

    private void button(GuiGraphics g, int i, Component label, boolean on, boolean hover) {
        int x = buttonX(i), w = buttonW(), y = buttonsTop();
        MasterScreen.frame(g, x, y, w, BUTTON_H, on ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                on ? ZenkaiPalette.MASTER_BORDER_OUT : ZenkaiPalette.MASTER_BORDER_IN);
        if (on && hover) g.fill(x + 1, y + 1, x + w - 1, y + BUTTON_H - 1, ZenkaiPalette.HOVER_VEIL);
        PanelText.centeredOnDark(g, font, PanelText.fit(font, label, w - 6), x + w / 2, y + 4,
                on ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            int b = buttonAt(mouseX, mouseY);
            if (b == 0) { onClose(); return true; }
            if (b == 1) {
                if (canAccept()) { accept(); onClose(); }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
