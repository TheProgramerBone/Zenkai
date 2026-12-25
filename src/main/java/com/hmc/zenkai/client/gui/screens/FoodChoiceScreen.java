package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.feature.master.ItemChoiceService.Choice;
import com.hmc.zenkai.feature.master.MasterGifts;
import com.hmc.zenkai.network.MasterChoicePacket;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * La carta de Bills: cualquier comida del juego (también de otros mods), agrupada por mod. Se puede mirar siempre, lleves comida
 * o no y aunque hoy ya le hayas dado; solo «Ofrecer» se apaga. Fondo y borde verdes con palomita = probada; borde dorado = la
 * llevas. El buscador entiende «@mod».
 */
class FoodChoiceScreen extends MasterSubScreen {

    private static final int CELL = 20, PITCH = 21, HEAD_H = 13, SEARCH_H = 14, FILTER_H = 13, SCROLL_GAP = 4, FILTER_GAP = 2;
    private static final int TRIED_FILL = 0xFF1E3A24;
    private static final String VANILLA = "minecraft";

    private enum Filter { ALL, UNTRIED, TRIED, OWNED }

    private record Dish(ItemStack stack, int points, boolean tasted, @Nullable Choice owned, String mod, String name) {}

    /** Un mod: su nombre visible, lo que da de comer y cuántas lleva probadas. */
    private record Group(String mod, String label, List<Dish> dishes, int tried) {}

    /** Un renglón de la lista: la cabecera de un mod ({@code dishes} vacío) o una fila de casillas. */
    private record Line(Group group, List<Dish> dishes, int y, int h) {}

    private final String masterId, serviceId;
    private final int entityId;
    private final List<Choice> choices;
    private final Set<String> tasted;
    /** ¿Puede ofrecer algo hoy? Y, si no, por qué. */
    private final boolean open;
    private final Component why;
    private final List<Group> groups = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private final Set<String> closed = new HashSet<>();
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.DARK);
    private Filter filter = Filter.ALL;
    private @Nullable Dish selected;
    private int height_;
    private EditBox search;

    FoodChoiceScreen(MasterScreen parent, Component title, String masterId, int entityId, String serviceId,
                     List<Choice> choices, List<String> tasted, boolean open, Component why) {
        super(parent, title);
        this.masterId = masterId;
        this.entityId = entityId;
        this.serviceId = serviceId;
        this.choices = choices;
        this.tasted = Set.copyOf(tasted);
        this.open = open;
        this.why = why;
    }

    @Override
    protected void init() {
        super.init();
        if (minecraft == null || minecraft.player == null) return;
        if (groups.isEmpty()) collect();
        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, listLeft() + 2, contentTop() + 3, areaRight() - listLeft() - 8, 9,
                Component.translatable("screen.zenkai.master.food.search"));
        search.setBordered(false);
        search.setMaxLength(64);
        search.setHint(Component.translatable("screen.zenkai.master.food.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(q -> rebuild(true));
        addRenderableWidget(search);
        rebuild(false);
    }

    private void collect() {
        Map<String, List<Dish>> byMod = new HashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            ItemStack plain = new ItemStack(item);
            FoodProperties food = plain.getFoodProperties(minecraft.player);
            if (food == null) continue;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            Choice owned = choices.stream().filter(c -> c.stack().is(item)).findFirst().orElse(null);
            boolean done = tasted.contains(id.toString());
            byMod.computeIfAbsent(id.getNamespace(), k -> new ArrayList<>()).add(new Dish(owned != null ? owned.stack() : plain,
                    MasterGifts.foodPoints(food) * (done ? 1 : 2), done, owned, id.getNamespace(), plain.getHoverName().getString()));
        }
        byMod.forEach((mod, dishes) -> {
            dishes.sort(Comparator.comparing((Dish d) -> d.owned() == null).thenComparing(d -> plain(d.name())));
            String label = ModList.get().getModContainerById(mod).map(c -> c.getModInfo().getDisplayName()).orElse(mod);
            groups.add(new Group(mod, label, dishes, (int) dishes.stream().filter(Dish::tasted).count()));
        });
        // Minecraft primero y el resto por nombre.
        groups.sort(Comparator.comparing((Group gr) -> !VANILLA.equals(gr.mod())).thenComparing(gr -> plain(gr.label())));
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private boolean matches(Group gr, Dish d, String[] words) {
        boolean kind = switch (filter) {
            case ALL -> true;
            case UNTRIED -> !d.tasted();
            case TRIED -> d.tasted();
            case OWNED -> d.owned() != null;
        };
        if (!kind) return false;
        for (String w : words) {
            boolean ok = w.startsWith("@")
                    ? plain(gr.label()).contains(w.substring(1)) || gr.mod().contains(w.substring(1))
                    : plain(d.name()).contains(w);
            if (!ok) return false;
        }
        return true;
    }

    /** Rehace los renglones según buscador, filtro y grupos plegados. Buscando se enseñan también los plegados. */
    private void rebuild(boolean toTop) {
        String query = search == null ? "" : plain(search.getValue().trim());
        String[] words = query.isEmpty() ? new String[0] : query.split("\\s+");
        lines.clear();
        int y = 0, cols = cols();
        boolean keep = false;
        for (Group gr : groups) {
            List<Dish> found = gr.dishes().stream().filter(d -> matches(gr, d, words)).toList();
            if (found.isEmpty()) continue;
            lines.add(new Line(gr, List.of(), y, HEAD_H));
            y += HEAD_H;
            if (words.length == 0 && closed.contains(gr.mod())) continue;
            for (int i = 0; i < found.size(); i += cols) {
                List<Dish> row = found.subList(i, Math.min(found.size(), i + cols));
                keep |= selected != null && row.contains(selected);
                lines.add(new Line(gr, row, y, PITCH));
                y += PITCH;
            }
        }
        if (!keep) selected = null;
        height_ = y;
        syncScrollBar();
        if (toTop) scrollBar.setValue(0);
    }

    // ── Geometría ────────────────────────────────────────────────────────────

    private int filterTop()  { return contentTop() + SEARCH_H + 3; }
    private int listTop()    { return filterTop() + FILTER_H + 4; }
    private int legendTop()  { return buttonsTop() - 11; }
    private int viewH()      { return Math.max(PITCH, legendTop() - 4 - listTop()); }
    private int cols()       { return Math.max(1, (areaRight() - ScrollBar.W - SCROLL_GAP - listLeft() + 1) / PITCH); }
    private int gridRight()  { return areaRight() - ScrollBar.W - SCROLL_GAP + 1; }
    private int filterW()    { return (areaRight() - listLeft() + 2 - 3 * FILTER_GAP) / 4; }
    private int filterX(int i) { return listLeft() - 2 + i * (filterW() + FILTER_GAP); }

    private void syncScrollBar() {
        scrollBar.setBounds(areaRight() - ScrollBar.W, listTop(), viewH());
        scrollBar.setRange(height_, viewH());
    }

    private @Nullable Line lineAt(double mx, double my) {
        if (mx < listLeft() || mx >= gridRight() || my < listTop() || my >= listTop() + viewH()) return null;
        int at = (int) (my - listTop()) + scrollBar.value();
        for (Line l : lines) if (at >= l.y() && at < l.y() + l.h()) return l;
        return null;
    }

    private @Nullable Dish dishAt(double mx, double my) {
        Line l = lineAt(mx, my);
        if (l == null || l.dishes().isEmpty()) return null;
        int i = (int) (mx - listLeft()) / PITCH;
        return i < l.dishes().size() && (mx - listLeft()) % PITCH < CELL ? l.dishes().get(i) : null;
    }

    private int filterAt(double mx, double my) {
        if (my < filterTop() || my >= filterTop() + FILTER_H) return -1;
        for (int i = 0; i < 4; i++) if (mx >= filterX(i) && mx < filterX(i) + filterW()) return i;
        return -1;
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        // Aquí y no en renderContent(): el buscador es un widget y se pinta después, encima de su marco.
        MasterScreen.frame(g, listLeft() - 2, contentTop(), areaRight() - listLeft() + 2, SEARCH_H,
                ZenkaiPalette.MASTER_DIALOG_PANEL, ZenkaiPalette.MASTER_BORDER_IN);
    }

    @Override protected Component acceptLabel() { return Component.translatable("screen.zenkai.master.choice.offer"); }

    @Override protected boolean canAccept() { return open && selected != null && selected.owned() != null; }

    @Override protected void accept() {
        if (selected != null && selected.owned() != null) {
            PacketDistributor.sendToServer(new MasterChoicePacket(masterId, entityId, serviceId,
                    selected.owned().slot(), selected.owned().curio()));
        }
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY) {
        for (Filter f : Filter.values()) {
            int x = filterX(f.ordinal()), w = filterW();
            boolean on = f == filter;
            MasterScreen.frame(g, x, filterTop(), w, FILTER_H,
                    on ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                    on ? ZenkaiPalette.MASTER_BORDER_OUT : ZenkaiPalette.MASTER_BORDER_IN);
            if (!on && filterAt(mouseX, mouseY) == f.ordinal()) {
                g.fill(x + 1, filterTop() + 1, x + w - 1, filterTop() + FILTER_H - 1, ZenkaiPalette.HOVER_VEIL);
            }
            PanelText.centeredOnDark(g, font, PanelText.fit(font,
                            Component.translatable("screen.zenkai.master.food.filter." + f.name().toLowerCase(Locale.ROOT)), w - 4),
                    x + w / 2, filterTop() + 3, on ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF);
        }
        syncScrollBar();
        g.enableScissor(listLeft() - 2, listTop(), gridRight() + 1, listTop() + viewH());
        for (Line l : lines) {
            int y = listTop() + l.y() - scrollBar.value();
            if (y + l.h() <= listTop() || y >= listTop() + viewH()) continue;
            if (l.dishes().isEmpty()) header(g, l.group(), y);
            else for (int i = 0; i < l.dishes().size(); i++) cell(g, l.dishes().get(i), listLeft() + i * PITCH, y);
        }
        g.disableScissor();
        if (lines.isEmpty()) {
            PanelText.onDark(g, font, Component.translatable("screen.zenkai.master.food.empty"), listLeft(), listTop() + 3,
                    ZenkaiPalette.TEXT_OFF);
        }
        scrollBar.render(g, mouseX, mouseY);
        legend(g);
        Dish hovered = dishAt(mouseX, mouseY);
        if (hovered != null) g.renderComponentTooltip(font, tooltip(hovered), mouseX, mouseY);
    }

    private void header(GuiGraphics g, Group gr, int y) {
        Component count = Component.literal(ZenkaiNumbers.screen((long) gr.tried()) + " / "
                + ZenkaiNumbers.screen((long) gr.dishes().size()));
        PanelText.rightOnDark(g, font, count, gridRight() - 1, y + 2, ZenkaiPalette.TEXT_OFF);
        String mark = closed.contains(gr.mod()) ? "+ " : "▼ ";
        PanelText.onDark(g, font, PanelText.fit(font, Component.literal(mark + gr.label()),
                gridRight() - listLeft() - font.width(count) - 6), listLeft(), y + 2, ZenkaiPalette.GOLD);
        g.fill(listLeft() - 2, y + HEAD_H - 2, gridRight(), y + HEAD_H - 1, ZenkaiPalette.SEPARATOR_DARK);
    }

    private void cell(GuiGraphics g, Dish d, int x, int y) {
        boolean owned = d.owned() != null;
        int edge = d == selected ? ZenkaiPalette.TEXT
                : owned ? ZenkaiPalette.GOLD : d.tasted() ? ZenkaiPalette.OK : ZenkaiPalette.MASTER_BORDER_IN;
        MasterScreen.frame(g, x, y, CELL, CELL, d.tasted() ? TRIED_FILL : ZenkaiPalette.MASTER_DIALOG_PANEL, edge);
        if (owned) g.renderOutline(x + 1, y + 1, CELL - 2, CELL - 2, ZenkaiPalette.GOLD);   // doble: se distingue sin el color
        g.renderItem(d.stack(), x + 2, y + 2);
        if (d.tasted()) {
            g.pose().pushPose();
            g.pose().translate(0, 0, 250);
            check(g, x + CELL - 7, y + 2);
            g.pose().popPose();
        }
    }

    private void legend(GuiGraphics g) {
        String[] keys = {"tried", "owned", "untried"};
        int slot = (areaRight() - listLeft()) / keys.length, y = legendTop();
        for (int i = 0; i < keys.length; i++) {
            Component label = PanelText.fit(font, Component.translatable("screen.zenkai.master.food.filter." + keys[i]), slot - 13);
            int x = listLeft() + i * slot + (slot - 11 - font.width(label)) / 2;
            MasterScreen.frame(g, x, y, 8, 8, i == 0 ? TRIED_FILL : ZenkaiPalette.MASTER_DIALOG_PANEL,
                    i == 0 ? ZenkaiPalette.OK : i == 1 ? ZenkaiPalette.GOLD : ZenkaiPalette.MASTER_BORDER_IN);
            PanelText.onDark(g, font, label, x + 11, y, ZenkaiPalette.TEXT_OFF);
        }
    }

    /** Palomita de 5×4 con sombra, dibujada a píxel. */
    private static void check(GuiGraphics g, int x, int y) {
        int[][] dots = {{0, 1}, {1, 2}, {2, 3}, {3, 2}, {4, 1}, {5, 0}};
        for (int[] p : dots) g.fill(x + p[0], y + p[1] + 1, x + p[0] + 1, y + p[1] + 2, 0xFF000000);
        for (int[] p : dots) g.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, ZenkaiPalette.OK);
    }

    private List<Component> tooltip(Dish d) {
        List<Component> out = new ArrayList<>();
        out.add(d.stack().getHoverName());
        out.add(Component.translatable("screen.zenkai.master.food.points", ZenkaiNumbers.screen((long) d.points()))
                .withStyle(ChatFormatting.GREEN));
        out.add(Component.translatable(d.tasted() ? "screen.zenkai.master.food.tasted" : "screen.zenkai.master.food.new")
                .withStyle(d.tasted() ? ChatFormatting.GRAY : ChatFormatting.GOLD));
        if (d.owned() == null) out.add(Component.translatable("screen.zenkai.master.food.missing").withStyle(ChatFormatting.DARK_GRAY));
        else if (!open) out.add(why.copy().withStyle(ChatFormatting.RED));
        return out;
    }

    // ── Entrada ──────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        syncScrollBar();
        if (scrollBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0) {
            int f = filterAt(mouseX, mouseY);
            if (f >= 0) {
                filter = Filter.values()[f];
                rebuild(true);
                return true;
            }
            Dish d = dishAt(mouseX, mouseY);
            if (d != null) {
                selected = d;
                return true;
            }
            Line l = lineAt(mouseX, mouseY);
            if (l != null && l.dishes().isEmpty()) {
                if (!closed.remove(l.group().mod())) closed.add(l.group().mod());
                rebuild(false);
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
        return scrollBar.mouseScrolled(scrollY, PITCH) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }
}
