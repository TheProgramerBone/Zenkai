package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.ConfirmIconButton;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.KiChamberMenu;
import com.hmc.zenkai.client.gui.menu.KiMachineMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Pantalla de la cámara de contención de ki. De izquierda a derecha:
 *   barra de FE (el búfer del conversor) y, pegado, el TANQUE DE KI con su fluido;
 *   tres botones: puerta (abrir, cerrar o liberar a quien esté dentro), el ajuste Forzar y el
 *   conversor a FE (la carga arranca sola al entrar alguien: no hay botón de cargar), y debajo las seis
 *   ranuras (2x2): tolerancia y velocidad arriba; almacenamiento y batería abajo;
 *   panel de lectura: tipo de energía y ki de QUIEN MIRA la pantalla (ya no hace falta estar
 *   dentro para abrirla), producción, FE y estado.
 *
 * QUÉ SALE DE DÓNDE. Lo de la máquina (tanque, FE, si carga) llega por el ContainerData del
 * menú. Lo del JUGADOR (su ki, su forma) se lee de sus attachments, que ya se
 * sincronizan solos cada tick: no se duplica en el menú. El tipo de energía sale de
 * KiEnergyType.of, el mismo embudo que usa el servidor, así la pantalla no puede anunciar un
 * tipo y la máquina producir otro.
 *
 * Geometría == tools/gen_ki_chamber_screen.py (pozos de la barra y del tanque). Los botones son
 * TechButton y no están en la textura. Coordenadas LOCALES en renderLabels y ABSOLUTAS en
 * renderFloating, como en el resto de la familia (ver TechPanelScreen).
 */
public class KiChamberScreen extends TechPanelScreen<KiChamberMenu> {

    /** Máquina con dueño: el dueño ve el botón del candado en la cabecera (P6.2, TechPanelScreen). */
    @Override protected boolean lockable() { return true; }

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/ki_chamber.png");

    // ── Layout (coordenadas del PNG) ─────────────────────────────────────────

    /** == BAR_X/BAR_Y y TANK_X/TANK_Y de gen_ki_chamber_screen.py. */
    private static final int BAR_X = 18, BAR_Y = 32, BAR_W = 16, BAR_SHORT = KiMachineMenu.BAR_H_STRIP;   // 84: bajo la barra va la batería
    private static final int TANK_X = 42, TANK_Y = 32;

    private static final int BTN_X = 63, BTN_W = 52, BTN_H = 18;
    private static final int BTN_DOOR_Y = 34, BTN_FORCE_Y = 54, BTN_CONVERT_Y = 74;

    // Filas de 10 px (2026-12-10): con 11 px y huecos de 4 y 6, la segunda línea de estado («¡Sin tolerancia!», la
    // sobrecarga) caía FUERA del panel oscuro (su fondo está en y = 135) y el «—» de Convirtiendo rozaba la papelera.
    // Ahora: 7 filas de 38 a 101, estado en 113, aviso en 123 (acaba en 131).
    private static final int INFO_X = 126, INFO_Y = 38, INFO_LH = 10;
    private static final int INFO_RIGHT = 236;
    private static final int INFO_GAP = 3, STATUS_GAP = 2;

    /** Papelera 16x16 (btn_trash, gris a propósito) en la esquina inferior derecha del panel de lectura. */
    private static final int TRASH_SIZE = 16, TRASH_X = INFO_RIGHT - TRASH_SIZE, TRASH_Y = 114;
    /** Ancho de las dos líneas de estado: acaban antes de la papelera (lo cortado sale entero en el tooltip). */
    private static final int STATUS_W = TRASH_X - 3 - INFO_X;
    /** Líneas de estado recortadas en este fotograma: {y, texto}, para su tooltip. */
    private final java.util.List<java.util.Map.Entry<Integer, Component>> cutStatus = new java.util.ArrayList<>();
    private static final ResourceLocation TRASH =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_trash.png");
    private static final ResourceLocation TRASH_HL =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_trash_highlight.png");

    private static final int INV_LABEL_X = 47, INV_LABEL_Y = 157;

    /** Botón de vista en la cabecera: mismo sitio y tamaño que el de Drones de la consola de gravedad. */
    private static final int VIEW_X = 164, VIEW_Y = 4, VIEW_W = 80, VIEW_H = 13;

    /**
     * Vista Gráfica (P6.4, maqueta «B» aprobada): el panel de lectura cambia por dos gráficas apiladas, Ki producido en
     * mB/s y FE del conversor en FE/t (dos unidades: no comparten eje). Cada una con cabecera (etiqueta y valor del
     * último segundo), 1 px por muestra y pie con la ventana y el tope.
     */
    private static final int GRAPH_X = 131, GRAPH_W = com.hmc.zenkai.feature.telemetry.MachineHistory.SAMPLES, GRAPH_H = 24;
    private static final int KI_HEAD_Y = 32, KI_GRAPH_Y = 43, KI_FOOT_Y = 70;
    private static final int FE_HEAD_Y = 85, FE_GRAPH_Y = 96, FE_FOOT_Y = 123;
    private static final int KI_FLOOR = 100, FE_FLOOR = 10;

    /** Clave de lang de cada ranura de máquina, en el orden de KiContainmentChamberBlockEntity.SLOT_*. */
    private static final String[] SLOT_KEYS = {
            "screen.zenkai.ki_chamber.slot.tolerance",
            "screen.zenkai.ki_chamber.slot.speed",
            "screen.zenkai.ki_chamber.slot.storage",
            "screen.zenkai.ki_chamber.slot.battery",
            "screen.zenkai.ki_chamber.slot.bait",
            "screen.zenkai.ki_chamber.slot.bait",
            "screen.zenkai.ki_chamber.slot.bait",
            "screen.zenkai.ki_chamber.slot.bait",
    };

    private TechButton doorButton;
    private TechButton forceButton;
    private TechButton convertButton;
    private ConfirmIconButton dumpButton;
    private TechButton viewButton;
    /** Vista Gráfica; la recuerda la cámara (llega al abrir y el botón avisa al servidor), como la consola de gravedad. */
    private boolean graphView;

    public KiChamberScreen(KiChamberMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.graphView = menu.graphView();
    }

    /** Solo para las capturas automáticas: fuerza la vista en el próximo refresco. */
    @Nullable private static Boolean devView;

    public static void devSetGraphView(boolean v) { devView = v; }

    @Override
    protected ResourceLocation background() { return BG; }

    private static final ResourceLocation BAIT_GHOST =
            ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "textures/slot/empty_bait.png");

    /** Siluetas (estilo de los iconos de ranura de Curios) de cada ranura de la cámara, en el orden de SLOT_* (cuatro cebos al final). */
    private static final ResourceLocation[] UPGRADE_GHOSTS = {
            ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "textures/slot/empty_upgrade_tolerance.png"), ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "textures/slot/empty_upgrade_speed.png"),
            ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "textures/slot/empty_upgrade_storage.png"), ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "textures/slot/empty_upgrade_battery.png"),
            BAIT_GHOST, BAIT_GHOST, BAIT_GHOST, BAIT_GHOST };

    @Override
    protected @org.jetbrains.annotations.Nullable ResourceLocation slotGhost(net.minecraft.world.inventory.Slot slot) {
        return slot == menu.fluidSlot()
                ? ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "textures/slot/empty_fluid_container.png")
                : slotGhost(slot.getSlotIndex());
    }

    @Override
    protected @org.jetbrains.annotations.Nullable ResourceLocation slotGhost(int handlerIndex) {
        return handlerIndex >= 0 && handlerIndex < UPGRADE_GHOSTS.length ? UPGRADE_GHOSTS[handlerIndex] : null;
    }

    @Override
    protected List<Component> slotBoostLines(net.minecraft.world.inventory.Slot slot) {
        return com.hmc.zenkai.client.gui.UpgradeBoost.lines(slot.getSlotIndex(), slot.getItem(), true);
    }

    @Override
    protected void init() {
        super.init();
        doorButton = new TechButton(leftPos + BTN_X, topPos + BTN_DOOR_Y, BTN_W, BTN_H,
                Component.empty(), TechButton.Kind.PRIMARY, () -> press(KiChamberMenu.BTN_DOOR));
        forceButton = new TechButton(leftPos + BTN_X, topPos + BTN_FORCE_Y, BTN_W, BTN_H,
                Component.empty(),
                TechButton.Kind.SECONDARY, () -> press(KiChamberMenu.BTN_FORCE));
        convertButton = new TechButton(leftPos + BTN_X, topPos + BTN_CONVERT_Y, BTN_W, BTN_H,
                Component.empty(), TechButton.Kind.SECONDARY, () -> press(KiChamberMenu.BTN_CONVERT));
        addRenderableWidget(doorButton);
        addRenderableWidget(forceButton);
        addRenderableWidget(convertButton);
        // Dos clics (el primero arma, el segundo vacía): tirar 16 000 mB por un clic suelto duele.
        dumpButton = new ConfirmIconButton(leftPos + TRASH_X, topPos + TRASH_Y, TRASH_SIZE, TRASH, TRASH_HL,
                Component.translatable("screen.zenkai.ki_chamber.dump.tip"),
                Component.translatable("screen.zenkai.ki_chamber.dump.confirm"),
                () -> press(KiChamberMenu.BTN_DUMP));
        addRenderableWidget(dumpButton);
        viewButton = new TechButton(leftPos + VIEW_X, topPos + VIEW_Y, VIEW_W, VIEW_H,
                Component.empty(), TechButton.Kind.SECONDARY, () -> {
                    graphView = !graphView;
                    press(graphView ? KiChamberMenu.BTN_VIEW_GRAPH : KiChamberMenu.BTN_VIEW_READING);
                    refresh();
                });
        addRenderableWidget(viewButton);
        refresh();
    }

    private List<SideTab> tabs;

    @Override
    protected List<SideTab> sideTabs() {
        if (tabs == null) {
            tabs = List.of(new UpgradeSideTab(o -> menu.stripOpen = o, background(), KiChamberMenu.STRIP_SLOTS), new CupoSideTab(font, menu::cupoData, menu::cupoUsed, menu::cupoMax, menu::doorOpenData,
                    ZenkaiTechPalette.KI_BASE, () -> press(KiChamberMenu.BTN_DOOR)));
        }
        return tabs;
    }

    private void press(int id) {
        if (minecraft == null || minecraft.gameMode == null) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    // ── Estado del jugador (cliente) ─────────────────────────────────────────

    @Nullable
    private PlayerStatsAttachment stats() {
        return minecraft == null || minecraft.player == null ? null : PlayerStatsAttachment.get(minecraft.player);
    }

    @Nullable
    private KiEnergyType playerType() {
        return minecraft == null || minecraft.player == null ? null : KiEnergyType.of(minecraft.player);
    }

    private float kiFraction() {
        PlayerStatsAttachment att = stats();
        return att == null || att.getKiPool() <= 0 ? 0f : att.getKiCurrent() / (float) att.getKiPool();
    }

    /** Único sitio que decide qué dice cada botón. Se recalcula cada tick. */
    private void refresh() {
        if (devView != null) {
            graphView = devView;
            devView = null;
        }
        viewButton.setMessage(Component.translatable(graphView
                ? "screen.zenkai.ki_chamber.view_reading" : "screen.zenkai.ki_chamber.view_graph"));
        // La papelera vive en el panel de lectura: en la vista Gráfica no se ve ni se pulsa.
        dumpButton.visible = !graphView;
        dumpButton.active = menu.tankAmount() > 0;
        doorButton.setMessage(Component.translatable(menu.isOccupied() ? "screen.zenkai.ki_chamber.door_release"
                : menu.isOpen() ? "screen.zenkai.ki_chamber.door_close" : "screen.zenkai.ki_chamber.door_open"));
        forceButton.setMessage(Component.translatable(menu.isForceSet()
                ? "screen.zenkai.ki_chamber.force_on" : "screen.zenkai.ki_chamber.force_off"));
        convertButton.setMessage(Component.translatable(menu.isConverting()
                ? "screen.zenkai.ki_chamber.convert_on" : "screen.zenkai.ki_chamber.convert_off"));
    }

    // ── Dibujo ───────────────────────────────────────────────────────────────

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isCharging());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);

        drawVBar(g, BAR_X, BAR_Y, BAR_W, BAR_SHORT, menu.energyFraction(),
                menu.fePerTick() > 0 ? ZenkaiTechPalette.LED_GREEN_MID : ZenkaiTechPalette.BAR_FILL);

        KiEnergyType inTank = menu.tankType();
        drawKiTank(g, TANK_X, TANK_Y, BAR_W, BAR_SHORT, menu.tankFraction(),
                inTank == null ? null : sprite(inTank));

        KiEnergyType mine = playerType();
        if (graphView) { renderGraphs(g, inTank != null ? inTank : mine); return; }
        int y = INFO_Y;
        y = infoRow(g, y, "screen.zenkai.ki_chamber.energy_type",
                mine == null ? Component.literal("—") : Component.translatable(mine.langKey()),
                mine == null ? ZenkaiTechPalette.DENIED_ON_SCREEN : mine.argb());
        y = infoRow(g, y, "screen.zenkai.ki_chamber.ki",
                Component.literal(Math.round(kiFraction() * 100f) + " %"), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y = infoRow(g, y, "screen.zenkai.ki_chamber.cupo",
                Component.literal(ZenkaiNumbers.screen((long) menu.cupoUsed()) + " / " + ZenkaiNumbers.screen((long) menu.cupoMax())),
                menu.cupoUsed() >= menu.cupoMax() ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_GAP;
        boolean charging = menu.isCharging();
        y = infoRow(g, y, "screen.zenkai.ki_chamber.output",
                Component.literal(charging ? ZenkaiNumbers.screen((long) menu.mbPerSecond()) + " mB/s" : "—"),
                charging ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        y = infoRow(g, y, "screen.zenkai.ki_chamber.tank",
                Component.literal(ZenkaiNumbers.screen((long) menu.tankAmount()) + " mB"),
                inTank == null ? ZenkaiTechPalette.DIM_ON_SCREEN : inTank.argb());
        y = infoRow(g, y, "screen.zenkai.ki_chamber.fe",
                Component.literal(ZenkaiNumbers.screen((long) menu.energy()) + " FE"),
                ZenkaiTechPalette.TEXT_ON_SCREEN);
        y = infoRow(g, y, "screen.zenkai.ki_chamber.fe_rate",
                Component.literal(menu.fePerTick() > 0 ? ZenkaiNumbers.screen((long) menu.fePerTick()) + " FE/t" : "—"),
                menu.fePerTick() > 0 ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);

        y += STATUS_GAP;
        cutStatus.clear();
        statusText(g, statusLine(mine, inTank), y, statusColor(mine, inTank));

        // Segunda línea, solo de aviso: el calor si ya lo hay, o que este tipo no está tolerado.
        // Va aparte del estado para que «Cargando...» y «SOBRECARGA 60 %» se lean a la vez.
        y += INFO_LH;
        if (menu.heat() > 0) {
            boolean blink = menu.heat() >= 40 && System.currentTimeMillis() / 300 % 2 == 0;
            statusText(g, Component.translatable("screen.zenkai.ki_chamber.overload", menu.heat()), y,
                    blink ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN);
        } else if (mine != null && !menu.tolerates(mine)) {
            statusText(g, Component.translatable("screen.zenkai.ki_chamber.no_tolerance"), y,
                    ZenkaiTechPalette.DENIED_ON_SCREEN);
        }
    }

    /** Línea de estado recortada antes de la papelera; si no cabe, se apunta para su tooltip. */
    private void statusText(GuiGraphics g, Component text, int y, int color) {
        if (PanelText.overflows(font, text, STATUS_W)) cutStatus.add(java.util.Map.entry(y, text));
        PanelText.onDark(g, font, PanelText.fit(font, text, STATUS_W), INFO_X, y, color);
    }

    /** Vista Gráfica: Ki producido (color del tipo del tanque o, vacío, el de quien mira) y FE del conversor. */
    private void renderGraphs(GuiGraphics g, @Nullable KiEnergyType type) {
        int[] ki = menu.history(KiContainmentChamberBlockEntity.HISTORY_KI);
        int[] fe = menu.history(KiContainmentChamberBlockEntity.HISTORY_FE);
        int kiScale = com.hmc.zenkai.feature.telemetry.MachineHistory.niceScale(historyMax(ki), KI_FLOOR);
        int feScale = com.hmc.zenkai.feature.telemetry.MachineHistory.niceScale(historyMax(fe), FE_FLOOR);
        int kiNow = ki[ki.length - 1], feNow = fe[fe.length - 1];
        int[] c = kiColors(type);

        drawHistoryFrame(g, INFO_X, INFO_RIGHT, KI_HEAD_Y, KI_FOOT_Y, Component.translatable("screen.zenkai.ki_chamber.output"),
                Component.literal(kiNow > 0 ? ZenkaiNumbers.screen((long) kiNow) + " mB/s" : "—"),
                kiNow > 0 ? c[0] : ZenkaiTechPalette.DIM_ON_SCREEN, kiScale);
        drawHistory(g, GRAPH_X, KI_GRAPH_Y, GRAPH_W, GRAPH_H, ki, kiScale, c[1], c[0]);

        drawHistoryFrame(g, INFO_X, INFO_RIGHT, FE_HEAD_Y, FE_FOOT_Y, Component.translatable("screen.zenkai.ki_chamber.fe_rate"),
                Component.literal(feNow > 0 ? ZenkaiNumbers.screen((long) feNow) + " FE/t" : "—"),
                feNow > 0 ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN, feScale);
        drawHistory(g, GRAPH_X, FE_GRAPH_Y, GRAPH_W, GRAPH_H, fe, feScale, HISTORY_GREEN_BODY, ZenkaiTechPalette.LED_GREEN);
    }

    /** {claro, oscuro} del tipo de Ki (rampas de la regla R8); sin tipo, el Base. */
    private static int[] kiColors(@Nullable KiEnergyType type) {
        if (type == null) return new int[]{ZenkaiTechPalette.KI_BASE_HI, ZenkaiTechPalette.KI_BASE_DARK};
        return switch (type) {
            case BASE -> new int[]{ZenkaiTechPalette.KI_BASE_HI, ZenkaiTechPalette.KI_BASE_DARK};
            case SUPER -> new int[]{ZenkaiTechPalette.KI_SUPER_HI, ZenkaiTechPalette.KI_SUPER_DARK};
            case DIVINE -> new int[]{ZenkaiTechPalette.KI_DIVINE_HI, ZenkaiTechPalette.KI_DIVINE_DARK};
            case LEGENDARY -> new int[]{ZenkaiTechPalette.KI_LEGENDARY_HI, ZenkaiTechPalette.KI_LEGENDARY_DARK};
        };
    }

    private static ResourceLocation sprite(KiEnergyType type) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, com.hmc.zenkai.util.AssetPaths.block(type.fluidName() + "_still"));
    }

    /** Una línea con lo que pasa AHORA, por orden de gravedad. Primero la máquina; si está libre, quien mira. */
    private Component statusLine(@Nullable KiEnergyType mine, @Nullable KiEnergyType inTank) {
        if (menu.isForcing()) return Component.translatable("screen.zenkai.ki_chamber.status.forcing");
        if (menu.isCharging()) return Component.translatable("screen.zenkai.ki_chamber.status.charging");
        if (menu.tankAmount() >= menu.tankCapacity()) return Component.translatable("screen.zenkai.ki_chamber.status.full");
        if (mine == null) return Component.translatable("screen.zenkai.ki_chamber.status.no_energy");
        if (inTank != null && inTank != mine) return Component.translatable("screen.zenkai.ki_chamber.status.wrong_fluid");
        return Component.translatable(menu.isOpen()
                ? "screen.zenkai.ki_chamber.status.open" : "screen.zenkai.ki_chamber.status.ready");
    }

    private int statusColor(@Nullable KiEnergyType mine, @Nullable KiEnergyType inTank) {
        if (menu.isForcing()) return ZenkaiTechPalette.DENIED_ON_SCREEN;
        if (menu.isCharging()) return ZenkaiTechPalette.OK_ON_SCREEN;
        if (mine == null || (inTank != null && inTank != mine)) {
            return ZenkaiTechPalette.DENIED_ON_SCREEN;
        }
        return ZenkaiTechPalette.DIM_ON_SCREEN;
    }

    /** Etiqueta a la izquierda, valor pegado al borde derecho del panel. */
    private int infoRow(GuiGraphics g, int y, String key, Component value, int valueColor) {
        PanelText.onDark(g, font, Component.translatable(key), INFO_X, y, ZenkaiTechPalette.DIM_ON_SCREEN);
        PanelText.rightOnDark(g, font, value, INFO_RIGHT, y, valueColor);
        return y + INFO_LH;
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);

        if (graphView) {
            KiEnergyType t = menu.tankType() != null ? menu.tankType() : playerType();
            if (historyTooltip(g, mouseX, mouseY, GRAPH_X, KI_GRAPH_Y, GRAPH_W, GRAPH_H,
                    menu.history(KiContainmentChamberBlockEntity.HISTORY_KI), "mB/s", kiColors(t)[0])) return;
            if (historyTooltip(g, mouseX, mouseY, GRAPH_X, FE_GRAPH_Y, GRAPH_W, GRAPH_H,
                    menu.history(KiContainmentChamberBlockEntity.HISTORY_FE), "FE/t", ZenkaiTechPalette.LED_GREEN)) return;
        }

        if (!graphView) {   // texto recortado = tooltip con el texto entero
            for (var cut : cutStatus) {
                if (inside(lmx, lmy, INFO_X, cut.getKey() - 1, STATUS_W, INFO_LH)) {
                    drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(cut.getValue())));
                    return;
                }
            }
        }

        if (inside(lmx, lmy, BAR_X - 1, BAR_Y - 1, BAR_W + 2, BAR_SHORT + 2)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.fe").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.energy()) + " / "
                            + ZenkaiNumbers.exact((long) menu.energyCapacity()) + " FE"))));
            return;
        }

        if (inside(lmx, lmy, TANK_X - 1, TANK_Y - 1, BAR_W + 2, BAR_SHORT + 2)) {
            KiEnergyType t = menu.tankType();
            Component name = t == null
                    ? Component.translatable("screen.zenkai.ki_chamber.tank_empty")
                    : Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF));
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(name.copy().withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.tankAmount()) + " / "
                            + ZenkaiNumbers.exact((long) menu.tankCapacity()) + " mB"))));
            return;
        }

        // Ranura vacía bajo el cursor: qué va ahí. Con ítem dentro manda el tooltip del propio ítem.
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            if (hoveredSlot == menu.fluidSlot()) {
                drawTooltip(g, mouseX, mouseY, List.of(
                        TipLine.of(Component.translatable("screen.zenkai.fluid_slot").withStyle(ChatFormatting.BOLD)),
                        TipLine.of(Component.translatable("screen.zenkai.fluid_slot.desc").withStyle(ChatFormatting.GRAY))));
                return;
            }
            int idx = menu.slots.indexOf(hoveredSlot);
            if (idx >= 0 && idx < KiChamberMenu.MACHINE_SLOTS) {
                drawTooltip(g, mouseX, mouseY, List.of(
                        TipLine.of(Component.translatable(SLOT_KEYS[idx]).withStyle(ChatFormatting.BOLD)),
                        TipLine.of(Component.translatable(SLOT_KEYS[idx] + ".desc").withStyle(ChatFormatting.GRAY))));
                return;
            }
        }

        if (forceButton != null && forceButton.isMouseOver(mouseX, mouseY)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.force.title").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.force.tip1")
                            .withStyle(ChatFormatting.GRAY)),
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.force.tip2")
                            .withStyle(ChatFormatting.RED))));
            return;
        }

        if (convertButton != null && convertButton.isMouseOver(mouseX, mouseY)) {
            KiEnergyType t = menu.tankType() != null ? menu.tankType() : playerType();
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.convert.tip1")
                            .withStyle(ChatFormatting.GRAY)),
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.convert.tip2",
                            t == null ? "—" : ZenkaiNumbers.screen((long) t.fePerMb())).withStyle(ChatFormatting.AQUA))));
        }
    }

    private boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
