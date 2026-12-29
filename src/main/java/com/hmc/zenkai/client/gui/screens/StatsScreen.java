package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.feature.mastery.MasteryEffects;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.StatBar;
import com.hmc.zenkai.client.gui.StatsTips;
import com.hmc.zenkai.client.gui.TooltipText;
import com.hmc.zenkai.feature.alignment.AlignmentTier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.MutableComponent;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.buttons.MinusIconButton;
import com.hmc.zenkai.client.gui.buttons.PlusIconButton;
import com.hmc.zenkai.client.gui.buttons.TextOnlyButton;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.event.tick.KaiokenSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.RaceStatTable;
import com.hmc.zenkai.feature.StatSynergy;
import com.hmc.zenkai.feature.Style;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.KaiokenTier;
import com.hmc.zenkai.feature.forms.OverdriveTuning;
import com.hmc.zenkai.feature.ki.SetPowerPercentPacket;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.stats.RefundTpPacket;
import com.hmc.zenkai.feature.stats.SpendTpPacket;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pestaña PRINCIPAL del menú Zenkai.
 * ═══ REPARTO DE INFORMACIÓN ═══
 * El panel guarda lo que el jugador MANIPULA (atributos, TP, Ki Control) y lo que necesita ver
 * de un vistazo mientras lo manipula (poder, pools). Lo demás vive en dos popups laterales
 * que se abren a la vez y no tapan el panel:
 *   IZQUIERDA — STATS:      combate, movilidad, carga, inversión. Lo derivado de los números.
 *   DERECHA   — PROGRESIÓN: forma, maestría, kaioken, pasiva racial, alineamiento.
 * Esa segunda columna estaba antes en el tooltip del render, que desaparecía al mover el ratón:
 * era imposible mirar la maestría y el multiplicador a la vez que se decidía dónde gastar.
 * ═══ REGLA DE SOMBRA ═══
 * Sobre el beige del panel se dibuja SIN sombra y con la escala tierra de ZenkaiPalette; en los
 * popups, CON sombra y con la escala clara. Ver ZenkaiPalette.
 * ═══ SELECTOR DE PASO COMPARTIDO ═══
 * El multiplicador (x1 … x1000) gobierna el + Y el −. Es un solo control para una sola idea
 * ("de cuánto en cuánto me muevo"), y con dos selectores separados el jugador acabaría
 * comprando de cien en cien y devolviendo de uno en uno sin darse cuenta.
 */
public class StatsScreen extends ZenkaiMenuScreen {

    // Orden de atributos (MND al final)
    private static final List<ZenkaiAttributes> ORDER = List.of(
            ZenkaiAttributes.STRENGTH, ZenkaiAttributes.DEXTERITY, ZenkaiAttributes.CONSTITUTION,
            ZenkaiAttributes.WILLPOWER, ZenkaiAttributes.SPIRIT, ZenkaiAttributes.MIND
    );

    // ── Layout (verificado: el contenido acaba en 240 de 256) ────────────────
    /**
     * 15 y no 12. El marco de common_screen ocupa los ~8 px exteriores y su brillo llega un
     * poco más adentro, así que con 12 el contenido quedaba a 4 px del anillo y las barras de
     * pool y la de Ki Control parecían tocarlo. 15 deja 7 px de aire limpio por lado.
     */
    private static final int MARGIN      = 15;
    private static final int HEADER_Y    = CONTENT_TOP;        // 16
    private static final int HEADER_Y2   = HEADER_Y + 10;      // 26
    private static final int PL_Y        = HEADER_Y + 22;      // 38
    private static final int KI_BAR_Y    = PL_Y + 10;          // 48
    private static final int DIV_Y       = PL_Y + 20;          // 58
    private static final int ATTR_LABEL_Y= DIV_Y + 4;          // 62
    // Maqueta 2026-11-30 (aprobada): paso 19 y arranque en 76, así la lista (acaba en 183) cierra a la altura de
    // los botones Stats/Progress (184) en vez de quedarse 12 px corta contra el retrato.
    private static final int ATTR_Y0     = DIV_Y + 18;         // 76
    private static final int ATTR_STEP   = 19;
    private static final int BTN_W       = 12;

    // El retrato acaba 4 px antes del final del contenido (244), no EN él. En la versión
    // anterior llegaba justo a 244 y además el marco se dibujaba hacia fuera, así que los
    // anillos invadían el borde del panel y el personaje parecía pegado a la pared.
    // Columna derecha 145..241 (96 de ancho): sale del mismo margen (15) que la columna izquierda, y retrato,
    // botones Stats/Progress (46+4+46) y barra de Ki Control comparten borde izquierdo Y derecho.
    private static final int PREVIEW_X1  = 145, PREVIEW_X2 = 241;
    private static final int PREVIEW_Y1  = DIV_Y + 6;          // 64
    private static final int PREVIEW_Y2  = PREVIEW_Y1 + 104;   // 168
    private static final int POPUP_BTN_Y = PREVIEW_Y2 + 3;     // 171
    private static final int POPUP_BTN_H = 13;

    private static final int DIV2_Y      = 188;
    private static final int POOLS_Y     = 193;
    private static final int POOL_STEP   = 10;
    private static final int FOOT_DIV_Y  = 226;
    private static final int FOOT_Y      = 231;

    private static final int KI_BAR_W    = PREVIEW_X2 - PREVIEW_X1;   // 96: la misma columna que el retrato
    /** Escalón del arrastre de Ki Control. Coincide con el de la tecla de carga. */
    private static final int KI_STEP     = 5;
    /**
     * Suelo del % de Ki Control. NO es cero: setPowerPercent está definido sobre [0, techo] y
     * la tecla de carga nunca baja de ahí. La versión anterior de esta barra mapeaba el
     * arrastre sobre 0..100, así que dejaba llegar a 0 —un estado que el resto del juego no
     * produce— y comprimía el rango útil hasta hacerlo inservible: con Ki Control a nivel 0 el
     * techo es 50, o sea que mínimo y máximo coinciden y no hay NADA que arrastrar.
     */
    private static final int KI_MIN = 0;

    // Popups laterales
    private static final int POPUP_W = 136;
    private static final int POPUP_GAP = 8;
    private static final int PREY_BTN_H = 13;
    private int preyX = -1, preyY = -1;

    private boolean overPrey(double mx, double my) {
        return preyX >= 0 && mx >= preyX && mx < preyX + POPUP_W - 16 && my >= preyY && my < preyY + PREY_BTN_H;
    }

    private static final int[] TP_STEPS = {1, 10, 100, 1000};
    private int tpStepIndex = 0;

    private int tpcLabelX, tpcLabelY, tpcLabelW, tpcLabelH;
    private int plLabelX, plLabelY, plLabelW;
    private int tpFieldX, tpFieldY, tpFieldW;
    private int kiBarX, kiBarY;

    // STATIC a propósito: cada visita a la pestaña Stats (volver de otra pestaña, reabrir con
    // la tecla) crea una StatsScreen NUEVA (ver ZenkaiMenuScreen.createScreen) — con un campo
    // de instancia normal, los popups se "cerraban solos" cada vez que el jugador se iba y
    // volvía, aunque nunca hubiera pulsado el botón para cerrarlos. Con static sobreviven
    // mientras dure la sesión de cliente, y solo el propio jugador los cierra clicando de
    // nuevo el botón.
    private static boolean showStats = false;
    private static boolean showProgress = false;
    /**
     * Valor en curso del arrastre de Ki Control, o -1 si no se está arrastrando.
         * Es la FUENTE DE VERDAD mientras dura el gesto, en vez de escribir en el attachment y
     * dejar de releerlo. Con lo anterior, cualquier sync del servidor durante el arrastre
     * revertía el valor a mitad de gesto y la barra saltaba bajo el cursor; y peor, el estado
     * de la pantalla quedaba acoplado a que el render se saltara una lectura.
     */
    private int kiDrag = -1;

    private int getCurrentTpStep() { return TP_STEPS[tpStepIndex]; }
    private void cycleTpStep()     { tpStepIndex = (tpStepIndex + 1) % TP_STEPS.length; }

    private record AttrArea(ZenkaiAttributes attr, int x, int y, int w, int h) {
        boolean contains(int mx, int my) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    }
    private final List<AttrArea> attrAreas = new ArrayList<>();
    private final List<MinusIconButton> minusButtons = new ArrayList<>();
    private final List<PlusIconButton> plusButtons = new ArrayList<>();

    public StatsScreen() { super(Component.translatable("screen.zenkai.stats_screen.title")); }

    @Override protected ZenkaiTab currentTab() { return ZenkaiTab.STATS; }

    // ── Construcción ─────────────────────────────────────────────────────────

    @Override
    protected void initContent() {
        minusButtons.clear();
        plusButtons.clear();
        int x = panelLeft + MARGIN;
        int y = panelTop + ATTR_Y0;

        for (ZenkaiAttributes a : ORDER) {
            final String name = a.name();

            MinusIconButton minus = new MinusIconButton(x, y, () -> refund(name, getCurrentTpStep()));
            minusButtons.add(minus);
            addRenderableWidget(minus);

            // .disabledAsCross(): sin TP suficiente para el punto, se ve como una cruz oscura
            // en vez de solo un + atenuado — layoutSpendButtons() decide active/tooltip cada
            // frame, aquí solo se fija el MODO de "inactivo" (no cambia por frame).
            PlusIconButton plus = new PlusIconButton(x + BTN_W + 3, y,
                    () -> spend(name, getCurrentTpStep())).disabledAsCross();
            plusButtons.add(plus);
            addRenderableWidget(plus);
            y += ATTR_STEP;
        }

        // Pie: selector de paso.
        Font font = this.font;
        tpcLabelX = panelLeft + MARGIN;
        tpcLabelY = panelTop + FOOT_Y;
        tpcLabelW = font.width(Component.translatable("screen.zenkai.stats_screen.tpx", 1000));
        tpcLabelH = font.lineHeight;
        addRenderableWidget(new PlusIconButton(tpcLabelX + tpcLabelW - 50, tpcLabelY - 2, this::cycleTpStep));

        // Dos botones bajo el render, uno por popup. .selected(...) (barra bajo el texto, no
        // corchetes) porque a 45px de ancho el label con corchetes desborda el botón y se
        // solapa con el de al lado — mismo lenguaje visual que TabIconButton.selected.
        int bw = (PREVIEW_X2 - PREVIEW_X1 - 4) / 2;
        int bx = panelLeft + PREVIEW_X1;
        int by = panelTop + POPUP_BTN_Y;

        TextOnlyButton statsBtn = new TextOnlyButton(bx, by, bw, POPUP_BTN_H,
                Component.translatable("screen.zenkai.stats_screen.popup.stats"),
                () -> { showStats = !showStats; rebuildWidgets(); })
                .onPanel()
                .selected(showStats);
        statsBtn.setTooltip(Tooltip.create(
                Component.translatable("screen.zenkai.stats_screen.popup.stats.tooltip")));
        addRenderableWidget(statsBtn);

        TextOnlyButton progressBtn = new TextOnlyButton(bx + bw + 4, by, bw, POPUP_BTN_H,
                Component.translatable("screen.zenkai.stats_screen.popup.progress"),
                () -> { showProgress = !showProgress; rebuildWidgets(); })
                .onPanel()
                .selected(showProgress);
        progressBtn.setTooltip(Tooltip.create(
                Component.translatable("screen.zenkai.stats_screen.popup.progress.tooltip")));
        addRenderableWidget(progressBtn);

        kiBarX = panelLeft + BG_W - MARGIN - KI_BAR_W;
        kiBarY = panelTop + KI_BAR_Y;
    }

    private void spend(String attrName, int points) {
        PacketDistributor.sendToServer(new SpendTpPacket(attrName, points));
    }

    /** La cantidad va en el paquete y el bucle lo hace el servidor: con el paso a x1000, un
     *  paquete por punto serían mil mensajes por clic. Ver RefundTpPacket. */
    private void refund(String attrName, int points) {
        PacketDistributor.sendToServer(new RefundTpPacket(attrName, points));
    }

    private void layoutRefundButtons() {
        if (att == null) return;
        for (int i = 0; i < minusButtons.size() && i < ORDER.size(); i++) {
            minusButtons.get(i).active = att.refundable(ORDER.get(i)) > 0;
        }
    }

    /** El coste de un punto es el MISMO para los seis atributos (depende del total invertido,
     *  no del atributo — ver computeCurrentTpCost), salvo que ESE atributo en concreto ya esté
     *  en el tope: ahí previewTpCost() devuelve 0 para él aunque los demás cuesten TP de sobra.
     *  Por eso el coste se calcula POR ATRIBUTO aquí, no reutilizando computeCurrentTpCost(). */
    private void layoutSpendButtons() {
        if (att == null) return;
        for (int i = 0; i < plusButtons.size() && i < ORDER.size(); i++) {
            ZenkaiAttributes a = ORDER.get(i);
            PlusIconButton plus = plusButtons.get(i);
            int cost = att.previewTpCost(a, getCurrentTpStep());
            boolean atCap = cost <= 0;               // sin margen: ya en el tope global
            boolean canBuy = !atCap && att.getTP() >= cost;
            plus.active = canBuy;
            if (canBuy) {
                plus.setTooltip(null);
            } else {
                plus.setTooltip(Tooltip.create(Component.translatable(atCap
                        ? "screen.zenkai.stats_screen.attr.maxed"
                        : "screen.zenkai.stats_screen.attr.no_tp")));
            }
        }
    }

    // ── Ki Control arrastrable ───────────────────────────────────────────────

    private boolean overKiBar(double mx, double my) {
        return mx >= kiBarX - 2 && mx <= kiBarX + KI_BAR_W + 2
                && my >= kiBarY - 3 && my <= kiBarY + StatBar.H_WIDE + 3;
    }

    private int kiCap() {
        return att == null ? KI_MIN : Math.max(KI_MIN, Math.min(100, SkillEffects.maxPowerPercent(att)));
    }

    /** % que se está mostrando: el del arrastre si lo hay, el del personaje si no. */
    private int kiShown() {
        if (kiDrag >= 0) return kiDrag;
        return att == null ? KI_MIN : att.getPowerPercent();
    }

    /** Fracción 0..1 de un porcentaje DENTRO del rango útil [KI_MIN, cap]. */
    private float kiFraction(int pct) {
        int cap = kiCap();
        if (cap <= KI_MIN) return 1f;
        return Mth.clamp((pct - KI_MIN) / (float) (cap - KI_MIN), 0f, 1f);
    }

    /**
     * El arrastre recorre el rango ÚTIL [KI_MIN, cap], no 0..100.
         * Mapear sobre 0..100 desperdiciaba media barra en valores que el juego no acepta y hacía
     * que los escalones de 5 cayeran en menos de un píxel cada uno. Sobre el rango real, un
     * jugador con el techo al 80 % tiene siete escalones repartidos en 88 px: doce píxeles por
     * escalón, que sí se pueden apuntar.
     */
    private void applyKiDrag(double mouseX) {
        int cap = kiCap();
        if (cap <= KI_MIN) { kiDrag = KI_MIN; return; }

        float frac = Mth.clamp((float) (mouseX - kiBarX) / KI_BAR_W, 0f, 1f);
        int raw = Math.round(KI_MIN + frac * (cap - KI_MIN));
        kiDrag = Mth.clamp(Math.round(raw / (float) KI_STEP) * KI_STEP, KI_MIN, cap);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && showProgress && overPrey(mouseX, mouseY) && minecraft != null) {
            minecraft.setScreen(new MajinPreyScreen(this));
            return true;
        }
        // Con el techo al mínimo no hay nada que elegir: la barra no se agarra siquiera, para
        // que el jugador note que el límite es suyo y no un fallo del control.
        if (button == 0 && overKiBar(mouseX, mouseY) && kiCap() > KI_MIN) {
            applyKiDrag(mouseX);
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (kiDrag >= 0) { applyKiDrag(mouseX); return true; }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (kiDrag >= 0) {
            // UN solo paquete, al soltar. Durante el gesto el valor vive en kiDrag: mandar uno
            // por movimiento del ratón serían cien mensajes por arrastre.
            PacketDistributor.sendToServer(new SetPowerPercentPacket(kiDrag));
            if (att != null) att.setPowerPercent(kiDrag, kiCap());   // optimista
            kiDrag = -1;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    // ── Render ───────────────────────────────────────────────────────────────

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        if (mc.player == null) { super.render(g, mouseX, mouseY, partialTick); return; }
        att = mc.player.getData(ZenkaiDataAttachments.PLAYER_STATS.get());
        PlayerFormAttachment form = mc.player.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        layoutRefundButtons();
        layoutSpendButtons();

        super.render(g, mouseX, mouseY, partialTick);

        Font font = this.font;
        int left = panelLeft + MARGIN;
        int right = panelLeft + BG_W - MARGIN;

        ScreenTitle.drawAbovePanel(g, font, this.title, panelLeft + BG_W / 2, panelTop);

        // ══ Cabecera ══
        int col2 = panelLeft + 128;
        drawField(g, left, panelTop + HEADER_Y, "screen.zenkai.stats_screen.race",
                raceName(), ZenkaiPalette.OK_ON_PANEL);
        drawField(g, col2, panelTop + HEADER_Y, "screen.zenkai.stats_screen.style",
                styleName(), ZenkaiPalette.OK_ON_PANEL);
        drawField(g, left, panelTop + HEADER_Y2, "screen.zenkai.stats_screen.form",
                formNameShort(form.getFormId(), col2 - left - 4), ZenkaiPalette.SPECIAL_ON_PANEL);
        // En la cabecera va el nombre corto; el completo, con el color de la forma, al pasar el ratón.
        boolean overForm = mouseX >= left && mouseX < col2 - 4
                && mouseY >= panelTop + HEADER_Y2 && mouseY < panelTop + HEADER_Y2 + font.lineHeight;
        // Compacto en la cabecera ("982.1M"), exacto en el tooltip al pasar el ratón — mismo
        // reparto que ya usa el Power Level (renderPowerTooltip) para números grandes.
        Component tpLabel = Component.translatable("screen.zenkai.stats_screen.tp");
        Component tpValue = Component.literal(ZenkaiNumbers.format(att.getTP()));
        drawField(g, col2, panelTop + HEADER_Y2, "screen.zenkai.stats_screen.tp",
                tpValue, ZenkaiPalette.VALUE_ON_PANEL);
        tpFieldX = col2;
        tpFieldY = panelTop + HEADER_Y2;
        tpFieldW = font.width(tpLabel) + font.width(tpValue);

        renderPowerBlock(g, font, left, right);

        g.fill(left, panelTop + DIV_Y, right, panelTop + DIV_Y + 1, ZenkaiPalette.SEPARATOR);

        // ══ Atributos ══
        g.drawString(font, Component.translatable("screen.zenkai.stats_screen.attributes"),
                left, panelTop + ATTR_LABEL_Y, ZenkaiPalette.LABEL_ON_PANEL, false);

        attrAreas.clear();
        int ay = panelTop + ATTR_Y0 + 2;
        int ax = left + BTN_W * 2 + 8;
        for (ZenkaiAttributes a : ORDER) {
            int raw = att.getAttribute(a);
            // Puntos que no se compran: armadura imbuida y catálogo de presas del Majin.
            int arm = att.getArmorBonus(a) + att.getAbsorbBonus(a);
            int earned = a == ZenkaiAttributes.MIND ? att.flags().getEarnedMind() : 0;
            int eff = att.getEffectiveAttribute(a);
            // La forma se nota cuando el efectivo no es propios + armadura; sin forma, el bono de la armadura ya va en
            // el «+N» verde y repetir «150 (100) +50» solo metería ruido.
            boolean boosted = eff != raw + arm;
            // Compacto en cuanto los números crecen: con una transformación activa, el efectivo
            // y el crudo juntos ("921047 (200000)") se salían de la columna y quedaban debajo
            // del retrato. El valor exacto pasa al tooltip, que es donde se consulta y no donde
            // se ojea.
            Component line = boosted
                    ? getAttributeLabel(a, attrText(eff) + " (" + attrText(raw) + ")")
                    : getAttributeLabel(a, attrText(raw));

            // MND en déficit se ve en la LISTA, no solo en el tooltip: es un problema, y un
            // problema que hay que descubrir pasando el ratón por encima no está señalado.
            int color = (a == ZenkaiAttributes.MIND && att.mindFree() < 0)
                    ? ZenkaiPalette.DENIED_ON_PANEL
                    : boosted ? ZenkaiPalette.VALUE_ON_PANEL : ZenkaiPalette.LABEL_ON_PANEL;

            g.drawString(font, line, ax, ay, color, false);
            int lineW = font.width(line);
            // Bono de las armaduras imbuidas (Fase 5a): aparte y en verde, porque no son puntos comprados (no cuentan
            // en el coste de TP ni en el respec) y el jugador tiene que distinguirlos de un vistazo.
            // La mente ganada con hitos sale igual: tampoco se compra.
            if (arm + earned > 0) {
                String bonus = " +" + attrText(arm + earned);
                g.drawString(font, bonus, ax + lineW, ay, ZenkaiPalette.OK_ON_PANEL, false);
                lineW += font.width(bonus);
            }
            attrAreas.add(new AttrArea(a, ax, ay, lineW, font.lineHeight));
            ay += ATTR_STEP;
        }

        // ══ Render del jugador, con marco de tres anillos como el editor de técnicas ══
        int px1 = panelLeft + PREVIEW_X1, px2 = panelLeft + PREVIEW_X2;
        int py1 = panelTop + PREVIEW_Y1,  py2 = panelTop + PREVIEW_Y2;
        drawPortraitFrame(g, px1, py1, px2, py2);
        int ix1 = px1 + 3, iy1 = py1 + 3, ix2 = px2 - 3, iy2 = py2 - 3;
        g.enableScissor(ix1, iy1, ix2, iy2);
        InventoryScreen.renderEntityInInventoryFollowsMouse(
                g, ix1, iy1, ix2, iy2, 40, 0.0625f, (float) mouseX, (float) mouseY, mc.player);
        g.disableScissor();

        g.fill(left, panelTop + DIV2_Y, right, panelTop + DIV2_Y + 1, ZenkaiPalette.SEPARATOR);

        // ══ Pools ══
        renderPools(g, font, left, right, panelTop + POOLS_Y);

        g.fill(left, panelTop + FOOT_DIV_Y, right, panelTop + FOOT_DIV_Y + 1, ZenkaiPalette.SEPARATOR);

        // ══ Pie: paso + coste, en UNA línea ══
        g.drawString(font, Component.translatable("screen.zenkai.stats_screen.tpx", getCurrentTpStep()),
                tpcLabelX+20, tpcLabelY+1, ZenkaiPalette.LABEL_ON_PANEL, false);
        Component cost = Component.translatable("screen.zenkai.stats_screen.cost",
                ZenkaiNumbers.format(computeCurrentTpCost()));
        g.drawString(font, cost, right - font.width(cost), tpcLabelY,
                canAffordStep() ? ZenkaiPalette.VALUE_ON_PANEL : ZenkaiPalette.DENIED_ON_PANEL, false);

        // ══ Popups ══
        pendingTip = null;
        if (showStats)    renderPopup(g, font, true,  buildStatRows(),
                Component.translatable("screen.zenkai.stats_screen.popup.stats.title"), mouseX, mouseY);
        if (showProgress) renderPopup(g, font, false, buildProgressRows(form),
                Component.translatable("screen.zenkai.stats_screen.popup.progress"), mouseX, mouseY);

        // ══ Tooltips ══
        renderAttributeTooltip(g, mouseX, mouseY);
        renderTpStepTooltip(g, mouseX, mouseY);
        renderPowerTooltip(g, mouseX, mouseY);
        renderKiBarTooltip(g, mouseX, mouseY);
        renderTpFieldTooltip(g, mouseX, mouseY);
        if (overForm && form.activeDef() != null) {
            int color = formColor(form.activeDef());
            com.hmc.zenkai.client.gui.TooltipText.render(g, this.font,
                    formName(form.getFormId()).copy().withStyle(st -> st.withColor(color)), mouseX, mouseY);
        }
        if (pendingTip != null) {
            TooltipText.render(g, this.font, pendingTip, mouseX, mouseY);
        }
    }

    /**
     * Marco de tres anillos: el mismo lenguaje del panel y del editor de técnicas.
         * Los anillos se dibujan HACIA DENTRO y no hacia fuera, para que el rect que recibe esta
     * función sea el espacio total ocupado. Dibujándolos hacia fuera, el marco se comía los
     * píxeles de separación con el borde del panel y el retrato acababa pegado a él.
     */
    private void drawPortraitFrame(GuiGraphics g, int x1, int y1, int x2, int y2) {
        // Borde = placa de TP/MND del skill tree (2 px); el interior beige conserva su inset de 3 px
        // (el área del render no se mueve), así que el anillo de 1 px entre ambos va en BEIGE_DEEP.
        g.fill(x1 + 1, y1 + 1, x2 - 1, y2 - 1, ZenkaiPalette.BEIGE_DEEP);
        NineSlice.plateBorder(g, x1, y1, x2 - x1, y2 - y1);
    }

    /** Etiqueta en marrón + valor en color. Sin sombra: el panel es beige claro. */
    private void drawField(GuiGraphics g, int x, int y, String key, Component value, int valueColor) {
        Component label = Component.translatable(key);
        g.drawString(this.font, label, x, y, ZenkaiPalette.LABEL_ON_PANEL, false);
        g.drawString(this.font, value, x + this.font.width(label), y, valueColor, false);
    }

    // ── Bloque de poder ──────────────────────────────────────────────────────

    private void renderPowerBlock(GuiGraphics g, Font font, int left, int right) {
        long releasable = att.getShownReleasablePowerLevel();
        long apparent   = att.getShownApparentPowerLevel();
        int y = panelTop + PL_Y;

        Component label = Component.translatable("screen.zenkai.stats_screen.power_level");
        g.drawString(font, label, left, y, ZenkaiPalette.LABEL_ON_PANEL, false);

        Component value = Component.literal(ZenkaiNumbers.format(releasable));
        int vx = left + font.width(label);
        g.drawString(font, value, vx, y, ZenkaiPalette.VALUE_ON_PANEL, false);

        plLabelX = left;
        plLabelY = y;
        plLabelW = font.width(label) + font.width(value);

        // El aparente solo aparece cuando DIFIERE: si estás al tope, repetirlo es ruido.
        if (apparent != releasable) {
            Component ap = Component.literal(" (" + ZenkaiNumbers.format(apparent) + ")");
            g.drawString(font, ap, vx + font.width(value), y, ZenkaiPalette.MUTED_ON_PANEL, false);
            plLabelW += font.width(ap);
        }

        // Ki Control: etiqueta + porcentaje arriba, barra arrastrable debajo.
        int shown = kiShown();
        int cap = kiCap();
        boolean adjustable = cap > KI_MIN;

        Component kc = Component.translatable("screen.zenkai.stats_screen.ki_control");
        g.drawString(font, kc, kiBarX, y, ZenkaiPalette.LABEL_ON_PANEL, false);
        Component pct = Component.literal(shown + "%");
        g.drawString(font, pct, right - font.width(pct), y,
                adjustable ? ZenkaiPalette.VALUE_ON_PANEL : ZenkaiPalette.MUTED_ON_PANEL, false);

        // La barra se llena según la posición DENTRO del rango útil [KI_MIN, cap]: llena = tope
        // de este personaje, vacía = mínimo. Dibujarla como fracción de 100 hacía que un
        // jugador al tope de su habilidad viera la barra a medias y creyera que le faltaba algo.
        StatBar.draw(g, kiBarX, kiBarY, KI_BAR_W, StatBar.H_WIDE,
                kiFraction(shown), 1.0, ZenkaiPalette.BAR_CONTROL);

        if (adjustable) {
            // Muescas en cada escalón de 5. Aquí sí caben: el rango útil son pocos escalones
            // repartidos en 88 px, no veinte como pasaría sobre 0..100.
            for (int v = KI_MIN + KI_STEP; v < cap; v += KI_STEP) {
                int qx = kiBarX + Math.round(KI_BAR_W * kiFraction(v));
                g.fill(qx, kiBarY, qx + 1, kiBarY + 1,
                        ZenkaiPalette.withAlpha(ZenkaiPalette.BORDER_IN, 90));
                g.fill(qx, kiBarY + StatBar.H_WIDE - 1, qx + 1, kiBarY + StatBar.H_WIDE,
                        ZenkaiPalette.withAlpha(ZenkaiPalette.BORDER_IN, 90));
            }

            // Marca fija en el 50%: a diferencia de las muescas de cada escalón (arriba, todas
            // iguales y discretas), esta es de línea completa y en color de acento — un punto
            // de referencia siempre en el mismo sitio para volver a él a ojo sin leer el número,
            // en vez de tener que calcular "¿dónde cae la mitad?" cada vez a mano. Solo se pinta
            // si el 50% cae dentro del rango útil de este jugador (cap >= 50); por debajo de eso
            // ese punto todavía no es alcanzable para él.
            if (cap >= 50) {
                int mx = kiBarX + Math.round(KI_BAR_W * kiFraction(50));
                // Contorno oscuro + núcleo dorado (3px en vez de 1): el dorado a secas se
                // perdía contra el relleno de la barra, de la MISMA familia ámbar — el
                // contorno es lo que de verdad la separa del fondo, el grosor es lo que la
                // hace notar sin mirar con lupa.
                g.fill(mx - 1, kiBarY - 3, mx + 2, kiBarY + StatBar.H_WIDE + 3, ZenkaiPalette.BORDER_IN);
                g.fill(mx, kiBarY - 2, mx + 1, kiBarY + StatBar.H_WIDE + 2, ZenkaiPalette.GOLD);
            }

            // Agarradera: hace evidente que la barra se arrastra.
            int hx = kiBarX + Math.round(KI_BAR_W * kiFraction(shown));
            hx = Mth.clamp(hx, kiBarX, kiBarX + KI_BAR_W - 1);
            g.fill(hx - 1, kiBarY - 2, hx + 2, kiBarY + StatBar.H_WIDE + 2, ZenkaiPalette.BORDER_IN);
            g.fill(hx, kiBarY - 1, hx + 1, kiBarY + StatBar.H_WIDE + 1, ZenkaiPalette.BORDER_OUT);
        } else {
            // Sin margen de ajuste la barra se raya entera: el jugador ve que el control existe
            // y que el límite es su nivel de habilidad, no un fallo del arrastre.
            for (int i = kiBarX; i < kiBarX + KI_BAR_W; i += 3) {
                g.fill(i, kiBarY, i + 1, kiBarY + StatBar.H_WIDE,
                        ZenkaiPalette.withAlpha(ZenkaiPalette.BORDER_IN, 70));
            }
        }
    }

    /**
     * Umbral a partir del cual un atributo se muestra compacto.
         * 20.000 y no antes: por debajo, "18500" cabe de sobra y el número exacto es más útil que
     * "18.5K" cuando el jugador está decidiendo dónde meter puntos. Por encima, el efectivo de
     * una transformación mete seis o siete cifras y la columna se desborda sobre el retrato —
     * que es justo lo que pasaba con 921047 (200000).
     */
    private static final int COMPACT_FROM = 20_000;

    /** Compacto por encima del umbral, exacto por debajo. */
    private static String attrText(int v) {
        return ZenkaiNumbers.screen(v);
    }

    // ── Pools ────────────────────────────────────────────────────────────────

    private void renderPools(GuiGraphics g, Font font, int left, int right, int y) {
        // La barra arranca tras la etiqueta MÁS ancha del idioma: con un hueco fijo «Cuerpo» se montaba sobre ella.
        int barX = left;
        for (String pool : new String[]{"body_short", "stamina_short", "ki_short"}) {
            barX = Math.max(barX, left + font.width(
                    Component.translatable("screen.zenkai.stats_screen.stat." + pool)) + 4);
        }

        StatBar.row(g, font, left, barX, right, y,
                Component.translatable("screen.zenkai.stats_screen.stat.body_short"),
                att.getBody(), att.getBodyMax(), ZenkaiPalette.BAR_BODY);
        StatBar.row(g, font, left, barX, right, y + POOL_STEP,
                Component.translatable("screen.zenkai.stats_screen.stat.stamina_short"),
                att.getStamina(), att.getStaminaMax(), ZenkaiPalette.BAR_STAMINA);
        StatBar.row(g, font, left, barX, right, y + POOL_STEP * 2,
                Component.translatable("screen.zenkai.stats_screen.stat.ki_short"),
                att.getEnergy(), att.getEnergyMax(), ZenkaiPalette.BAR_KI);
    }

    // ── Nombres traducibles ──────────────────────────────────────────────────
    private Component raceName() {
        return Component.translatable("screen.zenkai.race." + att.getRace().name().toLowerCase(Locale.ROOT));
    }
    private Component styleName() {
        return Component.translatable("screen.zenkai.style." + att.getStyle().name().toLowerCase(Locale.ROOT));
    }
    /**
     * Nombre de la forma para la cabecera, que es estrecha: usa la clave {@code form.<ns>.<id>.short} si el
     * idioma la trae (los nombres canon largos, "Súper Saiyajin Blue Evolución", no caben) y si no el
     * nombre completo; si aun así se pasa del ancho, lo recorta con puntos suspensivos.
     */
    private Component formNameShort(ResourceLocation formId, int maxWidth) {
        String key = "form." + formId.getNamespace() + "." + formId.getPath().replace('/', '.') + ".short";
        Component name = net.minecraft.client.resources.language.I18n.exists(key)
                ? Component.translatable(key) : formName(formId);
        int avail = maxWidth - this.font.width(Component.translatable("screen.zenkai.stats_screen.form"));
        String text = name.getString();
        if (this.font.width(text) <= avail) return name;
        return Component.literal(this.font.plainSubstrByWidth(text, avail - this.font.width("…")) + "…");
    }

    /** El color del aura de la forma (o el de su pelo), aclarado lo justo para leerse sobre el tooltip oscuro. */
    private static int formColor(@Nullable FormDef def) {
        int rgb = def == null ? -1 : def.auraRgb() >= 0 ? def.auraRgb() : def.hairRgb();
        if (rgb < 0) return 0xFFFFFF;
        int r = rgb >> 16 & 255, gr = rgb >> 8 & 255, b = rgb & 255;
        float light = (r * 0.3f + gr * 0.59f + b * 0.11f) / 255f;
        if (light >= 0.45f) return rgb;
        float mix = (0.45f - light) / (1f - light);
        return (r + (int) ((255 - r) * mix)) << 16 | (gr + (int) ((255 - gr) * mix)) << 8 | (b + (int) ((255 - b) * mix));
    }

    private static Component formName(ResourceLocation formId) {
        String key = "form." + formId.getNamespace() + "." + formId.getPath().replace('/', '.');
        String last = formId.getPath();
        int slash = last.lastIndexOf('/');
        if (slash >= 0) last = last.substring(slash + 1);
        StringBuilder pretty = new StringBuilder();
        for (String w : last.split("_")) {
            if (w.isEmpty()) continue;
            if (!pretty.isEmpty()) pretty.append(' ');
            pretty.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return Component.translatableWithFallback(key, pretty.toString());
    }

    // ── Popups laterales ─────────────────────────────────────────────────────

    private enum Kind { HEADER, TEXT, SEPARATOR, ALIGNMENT }

    /** Fila de popup. bar >= 0 dibuja además una barra de progreso bajo el texto; en ALIGNMENT, {@code amount} es el
     *  alineamiento (-100..+100) que marca la escala. tip != null cuelga una explicación del ratón. */
    private record Row(Kind kind, Component label, Component value, int color, float bar, int barColor,
                       int amount, Component tip) {
        /** Cabecera de sección. El color lo pone quien la crea, desde ZenkaiPalette.SECTION_*. */
        static Row header(String key, int color) {
            return new Row(Kind.HEADER, Component.translatable(key), null, color, -1f, 0, 0, null);
        }
        static Row separator() { return new Row(Kind.SEPARATOR, null, null, 0, -1f, 0, 0, null); }
        static Row of(Component l, Component v, int c) { return tip(l, v, c, null); }
        static Row bar(Component l, Component v, int c, float pct, int bc) {
            return new Row(Kind.TEXT, l, v, c, pct, bc, 0, null);
        }
        static Row tip(Component l, Component v, int c, Component tip) {
            return new Row(Kind.TEXT, l, v, c, -1f, 0, 0, tip);
        }
        static Row alignment(Component l, Component v, int c, int amount, Component tip) {
            return new Row(Kind.ALIGNMENT, l, v, c, -1f, 0, amount, tip);
        }
        boolean hasBar() { return bar >= 0f; }
    }

    private static final int ROW_H = 11, HEADER_H = 22, FIRST_HEADER_H = 14, BAR_EXTRA = 8, SEPARATOR_H = 5;

    /** Tooltip que una fila de popup ha reclamado este frame. Se resuelve DESPUÉS de pintar
     *  los dos popups: si se dibujara dentro de renderPopup, el popup derecho lo taparía. */
    private Component pendingTip;

    /**
     * Popup lateral. El izquierdo y el derecho pueden estar abiertos a la vez y ninguno tapa el
     * panel: si un lado no cabe en la ventana, ese popup se pega al borde en vez de invadir el
     * centro. Con GUI Scale muy alto y ventana estrecha se solaparán con el panel, y ahí ya es
     * preferible eso a esconder la información.
     */
    private void renderPopup(GuiGraphics g, Font font, boolean leftSide,
                             List<Row> rows, Component title, int mouseX, int mouseY) {
        // Alturas. La cabecera necesita AIRE ARRIBA, no solo debajo: pegada a la última fila de
        // la sección anterior se leían como una sola cosa de dos líneas y el popup perdía la
        // estructura que las cabeceras existen para dar.
        int h = 7 + 13;
        boolean first = true;
        for (Row r : rows) {
            switch (r.kind()) {
                case HEADER -> {
                    h += first ? FIRST_HEADER_H : HEADER_H;
                    first = false;
                }
                case SEPARATOR -> h += SEPARATOR_H;
                case ALIGNMENT -> h += ROW_H + BAR_EXTRA;
                case TEXT -> h += ROW_H + (r.hasBar() ? BAR_EXTRA : 0);
            }
        }
        h += 8;
        // El Majin lleva bajo «Progreso» el botón de su libreta de presas.
        boolean preyButton = !leftSide && att.getRace() == com.hmc.zenkai.feature.Race.MAJIN;
        if (preyButton) h += PREY_BTN_H + 4;

        int x = leftSide
                ? panelLeft - POPUP_W - POPUP_GAP
                : panelLeft + BG_W + POPUP_GAP;
        x = Mth.clamp(x, 2, this.width - POPUP_W - 2);
        int y = Math.max(2, Math.min(panelTop + CONTENT_TOP, this.height - h - 2));

        // Marco con la placa de TP/MND del skill tree (hud.png): misma familia visual que ese menú.
        NineSlice.plateFrame(g, x, y, POPUP_W, h);
        if (preyButton) {
            preyX = x + 8;
            preyY = y + h - PREY_BTN_H - 6;
            MasterScreen.frame(g, preyX, preyY, POPUP_W - 16, PREY_BTN_H, ZenkaiPalette.MAJIN_BORDER_MID,
                    overPrey(mouseX, mouseY) ? ZenkaiPalette.TEXT : ZenkaiPalette.MAJIN_BORDER_OUT);
            com.hmc.zenkai.client.gui.PanelText.centeredOnDark(g, font,
                    Component.translatable("screen.zenkai.majin_prey.title"), x + POPUP_W / 2, preyY + 3, ZenkaiPalette.TEXT);
        }

        int tx = x + 8, tr = x + POPUP_W - 8, ty = y + 6;

        // Dentro del popup el fondo es oscuro: aquí SÍ va sombra.
        g.drawString(font, ScreenTitle.styled(title), tx, ty, ZenkaiPalette.GOLD, true);
        ty += 13;

        first = true;
        for (Row r : rows) {
            if (r.kind() == Kind.HEADER) {
                int gap = first ? 2 : 10;   // aire antes de la cabecera
                // Filete del color de la sección a la izquierda del título: marca el bloque en
                // vertical aunque el jugador esté mirando la fila de abajo.
                g.fill(tx, ty + gap, tx + 2, ty + gap + font.lineHeight, r.color());
                g.drawString(font, ScreenTitle.styled(r.label()), tx + 6, ty + gap + 1,
                        r.color(), true);
                // Línea tenue bajo el título, del mismo color y muy atenuada.
                g.fill(tx, ty + gap + font.lineHeight + 3, tr, ty + gap + font.lineHeight + 4,
                        ZenkaiPalette.withAlpha(r.color(), 60));
                ty += first ? FIRST_HEADER_H : HEADER_H;
                first = false;
                continue;
            }
            if (r.kind() == Kind.SEPARATOR) {
                g.fill(tx + 6, ty + 4, tr, ty + 5, ZenkaiPalette.withAlpha(ZenkaiPalette.TEXT_DIM, 80));
                ty += SEPARATOR_H;
                continue;
            }
            // La etiqueta en NEGRITA hereda el color del valor: es la señal de que esa fila ES
            // el dato, no la descripción de otro. El resto van en gris.
            boolean emphasized = r.label().getStyle().isBold();
            // Si etiqueta y valor no caben juntos, se recorta la etiqueta y se lee entera al pasar el ratón.
            Component label = r.label();
            Component tip = r.tip();
            int valueW = font.width(r.value());
            int room = tr - (tx + 6) - valueW - (valueW > 0 ? 4 : 0);
            if (font.width(label) > room) {
                if (tip == null) tip = r.label();
                label = Component.literal(font.plainSubstrByWidth(label.getString(),
                        room - font.width("…") - 4) + "…").withStyle(label.getStyle());
            }
            g.drawString(font, label, tx + 6, ty + 4,
                    emphasized ? r.color() : ZenkaiPalette.TEXT_DIM, true);
            g.drawString(font, r.value(), tr - valueW, ty + 4, r.color(), true);
            int height = ROW_H + (r.hasBar() || r.kind() == Kind.ALIGNMENT ? BAR_EXTRA : 0);
            if (tip != null && mouseX >= tx && mouseX <= tr && mouseY >= ty + 2 && mouseY < ty + 2 + height) {
                pendingTip = tip;
            }
            if (r.hasBar()) {
                StatBar.drawOnDark(g, tx + 6, ty + ROW_H + 5, tr - tx - 6, StatBar.H_THIN,
                        r.bar(), 100.0, r.barColor());
            } else if (r.kind() == Kind.ALIGNMENT) {
                drawAlignmentScale(g, tx + 6, ty + ROW_H + 4, tr - tx - 6, r.amount());
            }
            ty += height;
        }
    }

    /** Escala -100..+100 en sus tres tramos, con la marca en el valor actual. */
    private void drawAlignmentScale(GuiGraphics g, int x, int y, int w, int value) {
        int evilEnd = x + Math.round((AlignmentTier.EVIL_THRESHOLD + 100) / 200f * w);
        int goodStart = x + Math.round((AlignmentTier.GOOD_THRESHOLD + 100) / 200f * w);
        g.fill(x, y, evilEnd, y + 3, ZenkaiPalette.ALIGN_EVIL);
        g.fill(evilEnd, y, goodStart, y + 3, ZenkaiPalette.ALIGN_NEUTRAL);
        g.fill(goodStart, y, x + w, y + 3, ZenkaiPalette.ALIGN_GOOD);
        int mx = x + Math.round((value + 100) / 200f * (w - 1));
        g.fill(mx - 1, y - 2, mx + 2, y + 5, 0xFF000000);
        g.fill(mx, y - 1, mx + 1, y + 4, ZenkaiPalette.TEXT);
    }

    private static final String K = "screen.zenkai.stats_screen.";

    private List<Row> buildStatRows() {
        assert mc.player != null;
        List<Row> out = new ArrayList<>();
        out.add(Row.header(K + "section.offense", ZenkaiPalette.SECTION_COMBAT));
        out.add(bigVal(K + "stat.melee", att.computeMeleeFinal(), ZenkaiPalette.STAT_MELEE));
        out.add(bigVal(K + "stat.defense", att.computeDefenseFinal(), ZenkaiPalette.STAT_DEFENSE,
                StatsTips.colored(ZenkaiNumbers.percent(ServerConfig.kiDefenseFactor()), ZenkaiPalette.GOLD)));
        out.add(bigVal(K + "stat.ki_power", att.computeKiPowerFinal(), ZenkaiPalette.STAT_KI));
        addBonusRows(out);

        // Sección de estados especiales: solo aparece si hay algo que enseñar.
        // Rebote de genes: la explicación vive aquí, en el hover (decisión del usuario 2026-12-07). El tiempo que queda
        // no se repite: ya lo da el icono del efecto en el inventario. Divino, Legendario e inmortal no salen: ya están
        // siempre en las insignias del HUD.
        if (mc.player.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO)) {
            out.add(Row.header(K + "section.status", ZenkaiPalette.SECTION_STATUS));
            out.add(Row.tip(Component.translatable(K + "status.genes.label"),
                    Component.translatable(K + "status.genes.value"), ZenkaiPalette.ERROR, genesTip()));
        }

        out.add(Row.header(K + "section.mobility", ZenkaiPalette.SECTION_MOBILITY));
        // Techo REAL (habilidad × estadísticas, con el tope de config), el mismo número que aplica el movimiento (P2.10).
        // Sin habilidad Run/Fly vale 100 %.
        out.add(described(K + "stat.running", ZenkaiNumbers.percent(SkillEffects.runCeiling(mc.player)),
                ZenkaiPalette.TEXT, ZenkaiPalette.SECTION_MOBILITY));
        out.add(described(K + "stat.flying", ZenkaiNumbers.percent(SkillEffects.flyCeiling(mc.player)),
                ZenkaiPalette.TEXT, ZenkaiPalette.SECTION_MOBILITY));

        out.add(Row.header(K + "section.investment", ZenkaiPalette.SECTION_TRAINING));
        // Compacto en la fila ("17.4M"), exacto en el tooltip al pasar el ratón.
        int tpSpent = att.raceStats().getTpSpent();
        Component tpLabel = Component.translatable(K + "tp_spent.label");
        MutableComponent tpTip = StatsTips.title(tpLabel, ZenkaiPalette.VALUE);
        StatsTips.body(tpTip, Component.translatable(K + "tp_spent.desc"));
        StatsTips.note(tpTip, Component.translatable(K + "exact_tp", ZenkaiNumbers.exact((long) tpSpent)));
        out.add(Row.tip(tpLabel, Component.literal(ZenkaiNumbers.format(tpSpent)), ZenkaiPalette.VALUE, tpTip));
        out.add(described(K + "points_invested", attrText(att.raceStats().totalInvested()),
                ZenkaiPalette.TEXT, ZenkaiPalette.SECTION_TRAINING));
        return out;
    }

    /** Fila etiqueta/valor cuyo tooltip es su nombre y su clave {@code .desc}. */
    private Row described(String key, String value, int color, int titleColor) {
        Component label = Component.translatable(key + ".label");
        MutableComponent tip = StatsTips.title(label, titleColor);
        StatsTips.body(tip, Component.translatable(key + ".desc"));
        return Row.tip(label, Component.literal(value), color, tip);
    }

    private Component genesTip() {
        String base = K + "status.genes.";
        MutableComponent tip = StatsTips.title(Component.translatable(base + "title"), ZenkaiPalette.ERROR);
        StatsTips.body(tip, penalty(base + "ki", com.hmc.zenkai.feature.player.PlayerResourcePools.REBOUND_KI_MULT));
        StatsTips.body(tip, penalty(base + "regen", com.hmc.zenkai.feature.player.PlayerResourcePools.REBOUND_REGEN_MULT));
        StatsTips.body(tip, penalty(base + "stamina", com.hmc.zenkai.feature.player.PlayerResourcePools.REBOUND_STAMINA_MULT));
        tip.append("\n");
        StatsTips.body(tip, Component.translatable(base + "note"));
        StatsTips.line(tip, Component.empty()
                .append(Component.translatable(base + "cure_label").withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD))
                .append(" ")
                .append(Component.translatable(base + "cure").withStyle(ChatFormatting.GREEN)));
        return tip;
    }

    private static Component penalty(String key, double mult) {
        return Component.translatable(key, StatsTips.colored("x" + ZenkaiNumbers.fmt2(mult), ZenkaiPalette.ERROR));
    }

    /**
     * De dónde sale el multiplicador de melee, defensa y poder de ki ahora mismo: la forma, lo que se le suma (en %),
     * lo que la multiplica y el total. Las filas vienen de {@code MasteryEffects.formBonuses}, la misma lista con la
     * que se calcula. Cada una explica al ratón de qué viene.
     */
    private void addBonusRows(List<Row> out) {
        assert mc.player != null;
        List<Row> rows = new ArrayList<>();
        for (MasteryEffects.StatBonus b : MasteryEffects.formBonuses(mc.player)) {
            boolean form = b.source() == MasteryEffects.Source.FORM;
            if (form && b.value() <= 0.0) continue;
            String value = form ? "x" + ZenkaiNumbers.fmt2(1.0 + b.value())
                    : b.multiplies() ? "x" + ZenkaiNumbers.fmt2(b.value())
                    : (b.value() < 0 ? "-" : "+") + ZenkaiNumbers.percent(Math.abs(b.value()));
            boolean bad = b.multiplies() ? b.value() < 1.0 : b.value() < 0.0;
            String key = b.source().name().toLowerCase(Locale.ROOT);
            Component label = Component.translatable(K + "bonus." + key);
            rows.add(bonusRow(key, label, value, bad ? ZenkaiPalette.ERROR : ZenkaiPalette.OK));
        }
        double weights = att.getWeightFactor();
        if (weights < 0.999) rows.add(bonusRow("weights", "x" + ZenkaiNumbers.fmt2(weights), ZenkaiPalette.ERROR));
        int release = att.getPowerPercent();
        if (release != 100) {
            rows.add(bonusRow("release", "x" + ZenkaiNumbers.fmt2(release / 100.0),
                    release < 100 ? ZenkaiPalette.ERROR : ZenkaiPalette.OK));
        }
        if (rows.isEmpty()) return;
        out.add(Row.header(K + "section.bonuses", ZenkaiPalette.SECTION_FORM));
        out.addAll(rows);
        out.add(Row.separator());

        String total = "x" + ZenkaiNumbers.fmt2(att.getStatMultiplier() * weights * release / 100.0);
        Component label = Component.translatable(K + "bonus.total");
        MutableComponent tip = StatsTips.title(label, ZenkaiPalette.GOLD);
        tip.append(Component.literal(" " + total).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        StatsTips.body(tip, Component.translatable(K + "bonus.total.desc"));
        StatsTips.note(tip, Component.translatable(K + "bonus.total.formula"));
        out.add(Row.tip(label.copy().withStyle(ChatFormatting.BOLD),
                Component.literal(total).withStyle(ChatFormatting.BOLD), ZenkaiPalette.GOLD, tip));
    }

    private Row bonusRow(String key, String value, int color) {
        return bonusRow(key, Component.translatable(K + "bonus." + key), value, color);
    }

    private Row bonusRow(String key, Component label, String value, int color) {
        MutableComponent tip = StatsTips.title(Component.translatable(K + "bonus." + key), color);
        StatsTips.body(tip, Component.translatable(K + "bonus." + key + ".desc"));
        return Row.tip(label, Component.literal(value), color, tip);
    }

    /** Popup derecho: lo que ANTES vivía en el tooltip del render y se perdía al moverse. */
    private List<Row> buildProgressRows(PlayerFormAttachment form) {
        assert mc.player != null;
        List<Row> out = new ArrayList<>();

        out.add(Row.header(K + "section.form", ZenkaiPalette.SECTION_FORM));
        // Solo el nombre: su multiplicador ya está en «Multiplicadores» del otro popup.
        // El Majin no se transforma con la Saciedad: su maestría es la del cuerpo. En Base ocupa el sitio de la forma y con una
        // divina encima va debajo, porque se siguen entrenando las dos.
        boolean body = com.hmc.zenkai.feature.race.MajinSatiety.trainsBody(mc.player);
        if (!body || !FormIds.BASE.equals(form.getFormId())) {
            out.add(Row.of(formName(form.getFormId()).copy().withStyle(ChatFormatting.BOLD), Component.empty(),
                    ZenkaiPalette.SECTION_FORM));
            out.add(masteryRow(form.getFormMastery(form.getFormId())));
        }
        if (body) {
            int worn = com.hmc.zenkai.feature.race.MajinSatiety.activeGrade(mc.player);
            out.add(Row.of(Component.translatable(K + "satiety.body", "I".repeat(worn))
                    .withStyle(ChatFormatting.BOLD), Component.empty(), ZenkaiPalette.SECTION_FORM));
            out.add(masteryRow(com.hmc.zenkai.feature.race.MajinSatiety.bodyMastery(mc.player, worn)));
        }

        if (!FormIds.BASE.equals(form.getFormId())) {
            double kiPerSecond = form.formKiDrainPerTick(att, att.powerFraction()) * 20.0;
            // Compacto en la fila ("-3.4K ki/s"), exacto en el tooltip: el drenaje escala con el
            // poder y crece sin techo.
            out.add(kiPerSecond > 0.0
                    ? drainRow(kiPerSecond, "ki/s", ZenkaiPalette.STAT_KI)
                    : Row.of(Component.translatable(K + "drain_short.label"), Component.literal("—"),
                            ZenkaiPalette.TEXT_DIM));
        }

        // Sobre el 100 %: aquí solo lo que CUESTA; lo que da ya está en «Ki liberado». El multiplicador de coste sale de
        // la forma puesta (ver FormDef.overdriveDrainMult), igual que hace OverdriveSystem.drainMultFor.
        if (att.getPowerPercent() > 100) {
            out.add(Row.header(K + "section.overdrive", ZenkaiPalette.SECTION_OVERDRIVE));
            FormDef activeDef = form.activeDef();
            double mult = activeDef == null ? 1.0 : activeDef.overdriveDrainMult(form.activeMastery());
            double overPct = att.getPowerPercent() - 100;
            out.add(drainRow(OverdriveTuning.costPerTick(overPct, mult) * 20.0, "ki/s", ZenkaiPalette.STAT_KI));
        }

        KaiokenTier tier = form.getKaioken();
        if (tier.isOn()) {
            out.add(Row.header(K + "section.kaioken", ZenkaiPalette.SECTION_KAIOKEN));
            out.add(Row.of(Component.translatable(K + "kaioken_level")
                            .withStyle(ChatFormatting.GRAY, ChatFormatting.BOLD),
                    Component.literal(tier.label()).withStyle(ChatFormatting.BOLD), ZenkaiPalette.SECTION_KAIOKEN));
            out.add(masteryRow(form.getKaiokenMastery()));
            double hpPerSecond = KaiokenSystem.drainPerTick(att, form,
                    SkillEffects.kaiokenDrainFactor(mc.player), mc.player) * 20.0;
            out.add(drainRow(hpPerSecond, "HP/s", ZenkaiPalette.ERROR));
        }
        if (form.isStrained(mc.player.level().getGameTime())) {
            Component label = Component.translatable(K + "strain_short.label");
            MutableComponent tip = StatsTips.title(label, ZenkaiPalette.ERROR);
            StatsTips.body(tip, Component.translatable(K + "strain_short.desc"));
            long left = Math.round((double) form.strainSecondsLeft(mc.player.level().getGameTime()));
            out.add(Row.tip(label, Component.literal(ZenkaiNumbers.screen(left) + " s"), ZenkaiPalette.ERROR, tip));
        }

        // Pasiva racial: el nombre en la fila y sus efectos en el hover.
        if (att.isRaceChosen()) {
            out.add(Row.header(K + "section.race_passive", ZenkaiPalette.SECTION_RACE));
            out.add(Row.tip(
                    Component.translatable(RacePassives.nameKey(att.getRace())).withStyle(ChatFormatting.BOLD),
                    Component.empty(), ZenkaiPalette.SECTION_RACE, passiveTip()));
        }

        // Namekiano: la Fusión, cuántas lleva y cuándo vuelve a estar lista.
        if (att.getRace() == com.hmc.zenkai.feature.Race.NAMEKIAN) {
            int grade = com.hmc.zenkai.feature.race.NamekFusion.grade(mc.player);
            long left = com.hmc.zenkai.feature.race.NamekFusion.cooldownLeft(mc.player, mc.player.level().getGameTime());
            out.add(Row.header(K + "section.fusion", ZenkaiPalette.SECTION_RACE));
            MutableComponent tip = StatsTips.title(Component.translatable(K + "section.fusion"), ZenkaiPalette.SECTION_RACE);
            StatsTips.line(tip, Component.translatable(K + "fusion.tip"));
            Component state = grade <= 0 ? Component.translatable(K + "fusion.unlearned")
                    : left > 0 ? Component.literal(com.hmc.zenkai.feature.race.NamekFusion.clockText(left))
                    : Component.translatable(K + "fusion.ready");
            out.add(Row.tip(Component.translatable(K + "fusion.count", ZenkaiNumbers.screen((long) att.flags().fusionCount())),
                    state, ZenkaiPalette.SECTION_RACE, tip));
        }

        // Majin: la Saciedad es su progresión (grado comprado y barra hacia el siguiente).
        if (att.getRace() == com.hmc.zenkai.feature.Race.MAJIN) {
            int grade = com.hmc.zenkai.feature.race.MajinSatiety.grade(mc.player);
            double gauge = com.hmc.zenkai.feature.race.MajinSatiety.gauge(mc.player);
            out.add(Row.header(K + "section.satiety", ZenkaiPalette.SECTION_RACE));
            MutableComponent tip = StatsTips.title(Component.translatable(K + "satiety.label"), ZenkaiPalette.SECTION_RACE);
            for (Component line : com.hmc.zenkai.client.gui.TechniqueTips.satiety(mc.player)) StatsTips.line(tip, line);
            Component gradeName = Component.translatable("screen.zenkai.prey.grade." + grade);
            if (grade > 0 && !com.hmc.zenkai.feature.skills.SkillToggles.isOn(mc.player, com.hmc.zenkai.feature.race.MajinSatiety.SKILL)) {
                gradeName = Component.translatable(K + "satiety.hidden", gradeName);
            }
            out.add(new Row(Kind.TEXT, gradeName,
                    Component.literal(ZenkaiNumbers.screen(gauge) + "/"
                            + ZenkaiNumbers.screen(com.hmc.zenkai.feature.race.MajinSatiety.nextThreshold(mc.player))),
                    ZenkaiPalette.SECTION_RACE, (float) Math.min(100.0, gauge * 100.0 / com.hmc.zenkai.feature.race.MajinSatiety.nextThreshold(mc.player)), ZenkaiPalette.SECTION_RACE, 0, tip));
        }

        // Alineamiento: el nombre lleva el color del estado y debajo va la escala.
        out.add(Row.header(K + "alignment", ZenkaiPalette.SECTION_ALIGNMENT));
        int al = att.getAlignment();
        int alColor = ZenkaiPalette.alignmentColor(al);
        String signed = (al > 0 ? "+" : "") + al;
        String alignmentKey = "screen.zenkai.alignment." + AlignmentTier.of(al).name().toLowerCase(Locale.ROOT);
        out.add(Row.alignment(
                Component.translatable(alignmentKey).withStyle(ChatFormatting.BOLD),
                Component.literal(signed).withStyle(ChatFormatting.BOLD),
                alColor, al, alignmentTip(signed, alColor)));
        return out;
    }

    private Row masteryRow(float mastery) {
        return Row.bar(Component.translatable(K + "mastery_short.label"),
                Component.literal(ZenkaiNumbers.screen((double) mastery) + "%"),
                ZenkaiPalette.GOLD, mastery, ZenkaiPalette.BAR_MASTERY);
    }

    private Row drainRow(double perSecond, String unit, int color) {
        Component label = Component.translatable(K + "drain_short.label");
        MutableComponent tip = StatsTips.title(label, color);
        StatsTips.note(tip, Component.translatable(K + "exact_tp",
                "-" + ZenkaiNumbers.exact(perSecond) + " " + unit));
        return Row.tip(label, Component.literal("-" + ZenkaiNumbers.format(perSecond) + " " + unit), color, tip);
    }

    private Component passiveTip() {
        MutableComponent tip = StatsTips.title(
                Component.translatable(RacePassives.nameKey(att.getRace())), ZenkaiPalette.SECTION_RACE);
        tip.append("  ").append(Component.translatable(K + "passive_of", raceName())
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        for (Component effect : com.hmc.zenkai.client.gui.RacePassiveText.lines(att.getRace(),
                RacePassives.level(mc.player))) {
            StatsTips.line(tip, StatsTips.colored("• ", ZenkaiPalette.SECTION_RACE)
                    .append(StatsTips.highlight(effect, ZenkaiPalette.OK)));
        }
        Component cooldown = com.hmc.zenkai.client.gui.RacePassiveText.zenkaiCooldownLine(mc.player);
        if (cooldown != null) StatsTips.line(tip, cooldown.copy().withStyle(ChatFormatting.GOLD));
        return tip;
    }

    private Component alignmentTip(String signed, int color) {
        MutableComponent tip = StatsTips.title(Component.translatable(K + "alignment"), color);
        tip.append(Component.literal(" " + signed).withStyle(ChatFormatting.WHITE, ChatFormatting.BOLD));
        StatsTips.body(tip, Component.translatable(K + "alignment.desc"));
        StatsTips.line(tip, Component.empty()
                .append(tierName("evil", ZenkaiPalette.ALIGN_EVIL))
                .append(dim(" < " + AlignmentTier.EVIL_THRESHOLD + " · "))
                .append(tierName("neutral", ZenkaiPalette.ALIGN_NEUTRAL))
                .append(dim(" · "))
                .append(tierName("good", ZenkaiPalette.ALIGN_GOOD))
                .append(dim(" > +" + AlignmentTier.GOOD_THRESHOLD)));
        return tip;
    }

    private static Component tierName(String id, int color) {
        return Component.translatable("screen.zenkai.alignment." + id)
                .withStyle(st -> st.withColor(color & 0xFFFFFF));
    }

    private static Component dim(String text) {
        return Component.literal(text).withStyle(ChatFormatting.DARK_GRAY);
    }

    /** Fila de un stat que puede crecer sin techo (melee/defensa/ki power escalan con el power level): exacto por debajo
     *  de COMPACT_FROM, compacto por encima con el exacto al pie del tooltip. El tooltip explica SIEMPRE para qué sirve
     *  la cifra (clave {@code .desc}, con {@code args}). */
    private Row bigVal(String key, double raw, int color, Object... args) {
        Component label = Component.translatable(key + ".label");
        MutableComponent tip = StatsTips.title(label, color);
        StatsTips.body(tip, Component.translatable(key + ".desc", args));
        if (ZenkaiNumbers.isCompacted(raw)) {
            StatsTips.note(tip, Component.translatable(K + "exact_tp", ZenkaiNumbers.exact(Math.round(raw))));
        }
        return Row.tip(label, Component.literal(ZenkaiNumbers.screen(raw)), color, tip);
    }

    // ── Tooltips ─────────────────────────────────────────────────────────────

    private void renderPowerTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (mouseX < plLabelX || mouseX >= plLabelX + plLabelW
                || mouseY < plLabelY || mouseY >= plLabelY + this.font.lineHeight) return;

        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("screen.zenkai.stats_screen.pl.raw",
                ZenkaiNumbers.exact(att.getShownPowerLevelRaw())));
        lines.add(Component.translatable("screen.zenkai.stats_screen.pl.releasable",
                ZenkaiNumbers.exact(att.getShownReleasablePowerLevel())));
        lines.add(Component.translatable("screen.zenkai.stats_screen.pl.apparent",
                ZenkaiNumbers.exact(att.getShownApparentPowerLevel())));
        g.renderComponentTooltip(this.font, lines, mouseX, mouseY);
    }

    private void renderTpFieldTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (mouseX < tpFieldX || mouseX >= tpFieldX + tpFieldW
                || mouseY < tpFieldY || mouseY >= tpFieldY + this.font.lineHeight) return;
        com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, Component.translatable(
                "screen.zenkai.stats_screen.exact_tp", ZenkaiNumbers.exact((long) att.getTP())), mouseX, mouseY);
    }

    private void renderKiBarTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (!overKiBar(mouseX, mouseY)) return;
        int cap = Math.min(100, SkillEffects.maxPowerPercent(att));
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("screen.zenkai.stats_screen.ki_control"));
        lines.add(Component.translatable("screen.zenkai.stats_screen.ki_control.cap", cap));
        lines.add(Component.translatable("screen.zenkai.stats_screen.ki_control.hint"));
        g.renderComponentTooltip(this.font, lines, mouseX, mouseY);
    }

    private void renderTpStepTooltip(GuiGraphics g, int mouseX, int mouseY) {
        if (mouseX >= tpcLabelX + 20 && mouseX < tpcLabelX + tpcLabelW &&
                mouseY >= tpcLabelY && mouseY < tpcLabelY + tpcLabelH) {
            com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, Component.translatable("screen.zenkai.stats_screen.tp_des"),
                    mouseX, mouseY);
        }
    }

    private void renderAttributeTooltip(GuiGraphics g, int mouseX, int mouseY) {
        for (AttrArea area : attrAreas) {
            if (area.contains(mouseX, mouseY)) {
                TooltipText.render(g, this.font, getAttributeDescription(area.attr()), mouseX, mouseY);
                break;
            }
        }
    }

    private boolean canAffordStep() {
        return att != null && att.getTP() >= computeCurrentTpCost();
    }

    private int computeCurrentTpCost() {
        if (att == null) return 0;
        // El coste depende del TOTAL invertido, no del atributo: es el mismo para los seis.
        // El bucle anterior buscaba el mínimo entre atributos, lo que solo servía para tapar
        // los que ya estaban al tope — y hacía creer que unos atributos eran más baratos.
        return att.previewTpCost(ZenkaiAttributes.STRENGTH, getCurrentTpStep());
    }

    private Component getAttributeLabel(ZenkaiAttributes attr, String value) {
        return switch (attr) {
            case STRENGTH     -> Component.translatable("attribute.zenkai.str", value);
            case DEXTERITY    -> Component.translatable("attribute.zenkai.dex", value);
            case CONSTITUTION -> Component.translatable("attribute.zenkai.con", value);
            case WILLPOWER    -> Component.translatable("attribute.zenkai.wil", value);
            case MIND         -> Component.translatable("attribute.zenkai.mnd", value);
            case SPIRIT       -> Component.translatable("attribute.zenkai.spi", value);
        };
    }

    /**
     * Descripción del atributo: rendimiento principal + las contribuciones CRUZADAS.
         * Sin la segunda línea las sinergias serían invisibles y por tanto inexistentes para el
     * jugador: nadie va a deducir que su CON le está dando defensa comparando números.
     */
    private List<Component> getAttributeDescription(ZenkaiAttributes attr) {
        Race race = att.getRace();
        Style style = att.getStyle();
        List<Component> out = new ArrayList<>();

        String id = attrId(attr);
        out.add(Component.translatable("tooltip.zenkai.attr." + id + ".name")
                .withStyle(st -> st.withColor(attrColor(attr) & 0xFFFFFF).withBold(true)));

        // Valor EXACTO, y solo cuando la lista lo ha abreviado: repetir "STR: 5" en el tooltip
        // de una fila que ya dice "STR: 5" es ruido. Con separadores de miles, que es como se
        // lee un número de siete cifras sin contarlas.
        int raw = att.getAttribute(attr), eff = att.getEffectiveAttribute(attr);
        int arm = att.getArmorBonus(attr), prey = att.getAbsorbBonus(attr);
        if (arm > 0 || prey > 0) {
            // Desglose cuando hay armadura imbuida: propios (los que cuestan TP), armadura y el efectivo que pega.
            out.add(Component.translatable("tooltip.zenkai.attr.own", ZenkaiNumbers.exact(raw))
                    .withStyle(net.minecraft.ChatFormatting.WHITE));
            if (arm > 0) out.add(Component.translatable("tooltip.zenkai.attr.armor", ZenkaiNumbers.exact(arm))
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
            if (prey > 0) out.add(Component.translatable("tooltip.zenkai.attr.absorbed", ZenkaiNumbers.exact(prey))
                    .withStyle(net.minecraft.ChatFormatting.GREEN));
            out.add(Component.translatable("tooltip.zenkai.attr.effective", ZenkaiNumbers.exact(eff))
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
            out.add(Component.empty());
        } else if (Math.abs(raw) >= COMPACT_FROM || Math.abs(eff) >= COMPACT_FROM) {
            out.add(Component.literal(ZenkaiNumbers.exact(raw))
                    .withStyle(net.minecraft.ChatFormatting.WHITE));
            if (eff != raw) {
                out.add(Component.translatable("tooltip.zenkai.attr.effective",
                        ZenkaiNumbers.exact(eff)).withStyle(net.minecraft.ChatFormatting.GOLD));
            }
            out.add(Component.empty());
        }

        var me = net.minecraft.client.Minecraft.getInstance().player;
        boolean guard = me != null && com.hmc.zenkai.feature.combat.GuardStamina.max() > 0f;
        switch (attr) {
            case STRENGTH -> out.add(effectLine("tooltip.zenkai.attr.str", gain(RaceStatTable.melee(race, style))));
            case CONSTITUTION -> {
                out.add(effectLine("tooltip.zenkai.attr.con", gain(RaceStatTable.health(race, style)
                        * com.hmc.zenkai.feature.player.PlayerRaceStats.PLAYER_BODY_FACTOR)));
                out.add(cross("tooltip.zenkai.attr.con.cross",
                        gain(RaceStatTable.defense(race, style) * StatSynergy.DEFENSE_FROM_CON)));
                out.add(cross("tooltip.zenkai.attr.con.cross_stamina",
                        gain(RaceStatTable.stamina(race, style) * StatSynergy.STAMINA_FROM_CON)));
                if (guard) {
                    long max = Math.round((double) com.hmc.zenkai.feature.combat.GuardStamina.max(me));
                    out.add(cross("tooltip.zenkai.attr.con.guard", gold(ZenkaiNumbers.screen(max))));
                }
            }
            case DEXTERITY -> {
                out.add(effectLine("tooltip.zenkai.attr.dex",
                        gain(RaceStatTable.defense(race, style)), gain(RaceStatTable.stamina(race, style))));
                out.add(effectLine("tooltip.zenkai.attr.dex.note"));
                if (guard) {
                    double regen = com.hmc.zenkai.feature.combat.GuardStamina.regenPerTick(me) * 20.0;
                    out.add(cross("tooltip.zenkai.attr.dex.guard", gold(ZenkaiNumbers.screen(regen))));
                }
            }
            case WILLPOWER -> {
                out.add(effectLine("tooltip.zenkai.attr.wil", gain(RaceStatTable.kiDamage(race, style))));
                out.add(cross("tooltip.zenkai.attr.wil.cross",
                        gain(RaceStatTable.melee(race, style) * StatSynergy.MELEE_FROM_WIL)));
            }
            case SPIRIT -> {
                out.add(effectLine("tooltip.zenkai.attr.spi", gain(RaceStatTable.kiReserves(race, style))));
                out.add(cross("tooltip.zenkai.attr.spi.cross",
                        gain(RaceStatTable.kiDamage(race, style) * StatSynergy.KIPOWER_FROM_SPI)));
            }
            case MIND -> {
                out.add(effectLine("tooltip.zenkai.attr.mnd"));
                out.add(effectLine("tooltip.zenkai.attr.mnd.regen",
                        gold(ZenkaiNumbers.screen(StatSynergy.KI_REGEN_PER_MND * 100.0)),
                        gold(ZenkaiNumbers.screen(Math.round(StatSynergy.KI_REGEN_MND_CAP * 100.0)))));
                int earned = att.flags().getEarnedMind();
                if (earned > 0) out.add(Component.translatable("tooltip.zenkai.attr.mnd.earned", ZenkaiNumbers.screen((long) earned))
                        .withStyle(ChatFormatting.GREEN));
                int free = att.mindFree();
                out.add(Component.translatable("tooltip.zenkai.attr.mnd.free", ZenkaiNumbers.screen((long) free))
                        .withStyle(free < 0 ? ChatFormatting.RED : ChatFormatting.GRAY));
            }
        }

        out.add(Component.empty());
        out.add(Component.translatable("tooltip.zenkai.attr.invested",
                        ZenkaiNumbers.screen((long) att.raceStats().investedIn(attr)))
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        return out;
    }

    private static String attrId(ZenkaiAttributes attr) {
        return switch (attr) {
            case STRENGTH -> "str";
            case DEXTERITY -> "dex";
            case CONSTITUTION -> "con";
            case WILLPOWER -> "wil";
            case MIND -> "mnd";
            case SPIRIT -> "spi";
        };
    }

    private static int attrColor(ZenkaiAttributes attr) {
        return switch (attr) {
            case STRENGTH -> ZenkaiPalette.STAT_MELEE;
            case DEXTERITY -> ZenkaiPalette.STAT_DEFENSE;
            case CONSTITUTION -> ZenkaiPalette.OK;
            case WILLPOWER -> ZenkaiPalette.STAT_KI;
            case SPIRIT -> ZenkaiPalette.SECTION_FORM;
            case MIND -> ZenkaiPalette.VALUE;
        };
    }

    private static Component gold(String value) { return StatsTips.colored(value, ZenkaiPalette.GOLD); }

    private static Component gain(double perPoint) { return gold("+" + ZenkaiNumbers.screen(perPoint)); }

    private static Component effectLine(String key, Object... args) {
        return Component.translatable(key, args).withStyle(ChatFormatting.GRAY);
    }

    private Component cross(String key, Component value) {
        return Component.translatable(key, value).withStyle(ChatFormatting.AQUA);
    }
}
