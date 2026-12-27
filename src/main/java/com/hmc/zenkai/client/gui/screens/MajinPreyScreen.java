package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.content.entity.ZenkaiDefaultNPC;
import com.hmc.zenkai.content.entity.misc.TrainingDummyEntity;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinCatalog;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.NotNull;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * La «libreta de presas» del Majin: cada criatura que se puede absorber (también de otros mods), en rejilla agrupada por mod,
 * con la ficha de la elegida al lado. La ficha dice SOLO nombre, lo que da y si ya la tiene: vida y demás lecturas siguen
 * siendo cosa del scouter. El buscador entiende «@mod».
 */
class MajinPreyScreen extends Screen {

    private static final int PAD = 8, CELL = 20, PITCH = 21, HEAD = 13, COLS = 8, CARD_W = 90;
    private static final int GRID_W = COLS * PITCH - 1;
    private static final int W = PAD + GRID_W + 3 + ScrollBar.W + 5 + CARD_W + PAD;
    private static final String K = "screen.zenkai.majin_prey.";

    private static final int DONE_FILL = 0xFF1E3A24;

    private enum Filter { ALL, MISSING, DONE }

    private record Prey(EntityType<?> type, String mod, String name, boolean done) {}

    /** Renglón: cabecera de mod ({@code row} vacío) o una fila de casillas. */
    private record Line(Component head, Component count, List<Prey> row, int y, int h) {}

    private final Screen parent;
    private final List<Prey> all = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.DARK);
    private Filter filter = Filter.ALL;
    private EditBox search;
    private int left, top, boxH, contentH, done;
    private Prey selected;
    /** La muestra que se dibuja en la ficha; se crea al elegir. */
    private LivingEntity model;

    MajinPreyScreen(Screen parent) {
        super(Component.translatable(K + "title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        boxH = Math.min(216, height - 16);
        left = (width - W) / 2;
        top = (height - boxH) / 2;
        if (all.isEmpty()) collect();
        String query = search == null ? "" : search.getValue();
        search = new EditBox(font, left + PAD + 3, top + 23, W - PAD * 2 - 80, 9, Component.translatable(K + "search"));
        search.setBordered(false);
        search.setHint(Component.translatable(K + "search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(query);
        search.setResponder(q -> rebuild(true));
        addRenderableWidget(search);
        rebuild(false);
        if (selected == null && !all.isEmpty()) select(all.getFirst());
    }

    private void collect() {
        if (minecraft == null || minecraft.level == null || minecraft.player == null) return;
        Set<String> absorbed = PlayerStatsAttachment.get(minecraft.player).flags().getAbsorbedTypes();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
            if (type != EntityType.PLAYER && !absorbable(type)) continue;
            boolean has = absorbed.contains(id.toString());
            if (has) done++;
            all.add(new Prey(type, id.getNamespace(), type.getDescription().getString(), has));
        }
        all.sort(Comparator.comparing((Prey p) -> !"minecraft".equals(p.mod())).thenComparing(Prey::mod)
                .thenComparing(p -> plain(p.name())));
    }

    /** Lo mismo que rechaza el servidor por especie; se mira una muestra porque el tipo no dice su clase. */
    private boolean absorbable(EntityType<?> type) {
        if (type.is(ModTags.EntityTypes.ABSORB_IMMUNE)) return false;
        try {
            Entity e = type.create(minecraft.level);
            return e instanceof LivingEntity && !(e instanceof ZenkaiDefaultNPC || e instanceof ArmorStand
                    || e instanceof EnderDragon || e instanceof TrainingDummyEntity
                    || e instanceof com.hmc.zenkai.content.entity.misc.ShadowCloneEntity
                    || e instanceof com.hmc.zenkai.content.entity.misc.TrainingDroneEntity);
        } catch (Exception ex) {
            return false;   // una entidad de otro mod que no se deja crear en el cliente no entra en la lista
        }
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
    }

    private int listTop() { return top + 37; }
    private int viewH()   { return boxH - 37 - PAD; }
    private int gridLeft() { return left + PAD; }
    private int cardLeft() { return left + W - PAD - CARD_W; }

    private void select(Prey p) {
        selected = p;
        model = null;
        if (p.type() == EntityType.PLAYER) {
            if (minecraft != null) model = minecraft.player;
            return;
        }
        try {
            if (minecraft != null && p.type().create(minecraft.level) instanceof LivingEntity le) model = le;
        } catch (Exception ex) {
            model = null;   // sin muestra: la ficha sale sin dibujo
        }
    }

    private void rebuild(boolean toTop) {
        String[] words = plain(search == null ? "" : search.getValue().trim()).split("\\s+");
        Map<String, List<Prey>> byMod = new TreeMap<>(Comparator.comparing((String m) -> !"minecraft".equals(m))
                .thenComparing(m -> m));
        for (Prey p : all) {
            if (filter == Filter.MISSING && p.done() || filter == Filter.DONE && !p.done()) continue;
            boolean ok = true;
            for (String w : words) {
                ok &= w.startsWith("@") ? p.mod().contains(w.substring(1)) : plain(p.name()).contains(w);
            }
            if (ok) byMod.computeIfAbsent(p.mod(), m -> new ArrayList<>()).add(p);
        }
        lines.clear();
        int y = 0;
        for (Map.Entry<String, List<Prey>> e : byMod.entrySet()) {
            // Sin la versión que algunos mods llevan pegada al nombre.
            String label = ModList.get().getModContainerById(e.getKey())
                    .map(c -> c.getModInfo().getDisplayName().replaceAll("\\s+\\d+(\\.\\d+)+.*$", "")).orElse(e.getKey());
            // La cuenta es la del mod entero, no la de lo que deja ver el filtro.
            long total = all.stream().filter(p -> p.mod().equals(e.getKey())).count();
            long has = all.stream().filter(p -> p.mod().equals(e.getKey()) && p.done()).count();
            lines.add(new Line(Component.literal(label), Component.literal(ZenkaiNumbers.screen(has) + " / "
                    + ZenkaiNumbers.screen(total)), List.of(), y, HEAD));
            y += HEAD;
            List<Prey> found = e.getValue();
            for (int i = 0; i < found.size(); i += COLS) {
                lines.add(new Line(null, null, found.subList(i, Math.min(found.size(), i + COLS)), y, PITCH));
                y += PITCH;
            }
        }
        contentH = y;
        sync();
        if (toTop) scrollBar.setValue(0);
    }

    private void sync() {
        scrollBar.setBounds(gridLeft() + GRID_W + 3, listTop(), viewH());
        scrollBar.setRange(contentH, viewH());
    }

    private Component filterLabel() {
        return Component.translatable(K + "filter." + filter.name().toLowerCase(Locale.ROOT));
    }

    private boolean overFilter(double mx, double my) {
        return mx >= left + W - PAD - 70 && mx < left + W - PAD && my >= top + 20 && my < top + 33;
    }

    private Prey preyAt(double mx, double my) {
        if (mx < gridLeft() || mx >= gridLeft() + GRID_W || my < listTop() || my >= listTop() + viewH()) return null;
        int at = (int) (my - listTop()) + scrollBar.value();
        for (Line l : lines) {
            if (l.row().isEmpty() || at < l.y() || at >= l.y() + CELL) continue;
            int i = (int) (mx - gridLeft()) / PITCH;
            return i < l.row().size() && (mx - gridLeft()) % PITCH < CELL ? l.row().get(i) : null;
        }
        return null;
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        // Marco doble con la paleta del Majin: no se confunde con los menús de los maestros.
        MasterScreen.frame(g, left - 2, top - 2, W + 4, boxH + 4, ZenkaiPalette.MAJIN_BORDER_MID, ZenkaiPalette.MAJIN_BORDER_OUT);
        MasterScreen.frame(g, left, top, W, boxH, ZenkaiPalette.MAJIN_PANEL, ZenkaiPalette.MAJIN_BORDER_IN);
        MasterScreen.frame(g, left + PAD, top + 20, W - PAD * 2 - 74, 13,
                ZenkaiPalette.MAJIN_SLOT, ZenkaiPalette.MAJIN_BORDER_IN);
        MasterScreen.frame(g, left + W - PAD - 70, top + 20, 70, 13, ZenkaiPalette.MAJIN_BORDER_MID,
                overFilter(mouseX, mouseY) ? ZenkaiPalette.TEXT : ZenkaiPalette.MAJIN_BORDER_OUT);
        MasterScreen.frame(g, cardLeft(), listTop(), CARD_W, viewH(), ZenkaiPalette.MAJIN_SLOT, ZenkaiPalette.MAJIN_BORDER_IN);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        g.drawString(font, ScreenTitle.styled(title), left + PAD, top + 7, ZenkaiPalette.MAJIN_BORDER_OUT, true);
        PanelText.rightOnDark(g, font, Component.literal(ZenkaiNumbers.screen((long) done) + " / "
                + ZenkaiNumbers.screen((long) all.size())), left + W - PAD, top + 7, ZenkaiPalette.TEXT_OFF);
        PanelText.centeredOnDark(g, font, PanelText.fit(font, filterLabel(), 66), left + W - PAD - 35, top + 23,
                ZenkaiPalette.TEXT);
        sync();
        g.enableScissor(gridLeft(), listTop(), gridLeft() + GRID_W, listTop() + viewH());
        for (Line l : lines) {
            int y = listTop() + l.y() - scrollBar.value();
            if (y + l.h() <= listTop() || y >= listTop() + viewH()) continue;
            if (l.row().isEmpty()) {
                PanelText.rightOnDark(g, font, l.count(), gridLeft() + GRID_W - 1, y + 2, ZenkaiPalette.TEXT_OFF);
                PanelText.onDark(g, font, PanelText.fit(font, l.head(), GRID_W - font.width(l.count()) - 6),
                        gridLeft(), y + 2, ZenkaiPalette.MAJIN_BORDER_OUT);
                continue;
            }
            for (int i = 0; i < l.row().size(); i++) cell(g, l.row().get(i), gridLeft() + i * PITCH, y);
        }
        g.disableScissor();
        if (lines.isEmpty()) {
            PanelText.onDark(g, font, Component.translatable(K + "empty"), gridLeft(), listTop() + 3, ZenkaiPalette.TEXT_OFF);
        }
        g.setColor(1f, 0.7f, 0.82f, 1f);   // la barra oscura, teñida de rosa
        scrollBar.render(g, mouseX, mouseY);
        g.setColor(1f, 1f, 1f, 1f);
        card(g);
        Prey hovered = preyAt(mouseX, mouseY);
        if (hovered != null) g.renderTooltip(font, Component.literal(hovered.name()), mouseX, mouseY);
    }

    private void cell(GuiGraphics g, Prey p, int x, int y) {
        MasterScreen.frame(g, x, y, CELL, CELL, p.done() ? DONE_FILL : ZenkaiPalette.MAJIN_SLOT,
                p == selected ? ZenkaiPalette.TEXT : p.done() ? ZenkaiPalette.OK : ZenkaiPalette.MAJIN_BORDER_IN);
        SpawnEggItem egg = SpawnEggItem.byId(p.type());
        if (egg != null) g.renderItem(new ItemStack(egg), x + 2, y + 2);
        else {   // sin huevo: su inicial
            PanelText.centeredOnDark(g, font, Component.literal(p.name().isEmpty() ? "?" : p.name().substring(0, 1)),
                    x + CELL / 2, y + 6, ZenkaiPalette.TEXT_OFF);
        }
    }

    private void card(GuiGraphics g) {
        if (selected == null) return;
        int x = cardLeft(), mid = x + CARD_W / 2, y = listTop() + 4;
        for (FormattedCharSequence line : font.split(Component.literal(selected.name()), CARD_W - 8).stream().limit(2).toList()) {
            g.drawString(font, line, mid - font.width(line) / 2, y, ZenkaiPalette.TEXT, true);
            y += 10;
        }
        int boxTop = listTop() + 26, boxBottom = listTop() + 100;
        if (model != null) {
            // Encaja tanto un murciélago como un Ghast en la misma ventana.
            float size = Math.max(0.4f, Math.max(model.getBbHeight(), model.getBbWidth() * 1.4f));
            int scale = Math.max(3, (int) Math.min(34f, (boxBottom - boxTop - 12) / size));
            // De frente y algo girado: recién creada mira hacia el otro lado. Se devuelve después (puede ser el jugador).
            float body = model.yBodyRot, bodyO = model.yBodyRotO, head = model.yHeadRot, headO = model.yHeadRotO, yaw = model.getYRot();
            model.yBodyRot = model.yBodyRotO = 160f;
            model.yHeadRot = model.yHeadRotO = 160f;
            model.setYRot(160f);
            try {
                InventoryScreen.renderEntityInInventory(g, mid, boxBottom - 6, scale, new Vector3f(),
                        new Quaternionf().rotateZ((float) Math.PI), null, model);
                model.yBodyRot = body;
                model.yBodyRotO = bodyO;
                model.yHeadRot = head;
                model.yHeadRotO = headO;
                model.setYRot(yaw);
            } catch (Exception ex) {
                model = null;   // un renderer de otro mod que no aguanta fuera del mundo
            }
        }
        y = boxBottom + 4;
        // Varias líneas si no cabe: nada recortado.
        y = wrapped(g, Component.translatable(K + (selected.done() ? "done" : "missing")), mid, y,
                selected.done() ? ZenkaiPalette.OK : ZenkaiPalette.GOLD) + 6;
        y = wrapped(g, Component.translatable(K + (selected.done() ? "gave" : "gives")), mid, y, ZenkaiPalette.TEXT_OFF);
        for (Map.Entry<ZenkaiAttributes, Integer> e : MajinCatalog.yieldFor(selected.type()).entrySet()) {
            y = wrapped(g, Component.translatable("attribute.zenkai." + shortKey(e.getKey()),
                    "+" + ZenkaiNumbers.screen((long) e.getValue())), mid, y, ZenkaiPalette.TEXT);
        }
    }

    private int wrapped(GuiGraphics g, Component text, int mid, int y, int color) {
        for (FormattedCharSequence line : font.split(text, CARD_W - 6)) {
            g.drawString(font, line, mid - font.width(line) / 2, y, color, true);
            y += 10;
        }
        return y;
    }

    private static String shortKey(ZenkaiAttributes a) {
        return switch (a) {
            case STRENGTH -> "str";
            case CONSTITUTION -> "con";
            case DEXTERITY -> "dex";
            case WILLPOWER -> "wil";
            case SPIRIT -> "spi";
            default -> "mnd";
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        sync();
        if (scrollBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && overFilter(mouseX, mouseY)) {
            filter = Filter.values()[(filter.ordinal() + 1) % Filter.values().length];
            rebuild(true);
            return true;
        }
        Prey p = button == 0 ? preyAt(mouseX, mouseY) : null;
        if (p != null) {
            select(p);
            return true;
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
        sync();
        return scrollBar.mouseScrolled(scrollY, PITCH) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
