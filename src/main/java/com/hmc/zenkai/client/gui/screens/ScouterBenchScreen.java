package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.BenchPlusButton;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.ScouterBenchMenu;
import com.hmc.zenkai.client.gui.widgets.ColorPickerWidget;
import com.hmc.zenkai.client.render_and_model_entities.blockentity.ScouterBenchRenderer;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.blockentity.PauseReason;
import com.hmc.zenkai.content.blockentity.ScouterBenchBlockEntity;
import com.hmc.zenkai.content.item.ScouterItem;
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
 * GUI del banco de scouter, rehecha en P6.3 (2026-11-29, maqueta aprobada por el usuario) con la carcasa común de las
 * máquinas (fondo: tools/gen_scouter_bench_screen.py, sacado de energy_generator.png).
 *
 * TRES ZONAS, de izquierda a derecha:
 *   - barra de FE ancha (x=18), como el generador y el Triturador: verde trabajando, roja si el trabajo espera corriente;
 *   - columna de mando: el scouter que se trabaja, su barra de avance, «EQUIPAR» con los huecos de curio y casco, el botón
 *     de tinte y UN botón de acción que cambia según el momento («Reparar» con el scouter roto, «Cancelar» con un trabajo
 *     en marcha, oculto si no hace falta). Antes había dos botones fijos y uno siempre estaba apagado;
 *   - pantalla oscura de mejoras: una fila por mejora con su VALOR actual (48 m, 50K, SÍ/NO), sus segmentos y su «+»; la
 *     fila que se instala se resalta y cambia sus segmentos por la barra del trabajo. Al pie, una tira de estado.
 * La placa clara de resumen del diseño viejo desaparece: repetía lo que ahora dice cada fila.
 *
 * El panel del tinte ocupa la pantalla de mejoras (como antes) y sus dos botones toman el sitio del botón de acción. Desde el
 * 2026-11-29 el tinte es RGB con tres tintes (rojo, verde, azul) en tres huecos que sustituyen a los de equipar mientras el
 * panel está abierto; cada canal pide su tinte en proporción (ScouterTintCost). En creativo el banco no cobra nada.
 */
public class ScouterBenchScreen extends TechPanelScreen<ScouterBenchMenu> {

    /** Máquina con dueño: el dueño ve el botón del candado (P6.2, TechPanelScreen). */
    @Override protected boolean lockable() { return true; }

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/scouter_bench.png");
    private static final ResourceLocation SLOT_BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_scouter_slot.png");
    private static final ResourceLocation CURIOS_BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_curios_slot.png");
    private static final ResourceLocation TINT_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/buttons/btn_tint.png");

    // ── Layout (coordenadas del PNG; las ranuras viven en ScouterBenchMenu) ────

    /** Barra de FE: el interior del canal horneado de la carcasa (el mismo que el del generador). */
    private static final int EN_X = 18, EN_Y = 32, EN_W = 16, EN_H = 104;

    /** Columna de mando. */
    private static final int BENCH_SLOT_X = 63, BENCH_SLOT_Y = 33;
    private static final int PROG_X = 45, PROG_Y = 55, PROG_W = 52, PROG_H = 4;
    private static final int EQUIP_CX = 71, EQUIP_Y = 64;
    private static final int TINT_BTN_X = 63, TINT_BTN_Y = 98;
    private static final int ACT_X = 42, ACT_W = 58, ACT_H = 16;
    private static final int ACT_Y = 120, TINT_APPLY_Y = 103, TINT_RESET_Y = 121;

    /** Pantalla de mejoras: interior del panel horneado (104,29)-(246,141). */
    private static final int ROW_LEFT = 107, ROW_RIGHT = 243;
    private static final int ROW_Y0 = 32, ROW_H = 16;
    private static final int NAME_X = 110, VALUE_RIGHT = 220, PLUS_X = 224;
    private static final int SEG_W = 7, SEG_H = 4, SEG_Y_OFF = 11;
    private static final int STRIP_X = 110, STRIP_Y = 130, STRIP_W = 132;

    private static final int INV_LABEL_X = 47, INV_LABEL_Y = 157;

    /** Fondo de la fila que se está instalando. */
    private static final int JOB_ROW_BG = 0xFF1C3C4A;

    // ── Popup de tinte (dentro de la pantalla de mejoras) ────────────────────
    private static final int TINT_X0 = 106, TINT_Y0 = 31, TINT_X1 = 244, TINT_Y1 = 139;
    /** El picker mide 118x98 fijos: de 32 a 130, y el precio va debajo en una línea. */
    private static final int PICKER_X = 107, PICKER_Y = 32;
    private static final int PRESET_X = 229, PRESET_Y = 34, PRESET_SZ = 12, PRESET_GAP = 14;
    private static final int PRICE_Y = 131;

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
    /** Texto entero de la tira de estado cuando no cabe (null si cabe): su tooltip. */
    @Nullable private Component stripOverflow;

    /** Molde del pozo de ranura: el primer hueco del inventario del propio fondo (mismo bisel que los horneados). */
    private static final int WELL_U = 46, WELL_V = 169;
    /** Siluetas de los huecos de tinte vacíos (los tintes vanilla, apagados). */
    private static final ItemStack[] DYE_GHOSTS = {
            new ItemStack(net.minecraft.world.item.Items.RED_DYE),
            new ItemStack(net.minecraft.world.item.Items.GREEN_DYE),
            new ItemStack(net.minecraft.world.item.Items.BLUE_DYE) };
    private static final String[] DYE_LETTERS = { "R", "G", "B" };
    private ColorPickerWidget picker;
    private TechButton tintConfirm, tintReset;

    private final List<BenchPlusButton> plusButtons = new ArrayList<>();
    /** «Reparar» o «Cancelar» según el momento (ver refresh). */
    private TechButton actionButton;
    private boolean actionIsCancel;

    public ScouterBenchScreen(ScouterBenchMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override
    protected ResourceLocation background() { return BG; }

    @Override
    protected void init() {
        super.init();

        plusButtons.clear();
        ScouterUpgrade[] all = ScouterUpgrade.values();
        for (int i = 0; i < all.length; i++) {
            final int ordinal = i;
            BenchPlusButton b = new BenchPlusButton(leftPos + PLUS_X, topPos + ROW_Y0 + i * ROW_H, () -> press(ordinal));
            plusButtons.add(b);
            addRenderableWidget(b);
        }

        actionButton = new TechButton(leftPos + ACT_X, topPos + ACT_Y, ACT_W, ACT_H,
                Component.translatable("screen.zenkai.scouter_bench.repair"), TechButton.Kind.PRIMARY,
                () -> press(actionIsCancel ? ScouterBenchMenu.BTN_CANCEL : ScouterBenchMenu.BTN_REPAIR));
        addRenderableWidget(actionButton);

        refresh();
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
        if (tintOpen) {
            for (int i = 0; i < PRESETS.length; i++) {
                int py = PRESET_Y + i * PRESET_GAP;
                if (inside(lmx, lmy, PRESET_X, py, PRESET_SZ, PRESET_SZ)) {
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
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    /** Mismo motivo: hay que soltar el arrastre del picker o se queda enganchado. */
    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (tintOpen && picker != null) picker.mouseReleased(mx, my, button);
        return super.mouseReleased(mx, my, button);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    /** Único sitio que decide qué botón está vivo y qué dice. Se recalcula cada tick desde el slot. */
    private void refresh() {
        ItemStack s = menu.scouter();
        boolean hasScouter = !s.isEmpty();
        boolean broken = hasScouter && ScouterStacks.isBroken(s);
        boolean working = menu.isWorking();
        ScouterUpgrades up = ScouterStacks.upgrades(s);

        // Con el picker abierto los «+» se OCULTAN, no solo se apagan: viven encima de la pantalla de mejoras, que es
        // justo donde se dibuja el panel del tinte. Al máximo también se ocultan: no queda nada que comprar.
        ScouterUpgrade[] all = ScouterUpgrade.values();
        for (int i = 0; i < all.length; i++) {
            BenchPlusButton b = plusButtons.get(i);
            boolean maxed = hasScouter && up.nextLevel(all[i]) < 0;
            b.visible = !tintOpen && !maxed;
            b.active = !tintOpen && hasScouter && !broken && !working && canBuy(s, all[i]);
        }

        // Botón de acción: cancelar manda (un trabajo en marcha, también una reparación); si no, reparar con el scouter
        // roto; si no, nada que hacer y no se enseña.
        actionIsCancel = working;
        actionButton.visible = !tintOpen && (working || broken);
        actionButton.active = actionButton.visible;
        actionButton.setMessage(Component.translatable(working ? "screen.zenkai.cancel" : "screen.zenkai.scouter_bench.repair"));
        if (tintConfirm != null) tintConfirm.active = canPayTint();
        menu.setTintMode(tintOpen);
    }

    /** En creativo el banco no cobra (pedido del usuario, 2026-11-29): los requisitos se enseñan, pero no hacen falta. */
    private boolean creative() {
        return minecraft != null && minecraft.player != null && minecraft.player.isCreative();
    }

    private boolean canBuy(ItemStack s, ScouterUpgrade u) {
        int next = ScouterStacks.upgrades(s).nextLevel(u);
        if (next < 0) return false;
        if (minecraft == null || minecraft.player == null) return false;
        if (creative()) return true;
        return ScouterUpgradeCost.forLevel(u, next).canAfford(minecraft.player.getInventory());
    }

    // ── Fondo ────────────────────────────────────────────────────────────────

    @Override
    protected void renderBg(@NotNull GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        super.renderBg(g, partialTick, mouseX, mouseY);

        // Fantasmas de hueco vacío. NO van horneados en scouter_bench.png porque el fondo no
        // sabe si el hueco está ocupado: pintados ahí, asomarían por detrás del scouter
        // puesto. El del casco no está aquí — lo dibuja vanilla desde Slot.setBackground.
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 1f);
        if (menu.scouter().isEmpty()) {
            g.blit(SLOT_BG, leftPos + BENCH_SLOT_X, topPos + BENCH_SLOT_Y, 0, 0, 16, 16, 16, 16);
        }
        // Pozos de los huecos que cambian de sitio o de número (curio, casco y los tres de tinte): solo los activos. Sin
        // Curios no hay pozo de curio y el casco va centrado; con el panel del tinte salen los tres de tinte en su lugar.
        for (int i = ScouterBenchMenu.SLOT_CURIOS; i < ScouterBenchMenu.INV_FIRST; i++) {
            Slot sl = menu.slots.get(i);
            if (sl.isActive()) g.blit(BG, leftPos + sl.x - 1, topPos + sl.y - 1, WELL_U, WELL_V, 18, 18, PANEL_W, PANEL_H);
        }
        Slot curios = menu.slots.get(ScouterBenchMenu.SLOT_CURIOS);
        if (curios.isActive() && curios.getItem().isEmpty()) {
            g.blit(CURIOS_BG, leftPos + curios.x, topPos + curios.y, 0, 0, 16, 16, 16, 16);
        }
        if (tintOpen) {
            for (int c = 0; c < 3; c++) {
                Slot sl = menu.slots.get(ScouterBenchMenu.SLOT_DYE_FIRST + c);
                if (!sl.getItem().isEmpty()) continue;
                int x = leftPos + sl.x, y = topPos + sl.y;
                g.renderFakeItem(DYE_GHOSTS[c], x, y);
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);   // el ítem falso se pinta adelantado: el velo va delante de él
                g.fill(x, y, x + 16, y + 16, 0x80D9D7D0);
                g.pose().popPose();
            }
        }

        // El panel del tinte va AQUÍ y no en renderLabels. El orden de vanilla es
        // renderBg -> widgets -> slots -> renderLabels, así que pintarlo en renderLabels lo
        // dejaba por ENCIMA del picker, que es un widget.
        if (tintOpen) {
            g.fill(leftPos + TINT_X0, topPos + TINT_Y0, leftPos + TINT_X1, topPos + TINT_Y1, ZenkaiTechPalette.TOOLTIP_BG);
        } else {
            drawRowBackgrounds(g);
        }
    }

    /**
     * Bandas alternas y fondo de la fila que se instala. Van en renderBg (coordenadas absolutas) y no con el texto de la
     * fila: renderLabels pinta DESPUÉS de los widgets, y el fondo opaco de la fila del trabajo tapaba su «+».
     */
    private void drawRowBackgrounds(GuiGraphics g) {
        int n = ScouterUpgrade.values().length;
        for (int i = 0; i < n; i++) {
            int y = topPos + ROW_Y0 + i * ROW_H;
            boolean installing = menu.isWorking() && menu.job() == i;
            if (installing) g.fill(leftPos + ROW_LEFT, y, leftPos + ROW_RIGHT, y + ROW_H, JOB_ROW_BG);
            else if ((i & 1) == 1) g.fill(leftPos + ROW_LEFT, y, leftPos + ROW_RIGHT, y + ROW_H, ZenkaiTechPalette.ROW_BAND);
        }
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

        drawBar(g, PROG_X, PROG_Y, PROG_W, PROG_H, menu.progressFraction());
        PanelText.centeredOnPanel(g, font, Component.translatable(
                        tintOpen ? "screen.zenkai.scouter_bench.dyes" : "screen.zenkai.scouter_bench.equip"),
                EQUIP_CX, EQUIP_Y, ZenkaiTechPalette.MUTED_ON_CHASSIS);
        if (tintOpen) drawDyeNeeds(g);
        if (!tintOpen) drawTintButton(g, localMouseX(mouseX), localMouseY(mouseY));

        if (tintOpen) {
            drawTintPanel(g);
        } else {
            drawRows(g);
            drawStrip(g);
            // El velo va aquí y no en renderBg porque los ítems de los slots se dibujan ENTRE
            // renderBg y renderLabels: pintado antes, quedaría debajo del propio ítem.
            ScouterUpgrade hovered = hoveredUpgrade(localMouseX(mouseX), localMouseY(mouseY));
            if (hovered != null) highlightMaterials(g, hovered);
        }

        // Publica el color de vista previa para el renderer del bloque. -1 = sin preview.
        ScouterBenchRenderer.previewTint = tintOpen ? tintColor : -1;
    }

    /** Una fila por mejora: nombre, valor actual a la derecha, segmentos debajo (o la barra del trabajo si se instala). */
    private void drawRows(GuiGraphics g) {
        ItemStack s = menu.scouter();
        boolean empty = s.isEmpty();
        ScouterUpgrades up = ScouterStacks.upgrades(s);
        ScouterUpgrade[] all = ScouterUpgrade.values();

        for (int i = 0; i < all.length; i++) {
            ScouterUpgrade u = all[i];
            int y = ROW_Y0 + i * ROW_H;
            boolean installing = menu.isWorking() && menu.job() == i;

            int lvl = empty ? 0 : up.level(u);
            boolean maxed = !empty && lvl >= u.maxLevel();

            Component value = empty ? Component.literal("—") : valueOf(u, lvl);
            int valueColor = empty ? ZenkaiTechPalette.DIM_ON_SCREEN
                    : u.isBinary() ? (lvl > 0 ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN)
                    : ZenkaiTechPalette.TEXT_ON_SCREEN;
            PanelText.rightOnDark(g, font, value, VALUE_RIGHT, y + 2, valueColor);

            String name = Component.translatable(u.nameKey()).getString().toUpperCase(Locale.ROOT);
            int nameColor = empty ? ZenkaiTechPalette.DIM_ON_SCREEN
                    : maxed ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN;
            int nameW = VALUE_RIGHT - font.width(value) - 4 - NAME_X;
            PanelText.onDark(g, font, PanelText.fit(font, Component.literal(name), nameW), NAME_X, y + 2, nameColor);

            if (installing) {
                drawBar(g, NAME_X, y + SEG_Y_OFF + 1, VALUE_RIGHT - NAME_X, 2, menu.progressFraction());
            } else {
                drawSegments(g, NAME_X, y + SEG_Y_OFF, u.maxLevel(), lvl, SEG_W, SEG_H, empty);
            }
        }
    }

    /** Valor de una mejora a su nivel: el alcance en metros, el tope de PL (∞ al máximo) o SÍ/NO. */
    private static Component valueOf(ScouterUpgrade u, int lvl) {
        return switch (u) {
            case RANGE -> Component.translatable("screen.zenkai.scouter_bench.range_value",
                    ZenkaiNumbers.screen((long) ScouterUpgrade.rangeFor(lvl)));
            case PL_CAP -> Component.literal(lvl >= u.maxLevel() ? "∞" : ZenkaiNumbers.screen(ScouterUpgrade.plCapFor(lvl)));
            default -> Component.translatable(lvl > 0 ? "screen.zenkai.scouter_bench.yes" : "screen.zenkai.scouter_bench.no");
        };
    }

    /** Tira al pie de la pantalla: qué hace el banco o qué hace falta para empezar. */
    private void drawStrip(GuiGraphics g) {
        ItemStack s = menu.scouter();
        Component text;
        int color;
        if (menu.isWorking()) {
            if (menu.isPaused()) {
                text = Component.translatable(menu.pauseReason().langKey());
                color = ZenkaiTechPalette.DENIED_ON_SCREEN;
            } else {
                String key = menu.job() == ScouterBenchBlockEntity.JOB_REPAIR
                        ? "screen.zenkai.scouter_bench.repairing_left" : "screen.zenkai.scouter_bench.installing_left";
                text = Component.literal(Component.translatable(key, menu.secondsLeft()).getString().toUpperCase(Locale.ROOT));
                color = ZenkaiTechPalette.CYAN_HI;
            }
        } else if (s.isEmpty()) {
            text = Component.translatable("screen.zenkai.scouter_bench.insert_hint");
            color = ZenkaiTechPalette.DIM_ON_SCREEN;
        } else if (ScouterStacks.isBroken(s)) {
            text = Component.translatable("screen.zenkai.scouter_bench.broken_hint");
            color = ZenkaiTechPalette.DENIED_ON_SCREEN;
        } else {
            text = Component.translatable("screen.zenkai.scouter_bench.idle_hint");
            color = ZenkaiTechPalette.DIM_ON_SCREEN;
        }
        stripOverflow = PanelText.overflows(font, text, STRIP_W) ? text : null;
        PanelText.onDark(g, font, PanelText.fit(font, text, STRIP_W), STRIP_X, STRIP_Y, color);
    }

    /** Nombre de lo que se está haciendo, sin verbo. */
    private Component jobName() {
        int job = menu.job();
        if (job == ScouterBenchBlockEntity.JOB_REPAIR) {
            return Component.translatable("screen.zenkai.scouter_bench.repair");
        }
        ScouterUpgrade[] all = ScouterUpgrade.values();
        if (job >= 0 && job < all.length) return Component.translatable(all[job].nameKey());
        return Component.empty();
    }

    /** Velo cian sobre los slots del inventario que contienen material de esta mejora. */
    private void highlightMaterials(GuiGraphics g, ScouterUpgrade u) {
        ItemStack s = menu.scouter();
        if (s.isEmpty()) return;

        int next = ScouterStacks.upgrades(s).nextLevel(u);
        if (next < 0) return;

        ScouterUpgradeCost cost = ScouterUpgradeCost.forLevel(u, next);
        if (cost.materials().isEmpty()) return;

        for (int i = ScouterBenchMenu.INV_FIRST; i < ScouterBenchMenu.INV_END; i++) {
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
                || inside(lmx, lmy, PROG_X - 1, PROG_Y - 1, PROG_W + 2, PROG_H + 2)
                || inside(lmx, lmy, EN_X - 1, EN_Y - 1, EN_W + 2, EN_H + 2)) {
            drawTooltip(g, mouseX, mouseY, statusTip());
            return;
        }
        if (actionButton != null && actionButton.visible && !actionIsCancel && actionButton.isMouseOver(mouseX, mouseY)) {
            drawTooltip(g, mouseX, mouseY, repairTip());
            return;
        }
        if (tintOpen) {
            drawDyeTip(g, mouseX, mouseY, lmx, lmy);
            return;   // el panel tapa la lista: nada más que explicar debajo
        }
        // Texto cortado de la tira de estado: entero al pasar el ratón (pedido del usuario, 2026-11-29).
        if (stripOverflow != null && inside(lmx, lmy, STRIP_X, STRIP_Y - 1, STRIP_W, 10)) {
            drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(stripOverflow)));
            return;
        }

        ScouterUpgrade u = hoveredUpgrade(lmx, lmy);
        if (u != null) {
            drawTooltip(g, mouseX, mouseY, upgradeTip(u));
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
        int[] indices = { ScouterBenchMenu.SLOT_BENCH, ScouterBenchMenu.SLOT_CURIOS, ScouterBenchMenu.SLOT_HELMET };
        String[] keys = { "screen.zenkai.scouter_bench.slot.bench",
                "screen.zenkai.scouter_bench.slot.curios",
                "screen.zenkai.scouter_bench.slot.helmet" };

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

    /** Qué mejora está bajo el cursor, en coordenadas LOCALES del panel. */
    @Nullable
    private ScouterUpgrade hoveredUpgrade(int lmx, int lmy) {
        if (lmx < ROW_LEFT || lmx >= PLUS_X) return null;   // el «+» tiene su propio clic
        ScouterUpgrade[] all = ScouterUpgrade.values();
        for (int i = 0; i < all.length; i++) {
            int y = ROW_Y0 + i * ROW_H;
            if (lmy >= y && lmy < y + ROW_H) return all[i];
        }
        return null;
    }

    private List<TipLine> upgradeTip(ScouterUpgrade u) {
        ItemStack s = menu.scouter();
        List<TipLine> lines = new ArrayList<>();
        lines.add(TipLine.of(Component.translatable(u.nameKey()).withStyle(ChatFormatting.BOLD)));
        lines.add(TipLine.of(Component.translatable(u.descKey()).withStyle(ChatFormatting.GRAY)));

        int next = s.isEmpty() ? 1 : ScouterStacks.upgrades(s).nextLevel(u);
        if (next < 0) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.maxed").withStyle(ChatFormatting.AQUA)));
            return lines;
        }

        lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.cost", next)
                .withStyle(ChatFormatting.DARK_GRAY)));
        if (creative()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.creative_free")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)));
        }
        ScouterUpgradeCost cost = ScouterUpgradeCost.forLevel(u, next);
        for (ScouterUpgradeCost.Material m : cost.materials()) {
            lines.add(materialLine(m));
        }
        if (cost.energy() > 0) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.energy",
                    ZenkaiNumbers.exact((long) cost.energy()) + " FE").withStyle(ChatFormatting.DARK_GRAY)));
        }
        return lines;
    }

    /**
     * Coste de reparar. Solo se enseña con el botón visible en modo «Reparar», o sea con el
     * scouter roto: el precio responde a «¿por qué sigue apagado?».
     */
    private List<TipLine> repairTip() {
        List<TipLine> lines = new ArrayList<>();
        lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.repair").withStyle(ChatFormatting.BOLD)));
        if (creative()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.creative_free")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)));
        }
        ScouterRepairCost repair = ScouterRepairCost.get();
        for (ScouterUpgradeCost.Material m : repair.materials()) {
            lines.add(materialLine(m));
        }
        // La FE se colorea con el mismo criterio que los materiales: verde si el búfer llega, rojo si no.
        boolean power = menu.energy() >= repair.energy();
        lines.add(TipLine.of(Component.literal(ZenkaiNumbers.exact((long) repair.energy()) + " FE")
                .withStyle(power ? ChatFormatting.GREEN : ChatFormatting.RED)));
        return lines;
    }

    /** Por qué el botón de tinte está apagado, que es lo único que hace falta explicar. */
    private List<TipLine> tintButtonTip() {
        List<TipLine> lines = new ArrayList<>();
        lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.tint").withStyle(ChatFormatting.BOLD)));

        ItemStack s = menu.scouter();
        if (s.isEmpty()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.insert_hint")
                    .withStyle(ChatFormatting.GRAY)));
        } else if (ScouterStacks.isBroken(s)) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.tint_damaged")
                    .withStyle(ChatFormatting.RED)));
        } else if (menu.isWorking()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.working")
                    .withStyle(ChatFormatting.GRAY)));
        }
        return lines;
    }

    /** Estado del banco, colgado del piloto, de la barra de avance y de la de energía. */
    private List<TipLine> statusTip() {
        List<TipLine> lines = new ArrayList<>();

        lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.energy_title").withStyle(ChatFormatting.BOLD)));
        lines.add(TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.energy()) + " / "
                + ZenkaiNumbers.exact((long) menu.energyCapacity()) + " FE").withStyle(ChatFormatting.GRAY)));

        if (!menu.isWorking()) {
            lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.idle").withStyle(ChatFormatting.DARK_GRAY)));
            return lines;
        }

        lines.add(TipLine.of(Component.translatable("screen.zenkai.scouter_bench.installing", jobName().getString())));
        PauseReason r = menu.pauseReason();
        lines.add(r.isPaused()
                ? TipLine.of(Component.translatable(r.langKey()).withStyle(ChatFormatting.RED))
                : TipLine.of(Component.translatable("screen.zenkai.scouter_bench.remaining", menu.secondsLeft())
                .withStyle(ChatFormatting.GRAY)));
        return lines;
    }

    /** "4x Iron Ingot" con su icono, en verde si lo tienes y en rojo si no. Si el material es
     *  un TAG con varios items válidos, icono y nombre van ROTANDO cada segundo entre ellos
     *  (mismo ritmo que usa vanilla en las tiras fantasma del libro de recetas) — mostrar
     *  siempre el primero de la lista daría a entender que ese ítem concreto es el único que
     *  vale, cuando el coste en realidad acepta el tag entero. */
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
                .noFrame();
        addRenderableWidget(picker);

        // Toman el sitio del botón de acción y del botón de tinte, ocultos mientras: dos flujos que nunca coexisten.
        tintConfirm = new TechButton(leftPos + ACT_X, topPos + TINT_APPLY_Y, ACT_W, ACT_H,
                Component.translatable("screen.zenkai.scouter_bench.tint_apply"), TechButton.Kind.PRIMARY,
                this::confirmTint);
        tintReset = new TechButton(leftPos + ACT_X, topPos + TINT_RESET_Y, ACT_W, ACT_H,
                Component.translatable("screen.zenkai.scouter_bench.tint_reset"), TechButton.Kind.SECONDARY,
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
        return !tintOpen && !s.isEmpty() && !ScouterStacks.isBroken(s) && !menu.isWorking();
    }

    /**
     * Presets y precio. El FONDO no está aquí: lo pinta renderBg, o taparía al picker.
     * Los presets van en COLUMNA a la derecha del picker; el precio, en una línea debajo.
     */
    private void drawTintPanel(GuiGraphics g) {
        for (int i = 0; i < PRESETS.length; i++) {
            int py = PRESET_Y + i * PRESET_GAP;
            g.fill(PRESET_X - 1, py - 1, PRESET_X + PRESET_SZ + 1, py + PRESET_SZ + 1, ZenkaiTechPalette.STEEL_DARK);
            g.fill(PRESET_X, py, PRESET_X + PRESET_SZ, py + PRESET_SZ, 0xFF000000 | PRESETS[i]);
        }

        // Precio en vivo, en una sola línea: un trozo por canal (R, G, B) y la FE, cada uno en verde si llega y en rojo si
        // no. Los tintes salen de los tres huecos del banco, no del inventario.
        ScouterTintCost.Quote q = ScouterTintCost.get().quote(tintColor);
        boolean free = creative();
        int x = TINT_X0 + 3;
        for (int c = 0; c < 3; c++) {
            boolean ok = free || q.hasChannel(menu.benchContainer(), c);
            Component part = Component.literal(DYE_LETTERS[c] + " " + ZenkaiNumbers.screen((long) q.need(c)));
            PanelText.onDark(g, font, part, x, PRICE_Y, q.need(c) == 0 ? ZenkaiTechPalette.DIM_ON_SCREEN
                    : ok ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN);
            x += font.width(part) + 8;
        }
        boolean power = free || menu.energy() >= q.energy();
        PanelText.rightOnDark(g, font, Component.literal(ZenkaiNumbers.screen((long) q.energy()) + " FE"),
                TINT_X1 - 3, PRICE_Y, power ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN);
    }

    /** «×N» bajo cada hueco de tinte: cuántos pide el color elegido; verde si el hueco llega, rojo si no, gris si ninguno. */
    private void drawDyeNeeds(GuiGraphics g) {
        ScouterTintCost.Quote q = ScouterTintCost.get().quote(tintColor);
        boolean free = creative();
        for (int c = 0; c < 3; c++) {
            Slot sl = menu.slots.get(ScouterBenchMenu.SLOT_DYE_FIRST + c);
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
            Slot sl = menu.slots.get(ScouterBenchMenu.SLOT_DYE_FIRST + c);
            if (!sl.getItem().isEmpty() || !inside(lmx, lmy, sl.x, sl.y, 16, 16)) continue;
            drawTooltip(g, mouseX, mouseY, List.of(
                    new TipLine(DYE_GHOSTS[c], DYE_GHOSTS[c].getHoverName().copy().withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.scouter_bench.dye_slot.desc",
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
        ScouterBenchRenderer.previewTint = -1;
    }

    /** Guarda el color del picker en la config (solo si cambió: cada guardado reescribe el archivo). */
    private static void rememberPicked() {
        if (lastPicked >= 0 && lastPicked != ClientConfig.scouterLastTint()) ClientConfig.setScouterLastTint(lastPicked);
    }
}
