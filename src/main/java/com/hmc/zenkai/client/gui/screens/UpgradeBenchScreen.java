package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.UpgradeBenchMenu;
import com.hmc.zenkai.client.gui.widgets.ColorPickerWidget;
import com.hmc.zenkai.client.gui.widgets.ScrollBar;
import com.hmc.zenkai.client.render_and_model_entities.blockentity.UpgradeBenchRenderer;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.blockentity.PauseReason;
import com.hmc.zenkai.content.blockentity.UpgradeBenchBlockEntity;
import com.hmc.zenkai.content.item.ScouterItem;
import com.hmc.zenkai.content.item.DragonRadarItem;
import com.hmc.zenkai.feature.radar.RadarTier;
import com.hmc.zenkai.feature.radar.RadarUpgradeCost;
import com.hmc.zenkai.feature.sense.*;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla del banco de mejoras (rehecha el 2026-12-30, maqueta «2 · Lista + ficha» elegida por el usuario; fondo:
 * tools/gen_upgrade_bench_screen.py).
 *   - barra de FE (x=18): verde trabajando, roja si el trabajo espera corriente;
 *   - columna de mando: el aparato y la batería, «EQUIPAR» con curio y casco, y el botón de tinte (solo el scouter se tiñe);
 *   - pantalla oscura: arriba la LISTA con scroll (cinco filas de 12), abajo la FICHA de la fila elegida: valor de ahora y el
 *     siguiente, materiales con lo que hay y lo que piden, FE y UN botón que es Mejorar, Reparar o Cancelar según el momento.
 * Antes el precio solo salía en un tooltip y las siete filas ya no cabían con holgura. Un aparato nuevo solo tiene que dar sus
 * filas: {@link #rowCount}, {@link #rowName}, {@link #rowValue} y {@link #costOf}. Las filas del radar son sus datos y se compran juntas.
 *
 * El panel del tinte ocupa la pantalla oscura entera. Tinte RGB con tres tintes en tres huecos que sustituyen a los de equipar
 * mientras está abierto; cada canal pide su tinte en proporción (ScouterTintCost). En creativo el banco no cobra nada.
 */
public class UpgradeBenchScreen extends TechPanelScreen<UpgradeBenchMenu> {

    /** Máquina con dueño: el dueño ve el botón del candado (P6.2, TechPanelScreen). */
    @Override protected boolean lockable() { return true; }

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/upgrade_bench.png");
    private static final ResourceLocation SLOT_BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_scouter_slot.png");
    private static final ResourceLocation CURIOS_BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_curios_slot.png");
    private static final ResourceLocation TINT_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_tint.png");

    // ── Layout (coordenadas del PNG; las ranuras viven en UpgradeBenchMenu) ────

    /** Barra de FE: el interior del canal horneado de la carcasa (el mismo que el del generador). */
    private static final ResourceLocation BATTERY_BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_upgrade_battery.png");
    private static final int EN_X = 18, EN_Y = 32, EN_W = 16, EN_H = 104;

    /** Columna de mando. */
    private static final int BENCH_SLOT_X = 54, BENCH_SLOT_Y = 33;   // == UpgradeBenchMenu.BENCH_X/Y
    private static final int EQUIP_CX = 71, EQUIP_Y = 58;
    private static final int TINT_BTN_X = 63, TINT_BTN_Y = 93;
    private static final int ACT_X = 42, ACT_W = 58, ACT_H = 16;
    private static final int TINT_APPLY_Y = 103, TINT_RESET_Y = 121;

    /** Pantalla de mejoras: interior del panel horneado (104,29)-(246,141). */
    private static final int ROW_LEFT = 107, ROW_Y0 = 31, ROW_H = 12, ROWS_VISIBLE = 5;
    private static final int NAME_X = 111, SCROLL_X = 237;
    /** Borde derecho de las filas: sin barra de scroll llegan hasta el final del panel. */
    private int rowRight() { return scroll.active() ? 234 : 243; }
    /** Ficha, bajo la línea divisoria. El botón va centrado en el panel (centro x=175). */
    private static final int CARD_X = 109, CARD_RIGHT = 241, CARD_LINE_Y = 93, CARD_TEXT_Y = 96, CARD_MATS_Y = 105;
    private static final int ACT_BTN_Y = 124, ACT_BTN_H = 14;
    private static final int SEG_W = 7, SEG_H = 3;

    private static final int INV_LABEL_X = 47, INV_LABEL_Y = 157;

    /** Fondo de la fila elegida. */
    private static final int JOB_ROW_BG = 0xFF1C3C4A;

    // ── Popup de tinte (dentro de la pantalla de mejoras) ────────────────────
    private static final int TINT_X0 = 106, TINT_Y0 = 31, TINT_X1 = 244, TINT_Y1 = 139;
    /**
     * Distribución «A · columna lateral» (maqueta elegida por el usuario, 2026-11-29). Antes las muestras iban pegadas al
     * borde y el precio repetía «R 1 G 4 B 2», que ya sale bajo los huecos de tinte; el usuario pidió margen y mejor reparto.
     *   - margen de 4 px a los bordes del panel (106,31)-(244,139) y entre bloques;
     *   - izquierda: el picker SIN su muestra (SV 80 + matiz = 94 de ancho) y el HEX debajo, estrecho;
     *   - derecha, columna de 32 px: ANTES (el color que el scouter tiene) sobre NUEVO (el del picker) en una muestra
     *     partida, las cuatro muestras en 2x2 y, en la línea del HEX, la FE (los tintes ya se leen bajo sus huecos).
     */
    private static final int PAD = 4;
    private static final int PICKER_X = TINT_X0 + PAD, PICKER_Y = TINT_Y0 + PAD;
    private static final int HEX_W = 56;
    private static final int COL_X = TINT_X1 - PAD - 32, COL_W = 32;
    private static final int CMP_LABEL_Y = PICKER_Y, CMP_Y = CMP_LABEL_Y + 10, CMP_HALF = 14;
    private static final int CMP_NEW_LABEL_Y = CMP_Y + 2 * CMP_HALF + 3;
    private static final int PRESET_SZ = 12, PRESET_STEP_X = 18, PRESET_STEP_Y = 16;
    private static final int PRESET_X = COL_X + 1, PRESET_Y = CMP_NEW_LABEL_Y + 12;
    /** Línea del HEX (y+84 en el picker): la FE va centrada en su alto. */
    private static final int PRICE_Y = PICKER_Y + ColorPickerWidget.SV_SIZE + ColorPickerWidget.HEX_GAP + 3;

    /** Presets: verde clásico, rojo, azul y morado. Solo COLOCAN el color en el picker;
     *  aplicarlo al pulsarlos convertiría un vistazo en una compra accidental. */
    private static final int[] PRESETS = { 0x43E88D, 0xD82624, 0x2E7BD8, 0x8B3FD8 };

    private boolean tintOpen = false;
    private int tintColor = ScouterItem.DEFAULT_TINT;
    /**
     * Último color del picker, APLICADO O NO (pedido del usuario, 2026-11-29: «se reinicia»). Vive mientras dure la partida
     * y se guarda en ClientConfig al cerrar el panel o la pantalla, así que al reabrir el tinte sale lo que se dejó, sea
     * del picker, del HEX o de una muestra. -1 = aún sin tocar en esta sesión (entonces manda la config).
     */
    private static int lastPicked = -1;
    /** Texto entero de la primera línea de la ficha cuando no cabe (null si cabe): su tooltip. */
    @Nullable private Component stripOverflow;

    /** Molde del pozo de ranura: el primer hueco del inventario del propio fondo (mismo bisel que los horneados). */
    private static final int WELL_U = 46, WELL_V = 169;
    /** Siluetas de los huecos de tinte vacíos: contorno de la textura vanilla de cada tinte (tools/gen_slot_icons.py). */
    private static final ResourceLocation[] DYE_SLOT_BG = {
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_red_dye.png"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_green_dye.png"),
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_blue_dye.png") };
    /** El tinte de cada hueco, para su tooltip. */
    private static final ItemStack[] DYE_GHOSTS = {
            new ItemStack(net.minecraft.world.item.Items.RED_DYE),
            new ItemStack(net.minecraft.world.item.Items.GREEN_DYE),
            new ItemStack(net.minecraft.world.item.Items.BLUE_DYE) };
    private ColorPickerWidget picker;
    private TechButton tintConfirm, tintReset;

    private final ScrollBar scroll = new ScrollBar(ScrollBar.Skin.TECH);
    private int selected;
    private boolean wasRadar;
    /** «Mejorar», «Reparar» o «Cancelar» según el momento (ver refresh). */
    private TechButton actionButton;

    public UpgradeBenchScreen(UpgradeBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override
    protected ResourceLocation background() { return BG; }

    @Override
    protected void init() {
        super.init();

        scroll.setBounds(leftPos + SCROLL_X, topPos + ROW_Y0, ROWS_VISIBLE * ROW_H);
        actionButton = new TechButton(leftPos + CARD_X, topPos + ACT_BTN_Y, CARD_RIGHT - CARD_X, ACT_BTN_H, Component.empty(),
                TechButton.Kind.PRIMARY, () -> press(actionId()));
        addRenderableWidget(actionButton);

        refresh();
    }

    private int actionId() {
        if (menu.isWorking()) return UpgradeBenchMenu.BTN_CANCEL;
        if (broken()) return UpgradeBenchMenu.BTN_REPAIR;
        return radar() ? UpgradeBenchBlockEntity.JOB_RADAR : selected;
    }

    private void press(int id) {
        if (minecraft == null || minecraft.gameMode == null) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int lmx = (int) mx - leftPos;
        int lmy = (int) my - topPos;

        if (tintEnabled() && inside(lmx, lmy, TINT_BTN_X, TINT_BTN_Y, 16, 16)) {
            openTint();
            return true;
        }
        if (!tintOpen && scroll.mouseClicked(mx, my, button)) return true;
        int row = tintOpen ? -1 : hoveredRow(lmx, lmy);
        if (row >= 0 && button == 0) {
            if (row != selected && minecraft != null) {
                minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                        net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
            }
            selected = row;
            refresh();
            return true;
        }
        if (tintOpen) {
            for (int i = 0; i < PRESETS.length; i++) {
                int px = presetX(i), py = presetY(i);
                if (inside(lmx, lmy, px, py, PRESET_SZ, PRESET_SZ)) {
                    tintColor = PRESETS[i];
                    lastPicked = tintColor;
                    picker.setColor(0xFF000000 | tintColor);
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    /**
     * AbstractContainerScreen.mouseDragged existe para el reparto de ítems entre slots: hace
     * lo suyo y devuelve true SIN llamar a super, así que el evento nunca baja a los widgets
     * hijos. Sin este reenvío, el picker se puede clicar pero no arrastrar.
     */
    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (tintOpen && picker != null && picker.mouseDragged(mx, my, button, dx, dy)) {
            return true;
        }
        if (scroll.mouseDragged(mx, my, button)) return true;
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    /** Mismo motivo: hay que soltar el arrastre del picker o se queda enganchado. */
    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (tintOpen && picker != null) picker.mouseReleased(mx, my, button);
        if (scroll.mouseReleased(button)) return true;
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (!tintOpen && inside((int) mx - leftPos, (int) my - topPos, 104, 29, 142, 112) && scroll.mouseScrolled(sy, 1)) return true;
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    private boolean radar() { return UpgradeBenchBlockEntity.isRadar(menu.scouter()); }

    private boolean broken() { return !menu.scouter().isEmpty() && ScouterStacks.isBroken(menu.scouter()); }

    private int rowCount() { return radar() ? RADAR_ROWS.length : ScouterUpgrade.values().length; }

    /** Siguiente nivel del radar que hay en el banco, o -1 al máximo. */
    private int nextRadarLevel() {
        int level = RadarTier.level(menu.scouter());
        return level >= RadarTier.MAX ? -1 : level + 1;
    }

    /** Coste de lo que se compra en la fila {@code i}, o null si no queda nada. */
    @Nullable
    private ScouterUpgradeCost costOf(int i) {
        ItemStack s = menu.scouter();
        if (radar()) return nextRadarLevel() < 0 ? null : RadarUpgradeCost.forLevel(nextRadarLevel());
        ScouterUpgrade u = ScouterUpgrade.values()[i];
        int next = ScouterStacks.upgrades(s).nextLevel(u);
        return next < 0 ? null : ScouterUpgradeCost.forLevel(u, next);
    }

    /** Único sitio que decide qué botón está vivo y qué dice. Se recalcula cada tick desde el slot. */
    private void refresh() {
        ItemStack s = menu.scouter();
        boolean hasScouter = !s.isEmpty();
        boolean broken = hasScouter && ScouterStacks.isBroken(s);
        boolean working = menu.isWorking();

        boolean radar = radar();
        if (radar != wasRadar) {   // otro aparato: su lista empieza por arriba
            wasRadar = radar;
            selected = 0;
            scroll.setValue(0);
        }
        layoutLines();
        if (working && menu.job() >= 0 && menu.job() < rowCount() && !radar && selected != menu.job()) {
            selected = menu.job();
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).row() != selected) continue;
                if (i < scroll.value() || i >= scroll.value() + ROWS_VISIBLE) scroll.setValue(i);
                break;
            }
        }

        // Un solo botón: cancelar manda; si no, reparar lo roto; si no, comprar lo elegido. Sin nada que hacer, no se enseña.
        ScouterUpgradeCost cost = !hasScouter ? null : broken ? repairCost() : costOf(selected);
        actionButton.visible = !tintOpen && (working || cost != null);
        // Reparar también espera a tener los materiales: antes arrancaba sin ellos y se quedaba en pausa.
        actionButton.active = working || cost != null && canPay(cost);
        actionButton.setMessage(working ? Component.translatable("screen.zenkai.cancel")
                : broken ? Component.translatable("screen.zenkai.upgrade_bench.repair")
                : radar || !ScouterUpgrade.values()[selected].isBinary()
                ? Component.translatable("screen.zenkai.upgrade_bench.upgrade_to", nextLevelText())
                : Component.translatable("screen.zenkai.upgrade_bench.install"));
        if (tintConfirm != null) tintConfirm.active = canPayTint();
        menu.setTintMode(tintOpen);
    }

    private static ScouterUpgradeCost repairCost() {
        ScouterRepairCost r = ScouterRepairCost.get();
        return new ScouterUpgradeCost(r.materials(), r.energy());
    }

    private String nextLevelText() {
        if (radar()) return DragonRadarItem.roman(Math.max(1, nextRadarLevel()));
        return ZenkaiNumbers.screen((long) Math.max(1, ScouterStacks.upgrades(menu.scouter()).nextLevel(ScouterUpgrade.values()[selected])));
    }

    /** En creativo el banco no cobra (pedido del usuario, 2026-11-29): los requisitos se enseñan, pero no hacen falta. */
    private boolean creative() {
        return minecraft != null && minecraft.player != null && minecraft.player.isCreative();
    }

    private boolean canPay(ScouterUpgradeCost cost) {
        if (minecraft == null || minecraft.player == null) return false;
        if (creative()) return true;
        return cost.canAfford(minecraft.player.getInventory());
    }

    // ── Fondo ────────────────────────────────────────────────────────────────

    @Override
    protected void renderBg(@NotNull GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        super.renderBg(g, partialTick, mouseX, mouseY);

        // Fantasmas de hueco vacío. NO van horneados en upgrade_bench.png porque el fondo no
        // sabe si el hueco está ocupado: pintados ahí, asomarían por detrás del scouter
        // puesto. El del casco no está aquí — lo dibuja vanilla desde Slot.setBackground.
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        if (menu.scouter().isEmpty()) {
            g.blit(SLOT_BG, leftPos + BENCH_SLOT_X, topPos + BENCH_SLOT_Y, 0, 0, 16, 16, 16, 16);
        }
        Slot battery = menu.slots.get(UpgradeBenchMenu.SLOT_BATTERY);
        if (battery.getItem().isEmpty()) {
            g.blit(BATTERY_BG, leftPos + battery.x, topPos + battery.y, 0, 0, 16, 16, 16, 16);
        }
        // Pozos de los huecos que cambian de sitio o de número (curio, casco y los tres de tinte): solo los activos. Sin
        // Curios no hay pozo de curio y el casco va centrado; con el panel del tinte salen los tres de tinte en su lugar.
        for (int i = UpgradeBenchMenu.SLOT_CURIOS; i < UpgradeBenchMenu.INV_FIRST; i++) {
            Slot sl = menu.slots.get(i);
            if (sl.isActive()) g.blit(BG, leftPos + sl.x - 1, topPos + sl.y - 1, WELL_U, WELL_V, 18, 18, PANEL_W, PANEL_H);
        }
        Slot curios = menu.slots.get(UpgradeBenchMenu.SLOT_CURIOS);
        if (curios.isActive() && curios.getItem().isEmpty()) {
            g.blit(CURIOS_BG, leftPos + curios.x, topPos + curios.y, 0, 0, 16, 16, 16, 16);
        }
        if (tintOpen) {
            for (int c = 0; c < 3; c++) {
                Slot sl = menu.slots.get(UpgradeBenchMenu.SLOT_DYE_FIRST + c);
                if (!sl.getItem().isEmpty()) continue;
                // Contorno gris del tinte (tools/gen_slot_icons.py), como cualquier otra ranura vacía. Antes era el tinte
                // vanilla con un velo gris encima, y el usuario lo rechazó (2026-11-29): los objetos van sin color.
                g.blit(DYE_SLOT_BG[c], leftPos + sl.x, topPos + sl.y, 0, 0, 16, 16, 16, 16);
            }
        }

        // El panel del tinte va AQUÍ y no en renderLabels. El orden de vanilla es
        // renderBg -> widgets -> slots -> renderLabels, así que pintarlo en renderLabels lo
        // dejaba por ENCIMA del picker, que es un widget.
        if (tintOpen) {
            g.fill(leftPos + TINT_X0, topPos + TINT_Y0, leftPos + TINT_X1, topPos + TINT_Y1, ZenkaiTechPalette.TOOLTIP_BG);
        } else {
            drawRowBackgrounds(g);
            scroll.render(g, mouseX, mouseY);
        }
    }

    /** Fondos de las filas y línea de la ficha. En renderBg (coordenadas absolutas): renderLabels pinta después de los widgets y los taparía. */
    private void drawRowBackgrounds(GuiGraphics g) {
        int x0 = leftPos + ROW_LEFT, x1 = leftPos + rowRight();
        for (int v = 0; v < ROWS_VISIBLE && scroll.value() + v < lines.size(); v++) {
            int row = lines.get(scroll.value() + v).row(), y = topPos + ROW_Y0 + v * ROW_H;
            if (row == selected && !menu.scouter().isEmpty()) {
                g.fill(x0, y, x1, y + ROW_H, JOB_ROW_BG);
                g.fill(x0, y, x0 + 2, y + ROW_H, ZenkaiTechPalette.CYAN);
            } else if ((row & 1) == 1) {
                g.fill(x0, y, x1, y + ROW_H, ZenkaiTechPalette.ROW_BAND);
            }
        }
        g.fill(leftPos + ROW_LEFT, topPos + CARD_LINE_Y, leftPos + 243, topPos + CARD_LINE_Y + 1, ZenkaiTechPalette.STEEL_DARK);
    }

    // ── Contenido (matriz ya trasladada al panel: coordenadas locales) ───────

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isWorking());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);

        // FE: verde trabajando, roja si el trabajo está parado justo por eso, cian en reposo (como el generador).
        int feColor = menu.pauseReason() == PauseReason.ENERGY ? ZenkaiTechPalette.LED_RED
                : menu.isWorking() ? ZenkaiTechPalette.LED_GREEN_MID : ZenkaiTechPalette.BAR_FILL;
        drawVBar(g, EN_X, EN_Y, EN_W, EN_H, menu.energyFraction(), feColor);

        PanelText.centeredOnPanel(g, font, Component.translatable(
                        tintOpen ? "screen.zenkai.upgrade_bench.dyes" : "screen.zenkai.upgrade_bench.equip"),
                EQUIP_CX, EQUIP_Y, ZenkaiTechPalette.MUTED_ON_CHASSIS);
        if (tintOpen) drawDyeNeeds(g);
        if (!tintOpen) drawTintButton(g, localMouseX(mouseX), localMouseY(mouseY));

        if (tintOpen) {
            drawTintPanel(g);
        } else {
            drawRows(g);
            drawCard(g);
            // El velo va aquí y no en renderBg porque los ítems de los slots se dibujan ENTRE
            // renderBg y renderLabels: pintado antes, quedaría debajo del propio ítem.
            int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
            int hovered = hoveredRow(lmx, lmy);
            if (hovered >= 0) highlightMaterials(g, costOf(hovered));
            else if (overCard(lmx, lmy)) highlightMaterials(g, broken() ? repairCost() : costOf(selected));
        }

        // Publica el color de vista previa para el renderer del bloque. -1 = sin preview.
        UpgradeBenchRenderer.previewTint = tintOpen ? tintColor : -1;
    }

    /** Las filas del radar son sus datos: se compran juntas, al subir de nivel. */
    private static final String[] RADAR_ROWS = {"level", "range", "balls", "battery"};

    private Component rowName(int row) {
        return radar() ? Component.translatable("screen.zenkai.upgrade_bench.radar." + RADAR_ROWS[row])
                : Component.translatable(ScouterUpgrade.values()[row].nameKey());
    }

    /** Lo que vale la fila; {@code next} = tras la compra (null si ya no se puede subir). */
    @Nullable
    private Component rowValue(int row, boolean next) {
        ItemStack s = menu.scouter();
        if (radar()) {
            int lvl = next ? nextRadarLevel() : RadarTier.level(s);
            if (lvl < 0) return null;
            return switch (row) {
                case 0 -> Component.literal(DragonRadarItem.roman(lvl));
                case 1 -> Component.translatable("screen.zenkai.upgrade_bench.range_value", ZenkaiNumbers.screen((long) RadarTier.range(lvl)));
                case 2 -> Component.literal(ZenkaiNumbers.screen((long) RadarTier.balls(lvl)));
                default -> Component.literal(ZenkaiNumbers.screen((long) RadarTier.capacity(lvl)) + " FE");
            };
        }
        ScouterUpgrade u = ScouterUpgrade.values()[row];
        int lvl = next ? ScouterStacks.upgrades(s).nextLevel(u) : ScouterStacks.upgrades(s).level(u);
        return lvl < 0 ? null : valueOf(u, lvl);
    }

    /** Una línea de la lista: {@code first} = la que lleva el valor; las demás son la continuación de un nombre largo. */
    private record Line(int row, net.minecraft.util.FormattedCharSequence text, boolean first) {}

    private final List<Line> lines = new ArrayList<>();

    /** Un nombre que no cabe junto a su valor sigue en la línea de abajo (pedido del usuario, 2026-12-30): el scroll cuenta líneas, no filas. */
    private void layoutLines() {
        lines.clear();
        // Con el ancho de cuando hay barra: si dependiera de ella, partir un nombre podría hacerla aparecer y volver a partir.
        for (int row = 0; row < rowCount(); row++) {
            boolean first = true;
            for (var part : font.split(rowName(row), 234 - 3 - font.width(valueText(row)) - 4 - NAME_X)) {
                lines.add(new Line(row, part, first));
                first = false;
            }
        }
        scroll.setRange(lines.size(), ROWS_VISIBLE);
    }

    private Component valueText(int row) {
        return menu.scouter().isEmpty() ? Component.literal("—") : java.util.Objects.requireNonNull(rowValue(row, false));
    }

    private void drawRows(GuiGraphics g) {
        boolean empty = menu.scouter().isEmpty();
        for (int v = 0; v < ROWS_VISIBLE && scroll.value() + v < lines.size(); v++) {
            Line line = lines.get(scroll.value() + v);
            int y = ROW_Y0 + v * ROW_H + 2;
            boolean maxed = !empty && costOf(line.row()) == null;
            if (line.first()) PanelText.rightOnDark(g, font, valueText(line.row()), rowRight() - 3, y, empty ? ZenkaiTechPalette.DIM_ON_SCREEN
                    : maxed ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.CYAN_HI);
            g.drawString(font, line.text(), NAME_X, y,
                    empty || maxed ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN, false);
        }
    }

    /** Valor de una mejora a su nivel: el alcance en metros, el tope de PL (∞ al máximo) o SÍ/NO. */
    private static Component valueOf(ScouterUpgrade u, int lvl) {
        return switch (u) {
            case RANGE -> Component.translatable("screen.zenkai.upgrade_bench.range_value",
                    ZenkaiNumbers.screen((long) ScouterUpgrade.rangeFor(lvl)));
            case PL_CAP -> Component.literal(lvl >= u.maxLevel() ? "∞" : ZenkaiNumbers.screen(ScouterUpgrade.plCapFor(lvl)));
            case ALLY_RADAR -> lvl <= 0 ? Component.translatable("screen.zenkai.upgrade_bench.no")
                    : ScouterUpgrade.allyRangeUnlimited(lvl) ? Component.literal("∞")
                    : Component.translatable("screen.zenkai.upgrade_bench.range_value",
                            ZenkaiNumbers.screen((long) ScouterUpgrade.allyRangeFor(lvl)));
            default -> Component.translatable(lvl > 0 ? "screen.zenkai.upgrade_bench.yes" : "screen.zenkai.upgrade_bench.no");
        };
    }

    /** Ficha: qué pasa ahora o qué se compra y por cuánto. */
    private void drawCard(GuiGraphics g) {
        ItemStack s = menu.scouter();
        stripOverflow = null;
        if (menu.isWorking()) {
            boolean paused = menu.isPaused();
            Component text = paused ? Component.translatable(menu.pauseReason().langKey())
                    : Component.translatable(menu.job() == UpgradeBenchBlockEntity.JOB_REPAIR ? "screen.zenkai.upgrade_bench.repairing_left"
                    : "screen.zenkai.upgrade_bench.installing_left", menu.secondsLeft());
            int y = CARD_TEXT_Y;
            for (var line : font.split(text, CARD_RIGHT - CARD_X)) {
                g.drawString(font, line, CARD_X, y, paused ? ZenkaiTechPalette.DENIED_ON_SCREEN : ZenkaiTechPalette.CYAN_HI, false);
                y += 10;
            }
            drawBar(g, CARD_X, CARD_MATS_Y + 12, CARD_RIGHT - CARD_X, 5, menu.progressFraction());
            return;
        }
        if (s.isEmpty()) {
            cardCentered(g, Component.translatable("screen.zenkai.upgrade_bench.insert_hint"), ZenkaiTechPalette.DIM_ON_SCREEN);
            return;
        }
        if (broken()) {
            cardLine(g, Component.translatable("screen.zenkai.upgrade_bench.broken_hint"), CARD_RIGHT - CARD_X, ZenkaiTechPalette.DENIED_ON_SCREEN);
            drawCost(g, repairCost());
            return;
        }
        ScouterUpgradeCost cost = costOf(selected);
        if (cost == null) {
            cardCentered(g, Component.translatable("screen.zenkai.upgrade_bench.maxed"), ZenkaiTechPalette.OK_ON_SCREEN);
            return;
        }
        int levels = radar() ? RadarTier.MAX : ScouterUpgrade.values()[selected].maxLevel();
        int level = radar() ? RadarTier.level(s) : ScouterStacks.upgrades(s).level(ScouterUpgrade.values()[selected]);
        int segW = levels * (SEG_W + 2) - 2;
        cardLine(g, Component.empty().append(rowValue(selected, false)).append(" → ").append(rowValue(selected, true)),
                CARD_RIGHT - CARD_X - segW - 4, ZenkaiTechPalette.CYAN_HI);
        drawSegments(g, CARD_RIGHT - segW, CARD_TEXT_Y + 2, levels, level, SEG_W, SEG_H, false);
        drawCost(g, cost);
    }

    private void cardLine(GuiGraphics g, Component text, int width, int color) {
        if (PanelText.overflows(font, text, width)) stripOverflow = text;
        PanelText.onDark(g, font, PanelText.fit(font, text, width), CARD_X, CARD_TEXT_Y, color);
    }

    /** Aviso centrado en la ficha, partido en las líneas que haga falta. */
    private void cardCentered(GuiGraphics g, Component text, int color) {
        var lines = font.split(text, CARD_RIGHT - CARD_X);
        int y = (CARD_LINE_Y + 1 + 139 - lines.size() * 10) / 2 + 1;
        for (var line : lines) {
            g.drawString(font, line, (CARD_X + CARD_RIGHT - font.width(line)) / 2, y, color, false);
            y += 10;
        }
    }

    /** Iconos de los materiales con «tengo/piden» (o solo lo que piden, si no caben los tres) y la FE a la derecha. */
    private void drawCost(GuiGraphics g, ScouterUpgradeCost cost) {
        boolean free = creative();
        Component fe = Component.literal(ZenkaiNumbers.screen((long) cost.energy()) + " FE");
        PanelText.rightOnDark(g, font, fe, CARD_RIGHT, CARD_MATS_Y + 5,
                free || menu.energy() >= cost.energy() ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        boolean full = true;
        int x = CARD_X;
        for (ScouterUpgradeCost.Material m : cost.materials()) x += matWidth(m, true);
        if (x > CARD_RIGHT - font.width(fe) - 4) full = false;
        x = CARD_X;
        for (ScouterUpgradeCost.Material m : cost.materials()) {
            ItemStack icon = materialIcon(m);
            if (!icon.isEmpty()) g.renderItem(icon, x, CARD_MATS_Y);
            PanelText.onDark(g, font, Component.literal(matText(m, full)), x + 18, CARD_MATS_Y + 5,
                    free || have(m) >= m.count() ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN);
            x += matWidth(m, full);
        }
        cardFull = full;
    }

    private boolean cardFull = true;

    private int have(ScouterUpgradeCost.Material m) {
        return minecraft == null || minecraft.player == null ? 0 : m.countIn(minecraft.player.getInventory());
    }

    private String matText(ScouterUpgradeCost.Material m, boolean full) {
        String need = ZenkaiNumbers.screen((long) m.count());
        return full ? ZenkaiNumbers.screen((long) have(m)) + "/" + need : need;
    }

    private int matWidth(ScouterUpgradeCost.Material m, boolean full) { return 18 + font.width(matText(m, full)) + 5; }

    private boolean overCard(int lmx, int lmy) { return inside(lmx, lmy, CARD_X, CARD_LINE_Y, CARD_RIGHT - CARD_X, 139 - CARD_LINE_Y); }

    /** Nombre de lo que se está haciendo, sin verbo. */
    private Component jobName() {
        int job = menu.job();
        if (job == UpgradeBenchBlockEntity.JOB_REPAIR) {
            return Component.translatable("screen.zenkai.upgrade_bench.repair");
        }
        if (job == UpgradeBenchBlockEntity.JOB_RADAR) return Component.translatable("item.zenkai.dragon_ball_radar");
        ScouterUpgrade[] all = ScouterUpgrade.values();
        if (job >= 0 && job < all.length) return Component.translatable(all[job].nameKey());
        return Component.empty();
    }

    /** Velo cian sobre los slots del inventario que contienen material de esta mejora. */
    private void highlightMaterials(GuiGraphics g, @Nullable ScouterUpgradeCost cost) {
        ItemStack s = menu.scouter();
        if (s.isEmpty()) return;

        if (menu.isWorking() || cost == null || cost.materials().isEmpty()) return;

        for (int i = UpgradeBenchMenu.INV_FIRST; i < UpgradeBenchMenu.INV_END; i++) {
            Slot slot = menu.slots.get(i);
            ItemStack st = slot.getItem();
            if (st.isEmpty()) continue;
            for (ScouterUpgradeCost.Material m : cost.materials()) {
                if (m.matches(st)) {
                    g.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, ZenkaiTechPalette.SELECT_VEIL);
                    break;
                }
            }
        }
    }

    // ── Tooltips ─────────────────────────────────────────────────────────────

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX);
        int lmy = localMouseY(mouseY);

        if (com.hmc.zenkai.client.gui.TechHeader.overLed(font, title, lmx, lmy)
                || inside(lmx, lmy, EN_X - 1, EN_Y - 1, EN_W + 2, EN_H + 2)) {
            drawTooltip(g, mouseX, mouseY, statusTip());
            return;
        }
        Slot batSlot = menu.slots.get(UpgradeBenchMenu.SLOT_BATTERY);
        if (batSlot.getItem().isEmpty() && menu.getCarried().isEmpty() && inside(lmx, lmy, batSlot.x, batSlot.y, 16, 16)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.slot.battery").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.slot.battery.desc1").withStyle(ChatFormatting.GRAY)),
                    TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.slot.battery.desc2").withStyle(ChatFormatting.GRAY))));
            return;
        }
        if (tintOpen) {
            drawDyeTip(g, mouseX, mouseY, lmx, lmy);
            return;   // el panel tapa la lista: nada más que explicar debajo
        }
        if (overCard(lmx, lmy)) {
            List<TipLine> tip = cardTip(lmx, lmy);
            if (!tip.isEmpty()) drawTooltip(g, mouseX, mouseY, tip);
            return;
        }
        int row = hoveredRow(lmx, lmy);
        if (row >= 0) {
            drawTooltip(g, mouseX, mouseY, rowTip(row));
            return;
        }
        if (inside(lmx, lmy, TINT_BTN_X, TINT_BTN_Y, 16, 16)) {
            drawTooltip(g, mouseX, mouseY, tintButtonTip());
            return;
        }
        drawEmptySlotTip(g, mouseX, mouseY, lmx, lmy);
    }

    /**
     * Qué va en cada hueco. SOLO con el hueco vacío: si hay un ítem, el tooltip del ítem ya
     * lo explica y dos tooltips a la vez se pisan.
     */
    private void drawEmptySlotTip(GuiGraphics g, int mouseX, int mouseY, int lmx, int lmy) {
        int[] indices = { UpgradeBenchMenu.SLOT_BENCH, UpgradeBenchMenu.SLOT_CURIOS, UpgradeBenchMenu.SLOT_HELMET };
        String[] keys = { "screen.zenkai.upgrade_bench.slot.bench",
                "screen.zenkai.upgrade_bench.slot.curios",
                "screen.zenkai.upgrade_bench.slot.helmet" };

        for (int i = 0; i < indices.length; i++) {
            Slot slot = menu.slots.get(indices[i]);
            if (!slot.isActive() || !slot.getItem().isEmpty()) continue;   // el curio sin Curios no existe para el jugador
            if (!inside(lmx, lmy, slot.x, slot.y, 16, 16)) continue;

            List<TipLine> lines = new ArrayList<>();
            lines.add(TipLine.of(Component.translatable(keys[i]).withStyle(ChatFormatting.BOLD)));
            lines.add(TipLine.of(Component.translatable(keys[i] + ".desc").withStyle(ChatFormatting.GRAY)));
            drawTooltip(g, mouseX, mouseY, lines);
            return;
        }
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    /** Qué fila está bajo el cursor, en coordenadas LOCALES del panel; -1 = ninguna. */
    private int hoveredRow(int lmx, int lmy) {
        if (!inside(lmx, lmy, ROW_LEFT, ROW_Y0, rowRight() - ROW_LEFT, ROWS_VISIBLE * ROW_H)) return -1;
        int line = scroll.value() + (lmy - ROW_Y0) / ROW_H;
        return line < lines.size() ? lines.get(line).row() : -1;
    }

    /** Qué hace la fila. El precio no se repite aquí: ya está en la ficha. */
    private List<TipLine> rowTip(int row) {
        List<TipLine> lines = new ArrayList<>();
        lines.add(TipLine.of(rowName(row).copy().withStyle(ChatFormatting.BOLD)));
        if (!radar()) lines.add(TipLine.of(Component.translatable(ScouterUpgrade.values()[row].descKey()).withStyle(ChatFormatting.GRAY)));
        else if (nextRadarLevel() > 0) lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.radar.next." + nextRadarLevel())
                .withStyle(ChatFormatting.GRAY)));
        return lines;
    }

    /** Material bajo el cursor con su nombre, la FE exacta, o la línea que no cabía. */
    private List<TipLine> cardTip(int lmx, int lmy) {
        if (stripOverflow != null && lmy < CARD_MATS_Y) return List.of(TipLine.of(stripOverflow));
        ScouterUpgradeCost cost = menu.isWorking() || menu.scouter().isEmpty() ? null : broken() ? repairCost() : costOf(selected);
        if (cost == null || lmy < CARD_MATS_Y || lmy >= CARD_MATS_Y + 17) return List.of();
        List<TipLine> lines = new ArrayList<>();
        int x = CARD_X;
        for (ScouterUpgradeCost.Material m : cost.materials()) {
            int w = matWidth(m, cardFull);
            if (lmx >= x && lmx < x + w - 5) lines.add(materialLine(m));
            x += w;
        }
        if (lines.isEmpty() && lmx >= x) lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.energy",
                ZenkaiNumbers.exact((long) cost.energy()) + " FE").withStyle(ChatFormatting.GRAY)));
        if (!lines.isEmpty() && creative()) lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.creative_free")
                .withStyle(ChatFormatting.LIGHT_PURPLE)));
        return lines;
    }

    /** Por qué el botón de tinte está apagado, que es lo único que hace falta explicar. */
    private List<TipLine> tintButtonTip() {
        List<TipLine> lines = new ArrayList<>();
        lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.tint").withStyle(ChatFormatting.BOLD)));

        ItemStack s = menu.scouter();
        if (s.isEmpty()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.insert_hint")
                    .withStyle(ChatFormatting.GRAY)));
        } else if (radar()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.tint_radar").withStyle(ChatFormatting.GRAY)));
        } else if (ScouterStacks.isBroken(s)) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.tint_damaged")
                    .withStyle(ChatFormatting.RED)));
        } else if (menu.isWorking()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.working")
                    .withStyle(ChatFormatting.GRAY)));
        }
        return lines;
    }

    /** Estado del banco, colgado del piloto, de la barra de avance y de la de energía. */
    private List<TipLine> statusTip() {
        List<TipLine> lines = new ArrayList<>();

        lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.energy_title").withStyle(ChatFormatting.BOLD)));
        lines.add(TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.energy()) + " / "
                + ZenkaiNumbers.exact((long) menu.energyCapacity()) + " FE").withStyle(ChatFormatting.GRAY)));

        if (!menu.isWorking()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.idle").withStyle(ChatFormatting.DARK_GRAY)));
            return lines;
        }

        lines.add(TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.installing", jobName().getString())));
        PauseReason r = menu.pauseReason();
        lines.add(r.isPaused()
                ? TipLine.of(Component.translatable(r.langKey()).withStyle(ChatFormatting.RED))
                : TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.remaining", menu.secondsLeft())
                .withStyle(ChatFormatting.GRAY)));
        return lines;
    }

    /** "4x Iron Ingot" con su icono, en verde si lo tienes y en rojo si no. Si el material es
     *  un TAG con varios items válidos, icono y nombre van ROTANDO cada segundo entre ellos
     *  (mismo ritmo que usa vanilla en las tiras fantasma del libro de recetas) — mostrar
     *  siempre el primero de la lista daría a entender que ese ítem concreto es el único que
     *  vale, cuando el coste en realidad acepta el tag entero. */
    private static ItemStack materialIcon(ScouterUpgradeCost.Material m) {
        List<Item> items = m.displayItems();
        return items.isEmpty() ? ItemStack.EMPTY : new ItemStack(rotatingItem(items));
    }

    private TipLine materialLine(ScouterUpgradeCost.Material m) {
        List<Item> items = m.displayItems();
        Item item = items.isEmpty() ? null : rotatingItem(items);
        ItemStack icon = item == null ? ItemStack.EMPTY : new ItemStack(item);
        Component name = item == null ? Component.literal(m.id().toString()) : item.getDescription();

        boolean have = minecraft != null && minecraft.player != null
                && m.countIn(minecraft.player.getInventory()) >= m.count();

        Component text = Component.literal(m.count() + "x ").append(name)
                .withStyle(have ? ChatFormatting.GREEN : ChatFormatting.RED);
        return new TipLine(icon.isEmpty() ? null : icon, text);
    }

    /** Un item por segundo, en orden, dando la vuelta al llegar al final. */
    private static Item rotatingItem(List<Item> items) {
        if (items.size() == 1) return items.getFirst();
        int idx = (int) (Util.getMillis() / 1000L % items.size());
        return items.get(idx);
    }

    // ── Tinte ────────────────────────────────────────────────────────────────

    /**
     * Abre el picker. Manda el color DEL SCOUTER, no el guardado en config: si abres un
     * scouter rojo y el picker sale azul porque era tu último color, el preview miente sobre
     * lo que tienes delante. La config solo entra si el scouter no está teñido.
     */
    private void openTint() {
        // Sale lo último que se dejó en el picker (aplicado o no); sin nada en esta sesión, lo guardado en la config.
        tintColor = lastPicked >= 0 ? lastPicked : ClientConfig.scouterLastTint();

        tintOpen = true;
        // .noFrame(): renderBg ya pinta el fondo de esta zona; el marco propio del picker se saldría del panel.
        picker = new ColorPickerWidget(leftPos + PICKER_X, topPos + PICKER_Y,
                0xFF000000 | tintColor, "", c -> { tintColor = c & 0xFFFFFF; lastPicked = tintColor; })
                .style(ColorPickerWidget.Style.TECH)
                .noFrame()
                .noPreview()
                .hexWidth(HEX_W);
        addRenderableWidget(picker);

        // Toman el sitio del botón de acción y del botón de tinte, ocultos mientras: dos flujos que nunca coexisten.
        tintConfirm = new TechButton(leftPos + ACT_X, topPos + TINT_APPLY_Y, ACT_W, ACT_H,
                Component.translatable("screen.zenkai.upgrade_bench.tint_apply"), TechButton.Kind.PRIMARY,
                this::confirmTint);
        tintReset = new TechButton(leftPos + ACT_X, topPos + TINT_RESET_Y, ACT_W, ACT_H,
                Component.translatable("screen.zenkai.upgrade_bench.tint_reset"), TechButton.Kind.SECONDARY,
                () -> { sendTint(0, true); closeTint(); });
        addRenderableWidget(tintConfirm);
        addRenderableWidget(tintReset);
        refresh();
    }

    private void closeTint() {
        rememberPicked();
        tintOpen = false;
        if (picker != null) { removeWidget(picker); picker = null; }
        if (tintConfirm != null) removeWidget(tintConfirm);
        if (tintReset != null) removeWidget(tintReset);
        tintConfirm = null;
        tintReset = null;
        refresh();
    }

    private void confirmTint() {
        sendTint(tintColor, false);
        lastPicked = tintColor;
        closeTint();
    }

    private void sendTint(int rgb, boolean reset) {
        PacketDistributor.sendToServer(new ScouterTintPacket(rgb, reset));
    }

    /** Icono del botón de tinte. Atlas de 48x16: normal, hover y pulsado. */
    private void drawTintButton(GuiGraphics g, int lmx, int lmy) {
        boolean on = tintEnabled();
        boolean hover = on && inside(lmx, lmy, TINT_BTN_X, TINT_BTN_Y, 16, 16);
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, on ? 1f : 0.45f);
        g.blit(TINT_TEX, TINT_BTN_X, TINT_BTN_Y, hover ? 16 : 0, 0, 16, 16, 48, 16);
        g.setColor(1f, 1f, 1f, 1f);
    }

    private boolean tintEnabled() {
        ItemStack s = menu.scouter();
        return !tintOpen && !s.isEmpty() && !radar() && !ScouterStacks.isBroken(s) && !menu.isWorking();
    }

    /**
     * Columna lateral (ANTES/NUEVO y muestras) y FE. El FONDO no está aquí: lo pinta renderBg, o taparía al picker.
     */
    private void drawTintPanel(GuiGraphics g) {
        // Comparación: arriba el color que el scouter lleva puesto, abajo el del picker. Se ve el cambio antes de pagarlo.
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.upgrade_bench.tint_before"), COL_W),
                COL_X, CMP_LABEL_Y, ZenkaiTechPalette.DIM_ON_SCREEN);
        g.fill(COL_X, CMP_Y - 1, COL_X + COL_W, CMP_Y + 2 * CMP_HALF + 1, ZenkaiTechPalette.STEEL_DARK);
        g.fill(COL_X + 1, CMP_Y, COL_X + COL_W - 1, CMP_Y + CMP_HALF, 0xFF000000 | currentTint());
        g.fill(COL_X + 1, CMP_Y + CMP_HALF, COL_X + COL_W - 1, CMP_Y + 2 * CMP_HALF, 0xFF000000 | tintColor);
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.upgrade_bench.tint_new"), COL_W),
                COL_X, CMP_NEW_LABEL_Y, ZenkaiTechPalette.CYAN_HI);

        for (int i = 0; i < PRESETS.length; i++) {
            int px = presetX(i), py = presetY(i);
            g.fill(px - 1, py - 1, px + PRESET_SZ + 1, py + PRESET_SZ + 1, ZenkaiTechPalette.STEEL_DARK);
            g.fill(px, py, px + PRESET_SZ, py + PRESET_SZ, 0xFF000000 | PRESETS[i]);
        }

        // Solo la FE: lo que pide cada tinte ya se lee bajo su hueco (×N), y repetirlo aquí era el mismo dato dos veces.
        ScouterTintCost.Quote q = ScouterTintCost.get().quote(tintColor);
        boolean power = creative() || menu.energy() >= q.energy();
        PanelText.rightOnDark(g, font, Component.literal(ZenkaiNumbers.screen((long) q.energy()) + " FE"),
                TINT_X1 - PAD, PRICE_Y, power ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN);
    }

    /** Muestras en 2x2 dentro de la columna lateral. */
    private static int presetX(int i) { return PRESET_X + (i % 2) * PRESET_STEP_X; }
    private static int presetY(int i) { return PRESET_Y + (i / 2) * PRESET_STEP_Y; }

    /** Color que el scouter del banco lleva ahora (el de fábrica si no está teñido). */
    private int currentTint() {
        return DyedItemColor.getOrDefault(menu.scouter(), ScouterItem.DEFAULT_TINT) & 0xFFFFFF;
    }

    /** «×N» bajo cada hueco de tinte: cuántos pide el color elegido; verde si el hueco llega, rojo si no, gris si ninguno. */
    private void drawDyeNeeds(GuiGraphics g) {
        ScouterTintCost.Quote q = ScouterTintCost.get().quote(tintColor);
        boolean free = creative();
        for (int c = 0; c < 3; c++) {
            Slot sl = menu.slots.get(UpgradeBenchMenu.SLOT_DYE_FIRST + c);
            int need = q.need(c);
            int color = need == 0 ? ZenkaiTechPalette.MUTED_ON_CHASSIS
                    : free || q.hasChannel(menu.benchContainer(), c) ? ZenkaiTechPalette.OK_ON_CHASSIS
                    : ZenkaiTechPalette.DENIED_ON_CHASSIS;
            PanelText.centeredOnPanel(g, font, Component.literal(need == 0 ? "—" : "×" + ZenkaiNumbers.screen((long) need)),
                    sl.x + 8, sl.y + 19, color);
        }
    }

    /** Hueco de tinte vacío bajo el cursor: qué tinte va y cuántos pide el color. */
    private void drawDyeTip(GuiGraphics g, int mouseX, int mouseY, int lmx, int lmy) {
        ScouterTintCost.Quote q = ScouterTintCost.get().quote(tintColor);
        for (int c = 0; c < 3; c++) {
            Slot sl = menu.slots.get(UpgradeBenchMenu.SLOT_DYE_FIRST + c);
            if (!sl.getItem().isEmpty() || !inside(lmx, lmy, sl.x, sl.y, 16, 16)) continue;
            drawTooltip(g, mouseX, mouseY, List.of(
                    new TipLine(DYE_GHOSTS[c], DYE_GHOSTS[c].getHoverName().copy().withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.upgrade_bench.dye_slot.desc",
                            ZenkaiNumbers.screen((long) q.need(c))).withStyle(ChatFormatting.GRAY))));
            return;
        }
    }

    private boolean canPayTint() {
        if (!tintOpen || minecraft == null || minecraft.player == null) return false;
        if (creative()) return true;
        ScouterTintCost.Quote q = ScouterTintCost.get().quote(tintColor);
        return q.canAfford(menu.benchContainer()) && menu.energy() >= q.energy();
    }

    @Override
    public void removed() {
        super.removed();
        rememberPicked();
        menu.setTintMode(false);
        UpgradeBenchRenderer.previewTint = -1;
    }

    /** Guarda el color del picker en la config (solo si cambió: cada guardado reescribe el archivo). */
    private static void rememberPicked() {
        if (lastPicked >= 0 && lastPicked != ClientConfig.scouterLastTint()) ClientConfig.setScouterLastTint(lastPicked);
    }
}
