package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.credits.ZenkaiUiCredits;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.client.gui.buttons.TextOnlyButton;
import com.hmc.zenkai.registry.ModDataMaps;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pantalla de créditos (botón en una esquina de Config desde la 0.6.0; antes pestaña): centraliza en un solo sitio el reconocimiento de quien hizo el mod,
 * repartido hoy en dos almacenes que no tienen por qué mezclarse:
 *   Modelos     -&gt; ModDataMaps.MODEL_CREDITS (DataMap sobre Item, ya existente, sin tocar aquí).
 *   UI/Íconos/Animaciones -&gt; ZenkaiUiCredits (registro Java puramente cliente, ver esa clase
 *                             para por qué NO es un DataMap ni un datapack).
 * Reemplaza al antiguo tooltip de ítem por autor (ZenkaiCreditsTooltip, eliminado junto con su
 * opción de ClientConfig): esta pantalla LEE el mismo DataMap, agregado junto a las otras tres
 * categorías, así que el dato de créditos de modelos no se pierde al quitar el tooltip.
 */
public class CreditsScreen extends ZenkaiMenuScreen {

    private static final int MARGIN = 15; // = StatsScreen/PartyScreen (era 20: el contenido quedaba más metido que en las demás pestañas)
    private static final int CAT_BTN_H = 20;
    private static final int ROW_H = 26;
    private static final int ICON_SIZE = 16;

    /** Mismo atlas que TabIconButton (icons.png, 256x256, grid 20px) — para pintar la miniatura
     *  real de una entrada de Category.ICONS, igual que Modelos pinta el ItemStack. */
    private static final ResourceLocation ICONS_ATLAS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
    private static final int ATLAS_W = 256, ATLAS_H = 256;
    private static final int ATLAS_ICON_SIZE = 20;

    private enum Category {
        MODELS("screen.zenkai.credits.category.models"),
        UI("screen.zenkai.credits.category.ui"),
        ICONS("screen.zenkai.credits.category.icons"),
        ANIMATIONS("screen.zenkai.credits.category.animations"),
        COMPAT("screen.zenkai.credits.category.compat");

        private final String key;
        Category(String key) { this.key = key; }
        String titleKey() { return key; }
    }

    /** atlasU/atlasV: celda de ICONS_ATLAS a pintar, -1 si esta fila no tiene una (Modelos usa
     *  icon en su lugar; UI/Animaciones no tienen miniatura). Nunca las dos formas a la vez. */
    private record Row(@Nullable ItemStack icon, int atlasU, int atlasV,
                        String name, String author, String detail) {}
    private record RowArea(int index, int y) {}

    private Category category = Category.MODELS;
    private final List<Row> rows = new ArrayList<>();
    private final List<RowArea> rowAreas = new ArrayList<>();
    /** Scroll en píxeles (2026-12-02): las filas son solo dibujo, así que van recortadas a la
     *  ventana de la lista y la última asoma en vez de dejar un hueco. */
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.PANEL);

    public CreditsScreen() {
        super(Component.translatable("screen.zenkai.credits.title"));
    }

    /** Ya no es pestaña (0.6.0): se abre desde el botón de la esquina de ClientConfigScreen,
     *  así que marca CONFIG como activa y pulsarla vuelve a la configuración (ver
     *  ZenkaiMenuScreen.ALWAYS_REOPEN). */
    @Override
    protected ZenkaiTab currentTab() { return ZenkaiTab.CONFIG; }

    // ── Geometría ────────────────────────────────────────────────────────────

    private int listTop()    { return panelTop + CONTENT_TOP + CAT_BTN_H + 8; }
    private int listHeight() { return BG_H - (listTop() - panelTop) - MARGIN; }
    private int listBottom() { return listTop() + listHeight(); }
    private int rowLeft()    { return panelLeft + MARGIN; }
    /** Barra dentro del beige con 3 px a su derecha (= ClientConfigScreen). */
    private int scrollX()    { return panelLeft + BG_W - 21; }
    private int rowRight()   { return scrollX() - 3; }

    // ── Construcción ─────────────────────────────────────────────────────────

    @Override
    protected void initContent() {
        rebuildRows();
        scrollBar.setBounds(scrollX(), listTop(), listHeight());
        scrollBar.setRange(rows.size() * ROW_H, listHeight());
        addCategoryButtons();
    }

    private void addCategoryButtons() {
        Category[] cats = Category.values();
        int totalW = BG_W - 2 * MARGIN;
        // Ancho PROPORCIONAL al texto: con el mismo ancho para las cinco, "Animations" (la más larga) no
        // cabía en su quinto y se pegaba a "Icons" y "Compat" (visto con ScreenShots, 2026-10-29).
        int[] widths = new int[cats.length];
        int textSum = 0;
        for (int i = 0; i < cats.length; i++) {
            widths[i] = this.font.width(Component.translatable(cats[i].titleKey())) + 12;
            textSum += widths[i];
        }
        int y = panelTop + CONTENT_TOP;
        int x = panelLeft + MARGIN;
        for (int i = 0; i < cats.length; i++) {
            Category c = cats[i];
            int w = i == cats.length - 1 ? panelLeft + MARGIN + totalW - x : widths[i] * totalW / textSum;
            TextOnlyButton b = new TextOnlyButton(x, y, w, CAT_BTN_H,
                    Component.translatable(c.titleKey()), () -> selectCategory(c));
            b.onPanel();
            b.selected(category == c);
            addRenderableWidget(b);
            x += w;
        }
    }

    private void selectCategory(Category c) {
        if (category == c) return;
        category = c;
        scrollBar.setValue(0);
        // init() es final en la base: refrescar los botones (para que el nuevo "selected"
        // se dibuje) pasa por rehacer los widgets, mismo patrón que ClientConfigScreen.rebuild().
        this.clearWidgets();
        this.rebuildWidgets();
    }

    /** Recalcula las filas visibles de la categoría actual. NO toca scroll (lo hace el llamador). */
    private void rebuildRows() {
        rows.clear();
        switch (category) {
            case MODELS -> {
                for (Item item : BuiltInRegistries.ITEM) {
                    ItemStack stack = new ItemStack(item);
                    ModDataMaps.ModelCredit c = stack.getItemHolder().getData(ModDataMaps.MODEL_CREDITS);
                    if (c == null) continue;
                    rows.add(new Row(stack, -1, -1, stack.getHoverName().getString(), c.author(), c.detail()));
                }
            }
            case UI -> addFrom(ZenkaiUiCredits.Category.UI);
            case ICONS -> addFrom(ZenkaiUiCredits.Category.ICONS);
            case ANIMATIONS -> addFrom(ZenkaiUiCredits.Category.ANIMATIONS);
            case COMPAT -> addFrom(ZenkaiUiCredits.Category.COMPAT);
        }
    }

    private void addFrom(ZenkaiUiCredits.Category c) {
        for (var e : ZenkaiUiCredits.byCategory(c)) {
            rows.add(new Row(null, e.iconU(), e.iconV(), e.displayName(), e.author(), e.detail()));
        }
    }

    // ── Interacción ──────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (scrollBar.mouseClicked(mx, my, button)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (scrollBar.mouseDragged(mx, my, button)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (scrollBar.mouseReleased(button)) return true;
        return super.mouseReleased(mx, my, button);
    }

    /** Las filas son solo dibujo (sin widget propio): el próximo render() ya lee el nuevo valor. */
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollBar.mouseScrolled(scrollY, ROW_H)) return true;
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void render(@NotNull GuiGraphics g, int mx, int my, float pt) {
        super.render(g, mx, my, pt);
        ScreenTitle.drawAbovePanel(g, this.font, this.title, panelLeft + BG_W / 2, panelTop);

        rowAreas.clear();
        int top = listTop(), bottom = listBottom(), off = scrollBar.value();
        g.enableScissor(panelLeft + 13, top, scrollX() - 2, bottom);
        for (int index = Math.max(0, off / ROW_H); index < rows.size(); index++) {
            int rowY = top + index * ROW_H - off;
            if (rowY >= bottom) break;
            rowAreas.add(new RowArea(index, rowY));
            Row row = rows.get(index);

            if ((index & 1) == 0) {
                g.fill(panelLeft + 13, rowY, scrollX() - 2, rowY + ROW_H - 2, ZenkaiPalette.ROW_BAND);
            }

            int textX = rowLeft();
            if (row.icon() != null) {
                g.renderFakeItem(row.icon(), rowLeft(), rowY + (ROW_H - ICON_SIZE) / 2 - 1);
                textX = rowLeft() + ICON_SIZE + 6;
            } else if (row.atlasU() >= 0 && row.atlasV() >= 0) {
                g.blit(ICONS_ATLAS, rowLeft(), rowY + (ROW_H - ATLAS_ICON_SIZE) / 2,
                        row.atlasU(), row.atlasV(), ATLAS_ICON_SIZE, ATLAS_ICON_SIZE, ATLAS_W, ATLAS_H);
                textX = rowLeft() + ATLAS_ICON_SIZE + 6;
            }
            int textW = rowRight() - textX;

            Component name = PanelText.fit(this.font, Component.literal(row.name()), textW);
            PanelText.onPanel(g, this.font, name, textX, rowY + 3, ZenkaiPalette.LABEL_ON_PANEL);

            Component author = PanelText.fit(this.font, Component.literal(authorLine(row)), textW);
            PanelText.onPanel(g, this.font, author, textX, rowY + 14, ZenkaiPalette.MUTED_ON_PANEL);
        }
        g.disableScissor();

        if (rows.isEmpty()) {
            PanelText.centeredOnPanel(g, this.font, Component.translatable("screen.zenkai.credits.empty"),
                    panelLeft + BG_W / 2, listTop() + 10, ZenkaiPalette.MUTED_ON_PANEL);
        }

        scrollBar.render(g, mx, my);
        if (my >= top && my < bottom && !scrollBar.dragging()) renderRowTooltip(g, mx, my);
    }

    private static String authorLine(Row row) {
        return row.detail().isEmpty() ? row.author() : row.author() + " — " + row.detail();
    }

    /** Nombre/autor completos al pasar el ratón, para cuando PanelText.fit los recorta. */
    private void renderRowTooltip(GuiGraphics g, int mx, int my) {
        if (mx < rowLeft() || mx > rowRight()) return;
        for (RowArea area : rowAreas) {
            if (my < area.y() || my >= area.y() + ROW_H - 2) continue;
            Row row = rows.get(area.index());

            List<Component> lines = new ArrayList<>();
            lines.add(Component.literal(row.name()));
            lines.add(Component.literal(authorLine(row)).withStyle(ChatFormatting.GRAY));
            g.renderComponentTooltip(this.font, lines, mx, my);
            return;
        }
    }
}
