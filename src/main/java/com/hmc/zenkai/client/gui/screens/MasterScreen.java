package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.PhysicalIcons;
import com.hmc.zenkai.client.TechniqueIcons;
import com.hmc.zenkai.client.gui.PanelSizing;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.screens.skilltree.FormIcons;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.client.overlay.ZenkaiNotice;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.dialogue.DialogueSpeaker;
import com.hmc.zenkai.feature.forms.PotentialUnlock;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.DivineForms;
import com.hmc.zenkai.feature.skills.EndgamePaths;
import com.hmc.zenkai.feature.skills.FormDrivenSkills;
import com.hmc.zenkai.feature.skills.SkillBuyPacket;
import com.hmc.zenkai.feature.skills.SkillDef;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skills.SkillToggles;
import com.hmc.zenkai.feature.technique.InnateTechniques;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.feature.technique.PhysicalTechniquePacket;
import com.hmc.zenkai.feature.technique.TechniqueDef;
import com.hmc.zenkai.feature.technique.TechniquePacket;
import com.hmc.zenkai.feature.master.ItemChoiceService;
import com.hmc.zenkai.feature.master.MasterServiceRules;
import com.hmc.zenkai.network.MasterChoicePacket;
import com.hmc.zenkai.network.MasterChoicePayload;
import com.hmc.zenkai.network.MasterServicePacket;
import com.hmc.zenkai.network.OpenMasterPayload;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Lo que ofrece un maestro. Pantalla PROPIA, no una pestaña de ZenkaiMenuScreen: es apaisada (el maestro ocupa el tercio
 * izquierdo) y no comparte navegación con el menú del jugador.
 *
 * Una sola vista con tres pestañas —Habilidades, Técnicas, Servicios—; la que un maestro no tiene NO sale. Las tres listas
 * comparten la fila ({@link Row}): icono, nombre, lo que cuesta y, abajo, un panel fijo con qué hace y qué te falta.
 * Color de la fila:
 *   - verde: la puedes tomar ahora mismo
 *   - rojo (el coste) y nombre apagado: te falta algo; el panel dice qué
 *   - gris con «Aprendido»: ya es tuya (el maestro solo da el nivel 1)
 * {@link Row#lock} repite las comprobaciones del servidor (SkillBuyPacket.purchase, TechniquePacket) para que nada parezca
 * comprable y luego se rechace; la autoridad sigue siendo del servidor. Los servicios llegan resueltos en OpenMasterPayload
 * y se refrescan con {@link #updateServices}, que trae también lo que contesta el maestro.
 *
 * Fondo: master_screen.png (tools/gen_master_screen.py), uno para el conjunto de maestros: los distingue su retrato 3D.
 * ACOPLAMIENTO: IDEAL_W/IDEAL_H/PORTRAIT_W/PADDING están duplicados en ese script; si cambian, regenerar la textura.
 */
public class MasterScreen extends Screen {

    private enum Tab {
        SKILLS("screen.zenkai.tab.skills"),
        TECHNIQUES("screen.zenkai.master.hub.techniques"),
        SERVICES("screen.zenkai.master.hub.services");

        final Component label;
        Tab(String key) { this.label = Component.translatable(key); }
    }

    private static final int IDEAL_W = 360, IDEAL_H = 210;
    /** Hueco para que el diálogo no toque los bordes de la ventana. */
    private static final int MARGIN = 8;
    private static final int PORTRAIT_W = 116, PADDING = 10;

    private static final int TABS_TOP = 34, TAB_H = 15, TAB_GAP = 4;
    private static final int ROW_H = 20, ICON = 16, ICON_GAP = 5;
    /** Panel de detalle: tres renglones de descripción y uno para lo que falta. */
    private static final int DETAIL_H = 48, DETAIL_PAD = 5, LINE = 10, DESC_LINES = 3;
    private static final int GAP = 5;
    private static final int SCROLLBAR_GAP = 6;
    private static final int TOOLTIP_W = 200;
    /** Cuánto se queda la respuesta del maestro en el panel, en ticks. */
    private static final int REPLY_TICKS = 120;

    private static final ResourceLocation BG_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/master_screen.png");

    private final String masterId;
    private final int entityId;

    private int bgW, bgH, left, top;
    private final List<Tab> tabs = new ArrayList<>();
    private @Nullable Tab tab;
    private final List<Row> rows = new ArrayList<>();
    private List<OpenMasterPayload.ServiceEntry> services;
    private final ScrollBar scrollBar = new ScrollBar(ScrollBar.Skin.DARK);
    /** Fila que enseña el panel: la última sobre la que pasó el ratón, para poder leer sin mantenerlo encima. */
    private int focused;
    private Component reply = Component.empty();
    private int replyTicks;
    /** Barra del panel de detalle: los textos largos (respuestas sobre todo) se leen enteros. */
    private final ScrollBar detailBar = new ScrollBar(ScrollBar.Skin.DARK);
    private String detailShown = "";
    private boolean overDetail;
    /** La fila del panel solo cambia si el ratón se para en otra: cruzarlas camino del panel no le cambia el texto. */
    private int hoverRow = -1;
    private long hoverSince;
    private static final long FOCUS_DELAY_MS = 180;

    public MasterScreen(String masterId, int entityId, List<OpenMasterPayload.ServiceEntry> services) {
        super(Component.translatable("master.zenkai." + masterId));
        this.masterId = masterId;
        this.entityId = entityId;
        this.services = List.copyOf(services);
    }

    /** Servicios al día tras usar uno, sin mover la pestaña ni el scroll, y lo que contestó el maestro. */
    /** Solo para las capturas de desarrollo: el submenú de las oleadas, como lo abre su fila. */
    public void openWavesForShots() {
        for (OpenMasterPayload.ServiceEntry entry : services) {
            if (MasterServiceRules.VIEW_WAVES.equals(entry.view()) && minecraft != null) {
                minecraft.setScreen(new WavesChoiceScreen(this, masterId, entityId, entry));
            }
        }
    }

    public void updateServices(List<OpenMasterPayload.ServiceEntry> services, Component reply) {
        this.services = List.copyOf(services);
        if (!reply.getString().isEmpty()) {
            this.reply = reply;
            this.replyTicks = REPLY_TICKS + reply.getString().length();   // lo largo dura más
        }
        if (tab == Tab.SERVICES) fillRows();
    }

    /** La lista de lo que vale para un servicio acaba de llegar: abre su submenú. */
    public void openChoice(MasterChoicePayload p) {
        var entry = services.stream().filter(s -> s.id().equals(p.serviceId())).findFirst().orElse(null);
        if (minecraft == null || entry == null || p.entityId() != entityId) return;
        minecraft.setScreen(ItemChoiceService.VIEW_FOOD.equals(entry.view())
                ? new FoodChoiceScreen(this, entry.label(), masterId, entityId, entry.id(), p.choices(), p.tasted(),
                        entry.enabled(), entry.tooltip())
                : new ItemChoiceScreen(this, entry.label(), masterId, entityId, entry.id(), p.choices()));
    }

    // ── Filas ────────────────────────────────────────────────────────────────

    /** Una fila de cualquiera de las tres listas. */
    private abstract static class Row {
        abstract Component name();
        abstract Component description();
        /** Secciones del tooltip (técnicas): a quién, qué ganas, uso y límites. */
        List<Component> details() { return List.of(); }
        /** Ya es tuya: ni cuesta ni se pulsa. */
        boolean owned(LocalPlayer p) { return false; }
        /** Qué te falta para tomarla, o null si puedes. */
        abstract @Nullable Component lock(LocalPlayer p);
        /** Texto de la derecha (coste); vacío si no cuesta nada. */
        Component cost(LocalPlayer p) { return Component.empty(); }
        boolean hasIcon() { return true; }
        /** Rótulo de categoría: ni se apunta ni se pulsa. */
        boolean header() { return false; }
        void icon(GuiGraphics g, int x, int y) {}
        abstract void take();
    }

    /** Lo que falta de TP o de MEN libre, o null. */
    private static @Nullable Component fundsLock(PlayerStatsAttachment st, int tp, int mind) {
        if (st.mindFree() < mind) {
            return Component.translatable("screen.zenkai.notice.need_mind", ZenkaiNumbers.screen(mind - st.mindFree()));
        }
        if (st.getTP() < tp) {
            return Component.translatable("screen.zenkai.notice.need_tp", ZenkaiNumbers.screen(tp - st.getTP()));
        }
        return null;
    }

    private static Component costText(int tp, int mind) {
        return Component.translatable("screen.zenkai.master.cost", ZenkaiNumbers.screen(tp), ZenkaiNumbers.screen(mind));
    }

    private final class SkillRow extends Row {
        private final SkillDef def;
        SkillRow(SkillDef def) { this.def = def; }

        @Override Component name() { return Component.translatable(def.nameKey()); }
        @Override Component description() { return Component.translatable(def.descKey()); }
        @Override boolean owned(LocalPlayer p) { return PlayerStatsAttachment.get(p).skills().level(def.id()) > 0; }
        @Override Component cost(LocalPlayer p) {
            return costText(FormDrivenSkills.tpCostForLevel(def, p, 1), def.mindReqFor(1));
        }

        @Override
        @Nullable Component lock(LocalPlayer p) {
            PlayerStatsAttachment st = PlayerStatsAttachment.get(p);
            var toggle = SkillToggles.get(def.id());
            if (toggle != null) {
                for (String req : toggle.requires()) {
                    if (st.skills().level(req) > 0) continue;
                    SkillDef need = SkillDef.get(req);
                    return Component.translatable("screen.zenkai.master.need_skill",
                            need == null ? Component.literal(req) : Component.translatable(need.nameKey()));
                }
            }
            if ((SkillEffects.ULTRA_INSTINCT.equals(def.id()) || SkillEffects.ULTRA_EGO.equals(def.id()))
                    && !EndgamePaths.hasGodKi(p)) {
                return Component.translatable("messages.zenkai.needs_god_ki");
            }
            if (SkillEffects.POTENTIAL_UNLOCK.equals(def.id()) && !PotentialUnlock.canPurchase(p)) {
                return Component.translatable("messages.zenkai.alignment_too_low",
                        ZenkaiNumbers.screen(ServerConfig.potentialUnlockAlignmentReq()));
            }
            return fundsLock(st, FormDrivenSkills.tpCostForLevel(def, p, 1), def.mindReqFor(1));
        }

        @Override void icon(GuiGraphics g, int x, int y) { FormIcons.drawSkill(g, def.id(), x, y, ICON); }
        @Override void take() { PacketDistributor.sendToServer(new SkillBuyPacket(def.id(), masterId)); }
    }

    private final class KiRow extends Row {
        private final KiTechniqueType type;
        KiRow(KiTechniqueType type) { this.type = type; }

        @Override Component name() { return Component.translatable(type.nameKey()); }
        @Override Component description() { return Component.translatable(type.descKey()); }
        @Override List<Component> details() { return com.hmc.zenkai.client.gui.TechniqueTips.sections(type.nameKey()); }
        @Override boolean owned(LocalPlayer p) { return PlayerStatsAttachment.get(p).techniques().isUnlocked(type); }
        @Override Component cost(LocalPlayer p) { return costText(type.tpCost(), type.mindReq()); }

        @Override
        @Nullable Component lock(LocalPlayer p) {
            PlayerStatsAttachment st = PlayerStatsAttachment.get(p);
            if (!MindBudget.canUnlock(st, type)) return Component.translatable("screen.zenkai.notice.no_mind");
            return st.getTP() < type.tpCost() ? fundsLock(st, type.tpCost(), Integer.MIN_VALUE) : null;
        }

        @Override void icon(GuiGraphics g, int x, int y) { TechniqueIcons.draw(g, x, y, ICON, type, type.defaultRgb()); }
        @Override void take() { PacketDistributor.sendToServer(TechniquePacket.unlock(type, masterId)); }
    }

    private final class PhysicalRow extends Row {
        private final PhysicalTechnique type;
        PhysicalRow(PhysicalTechnique type) { this.type = type; }

        @Override Component name() { return Component.translatable(type.nameKey()); }
        @Override List<Component> details() { return com.hmc.zenkai.client.gui.TechniqueTips.body(type.nameKey(), type.descKey()); }
        /** En el panel, su ficha técnica; qué hace va en el tooltip, con el formato de TechniquesScreen. */
        @Override Component description() {
            return Component.translatable("screen.zenkai.physical.stats", ZenkaiNumbers.fmt2(type.dmgMult()),
                    ZenkaiNumbers.fmt2(type.staminaPct() * 100.0), ZenkaiNumbers.fmt2(type.cooldownTicks() / 20.0),
                    ZenkaiNumbers.fmt2(type.range()));
        }
        @Override boolean owned(LocalPlayer p) { return PlayerStatsAttachment.get(p).techniques().isUnlocked(type); }
        @Override Component cost(LocalPlayer p) { return costText(type.tpCost(), type.mindReq()); }

        @Override
        @Nullable Component lock(LocalPlayer p) {
            PlayerStatsAttachment st = PlayerStatsAttachment.get(p);
            if (!MindBudget.canUnlock(st, type)) return Component.translatable("screen.zenkai.notice.no_mind");
            return st.getTP() < type.tpCost() ? fundsLock(st, type.tpCost(), Integer.MIN_VALUE) : null;
        }

        @Override void icon(GuiGraphics g, int x, int y) { PhysicalIcons.draw(g, x, y, ICON, type); }
        @Override void take() { PacketDistributor.sendToServer(PhysicalTechniquePacket.unlock(type, masterId)); }
    }

    private static final class HeaderRow extends Row {
        private final Component title;
        HeaderRow(Component title) { this.title = title; }

        @Override Component name() { return title; }
        @Override Component description() { return Component.empty(); }
        @Override @Nullable Component lock(LocalPlayer p) { return null; }
        @Override boolean header() { return true; }
        @Override boolean hasIcon() { return false; }
        @Override void take() {}
    }

    private final class ServiceRow extends Row {
        private final OpenMasterPayload.ServiceEntry entry;
        ServiceRow(OpenMasterPayload.ServiceEntry entry) { this.entry = entry; }

        @Override Component name() { return entry.label(); }
        @Override Component description() {
            return minecraft != null && minecraft.player != null && owned(minecraft.player)
                    ? Component.translatable("master.zenkai.pose.owned") : entry.desc();
        }
        /** Una postura aprendida queda en gris, como lo que ya es tuyo. */
        @Override boolean owned(LocalPlayer p) {
            return entry.id().startsWith("pose_")
                    && PlayerStatsAttachment.get(p).getPoses().contains(entry.id().substring("pose_".length()));
        }
        @Override @Nullable Component lock(LocalPlayer p) {
            // La carta se consulta siempre; lo que no se pueda ofrecer hoy lo dice ella.
            return entry.enabled() || ItemChoiceService.VIEW_FOOD.equals(entry.view()) ? null : entry.tooltip();
        }
        @Override boolean hasIcon() { return false; }
        @Override void take() {
            switch (entry.view()) {
                case MasterServiceRules.VIEW_CONFIRM -> {
                    if (minecraft != null) minecraft.setScreen(new ServiceConfirmScreen(MasterScreen.this, masterId, entityId, entry));
                }
                case MasterServiceRules.VIEW_WAVES -> {
                    if (minecraft != null) minecraft.setScreen(new WavesChoiceScreen(MasterScreen.this, masterId, entityId, entry));
                }
                case ItemChoiceService.VIEW_ITEMS, ItemChoiceService.VIEW_FOOD -> PacketDistributor.sendToServer(
                        new MasterChoicePacket(masterId, entityId, entry.id(), MasterChoicePacket.OPEN, ""));
                default -> PacketDistributor.sendToServer(new MasterServicePacket(masterId, entityId, entry.id()));
            }
        }
    }

    private List<Row> rowsOf(Tab t) {
        List<Row> out = new ArrayList<>();
        switch (t) {
            // god_ki no se vende: el maestro concede audiencia y prueba desde Servicios (GodKi.services).
            case SKILLS -> {
                for (SkillDef d : SkillDef.taughtBy(masterId)) {
                    if (!DivineForms.SKILL.equals(d.id()) && d.purchasable()) out.add(new SkillRow(d));
                }
            }
            case TECHNIQUES -> {
                for (KiTechniqueType k : KiTechniqueType.values()) {
                    if (k.enabled() && TechniqueDef.taughtBy(k.master(), masterId)) out.add(new KiRow(k));
                }
                for (PhysicalTechnique ph : PhysicalTechnique.values()) {
                    if (ph.enabled() && TechniqueDef.taughtBy(ph.master(), masterId) && minecraft != null && minecraft.player != null
                            && InnateTechniques.availableTo(ph, PlayerStatsAttachment.get(minecraft.player).getRace())) {
                        out.add(new PhysicalRow(ph));
                    }
                }
            }
            case SERVICES -> {
                for (MasterServiceRules.Category category : MasterServiceRules.Category.values()) {
                    List<OpenMasterPayload.ServiceEntry> group = services.stream()
                            .filter(s -> MasterServiceRules.category(masterId, s.id()) == category).toList();
                    if (group.isEmpty()) continue;
                    out.add(new HeaderRow(Component.translatable(
                            "screen.zenkai.master.category." + category.name().toLowerCase(java.util.Locale.ROOT))));
                    group.forEach(s -> out.add(new ServiceRow(s)));
                }
            }
        }
        return out;
    }

    private void fillRows() {
        rows.clear();
        if (tab != null) rows.addAll(rowsOf(tab));
        focused = Math.max(0, Math.min(focused, rows.size() - 1));
        if (focused + 1 < rows.size() && rows.get(focused).header()) focused++;
        syncScrollBar();
    }

    @Override
    protected void init() {
        var w = PanelSizing.fitAxis(IDEAL_W, this.width, MARGIN, MARGIN);
        var h = PanelSizing.fitAxis(IDEAL_H, this.height, MARGIN, MARGIN);
        bgW = w.size();
        bgH = h.size();
        left = w.pos();
        top = h.pos();

        tabs.clear();
        for (Tab t : Tab.values()) if (!rowsOf(t).isEmpty()) tabs.add(t);
        if (tab == null || !tabs.contains(tab)) tab = tabs.isEmpty() ? null : tabs.get(0);
        fillRows();
    }

    /** Solo capturas (ScreenShots) y atajos: abre en la pestaña de ese índice, si existe. */
    public void selectTab(int index) {
        if (index < 0 || index >= tabs.size()) return;
        tab = tabs.get(index);
        focused = 0;
        scrollBar.setValue(0);
        fillRows();
    }

    @Override
    public void tick() {
        if (replyTicks > 0 && !overDetail) replyTicks--;   // mientras se lee no se va
    }

    // ── Geometría ────────────────────────────────────────────────────────────

    // Sin private lo que comparte StructurePickerScreen, que se dibuja sobre este mismo marco.
    int top()        { return top; }
    int contentTop() { return top + PADDING; }
    int bottom()     { return top + bgH - PADDING; }
    int listLeft()  { return left + PORTRAIT_W + PADDING; }
    int areaRight() { return left + bgW - PADDING; }
    /** Fin del texto de una fila: deja sitio fijo a la barra, se dibuje o no. */
    int listRight() { return areaRight() - ScrollBar.W - SCROLLBAR_GAP; }
    private int rowsTop()   { return top + TABS_TOP + TAB_H + GAP; }
    private int detailTop() { return top + bgH - PADDING - DETAIL_H; }
    private int visibleRows() { return Math.max(1, (detailTop() - GAP - rowsTop()) / ROW_H); }
    private int tabW()      { return tabs.isEmpty() ? 0 : (areaRight() - listLeft() - TAB_GAP * (tabs.size() - 1)) / tabs.size(); }
    private int tabX(int i) { return listLeft() + i * (tabW() + TAB_GAP); }

    private int tabAt(double mx, double my) {
        if (my < top + TABS_TOP || my >= top + TABS_TOP + TAB_H) return -1;
        for (int i = 0; i < tabs.size(); i++) if (mx >= tabX(i) && mx < tabX(i) + tabW()) return i;
        return -1;
    }

    private int rowAt(double mx, double my) {
        if (mx < listLeft() - 2 || mx >= listRight() + 2 || my < rowsTop()) return -1;
        int rel = (int) ((my - rowsTop()) / ROW_H), i = rel + scrollBar.value();
        return rel < visibleRows() && i < rows.size() ? i : -1;
    }

    private void syncScrollBar() {
        scrollBar.setBounds(areaRight() - ScrollBar.W, rowsTop(), visibleRows() * ROW_H);
        scrollBar.setRange(rows.size(), visibleRows());
    }

    // ── Render ───────────────────────────────────────────────────────────────
    // Orden del mod: super.render() primero (dispara renderBackground) y el contenido después; llamar a mano a
    // renderBackground pintaba el velo dos veces y emborronaba el panel.

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        // Destino distinto del origen a propósito: con ventana pequeña se escala la textura entera en vez de recortarla.
        g.blit(BG_TEX, left, top, bgW, bgH, 0, 0, IDEAL_W, IDEAL_H, IDEAL_W, IDEAL_H);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderMaster(g, mouseX, mouseY);
        if (minecraft == null || minecraft.player == null) return;
        LocalPlayer player = minecraft.player;
        renderHeader(g, PlayerStatsAttachment.get(player));

        if (tab == null) {
            PanelText.onDark(g, font, Component.translatable("screen.zenkai.master.nothing"), listLeft(), rowsTop(),
                    ZenkaiPalette.TEXT_OFF);
            return;
        }
        renderTabs(g, mouseX, mouseY);
        syncScrollBar();
        int hovered = rowAt(mouseX, mouseY);
        if (hovered != hoverRow) {
            hoverRow = hovered;
            hoverSince = System.currentTimeMillis();
        }
        if (hovered >= 0 && !rows.get(hovered).header() && System.currentTimeMillis() - hoverSince >= FOCUS_DELAY_MS) focused = hovered;
        for (int k = 0; k < visibleRows() && k + scrollBar.value() < rows.size(); k++) {
            int i = k + scrollBar.value();
            renderRow(g, player, rows.get(i), rowsTop() + k * ROW_H, i == focused, i == hovered);
        }
        scrollBar.render(g, mouseX, mouseY);
        renderDetail(g, player, mouseX, mouseY);
    }

    private void renderHeader(GuiGraphics g, PlayerStatsAttachment st) {
        PanelText.onDark(g, font, ScreenTitle.styled(this.title), listLeft(), top + PADDING, ZenkaiPalette.GOLD);
        // TP y MEN con sus colores de rol, igual que en la pestaña de habilidades.
        Component tp = Component.translatable("screen.zenkai.skills.tp", ZenkaiNumbers.screen(st.getTP()));
        PanelText.onDark(g, font, tp, listLeft(), top + PADDING + 11, ZenkaiPalette.TP_ON_DARK);
        int free = st.mindFree();
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.skills.mind", ZenkaiNumbers.screen(free),
                        ZenkaiNumbers.screen(st.getAttribute(ZenkaiAttributes.MIND))),
                listLeft() + font.width(tp) + 10, top + PADDING + 11, free < 0 ? ZenkaiPalette.ERROR : ZenkaiPalette.MIND_ON_DARK);
    }

    static void frame(GuiGraphics g, int x, int y, int w, int h, int fill, int border) {
        g.fill(x, y, x + w, y + h, border);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
    }

    private void renderTabs(GuiGraphics g, int mouseX, int mouseY) {
        int over = tabAt(mouseX, mouseY);
        for (int i = 0; i < tabs.size(); i++) {
            boolean on = tabs.get(i) == tab;
            int x = tabX(i), y = top + TABS_TOP;
            frame(g, x, y, tabW(), TAB_H, on ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                    on ? ZenkaiPalette.MASTER_BORDER_OUT : ZenkaiPalette.MASTER_BORDER_IN);
            if (!on && over == i) g.fill(x + 1, y + 1, x + tabW() - 1, y + TAB_H - 1, ZenkaiPalette.HOVER_VEIL);
            PanelText.centeredOnDark(g, font, PanelText.fit(font, tabs.get(i).label, tabW() - 6), x + tabW() / 2, y + 4,
                    on ? ZenkaiPalette.TEXT : ZenkaiPalette.TEXT_OFF);
        }
    }

    private void renderRow(GuiGraphics g, LocalPlayer p, Row row, int y, boolean focus, boolean hover) {
        if (row.header()) {
            PanelText.onDark(g, font, row.name(), listLeft(), y + ROW_H - 12, ZenkaiPalette.GOLD);
            g.fill(listLeft() - 2, y + ROW_H - 2, listRight() + 2, y + ROW_H - 1, ZenkaiPalette.MASTER_BORDER_MID);
            return;
        }
        boolean owned = row.owned(p);
        boolean can = !owned && row.lock(p) == null;
        int x0 = listLeft() - 2, x1 = listRight() + 2;
        if (focus) g.fill(x0, y, x1, y + ROW_H - 1, ZenkaiPalette.HOVER_VEIL);
        g.fill(x0, y + ROW_H - 1, x1, y + ROW_H, ZenkaiPalette.SEPARATOR_DARK);

        int x = listLeft(), textY = y + (ROW_H - 9) / 2;
        if (row.hasIcon()) {
            if (owned) g.setColor(0.55f, 0.55f, 0.55f, 1f);
            row.icon(g, x, y + (ROW_H - 1 - ICON) / 2);
            g.setColor(1f, 1f, 1f, 1f);
            x += ICON + ICON_GAP;
        } else {
            x += DETAIL_PAD - 2;   // sin icono: alineado con el texto del panel de detalle
        }
        Component right = owned ? Component.translatable("screen.zenkai.master.learned") : row.cost(p);
        int rightW = font.width(right);
        PanelText.rightOnDark(g, font, right, listRight(), textY,
                owned ? ZenkaiPalette.TEXT_OFF : can ? ZenkaiPalette.TP_ON_DARK : ZenkaiPalette.DENIED);
        PanelText.onDark(g, font, PanelText.fit(font, row.name(), listRight() - x - (rightW > 0 ? rightW + 6 : 0)), x, textY,
                !can ? ZenkaiPalette.TEXT_OFF : hover ? ZenkaiPalette.TEXT_HOVER : ZenkaiPalette.OK);
    }

    /** Panel fijo: qué hace la fila y, en rojo, qué falta. Tras usar un servicio, lo que contesta el maestro. */
    private void renderDetail(GuiGraphics g, LocalPlayer p, int mouseX, int mouseY) {
        int x = listLeft() - 2, y = detailTop(), w = areaRight() - x;
        frame(g, x, y, w, DETAIL_H, ZenkaiPalette.MASTER_DIALOG_PANEL, ZenkaiPalette.MASTER_BORDER_IN);
        if (rows.isEmpty()) return;
        Row row = rows.get(focused);
        int tx = x + DETAIL_PAD, tw = w - 2 * DETAIL_PAD, ty = y + DETAIL_PAD;

        overDetail = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + DETAIL_H;
        boolean replying = replyTicks > 0;
        Component why = replying || row.owned(p) ? null : row.lock(p);
        int room = why == null ? DESC_LINES + 1 : DESC_LINES;
        Component text = replying ? reply : row.description();
        List<FormattedCharSequence> lines = font.split(text, tw);
        boolean scrolls = lines.size() > room;
        if (scrolls) lines = font.split(text, tw - ScrollBar.W - SCROLLBAR_GAP);
        detailBar.setBounds(x + w - ScrollBar.W - 2, y + 2, DETAIL_H - 4);
        detailBar.setRange(lines.size(), room);
        if (!text.getString().equals(detailShown)) {
            detailShown = text.getString();
            detailBar.setValue(0);   // texto nuevo: desde arriba
        }
        for (int i = detailBar.value(); i < Math.min(lines.size(), detailBar.value() + room); i++) {
            g.drawString(font, lines.get(i), tx, ty, ZenkaiPalette.TEXT, true);
            ty += LINE;
        }
        if (scrolls) detailBar.render(g, mouseX, mouseY);
        if (why != null) {
            PanelText.onDark(g, font, PanelText.fit(font, why, tw), tx, y + DETAIL_H - DETAIL_PAD - 8, ZenkaiPalette.DENIED);
        }
        // Los datos de más (y el motivo recortado) se leen al pasar el ratón; la descripción larga va con la barra.
        if (!replying && overDetail && (!row.details().isEmpty() || why != null && PanelText.overflows(font, why, tw))) {
            List<FormattedCharSequence> tip = new ArrayList<>();
            for (Component d : row.details()) tip.addAll(font.split(d, TOOLTIP_W));
            if (why != null) tip.addAll(font.split(why.copy().withStyle(net.minecraft.ChatFormatting.RED), TOOLTIP_W));
            g.renderTooltip(font, tip, mouseX, mouseY);
        }
    }

    /**
     * El maestro real, siguiendo al ratón. Si la entidad ya no está cargada (te alejaste, el chunk se descargó) el panel se
     * queda vacío en vez de petar: el servidor rechazará la compra por distancia en cualquier caso.
     */
    void renderMaster(GuiGraphics g, int mouseX, int mouseY) {
        if (minecraft == null || minecraft.level == null) return;
        Entity e = minecraft.level.getEntity(entityId);
        if (!(e instanceof LivingEntity le)) return;

        int cyTop = top + PADDING, cyBot = top + bgH - PADDING;
        // Un modelo más alto que su caja (DialogueSpeaker.portraitHeight) se reduce y se baja para que quepa entero.
        float extra = 0f;
        int scale = 50;
        if (le instanceof DialogueSpeaker sp && sp.portraitHeight() > le.getBbHeight()) {
            extra = sp.portraitHeight() - le.getBbHeight();
            scale = Math.min(scale, (int) ((cyBot - cyTop - 24) / sp.portraitHeight()));
        }
        InventoryScreen.renderEntityInInventoryFollowsMouse(g, left + PADDING / 2, cyTop, left + PORTRAIT_W, cyBot, scale,
                0.0625F + extra / 2f, mouseX, mouseY, le);
        PanelText.centeredOnDark(g, font, le.getDisplayName(), left + PORTRAIT_W / 2, cyBot - 10, ZenkaiPalette.TEXT);
    }

    // ── Entrada ──────────────────────────────────────────────────────────────

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        syncScrollBar();
        if (scrollBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (detailBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0 && minecraft != null && minecraft.player != null) {
            int t = tabAt(mouseX, mouseY);
            if (t >= 0) {
                if (tabs.get(t) != tab) selectTab(t);
                return true;
            }
            int i = rowAt(mouseX, mouseY);
            if (i >= 0) {
                Row row = rows.get(i);
                if (row.header() || row.owned(minecraft.player)) return true;
                Component why = row.lock(minecraft.player);
                if (why != null) ZenkaiNotice.show(why);
                else row.take();
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        return scrollBar.mouseDragged(mouseX, mouseY, button) || detailBar.mouseDragged(mouseX, mouseY, button) || super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return scrollBar.mouseReleased(button) | detailBar.mouseReleased(button) || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        syncScrollBar();
        if (overDetail && detailBar.mouseScrolled(scrollY, 1)) return true;
        return scrollBar.mouseScrolled(scrollY, 1) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
