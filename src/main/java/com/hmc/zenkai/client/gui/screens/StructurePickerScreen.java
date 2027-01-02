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
import net.minecraft.util.FormattedCharSequence;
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
        parent.grow(searchTop() - parent.top() - 24 + searchH() - SEARCH_H + buttonH() - BUTTON_H);
        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, listLeft() + 2, searchTop() + 4, parent.areaRight() - listLeft() - 8, 9,
                Component.translatable("screen.zenkai.kaio_structures.search"));
        search.setBordered(false);
        search.setMaxLength(64);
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
    private int searchTop()   {
        return parent.top() + 24 + (font.split(ScreenTitle.styled(title), parent.areaRight() - listLeft()).size() - 1) * 11;
    }
    private static Component hint() { return Component.translatable("screen.zenkai.kaio_structures.search"); }
    /** La caja crece para que quepa entero el texto de ejemplo: el del campo vanilla se saldría por la derecha. */
    private int searchH()     { return Math.max(SEARCH_H, font.split(hint(), parent.areaRight() - listLeft() - 14).size() * 10 + 5); }
    private int rowsTop()     { return searchTop() + searchH() + GAP; }
    private Component askLabel() {
        return Component.translatable(recall ? "screen.zenkai.kaio_structures.recall" : "screen.zenkai.kaio_structures.ask");
    }
    private int buttonH()     {
        return MasterScreen.buttonHeight(font, buttonW(), Component.translatable("screen.zenkai.gui.back"), askLabel());
    }
    private int buttonsTop()  { return parent.bottom() - buttonH(); }
    private int viewH()       { return Math.max(ROW_H, buttonsTop() - GAP - rowsTop()); }
    private int buttonW()     { return (parent.areaRight() - listLeft() + 2 - BUTTON_GAP) / 2; }
    private int buttonX(int i) { return listLeft() - 2 + i * (buttonW() + BUTTON_GAP); }

    /** Un renglón partido en líneas: el mod se queda como mucho con un tercio, manda el nombre. */
    private record Laid(List<FormattedCharSequence> name, List<FormattedCharSequence> mod, List<FormattedCharSequence> detail,
                        int height) {}

    private Laid lay(Line l) {
        int w = listRight() - listLeft();
        if (l.structure() == null) {
            var name = font.split(l.name(), w);
            return new Laid(name, List.of(), List.of(), Math.max(recall ? NOTE_ROW_H : ROW_H, name.size() * 10 + 4));
        }
        var mod = font.split(Component.literal(l.mod()), w / 3);
        int modW = 0;
        for (FormattedCharSequence line : mod) modW = Math.max(modW, font.width(line));
        var name = font.split(l.name(), w - 6 - modW - 6);
        List<FormattedCharSequence> detail = l.note() == null ? List.of() : font.split(detail(l.note()), w - 6);
        int top = Math.max(name.size(), mod.size());
        return new Laid(name, mod, detail, Math.max(recall ? NOTE_ROW_H : ROW_H, (top + detail.size()) * 10 + 4));
    }

    private void syncScrollBar() {
        int content = 0;
        for (Line l : shown) content += lay(l).height();
        scrollBar.setBounds(parent.areaRight() - ScrollBar.W, rowsTop(), viewH());
        scrollBar.setRange(content, viewH());
    }

    private @Nullable Line lineAt(double mx, double my) {
        if (mx < listLeft() - 2 || mx >= listRight() + 2 || my < rowsTop() || my >= rowsTop() + viewH()) return null;
        int y = rowsTop() - scrollBar.value();
        for (Line l : shown) {
            y += lay(l).height();
            if (my < y) return l;
        }
        return null;
    }

    private int buttonAt(double mx, double my) {
        if (my < buttonsTop() || my >= buttonsTop() + buttonH()) return -1;
        for (int i = 0; i < 2; i++) if (mx >= buttonX(i) && mx < buttonX(i) + buttonW()) return i;
        return -1;
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        parent.renderBackground(g, mouseX, mouseY, partialTick);
        // Aquí y no en render(): el buscador es un widget y se pinta justo después, encima de su marco.
        MasterScreen.frame(g, listLeft() - 2, searchTop(), parent.areaRight() - listLeft() + 2, searchH(),
                ZenkaiPalette.MASTER_DIALOG_PANEL, ZenkaiPalette.MASTER_BORDER_IN);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        parent.renderMaster(g, mouseX, mouseY);
        MasterScreen.wrappedTitle(g, font, title, listLeft(), parent.contentTop(), parent.areaRight() - listLeft());

        // Con el cursor parpadeando delante: el texto empieza un poco a la derecha.
        if (search != null && search.getValue().isEmpty()) {
            MasterScreen.wrapped(g, font, hint(), listLeft() + 8, searchTop() + 4, parent.areaRight() - listLeft() - 14,
                    ZenkaiPalette.TEXT_OFF);
        }

        syncScrollBar();
        Line hovered = lineAt(mouseX, mouseY);
        if (shown.isEmpty()) {
            PanelText.onDark(g, font, Component.translatable("screen.zenkai.kaio_structures.empty"), listLeft(), rowsTop() + 3,
                    ZenkaiPalette.TEXT_OFF);
        }
        g.enableScissor(listLeft() - 2, rowsTop(), listRight() + 2, rowsTop() + viewH());
        int y = rowsTop() - scrollBar.value();
        for (Line l : shown) {
            Laid laid = lay(l);
            renderLine(g, l, laid, y, hovered);
            y += laid.height();
        }
        g.disableScissor();
        scrollBar.render(g, mouseX, mouseY);

        int over = buttonAt(mouseX, mouseY);
        MasterScreen.button(g, font, Component.translatable("screen.zenkai.gui.back"), buttonX(0), buttonsTop(), buttonW(),
                buttonH(), true, over == 0);
        MasterScreen.button(g, font, askLabel(), buttonX(1), buttonsTop(), buttonW(), buttonH(), selected != null, over == 1);

        if (hovered != null && hovered.note() != null) {
            g.renderComponentTooltip(font, noteTooltip(hovered), mouseX, mouseY);
        }
    }

    /** «X 10, Z 20 · Pedida por Fulano». */
    private static Component detail(KaioNote note) {
        Component by = note.requestedBy();
        return by == null ? note.coords() : note.coords().copy().append(" · ").append(by);
    }

    /** La ficha completa de una nota: dimensión, sitio, quién la pidió y su mod. */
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

    private void renderLine(GuiGraphics g, Line l, Laid laid, int y, @Nullable Line hovered) {
        int x0 = listLeft() - 2, x1 = listRight() + 2, ty = y + 3, h = laid.height();
        if (l.structure() == null) {
            for (FormattedCharSequence line : laid.name()) {
                g.drawString(font, line, listLeft(), ty, ZenkaiPalette.GOLD, true);
                ty += 10;
            }
            g.fill(x0, y + h - 1, x1, y + h, ZenkaiPalette.SEPARATOR_DARK);
            return;
        }
        if (l == selected) g.fill(x0, y, x1, y + h - 1, ZenkaiPalette.MASTER_BORDER_MID);
        else if (l == hovered) g.fill(x0, y, x1, y + h - 1, ZenkaiPalette.HOVER_VEIL);
        int my = ty;
        for (FormattedCharSequence line : laid.mod()) {
            g.drawString(font, line, listRight() - font.width(line), my, ZenkaiPalette.TEXT_OFF, true);
            my += 10;
        }
        for (FormattedCharSequence line : laid.name()) {
            g.drawString(font, line, listLeft() + 6, ty, l == hovered ? ZenkaiPalette.TEXT_HOVER : ZenkaiPalette.TEXT, true);
            ty += 10;
        }
        ty = Math.max(ty, my);
        for (FormattedCharSequence line : laid.detail()) {
            g.drawString(font, line, listLeft() + 6, ty, l == selected ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF, true);
            ty += 10;
        }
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
        return scrollBar.mouseScrolled(scrollY, 10) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
