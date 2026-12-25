package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.feature.master.KaioLocatePacket;
import com.hmc.zenkai.feature.master.KaioNote;
import com.hmc.zenkai.feature.master.KaioRecallPacket;
import com.hmc.zenkai.feature.master.KaioStructures;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Qué estructura le pides a Kaio-sama: buscador y lista por dimensión, sobre el mismo fondo y con el mismo retrato que
 * {@link MasterScreen}, de la que sale y a la que vuelve (allí se lee la respuesta). Se elige y luego se confirma: es una por
 * semana y un clic de más la gastaría.
 * <p>
 * En modo repaso enseña lo que ya apuntó a cualquiera, numerado por dimensión, con las coordenadas y quién lo pidió debajo de
 * cada nombre, y devuelve la nota gratis.
 */
public class StructurePickerScreen extends Screen {

    private static final int ROW_H = 14, NOTE_ROW_H = 24, BUTTON_H = 15, BUTTON_GAP = 4, SEARCH_H = 15, GAP = 5;

    /** Un renglón: cabecera de dimensión ({@code structure} null), una estructura o, en el repaso, una nota ya apuntada. */
    private record Line(ResourceLocation dimension, @Nullable ResourceLocation structure, Component name, String mod, String haystack,
                        @Nullable KaioNote note) {}

    private final MasterScreen parent;
    private final int entityId;
    private final boolean recall;
    private final List<Line> all = new ArrayList<>();
    private final List<Line> shown = new ArrayList<>();
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.DARK);
    private @Nullable Line selected;
    private EditBox search;

    public StructurePickerScreen(MasterScreen parent, int entityId, List<KaioStructures.Realm> realms) {
        super(Component.translatable("screen.zenkai.kaio_structures.title"));
        this.parent = parent;
        this.entityId = entityId;
        this.recall = false;
        for (KaioStructures.Realm realm : realms) {
            Component dim = KaioNote.dimensionName(realm.dimension());
            all.add(new Line(realm.dimension(), null, dim, "", "", null));
            realm.structures().stream().map(id -> line(realm.dimension(), id, null))
                    .sorted(Comparator.comparing(l -> plain(l.name().getString()))).forEach(all::add);
        }
    }

    /** Modo repaso; las notas llegan ordenadas por dimensión. */
    public StructurePickerScreen(MasterScreen parent, int entityId, List<KaioNote> notes, boolean recall) {
        super(Component.translatable("screen.zenkai.kaio_structures.recall_title"));
        this.parent = parent;
        this.entityId = entityId;
        this.recall = recall;
        ResourceLocation dimension = null;
        int number = 0;
        for (KaioNote note : notes) {
            if (!note.dimension().equals(dimension)) {
                dimension = note.dimension();
                number = 0;
                all.add(new Line(dimension, null, KaioNote.dimensionName(dimension), "", "", null));
            }
            // El número se fija aquí: buscando, cada una conserva el suyo. El nombre de quien la pidió también se busca.
            Line l = line(dimension, note.structure(), note);
            all.add(new Line(dimension, l.structure(), Component.literal(++number + ". ").append(l.name()), l.mod(),
                    l.haystack() + " " + plain(note.requester()), note));
        }
    }

    private static Line line(ResourceLocation dimension, ResourceLocation id, @Nullable KaioNote note) {
        Component name = KaioNote.structureName(id);
        String mod = modName(id.getNamespace());
        String dim = KaioNote.dimensionName(dimension).getString();
        return new Line(dimension, id, name, mod, plain(name.getString() + " " + id + " " + mod + " " + dim), note);
    }

    private static String modName(String namespace) {
        return ModList.get().getModContainerById(namespace).map(c -> c.getModInfo().getDisplayName()).orElse(namespace);
    }

    /** Minúsculas y sin tildes: «mansion» encuentra «Mansión». */
    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    @Override
    protected void init() {
        if (minecraft == null) return;
        parent.init(minecraft, width, height);   // la geometría y el retrato son los suyos
        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, listLeft() + 2, searchTop() + 4, parent.areaRight() - listLeft() - 8, 9,
                Component.translatable("screen.zenkai.kaio_structures.search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setHint(Component.translatable("screen.zenkai.kaio_structures.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(this::filter);
        addRenderableWidget(search);
        setInitialFocus(search);
        filter(query);
    }

    private void filter(String query) {
        String q = plain(query.trim());
        shown.clear();
        Line header = null;
        for (Line l : all) {
            if (l.structure() == null) header = l;
            else if (l.haystack().contains(q)) {
                if (header != null) shown.add(header);   // la dimensión solo sale si le queda algo debajo
                header = null;
                shown.add(l);
            }
        }
        if (selected != null && !shown.contains(selected)) selected = null;
        syncScrollBar();
        scrollBar.setValue(0);
    }

    // ── Geometría ────────────────────────────────────────────────────────────

    private int listLeft()    { return parent.listLeft(); }
    private int listRight()   { return parent.listRight(); }
    private int searchTop()   { return parent.top() + 24; }
    private int rowsTop()     { return searchTop() + SEARCH_H + GAP; }
    private int buttonsTop()  { return parent.bottom() - BUTTON_H; }
    private int rowH()        { return recall ? NOTE_ROW_H : ROW_H; }
    private int visibleRows() { return Math.max(1, (buttonsTop() - GAP - rowsTop()) / rowH()); }
    private int buttonW()     { return (parent.areaRight() - listLeft() + 2 - BUTTON_GAP) / 2; }
    private int buttonX(int i) { return listLeft() - 2 + i * (buttonW() + BUTTON_GAP); }

    private void syncScrollBar() {
        scrollBar.setBounds(parent.areaRight() - ScrollBar.W, rowsTop(), visibleRows() * rowH());
        scrollBar.setRange(shown.size(), visibleRows());
    }

    private @Nullable Line lineAt(double mx, double my) {
        if (mx < listLeft() - 2 || mx >= listRight() + 2 || my < rowsTop()) return null;
        int rel = (int) ((my - rowsTop()) / rowH()), i = rel + scrollBar.value();
        return rel < visibleRows() && i < shown.size() ? shown.get(i) : null;
    }

    private int buttonAt(double mx, double my) {
        if (my < buttonsTop() || my >= buttonsTop() + BUTTON_H) return -1;
        for (int i = 0; i < 2; i++) if (mx >= buttonX(i) && mx < buttonX(i) + buttonW()) return i;
        return -1;
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        parent.renderBackground(g, mouseX, mouseY, partialTick);
        // Aquí y no en render(): el buscador es un widget y se pinta justo después, encima de su marco.
        MasterScreen.frame(g, listLeft() - 2, searchTop(), parent.areaRight() - listLeft() + 2, SEARCH_H,
                ZenkaiPalette.MASTER_DIALOG_PANEL, ZenkaiPalette.MASTER_BORDER_IN);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        parent.renderMaster(g, mouseX, mouseY);
        PanelText.onDark(g, font, ScreenTitle.styled(title), listLeft(), parent.contentTop(), ZenkaiPalette.GOLD);

        syncScrollBar();
        Line hovered = lineAt(mouseX, mouseY);
        if (shown.isEmpty()) {
            PanelText.onDark(g, font, Component.translatable("screen.zenkai.kaio_structures.empty"), listLeft(), rowsTop() + 3,
                    ZenkaiPalette.TEXT_OFF);
        }
        for (int k = 0; k < visibleRows() && k + scrollBar.value() < shown.size(); k++) {
            renderLine(g, shown.get(k + scrollBar.value()), rowsTop() + k * rowH(), hovered);
        }
        scrollBar.render(g, mouseX, mouseY);

        int over = buttonAt(mouseX, mouseY);
        button(g, 0, Component.translatable("screen.zenkai.gui.back"), true, over == 0);
        button(g, 1, Component.translatable(recall ? "screen.zenkai.kaio_structures.recall" : "screen.zenkai.kaio_structures.ask"),
                selected != null, over == 1);

        if (hovered != null && hovered.note() != null) {
            g.renderComponentTooltip(font, noteTooltip(hovered), mouseX, mouseY);
        } else if (hovered != null && hovered.structure() != null && PanelText.overflows(font, hovered.name(), nameRoom(hovered))) {
            g.renderTooltip(font, font.split(hovered.name(), 200), mouseX, mouseY);
        }
    }

    /** El mod se queda como mucho con un tercio del renglón: manda el nombre. */
    private Component modLabel(Line l) {
        return PanelText.fit(font, Component.literal(l.mod()), (listRight() - listLeft()) / 3);
    }

    private int nameRoom(Line l) { return listRight() - listLeft() - 6 - font.width(modLabel(l)) - 6; }

    /** «X 10, Z 20 · Pedida por Fulano». */
    private static Component detail(KaioNote note) {
        Component by = note.requestedBy();
        return by == null ? note.coords() : note.coords().copy().append(" · ").append(by);
    }

    /** La ficha completa de una nota: lo que en el renglón puede ir recortado. */
    private static List<Component> noteTooltip(Line l) {
        KaioNote note = l.note();
        List<Component> lines = new ArrayList<>();
        lines.add(l.name().copy().withStyle(ChatFormatting.GOLD));
        lines.add(KaioNote.dimensionName(note.dimension()).copy().withStyle(ChatFormatting.GRAY));
        lines.add(note.coords().copy().withStyle(ChatFormatting.WHITE));
        Component by = note.requestedBy();
        if (by != null) lines.add(by.copy().withStyle(ChatFormatting.AQUA));
        lines.add(Component.literal(l.mod()).withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private int detailRoom() { return listRight() - listLeft() - 6; }

    private void renderLine(GuiGraphics g, Line l, int y, @Nullable Line hovered) {
        int x0 = listLeft() - 2, x1 = listRight() + 2, textY = y + 3;
        if (l.structure() == null) {
            PanelText.onDark(g, font, PanelText.fit(font, l.name(), listRight() - listLeft()), listLeft(), textY, ZenkaiPalette.GOLD);
            g.fill(x0, y + rowH() - 1, x1, y + rowH(), ZenkaiPalette.SEPARATOR_DARK);
            return;
        }
        if (l == selected) g.fill(x0, y, x1, y + rowH() - 1, ZenkaiPalette.MASTER_BORDER_MID);
        else if (l == hovered) g.fill(x0, y, x1, y + rowH() - 1, ZenkaiPalette.HOVER_VEIL);
        if (l.note() != null) {
            PanelText.onDark(g, font, PanelText.fit(font, detail(l.note()), detailRoom()), listLeft() + 6, textY + 10,
                    l == selected ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF);
        }
        PanelText.rightOnDark(g, font, modLabel(l), listRight(), textY, ZenkaiPalette.TEXT_OFF);
        PanelText.onDark(g, font, PanelText.fit(font, l.name(), nameRoom(l)), listLeft() + 6, textY,
                l == hovered ? ZenkaiPalette.TEXT_HOVER : ZenkaiPalette.TEXT);
    }

    private void button(GuiGraphics g, int i, Component label, boolean on, boolean hover) {
        int x = buttonX(i), w = buttonW(), y = buttonsTop();
        MasterScreen.frame(g, x, y, w, BUTTON_H, on ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                on ? ZenkaiPalette.MASTER_BORDER_OUT : ZenkaiPalette.MASTER_BORDER_IN);
        if (on && hover) g.fill(x + 1, y + 1, x + w - 1, y + BUTTON_H - 1, ZenkaiPalette.HOVER_VEIL);
        PanelText.centeredOnDark(g, font, PanelText.fit(font, label, w - 6), x + w / 2, y + 4,
                on ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF);
    }

    // ── Entrada ──────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        syncScrollBar();
        if (scrollBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0) {
            int b = buttonAt(mouseX, mouseY);
            if (b == 0) { onClose(); return true; }
            if (b == 1) { ask(); return true; }
            Line l = lineAt(mouseX, mouseY);
            if (l != null) {
                if (l.structure() != null) selected = l;
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void ask() {
        if (selected == null || selected.structure() == null) return;
        PacketDistributor.sendToServer(selected.note() != null
                ? new KaioRecallPacket(entityId, selected.note())
                : new KaioLocatePacket(entityId, selected.dimension(), selected.structure()));
        onClose();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return scrollBar.mouseDragged(mouseX, mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return scrollBar.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        syncScrollBar();
        return scrollBar.mouseScrolled(scrollY, 1) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
