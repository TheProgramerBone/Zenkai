package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Submenú de un maestro: mismo fondo y retrato que {@link MasterScreen}, de la que sale y a la que vuelve, con «Volver» y un
 * botón de acción abajo. La respuesta del maestro se lee ya en la pantalla de vuelta.
 * <p>
 * Título y botones parten en líneas y piden al marco el alto de más. Quien declare {@link #contentHeight()} tiene además la
 * zona central con barra cuando ni así cabe.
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

    /** Alto de la zona desplazable, o -1 si el submenú reparte la suya. */
    protected int contentHeight() { return -1; }

    /** Alto de más que pide el contenido propio (lo fijo: título y botones ya cuentan). */
    protected int extraHeight() { return 0; }

    private final ScrollBar contentBar = new ScrollBar(ScrollBar.Skin.DARK);

    @Override
    protected void init() {
        if (minecraft == null) return;
        parent.init(minecraft, width, height);   // la geometría y el retrato son los suyos
        parent.grow((titleLines() - 1) * (MasterScreen.LINE + 1) + buttonH() - BUTTON_H + extraHeight());
        if (contentHeight() >= 0) parent.grow(contentHeight() - viewH());
    }

    protected int listLeft()   { return parent.listLeft(); }
    protected int areaRight()  { return parent.areaRight(); }
    /** Fin del contenido desplazable: la barra tiene su sitio fijo. */
    protected int contentRight() { return parent.listRight(); }
    private int titleLines()   { return font.split(ScreenTitle.styled(title), areaRight() - listLeft()).size(); }
    protected int contentTop() { return parent.top() + 24 + (titleLines() - 1) * (MasterScreen.LINE + 1); }
    private int buttonH()      {
        return MasterScreen.buttonHeight(font, buttonW(), Component.translatable("screen.zenkai.gui.back"), acceptLabel());
    }
    protected int buttonsTop() { return parent.bottom() - buttonH(); }
    protected int viewH()      { return buttonsTop() - 3 - contentTop(); }
    /** Dónde se dibuja y se pulsa la primera línea del contenido desplazable. */
    protected int scrolledTop() { return contentTop() - contentBar.value(); }
    protected boolean inView(double my) { return my >= contentTop() && my < contentTop() + viewH(); }

    private int buttonW()     { return (areaRight() - listLeft() + 2 - BUTTON_GAP) / 2; }
    private int buttonX(int i) { return listLeft() - 2 + i * (buttonW() + BUTTON_GAP); }

    private int buttonAt(double mx, double my) {
        if (my < buttonsTop() || my >= buttonsTop() + buttonH()) return -1;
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
        MasterScreen.wrappedTitle(g, font, title, listLeft(), parent.contentTop(), areaRight() - listLeft());
        int over = buttonAt(mouseX, mouseY);
        MasterScreen.button(g, font, Component.translatable("screen.zenkai.gui.back"), buttonX(0), buttonsTop(), buttonW(),
                buttonH(), true, over == 0);
        MasterScreen.button(g, font, acceptLabel(), buttonX(1), buttonsTop(), buttonW(), buttonH(), canAccept(), over == 1);
        if (contentHeight() < 0) {
            renderContent(g, mouseX, mouseY);
            return;
        }
        contentBar.setBounds(areaRight() - ScrollBar.W, contentTop(), viewH());
        contentBar.setRange(contentHeight(), viewH());
        g.enableScissor(listLeft() - 2, contentTop(), areaRight(), contentTop() + viewH());
        renderContent(g, mouseX, mouseY);
        g.disableScissor();
        contentBar.render(g, mouseX, mouseY);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return contentBar.mouseDragged(mouseX, mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return contentBar.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return contentBar.mouseScrolled(scrollY, MasterScreen.LINE) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (contentBar.mouseClicked(mouseX, mouseY, button)) return true;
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
