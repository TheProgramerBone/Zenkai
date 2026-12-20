package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.TechHeader;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.BarrierGeneratorMenu;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.feature.barrier.BarrierAllowPacket;
import com.hmc.zenkai.feature.barrier.Protection;
import com.hmc.zenkai.feature.machine.HostileTargets;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Pantalla del generador de barrera (0.7.2; maqueta «A» aprobada por el usuario el 2026-12-07): barra de FE (sin tanque),
 * la ranura de la lente con su silueta y un panel de lectura con lente, radio, integridad, consumo y estado. Tres mejoras.
 * El botón de la cabecera abre «Ajustes» (como el de la torreta): visualización de la cúpula, cierre a jugadores ajenos y la
 * lista de mobs que no se expulsan, con su popup de búsqueda. Fondos == tools/gen_lens_machine_screens.py.
 */
public class BarrierGeneratorScreen extends KiMachineScreen<BarrierGeneratorMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/barrier_generator.png");
    private static final ResourceLocation LENS_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_lens.png");

    /**
     * Panel (66,30)-(238,137) == gen_lens_machine_screens.py; texto con 5 px de margen. Llega a 238 desde que las mejoras se
     * fueron a la tira lateral (2026-12-09): 8 px hasta el borde, los mismos que hay a la izquierda hasta la barra de FE.
     */
    private static final int INFO_X = 71, INFO_Y = 36, INFO_LH = 11, INFO_R = 233;
    private static final ResourceLocation BG_SETTINGS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/barrier_generator_settings.png");
    /**
     * Botón de página, a la derecha de la cabecera (el mismo sitio que el de la torreta). Con un título largo («GENERADOR DE
     * BARRERA») se estrecha por la izquierda: a lo ancho fijo, el piloto de la cabecera le caía encima.
     */
    private static final int PAGE_W = 66, PAGE_H = 14, PAGE_X = 238 - PAGE_W, PAGE_Y = 4;
    /** Los dos ajustes en fila, centrados en la pantalla. */
    private static final int SET_W = 112, SET_H = 14, SET_GAP = 4, SET_X = 128 - (2 * SET_W + SET_GAP) / 2, SET_Y = 31;
    /** Panel de la lista (47,50)-(209,124) == LISTA del script; filas de 11 px. */
    private static final int LIST_X1 = 47, LIST_Y1 = 50, LIST_X2 = 209, LIST_Y2 = 124;
    private static final int ROW_H = 11, ROWS = 5, ROW_Y = LIST_Y1 + 16, TEXT_X = LIST_X1 + 5;
    private static final int BAR_RIGHT = LIST_X2 - 3 - ScrollBar.W, DEL_W = 10, DEL_X = BAR_RIGHT - 2 - DEL_W;
    private static final int ADD_W = 90, ADD_H = 14, ADD_X = 128 - ADD_W - SET_GAP / 2, ADD_Y = 129,
            PROTECT_X = 128 + SET_GAP / 2;
    /** Popup de protecciones: las cuatro casillas, sobre el panel de la lista. */
    private static final int PRO_Y = 50, PRO_ROW_Y = PRO_Y + 19, PRO_ROW_H = 13,
            PRO_H = 19 + 4 * PRO_ROW_H + 4;
    /** Popup de búsqueda, encima de la pantalla. */
    private static final int POP_X = 47, POP_W = 162, POP_Y = 28, POP_ROWS = 9, POP_ROW_Y = POP_Y + 33,
            POP_H = 33 + POP_ROWS * ROW_H + 5;
    private static final int CLOSE_W = 11;

    /** «−» y «+» del radio, bajo la lente y centrados con ella. */
    private static final int STEP_W = 13, STEP_H = 14, STEP_Y = 96,
            SMALLER_X = BarrierGeneratorMenu.LENS_X + 8 - STEP_W - 1, BIGGER_X = BarrierGeneratorMenu.LENS_X + 8 + 1;

    private TechButton pageButton, modeButton, closedButton, addButton, protectButton, smallerButton, biggerButton;
    private boolean protectPopup;
    private final ScrollBar listBar = new ScrollBar(ScrollBar.Skin.TECH);
    private final ScrollBar popupBar = new ScrollBar(ScrollBar.Skin.TECH);
    /** Distinto de null = popup abierto. */
    private EditBox search;
    private List<EntityType<?>> candidates = List.of();

    public BarrierGeneratorScreen(BarrierGeneratorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected ResourceLocation background() { return settingsPage() ? BG_SETTINGS : BG; }

    private boolean settingsPage() { return menu.tab() == BarrierGeneratorMenu.TAB_SETTINGS; }
    @Override protected String tankTipKey() { return "screen.zenkai.barrier_generator.title"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.barrier_generator.title"; }

    @Override
    protected @Nullable ResourceLocation workGhost(int handlerIndex) {
        return handlerIndex == BarrierGeneratorBlockEntity.SLOT_LENS ? LENS_GHOST : null;
    }

    @Override
    protected @Nullable String slotKey(int idx) {
        return idx == menu.upgradeSlotCount() ? "screen.zenkai.barrier_generator.slot.lens" : null;
    }

    @Override
    protected void init() {
        super.init();
        search = null;
        protectPopup = false;
        int pageX = Math.max(PAGE_X, TechHeader.ledCoreX(font, TechHeader.styled(title)) + TechHeader.LED_CORE + TechHeader.LED_GAP);
        pageButton = button(pageX, PAGE_Y, PAGE_X + PAGE_W - pageX, PAGE_H, this::switchPage);
        modeButton = button(SET_X, SET_Y, SET_W, SET_H, () -> press(BarrierGeneratorMenu.BTN_MODE));
        closedButton = button(SET_X + SET_W + SET_GAP, SET_Y, SET_W, SET_H, () -> press(BarrierGeneratorMenu.BTN_CLOSED));
        addButton = button(ADD_X, ADD_Y, ADD_W, ADD_H, this::openSearch);
        protectButton = button(PROTECT_X, ADD_Y, ADD_W, ADD_H, () -> { protectPopup = true; setFocused(null); });
        smallerButton = button(SMALLER_X, STEP_Y, STEP_W, STEP_H, () -> press(BarrierGeneratorMenu.BTN_SMALLER));
        smallerButton.setMessage(Component.literal("-"));
        biggerButton = button(BIGGER_X, STEP_Y, STEP_W, STEP_H, () -> press(BarrierGeneratorMenu.BTN_BIGGER));
        biggerButton.setMessage(Component.literal("+"));
        listBar.setBounds(leftPos + BAR_RIGHT, topPos + ROW_Y, ROWS * ROW_H);
        popupBar.setBounds(leftPos + POP_X + POP_W - 3 - ScrollBar.W, topPos + POP_ROW_Y, POP_ROWS * ROW_H);
        refresh();
    }

    private TechButton button(int x, int y, int w, int h, Runnable action) {
        return addRenderableWidget(new TechButton(leftPos + x, topPos + y, w, h, Component.empty(),
                TechButton.Kind.SECONDARY, action::run));
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private void switchPage() {
        int page = settingsPage() ? BarrierGeneratorMenu.TAB_MAIN : BarrierGeneratorMenu.TAB_SETTINGS;
        menu.setTab(page);   // en cliente a mano: el botón vanilla solo llega al servidor
        press(page == BarrierGeneratorMenu.TAB_SETTINGS ? BarrierGeneratorMenu.BTN_PAGE_SETTINGS : BarrierGeneratorMenu.BTN_PAGE_MAIN);
        refresh();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    /** El generador del lado cliente: de él salen el cierre y la lista (viajan en su tag de sincronización). */
    @Nullable
    private BarrierGeneratorBlockEntity generator() {
        return minecraft != null && minecraft.level != null
                && minecraft.level.getBlockEntity(menu.pos()) instanceof BarrierGeneratorBlockEntity be ? be : null;
    }

    private List<ResourceLocation> allowed() {
        BarrierGeneratorBlockEntity be = generator();
        return be == null ? List.of() : be.allowed();
    }

    private boolean closed() {
        BarrierGeneratorBlockEntity be = generator();
        return be != null && be.closed();
    }

    private void refresh() {
        boolean settings = settingsPage();
        modeButton.visible = closedButton.visible = addButton.visible = protectButton.visible = settings;
        smallerButton.visible = biggerButton.visible = !settings;
        pageButton.setMessage(PanelText.fit(font, Component.translatable(settings
                ? "screen.zenkai.barrier_generator.page.back" : "screen.zenkai.barrier_generator.page.settings"),
                pageButton.getWidth() - 6));
        modeButton.setMessage(PanelText.fit(font,
                Component.translatable("screen.zenkai.barrier_generator.mode.button", modeLabel()), SET_W - 6));
        closedButton.setMessage(PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.outsiders."
                + (closed() ? "blocked" : "free")), SET_W - 6));
        int size = allowed().size();
        listBar.setRange(size, ROWS);
        addButton.active = size < BarrierGeneratorBlockEntity.MAX_ALLOWED;
        addButton.setMessage(PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.allow.add"), ADD_W - 6));
        protectButton.setMessage(PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.protect.button"), ADD_W - 6));
    }

    private static Component nameOf(ResourceLocation id) {
        return BuiltInRegistries.ENTITY_TYPE.getOptional(id).map(EntityType::getDescription)
                .orElseGet(() -> Component.literal(id.toString()));
    }

    // ── Popup de búsqueda ────────────────────────────────────────────────────

    private void openSearch() {
        if (minecraft == null || minecraft.level == null) return;
        // Los de categoría MONSTER, más lo hostil que haya cargado (mobs de otros mods que son Enemy sin esa categoría).
        // No se instancia ningún tipo para preguntarle: no todos los mods lo aguantan fuera de su sitio.
        Set<EntityType<?>> found = new LinkedHashSet<>();
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) if (type.getCategory() == MobCategory.MONSTER) found.add(type);
        for (Entity e : minecraft.level.entitiesForRendering()) if (HostileTargets.isHostile(e)) found.add(e.getType());
        candidates = found.stream().sorted(Comparator.comparing((EntityType<?> t) -> t.getDescription().getString())).toList();

        search = new EditBox(font, leftPos + POP_X + 7, topPos + POP_Y + 19, POP_W - 14, 9,
                Component.translatable("screen.zenkai.barrier_generator.allow.search"));
        search.setBordered(false);
        search.setMaxLength(48);
        search.setTextColor(ZenkaiTechPalette.TEXT_ON_SCREEN);
        search.setHint(Component.translatable("screen.zenkai.barrier_generator.allow.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setFocused(true);
        search.setResponder(text -> popupBar.setValue(0));
        popupBar.setValue(0);
        setFocused(null);
    }

    /** Lo que casa con la búsqueda (por nombre o id) y todavía no está en la lista. */
    private List<EntityType<?>> matches() {
        String q = search.getValue().strip().toLowerCase(Locale.ROOT);
        List<ResourceLocation> already = allowed();
        List<EntityType<?>> out = candidates.stream().filter(t -> {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(t);
            return !already.contains(id) && (q.isEmpty() || id.toString().contains(q)
                    || t.getDescription().getString().toLowerCase(Locale.ROOT).contains(q));
        }).toList();
        popupBar.setRange(out.size(), POP_ROWS);
        return out;
    }

    /** Fila de una lista bajo el ratón (coordenadas locales), o -1. */
    private static int rowAt(int lmx, int lmy, int x, int w, int top, int rows) {
        if (lmx < x || lmx >= x + w || lmy < top || lmy >= top + rows * ROW_H) return -1;
        return (lmy - top) / ROW_H;
    }

    private boolean overClose(int lmx, int lmy) {
        return inside(lmx, lmy, POP_X + POP_W - CLOSE_W - 3, POP_Y + 3, CLOSE_W, CLOSE_W);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int lmx = localMouseX((int) mx), lmy = localMouseY((int) my);
        if (protectPopup) {
            int row = protectRow(lmx, lmy);
            if (button == 0 && row >= 0) press(BarrierGeneratorMenu.BTN_PROTECT + row);
            else if (!inside(lmx, lmy, POP_X, PRO_Y, POP_W, PRO_H) || overProtectClose(lmx, lmy)) protectPopup = false;
            return true;   // modal
        }
        if (search != null) {
            if (popupBar.mouseClicked(mx, my, button)) return true;
            if (!inside(lmx, lmy, POP_X, POP_Y, POP_W, POP_H) || overClose(lmx, lmy)) {
                search = null;
                return true;
            }
            List<EntityType<?>> found = matches();
            int row = rowAt(lmx, lmy, POP_X + 3, POP_W - 8 - ScrollBar.W, POP_ROW_Y, POP_ROWS);
            if (button == 0 && row >= 0 && row + popupBar.value() < found.size()) {
                send(BuiltInRegistries.ENTITY_TYPE.getKey(found.get(row + popupBar.value())), true);
                search = null;
            }
            return true;   // modal: nada de lo de debajo recibe el clic
        }
        if (settingsPage() && button == 0) {
            if (listBar.mouseClicked(mx, my, button)) return true;
            List<ResourceLocation> list = allowed();
            int row = rowAt(lmx, lmy, DEL_X, DEL_W, ROW_Y, ROWS);
            if (row >= 0 && row + listBar.value() < list.size()) {
                send(list.get(row + listBar.value()), false);
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private int protectRow(int lmx, int lmy) {
        if (lmx < POP_X + 3 || lmx >= POP_X + POP_W - 3 || lmy < PRO_ROW_Y
                || lmy >= PRO_ROW_Y + Protection.values().length * PRO_ROW_H) return -1;
        return (lmy - PRO_ROW_Y) / PRO_ROW_H;
    }

    private boolean overProtectClose(int lmx, int lmy) {
        return inside(lmx, lmy, POP_X + POP_W - CLOSE_W - 3, PRO_Y + 3, CLOSE_W, CLOSE_W);
    }

    private void drawProtectPopup(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        int x = leftPos + POP_X, y = topPos + PRO_Y;
        BarrierGeneratorBlockEntity be = generator();
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 350f);
        g.fill(x - 1, y - 1, x + POP_W + 1, y + PRO_H + 1, ZenkaiTechPalette.TOOLTIP_EDGE);
        g.fill(x, y, x + POP_W, y + PRO_H, 0xFF12161E);
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.protect.title"),
                POP_W - CLOSE_W - 14), x + 5, y + 5, ZenkaiTechPalette.TITLE);
        PanelText.onDark(g, font, Component.literal("x"), x + POP_W - CLOSE_W, y + 5,
                overProtectClose(lmx, lmy) ? ZenkaiTechPalette.DENIED_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        int over = protectRow(lmx, lmy);
        for (Protection p : Protection.values()) {
            int ry = topPos + PRO_ROW_Y + p.ordinal() * PRO_ROW_H;
            if (p.ordinal() == over) g.fill(x + 3, ry, x + POP_W - 3, ry + PRO_ROW_H, 0x30FFFFFF);
            boolean on = be != null && be.protects(p);
            // Casilla 7x7: el estado se lee por la forma (rellena o hueca), no solo por el color.
            g.renderOutline(x + 7, ry + 3, 7, 7, on ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
            if (on) g.fill(x + 9, ry + 5, x + 12, ry + 8, ZenkaiTechPalette.OK_ON_SCREEN);
            PanelText.onDark(g, font, PanelText.fit(font, Component.translatable(p.langKey()), POP_W - 26), x + 19, ry + 3,
                    on ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        }
        g.pose().popPose();
        if (over >= 0) {
            Protection p = Protection.values()[over];
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable(p.langKey()).withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable(p.langKey() + ".desc").withStyle(ChatFormatting.GRAY))));
        }
    }

    private static void send(ResourceLocation id, boolean add) {
        PacketDistributor.sendToServer(new BarrierAllowPacket(id, add));
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (popupBar.mouseDragged(mx, my, button) || listBar.mouseDragged(mx, my, button)) return true;
        return search != null || super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        boolean bar = popupBar.mouseReleased(button) | listBar.mouseReleased(button);
        return bar || search != null || super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (search != null) {
            popupBar.mouseScrolled(sy, 1);
            return true;
        }
        if (settingsPage() && listBar.mouseScrolled(sy, 1)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    /** Con el popup abierto las teclas escriben en el buscador (la E no cierra) y Esc solo cierra el popup. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (protectPopup && key == 256) {
            protectPopup = false;
            return true;
        }
        if (search == null) return super.keyPressed(key, scan, mods);
        if (key == 256) search = null;
        else search.keyPressed(key, scan, mods);
        return true;
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return search != null ? search.charTyped(c, mods) : super.charTyped(c, mods);
    }

    @Override
    protected void renderTooltip(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        if (search == null && !protectPopup) super.renderTooltip(g, mouseX, mouseY);
    }

    private Component modeLabel() {
        return Component.translatable("screen.zenkai.barrier_generator.mode." + modeId(menu.mode()));
    }

    private static String modeId(int mode) {
        return switch (mode) {
            case BarrierGeneratorBlockEntity.MODE_ON_PLACE -> "on_place";
            case BarrierGeneratorBlockEntity.MODE_HIDDEN -> "hidden";
            default -> "always";
        };
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isActive());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        if (settingsPage()) {
            drawAllowList(g);
            return;
        }
        drawVBar(g, BAR_X, BAR_Y, BAR_W, barH(), menu.energyFraction(),
                menu.isActive() ? ZenkaiTechPalette.LED_GREEN_MID : ZenkaiTechPalette.BAR_FILL);
        Component lensLabel = Component.translatable("screen.zenkai.ki_turret.lens_label");
        PanelText.onPanel(g, font, PanelText.fit(font, lensLabel, 40),
                BarrierGeneratorMenu.LENS_X + 8 - Math.min(40, font.width(lensLabel)) / 2, BarrierGeneratorMenu.LENS_Y + 20,
                ZenkaiTechPalette.LABEL_ON_CHASSIS);

        int tier = menu.tier();
        KiEnergyType t = tier < 0 ? null : KiEnergyType.byOrdinal(tier);
        int y = INFO_Y;
        row(g, y, "screen.zenkai.barrier_generator.lens", t == null ? Component.literal("—")
                : Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF)), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.barrier_generator.radius", Component.literal(tier < 0 ? "—"
                : ZenkaiNumbers.screen((long) menu.radius()) + " m"), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        int max = menu.maxIntegrity();
        float frac = max <= 0 ? 0f : menu.integrity() / (float) max;
        row(g, y, "screen.zenkai.barrier_generator.integrity", Component.literal(max <= 0 ? "—"
                        : ZenkaiNumbers.screen((long) menu.integrity()) + " / " + ZenkaiNumbers.screen((long) max)),
                frac > 0.5f ? ZenkaiTechPalette.OK_ON_SCREEN : frac > 0.2f ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.barrier_generator.upkeep", Component.literal(tier < 0 ? "—"
                : ZenkaiNumbers.screen((long) menu.feUpkeep()) + " FE/t"), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH + 4;

        Component status;
        int color;
        if (tier < 0) { status = Component.translatable("screen.zenkai.barrier_generator.status.no_lens"); color = ZenkaiTechPalette.DENIED_ON_SCREEN; }
        else if (menu.isDown()) {
            status = Component.translatable("screen.zenkai.barrier_generator.status.down", ZenkaiNumbers.screen((long) menu.downSeconds()));
            color = ZenkaiTechPalette.DENIED_ON_SCREEN;
        } else if (!menu.isActive()) { status = Component.translatable("screen.zenkai.barrier_generator.status.no_energy"); color = ZenkaiTechPalette.DENIED_ON_SCREEN; }
        else { status = Component.translatable("screen.zenkai.barrier_generator.status.up"); color = ZenkaiTechPalette.OK_ON_SCREEN; }
        for (FormattedCharSequence line : font.split(status, INFO_R - INFO_X)) {
            if (y > 128) break;
            g.drawString(font, line, INFO_X, y, color, false);
            y += INFO_LH - 1;
        }
    }

    private void row(GuiGraphics g, int y, String key, Component value, int color) {
        int room = INFO_R - INFO_X - font.width(value) - 4;
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable(key), room), INFO_X, y, ZenkaiTechPalette.DIM_ON_SCREEN);
        PanelText.rightOnDark(g, font, value, INFO_R, y, color);
    }

    private void drawAllowList(GuiGraphics g) {
        List<ResourceLocation> list = allowed();
        Component count = Component.literal(ZenkaiNumbers.screen((long) list.size()) + " / "
                + ZenkaiNumbers.screen((long) BarrierGeneratorBlockEntity.MAX_ALLOWED));
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.allow.title"),
                LIST_X2 - 5 - TEXT_X - font.width(count) - 4), TEXT_X, LIST_Y1 + 5, ZenkaiTechPalette.TITLE);
        PanelText.rightOnDark(g, font, count, LIST_X2 - 5, LIST_Y1 + 5, ZenkaiTechPalette.DIM_ON_SCREEN);
        if (list.isEmpty()) {
            int y = ROW_Y + 4;
            for (FormattedCharSequence line : font.split(Component.translatable("screen.zenkai.barrier_generator.allow.empty"),
                    LIST_X2 - 5 - TEXT_X)) {
                g.drawString(font, line, TEXT_X, y, ZenkaiTechPalette.DIM_ON_SCREEN, false);
                y += ROW_H - 1;
            }
        }
        for (int i = 0; i < ROWS && i + listBar.value() < list.size(); i++) {
            int y = ROW_Y + i * ROW_H;
            PanelText.onDark(g, font, PanelText.fit(font, nameOf(list.get(i + listBar.value())), DEL_X - 3 - TEXT_X),
                    TEXT_X, y + 1, ZenkaiTechPalette.TEXT_ON_SCREEN);
            PanelText.onDark(g, font, Component.literal("x"), DEL_X + 2, y + 1, ZenkaiTechPalette.DENIED_ON_SCREEN);
        }
    }

    /** El popup entero, en coordenadas absolutas y por delante de ítems y widgets. */
    private void drawPopup(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        List<EntityType<?>> found = matches();
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        int x = leftPos + POP_X, y = topPos + POP_Y;
        g.pose().pushPose();
        g.pose().translate(0f, 0f, 350f);
        g.fill(x - 1, y - 1, x + POP_W + 1, y + POP_H + 1, ZenkaiTechPalette.TOOLTIP_EDGE);
        g.fill(x, y, x + POP_W, y + POP_H, 0xFF12161E);
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.allow.add_title"),
                POP_W - CLOSE_W - 14), x + 5, y + 5, ZenkaiTechPalette.TITLE);
        PanelText.onDark(g, font, Component.literal("x"), x + POP_W - CLOSE_W, y + 5,
                overClose(lmx, lmy) ? ZenkaiTechPalette.DENIED_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        g.fill(x + 4, y + 16, x + POP_W - 4, y + 30, 0xFF1A202C);
        search.render(g, mouseX, mouseY, partialTick);
        int over = rowAt(lmx, lmy, POP_X + 3, POP_W - 8 - ScrollBar.W, POP_ROW_Y, POP_ROWS);
        for (int i = 0; i < POP_ROWS && i + popupBar.value() < found.size(); i++) {
            int ry = topPos + POP_ROW_Y + i * ROW_H;
            if (i == over) g.fill(x + 3, ry, x + POP_W - 5 - ScrollBar.W, ry + ROW_H, 0x30FFFFFF);
            PanelText.onDark(g, font, PanelText.fit(font, found.get(i + popupBar.value()).getDescription(),
                    POP_W - 16 - ScrollBar.W), x + 5, ry + 2, ZenkaiTechPalette.TEXT_ON_SCREEN);
        }
        if (found.isEmpty()) {
            PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.barrier_generator.allow.none"),
                    POP_W - 10), x + 5, topPos + POP_ROW_Y + 2, ZenkaiTechPalette.DIM_ON_SCREEN);
        }
        popupBar.render(g, mouseX, mouseY);
        g.pose().popPose();
        // El nombre recortado se lee entero al pasar el ratón, con el id para distinguir mods.
        if (over >= 0 && over + popupBar.value() < found.size()) {
            EntityType<?> t = found.get(over + popupBar.value());
            drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(t.getDescription()), TipLine.of(Component.literal(
                    BuiltInRegistries.ENTITY_TYPE.getKey(t).toString()).withStyle(ChatFormatting.DARK_GRAY))));
        }
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        if (settingsPage()) listBar.render(g, mouseX, mouseY);
        if (protectPopup) {
            drawProtectPopup(g, mouseX, mouseY);
            return;
        }
        if (search != null) {
            drawPopup(g, mouseX, mouseY, 0f);
            return;
        }
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        if (settingsPage()) {
            settingsTooltip(g, mouseX, mouseY, lmx, lmy);
            return;
        }
        if (inside(lmx, lmy, SMALLER_X, STEP_Y, BIGGER_X + STEP_W - SMALLER_X, STEP_H)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.radius_step").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.radius_step.desc").withStyle(ChatFormatting.GRAY))));
            return;
        }
        if (inside(lmx, lmy, BAR_X - 1, BAR_Y - 1, BAR_W + 2, barH() + 2)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.fe").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.energy()) + " / "
                            + ZenkaiNumbers.exact((long) menu.energyCapacity()) + " FE"))));
            return;
        }
        emptySlotTooltip(g, mouseX, mouseY);
    }

    private void settingsTooltip(GuiGraphics g, int mouseX, int mouseY, int lmx, int lmy) {
        if (inside(lmx, lmy, SET_X, SET_Y, SET_W, SET_H)) {
            String id = modeId(menu.mode());
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.mode." + id).withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.mode." + id + ".desc").withStyle(ChatFormatting.GRAY)),
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.mode.click").withStyle(ChatFormatting.DARK_GRAY))));
            return;
        }
        if (inside(lmx, lmy, SET_X + SET_W + SET_GAP, SET_Y, SET_W, SET_H)) {
            String key = "screen.zenkai.barrier_generator.outsiders." + (closed() ? "blocked" : "free");
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable(key).withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable(key + ".desc").withStyle(ChatFormatting.GRAY))));
            return;
        }
        List<ResourceLocation> list = allowed();
        int row = rowAt(lmx, lmy, TEXT_X, DEL_X + DEL_W - TEXT_X, ROW_Y, ROWS);
        if (row >= 0 && row + listBar.value() < list.size()) {
            ResourceLocation id = list.get(row + listBar.value());
            drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(nameOf(id)), TipLine.of(Component.translatable(lmx >= DEL_X
                    ? "screen.zenkai.barrier_generator.allow.remove" : "screen.zenkai.barrier_generator.allow.stays")
                    .withStyle(ChatFormatting.GRAY))));
        }
    }
}
