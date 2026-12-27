package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.CommonPanel;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.StatBar;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.training.TrainingFatigueRequestPacket;
import com.hmc.zenkai.feature.weights.WeightSystem;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Hub de la pestaña Training: 3 filas de minijuego ("Train with your shadow" / "Meditation" /
 * "Ki Target Practice", ver sus respectivas *TrainingScreen/MeditationScreen/
 * TargetPracticeScreen) + el panel "TP Modifiers", que es la sección "Carga" que ANTES vivía en
 * el popup de StatsScreen (buildStatRows) — se migró aquí entera porque el popup de Stats ya iba
 * apretado de espacio y porque este es el sitio temático correcto para mostrar cuanto
 * afecta la ganancia de TP, pesas Y HTC juntos (HTC no se mostraba en ningún lado antes).
 *
 * Mismo idioma visual "hub de filas grandes" que {@link AppearanceScreen} — ícono a la
 * izquierda, etiqueta a la derecha, y cada fila abre una Screen de verdad en vez de cambiar un
 * enum-Mode interno (ver el javadoc de AppearanceScreen para por qué se prefirió eso).
 *
 * La carga de pesas ya viaja en PlayerStatsAttachment (sincronizado por SyncPlayerStatsPacket) y
 * la dimensión HTC es un dato puramente local del cliente (siempre sabe en qué dimensión está su
 * propio jugador) — ver el comentario de ServerConfig.trainingHtcMultiplier() para el
 * multiplicador, ya sincronizado automáticamente por ser Type.SERVER. La fatiga
 * (TrainingData.fatigue) SÍ necesita un packet propio (no vive en ningún attachment ya
 * sincronizado) — ver TrainingFatigueRequestPacket/onFatigueReceived, pedido explícito del
 * usuario tras quedar fuera a propósito en la primera versión de este panel.
 */
public class TrainingHubScreen extends ZenkaiMenuScreen {

    private static final ResourceLocation ICONS_TEX =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons.png");
    private static final int ICONS_ATLAS = 256;
    private static final int ICON_CELL = 20;
    // Íconos propios (tools/gen_training_hub_icons.py, fila v=120) — antes estas 3 filas
    // reusaban celdas de otro concepto visual (ki-charge/turbo/kaioken del HUD de estado) como
    // placeholder, y Shadow/Meditation acababan compartiendo literalmente el mismo glifo.
    private static final int ICON_SHADOW_U = 140, ICON_SHADOW_V = 80;
    private static final int ICON_MEDITATION_U = 160, ICON_MEDITATION_V = 80;
    private static final int ICON_TARGET_PRACTICE_U = 180, ICON_TARGET_PRACTICE_V = 80;

    // El beige real de common_screen.png va de x=12 a x=244 (muestreado píxel a píxel) — 10/245
    // se metían 2px dentro del marco naranja por cada lado, la causa real del "solapamiento con
    // los bordes de la GUI" reportado por el usuario. 243, no 244, deja 1px de aire de sobra.
    private static final int IN_X1 = CommonPanel.IN_X1;
    private static final int IN_X2 = CommonPanel.IN_X2;
    // Tres TARJETAS (placa del skill tree, NineSlice.plateFrame) en una fila, y debajo la franja plegable
    // de «TP Modifiers». Las medidas son del borde EXTERIOR de cada placa (el marco son 2 px por fuera).
    private static final int CARD_GAP = 4;
    private static final int CARD_W = (IN_X2 - IN_X1 - 2 * CARD_GAP) / 3;
    private static final int CARD_Y = CONTENT_TOP + 8;
    private static final int STRIP_H = 14;
    /** Con la franja abierta las tarjetas se compactan para dejar sitio a las filas; plegada, crecen y
     *  explican cada minijuego. La franja plegada queda por encima del botón «?» de la esquina. */
    private static final int CARD_H_OPEN = 78;
    private static final int CARD_H_CLOSED = 202 - 6 - CARD_Y;
    private static final int PANEL_ROW_H = 12;
    /** La franja arranca plegada y recuerda su estado entre visitas (static: ZenkaiMenuScreen crea una
     *  Screen nueva en cada visita a la pestaña, ver StatsScreen.showStats). */
    private static boolean modsOpen = false;
    /** Y de la fila "Gravity" cuando la franja está abierta. Constante propia (no recalculada) porque
     *  clickHub necesita el MISMO número para el hit-test del botón. */
    private static final int GRAVITY_ROW_Y = CARD_Y + CARD_H_OPEN + 6 + STRIP_H + 7;
    /** Alto del botón "Gravity" — más que PANEL_ROW_H (12) porque lleva marco propio (1px
     *  arriba/abajo) y sin aire extra ese marco tocaba la fila siguiente ("TP bonus"),
     *  feedback de imagen 2026-09-10: "solapamiento de textos" era en realidad el borde
     *  pegado al texto de abajo, no dos textos dibujados en el mismo sitio. */
    private static final int GRAVITY_ROW_H = PANEL_ROW_H + 3;
    /** Ancho del popup de detalle de gravedad — mismo espíritu que POPUP_W de StatsScreen, pero
     *  más ancho: 150 se quedaba corto para "Total load" + "140.00 / 191.65 t" en la misma
     *  línea y el texto se solapaba (feedback de imagen, 2026-09-10). */
    private static final int GRAVITY_POPUP_W = 170;
    private static final int GRAVITY_POPUP_GAP = 8;

    private static int cardH() { return modsOpen ? CARD_H_OPEN : CARD_H_CLOSED; }
    private static int stripY() { return CARD_Y + cardH() + 6; }

    /** null hasta que responde TrainingFatigueRequestPacket — ver onFatigueReceived(). 1.0 =
     *  sin penalización (fatiga en 0). Las TRES son independientes desde 2026-09-09 (pedido
     *  explícito del usuario: las fatigas ya no se comparten entre categorías — ver
     *  TrainingCategory) — antes era un único `Double`. */
    private Double combatFatigueEfficiency;
    private Double meditationFatigueEfficiency;
    private Double targetPracticeFatigueEfficiency;
    private Double gravityFatigueEfficiency;
    /** Récord de TP de cada minijuego; null hasta que responde el servidor (viaja con la fatiga). */
    private Integer shadowRecord, meditationRecord, targetPracticeRecord;

    /** Popup de detalle de la fila "Gravity" — pedido explícito del usuario (2026-09-10): un
     *  solo texto de gravedad en el panel, con el desglose (equipo/ambiental/fuente/total)
     *  detrás de un botón en vez de varias filas siempre visibles. */
    private boolean showGravityPopup;

    /** Mini tutorial del hub (reporte #3), el mismo widget que el del skill tree. */
    private com.hmc.zenkai.client.gui.widgets.TutorialOverlay tutorial;
    private static final int HELP_BTN = 20;

    public TrainingHubScreen() {
        super(Component.translatable(ZenkaiTab.TRAINING.titleKey()));
    }

    @Override
    protected ZenkaiTab currentTab() { return ZenkaiTab.TRAINING; }

    @Override
    protected void initContent() {
        initTutorial();
        // Sin widgets propios: filas y panel se dibujan/hit-testean a mano.
        combatFatigueEfficiency = null;
        meditationFatigueEfficiency = null;
        targetPracticeFatigueEfficiency = null;
        gravityFatigueEfficiency = null;
        shadowRecord = meditationRecord = targetPracticeRecord = null;
        showGravityPopup = false;
        PacketDistributor.sendToServer(new TrainingFatigueRequestPacket());
    }

    /** Respuesta a TrainingFatigueRequestPacket (ver ClientPayloadHandlers.onTrainingFatigue) —
     *  empujada aquí igual que TrainingMinigameScreen.onRewardReceived/onTrainingInfoReceived,
     *  pero este hub no implementa esa interfaz (no es un minijuego), así que es una función
     *  público normal en vez de una sobrescritura. */
    public void onFatigueReceived(double combatEfficiency, double meditationEfficiency,
                                   double targetPracticeEfficiency, double gravityEfficiency,
                                   int shadowRecord, int meditationRecord, int targetPracticeRecord) {
        this.shadowRecord = shadowRecord;
        this.meditationRecord = meditationRecord;
        this.targetPracticeRecord = targetPracticeRecord;
        combatFatigueEfficiency = combatEfficiency;
        meditationFatigueEfficiency = meditationEfficiency;
        targetPracticeFatigueEfficiency = targetPracticeEfficiency;
        gravityFatigueEfficiency = gravityEfficiency;
    }

    /** Botón «?» (repite el tutorial) a la derecha del título del panel de modificadores, donde
     *  no tapa ninguna fila. */
    private void initTutorial() {
        int hx = CommonPanel.iconRight(panelLeft), hy = CommonPanel.iconBottom(panelTop, BG_H);
        var help = new com.hmc.zenkai.client.gui.buttons.HelpIconButton(hx, hy, HELP_BTN, () -> tutorial.start());
        help.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.tutorial.replay")));
        addRenderableWidget(help);
        List<com.hmc.zenkai.client.gui.widgets.TutorialOverlay.Step> steps = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            final int col = i;
            steps.add(tutorialStep(i + 1, () -> new int[]{cardX(col), panelTop + CARD_Y, CARD_W, cardH()}));
        }
        steps.add(tutorialStep(4, () -> new int[]{panelLeft + IN_X1, panelTop + stripY(), IN_X2 - IN_X1,
                modsOpen ? IN_Y2_HUB - stripY() : STRIP_H}));
        steps.add(tutorialStep(5, () -> modsOpen
                ? new int[]{panelLeft + IN_X1, panelTop + GRAVITY_ROW_Y - 1, IN_X2 - IN_X1, GRAVITY_ROW_H + 1}
                : new int[]{panelLeft + IN_X1, panelTop + stripY(), IN_X2 - IN_X1, STRIP_H}));
        steps.add(tutorialStep(6, () -> new int[]{hx - 2, hy - 2, HELP_BTN + 4, HELP_BTN + 4}));
        tutorial = new com.hmc.zenkai.client.gui.widgets.TutorialOverlay("training_hub", steps);
        tutorial.startIfFirstTime();
    }

    /** Fondo del beige del panel (y=242 en el panel de 256, ver docs/gui/gui.md). */
    private static final int IN_Y2_HUB = 242;

    private static com.hmc.zenkai.client.gui.widgets.TutorialOverlay.Step tutorialStep(
            int n, java.util.function.Supplier<int[]> rect) {
        String k = "screen.zenkai.tutorial.training_hub." + n;
        return new com.hmc.zenkai.client.gui.widgets.TutorialOverlay.Step(
                Component.translatable(k + ".title"), Component.translatable(k), rect);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (tutorial != null && tutorial.keyPressed(key)) return true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ScreenTitle.drawAbovePanel(g, this.font, this.title, panelLeft + BG_W / 2, panelTop);
        if (att == null || mc.player == null) return;

        int x = panelLeft + IN_X1;
        int w = IN_X2 - IN_X1;

        renderCard(g, 0, ICON_SHADOW_U, ICON_SHADOW_V,
                "shadow", shadowRecord, mouseX, mouseY);
        renderCard(g, 1, ICON_MEDITATION_U, ICON_MEDITATION_V,
                "meditation", meditationRecord, mouseX, mouseY);
        renderCard(g, 2, ICON_TARGET_PRACTICE_U, ICON_TARGET_PRACTICE_V,
                "target_practice", targetPracticeRecord,
                mouseX, mouseY);

        renderStrip(g, x, panelTop + stripY(), w, mouseX, mouseY);
        if (modsOpen) renderModifiersPanel(g, x, panelTop + GRAVITY_ROW_Y, w, mouseX, mouseY);

        if (showGravityPopup) renderGravityPopup(g, mouseX, mouseY);
        if (tutorial != null) tutorial.render(g, this.font, this.width, this.height);
    }

    private int cardX(int col) { return panelLeft + IN_X1 + col * (CARD_W + CARD_GAP); }

    /**
     * Tarjeta de un minijuego: placa oscura de la familia del skill tree, icono de 20 px (sin escalar),
     * nombre y récord. La tarjeta entera es el botón; al pasar el cursor se aclara el interior. El récord
     * es null hasta que responde el servidor: entonces se enseña un guion en vez de un 0 falso.
     */
    private void renderCard(GuiGraphics g, int col, int iconU, int iconV, String key, Integer record,
                            int mouseX, int mouseY) {
        Component name = Component.translatable("screen.zenkai.training_hub.row." + key);
        int x = cardX(col), y = panelTop + CARD_Y;
        boolean hovered = mouseX >= x && mouseX < x + CARD_W && mouseY >= y && mouseY < y + cardH();
        int ix = x + 2, iy = y + 2, iw = CARD_W - 4, ih = cardH() - 4;
        NineSlice.plateFrame(g, ix, iy, iw, ih);
        if (hovered) g.fill(ix, iy, ix + iw, iy + ih, 0x22FFD966);
        int cx = ix + iw / 2;
        g.blit(ICONS_TEX, cx - ICON_CELL / 2, iy + 5, iconU, iconV, ICON_CELL, ICON_CELL, ICONS_ATLAS, ICONS_ATLAS);
        // El nombre se parte en hasta dos líneas (66 px no dan para «Train with your shadow»).
        List<net.minecraft.util.FormattedCharSequence> lines = this.font.split(name, iw - 6);
        int n = Math.min(2, lines.size());
        int ny = iy + 28 + (n == 1 ? 5 : 0);
        for (int i = 0; i < n; i++) {
            g.drawString(this.font, lines.get(i), cx - this.font.width(lines.get(i)) / 2, ny + i * 10,
                    ZenkaiPalette.TEXT, true);
        }
        if (!modsOpen) {
            var desc = this.font.split(Component.translatable("screen.zenkai.training_hub.card." + key), iw - 6);
            for (int i = 0; i < Math.min(6, desc.size()); i++) {
                g.drawString(this.font, desc.get(i), cx - this.font.width(desc.get(i)) / 2, iy + 54 + i * 10,
                        ZenkaiPalette.TEXT_DIM, true);
            }
        }
        // El récord va anclado al pie de la tarjeta, sea cual sea su alto.
        int foot = iy + ih - 24;
        g.fill(ix + 6, foot, ix + iw - 6, foot + 1, 0xFF46405A);
        g.drawString(this.font, Component.translatable("screen.zenkai.training_hub.card.record"),
                ix + 6, foot + 4, ZenkaiPalette.TEXT_DIM, true);
        String value = record == null ? "-" : record >= 20_000 ? ZenkaiNumbers.format((long) record) : Integer.toString(record);
        g.drawString(this.font, value, ix + iw - 6 - this.font.width(value), foot + 13,
                ZenkaiPalette.TP_ON_DARK, true);
        if (record != null && record >= 20_000 && hovered) {
            com.hmc.zenkai.client.gui.TooltipText.render(g, this.font, Component.literal(ZenkaiNumbers.exact((long) record) + " TP"), mouseX, mouseY);
        }
    }

    /** Cabecera de la franja «TP Modifiers»: título, multiplicador de pesas y HTC (solo plegada) y un
     *  triángulo que dice si está abierta. Pulsarla pliega/despliega las filas de debajo. */
    private void renderStrip(GuiGraphics g, int x, int y, int w, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + STRIP_H;
        int ix = x + 2, iy = y + 2, iw = w - 4, ih = STRIP_H - 4;
        NineSlice.plateFrame(g, ix, iy, iw, ih);
        if (hovered) g.fill(ix, iy, ix + iw, iy + ih, 0x22FFD966);
        g.drawString(this.font, Component.translatable("screen.zenkai.training_hub.panel.title"),
                ix + 4, iy + 1, ZenkaiPalette.TEXT, true);
        // Triángulo a mano (sin glifo de fuente): 7 px de ancho, apunta abajo si está plegada y arriba si abierta.
        int tx = ix + iw - 4 - 7, ty = iy + 3;
        for (int r = 0; r < 4; r++) {
            int row = modsOpen ? 3 - r : r;
            g.fill(tx + row, ty + r, tx + 7 - row, ty + r + 1, ZenkaiPalette.TP_ON_DARK);
        }
        if (!modsOpen && mc.player != null) {
            double mult = WeightSystem.tpFactor(mc.player)
                    * com.hmc.zenkai.feature.training.HtcStay.tpMult(mc.player);
            String txt = "x" + ZenkaiNumbers.fmt2(mult);
            g.drawString(this.font, txt, tx - 6 - this.font.width(txt), iy + 1, ZenkaiPalette.OK, true);
        }
    }

    /** Margen derecho fijo para cualquier texto alineado a la derecha de este panel — pegado a `x+w`
     *  a secas quedaba a ras del borde/las esquinas del panel (feedback de imagen: "ajusta el
     *  margen de la letra"). */
    private static final int PANEL_RIGHT_MARGIN = 3;

    /**
     * Panel "TP Modifiers" — antigua sección "Carga" de StatsScreen, ampliada con HTC y fatiga.
     * Rediseño 2026-09-10 (pedido explícito del usuario, "solo 1 texto de gravedad"): el
     * desglose de equipo/gravedad ambiental/% de carga que antes vivía en 3-4 filas siempre
     * visibles se movió DETRÁS de un botón — la fila "Gravity" (ver renderGravityRow) abre un
     * popup con el mismo formato de colores que los popups de StatsScreen (renderGravityPopup).
     * Aquí solo quedan: Gravity (botón), TP bonus, HTC si aplica, y tres filas de eficiencia
     * efectiva (pesas+gravedad × HTC × fatiga de ESA categoría) — una por Combat/Meditation/
     * Target Practice, SIEMPRE visibles: las fatigas de entrenamiento ya no se comparten entre
     * categorías (2026-09-09, ver TrainingCategory), así que ya no existe un "efectivo" único.
     */
    private void renderModifiersPanel(GuiGraphics g, int x, int y, int w, int mouseX, int mouseY) {
        var player = mc.player;
        assert player != null;

        double load = att.getWeightLoad();
        boolean inHtc = com.hmc.zenkai.feature.training.HtcStay.inside(player);
        double weightMult = WeightSystem.tpFactor(player);
        double htcMult = com.hmc.zenkai.feature.training.HtcStay.tpMult(player);
        double baseMult = weightMult * htcMult;

        int ty = y;
        renderGravityRow(g, x, ty, w, player, mouseX, mouseY);
        ty += GRAVITY_ROW_H + 2;

        // Siempre visible, incluso en x1.00: es la MISMA cifra que ya multiplican las filas de
        // eficiencia de abajo (baseMult), así que ocultarla cuando vale 1 rompería la lectura de
        // "por qué Combat efficiency es x4.04 y no x4.19" al comparar con HTC.
        panelRow(g, x, ty, w,
                Component.translatable("screen.zenkai.stats_screen.stat.weight_tp.label"),
                Component.literal("x" + ZenkaiNumbers.fmt2(weightMult)));
        ty += PANEL_ROW_H;

        if (inHtc) {
            panelRow(g, x, ty, w,
                    Component.translatable("screen.zenkai.training_hub.panel.htc_mult"),
                    Component.literal("x" + ZenkaiNumbers.fmt2(htcMult)));
            if (mouseX >= x && mouseX < x + w && mouseY >= ty && mouseY < ty + PANEL_ROW_H) {
                long left = com.hmc.zenkai.feature.training.HtcStay.left(player);
                Component tip = left > 0L
                        ? Component.translatable("screen.zenkai.training_hub.panel.htc_left", ZenkaiNumbers.clock(left))
                        : Component.translatable("screen.zenkai.training_hub.panel.htc_rest",
                                ZenkaiNumbers.clock(com.hmc.zenkai.feature.training.HtcStay.refreshIn(player)));
                g.renderTooltip(this.font, this.font.split(tip, 200), mouseX, mouseY);
            }
            ty += PANEL_ROW_H;
        }

        // Una fila EFECTIVA por categoría (2026-09-09, pedido explícito del usuario: las
        // fatigas de entrenamiento ya no se comparten entre categorías, ver TrainingCategory) —
        // antes era una sola fila "fatiga" + una sola fila "efectivo" combinadas, pero con tres
        // fatigas independientes un único "efectivo" ya no significa nada. Cada fila de aquí YA
        // incluye pesas+HTC (baseMult) multiplicados por la fatiga de ESA categoría — es
        // literalmente "cuánto TP real estás sacando ahora mismo de entrenar así". null (el
        // packet aún no respondió) se trata como sin penalización, igual que antes. Tooltip con
        // cuánto/en cuánto tiempo decae — pedido explícito del usuario.
        ty = fatigueRow(g, x, ty, w, mouseX, mouseY, "screen.zenkai.training_hub.panel.effective_combat",
                baseMult, combatFatigueEfficiency);
        ty = fatigueRow(g, x, ty, w, mouseX, mouseY, "screen.zenkai.training_hub.panel.effective_meditation",
                baseMult, meditationFatigueEfficiency);
        ty = fatigueRow(g, x, ty, w, mouseX, mouseY, "screen.zenkai.training_hub.panel.effective_target_practice",
                baseMult, targetPracticeFatigueEfficiency);
        // 4ª fila (Fase 4 de la 0.7.0): rondas de drones de la cámara de gravedad, fatiga GRAVITY propia.
        fatigueRow(g, x, ty, w, mouseX, mouseY, "screen.zenkai.training_hub.panel.effective_gravity",
                baseMult, gravityFatigueEfficiency);
    }

    /** Una fila "eficiencia de X" = baseMult (pesas × HTC) × fatiga de esa categoría. Devuelve
     *  la Y de la siguiente fila. */
    private int fatigueRow(GuiGraphics g, int x, int y, int w, int mouseX, int mouseY, String labelKey,
                           double baseMult, Double categoryEfficiency) {
        double eff = baseMult * (categoryEfficiency != null ? categoryEfficiency : 1.0);
        panelRow(g, x, y, w, Component.translatable(labelKey),
                Component.literal("x" + ZenkaiNumbers.fmt2(eff)));
        if (mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + PANEL_ROW_H) {
            g.renderTooltip(this.font, this.font.split(fatigueTooltip(categoryEfficiency), 200), mouseX, mouseY);
        }
        return y + PANEL_ROW_H;
    }

    /**
     * Tooltip de "¿en cuánto baja/se reinicia la fatiga?" — pedido explícito del usuario. La
     * fatiga REAL de esta categoría no viaja por ningún packet (solo la eficiencia YA resultante,
     * ver TrainingFatiguePacket), pero se puede recuperar invirtiendo la MISMA fórmula que
     * TrainingHooks.currentEfficiency() usa para calcularla: m = h/(h+fatiga), así que
     * fatiga = h·(1/m - 1). Con esa fatiga y la tasa de decaimiento (ServerConfig, Type.SERVER =
     * ya sincronizado, no hace falta pedir nada nuevo al servidor) se deriva un "vuelve a estar
     * fresco en ~X min" REAL para ESTE jugador ahora mismo, no un texto genérico de mecánica —
     * mismo espíritu que el resto de Training: nunca mostrar un número que el cliente adivina.
     */
    private Component fatigueTooltip(Double categoryEfficiency) {
        double h = ServerConfig.trainingFatigueHalfLife();
        double minEff = ServerConfig.trainingMinEfficiency();
        double decayPerMin = ServerConfig.trainingFatigueDecayPerMinute();
        double eff = categoryEfficiency != null ? categoryEfficiency : 1.0;

        if (eff >= 0.999) {
            return Component.translatable("screen.zenkai.training_hub.panel.fatigue_tooltip.fresh",
                    ZenkaiNumbers.fmt2(decayPerMin));
        }
        // En el suelo de eficiencia (o decayPerMin=0, config a mano): m ya no distingue "justo en
        // el suelo" de "muy por encima", así que invertir la fórmula subestimaría la fatiga real
        // — mejor no prometer una cuenta atrás que se quedaría corta.
        if (eff <= minEff + 1.0e-6 || decayPerMin <= 0) {
            return Component.translatable("screen.zenkai.training_hub.panel.fatigue_tooltip.floor",
                    ZenkaiNumbers.fmt2(decayPerMin));
        }
        double fatigue = h * (1.0 / eff - 1.0);
        double minutesToZero = fatigue / decayPerMin;
        return Component.translatable("screen.zenkai.training_hub.panel.fatigue_tooltip.eta",
                ZenkaiNumbers.fmt2(decayPerMin), Math.max(1, Math.round(minutesToZero)));
    }

    private void panelRow(GuiGraphics g, int x, int y, int w, Component label, Component value) {
        PanelText.onPanel(g, this.font, label, x, y, ZenkaiPalette.MUTED_ON_PANEL);
        PanelText.rightOnPanel(g, this.font, value, x + w - PANEL_RIGHT_MARGIN, y, ZenkaiPalette.OK_ON_PANEL);
    }

    // ── Gravedad: fila-botón + popup de detalle ─────────────────────────────

    /** Fila "Gravity: xN" — GENÉRICA (sirve para cualquier fuente: Kaiosama, HTC, la futura
     *  cámara de gravedad). Botón DE VERDAD, no solo un highlight al pasar el ratón (pedido
     *  explícito del usuario, "que se vea que es un botón"): marco de 1px + fondo propio
     *  SIEMPRE visibles, mismo lenguaje que renderHubOption, con un fondo más claro al pasar el
     *  ratón encima. Sin tooltip propio (pedido explícito del usuario, "elimina el tooltip, ya
     *  se entiende con el popup") — toda la información vive en renderGravityPopup. El clic lo
     *  procesa clickHub (mismo hit-test de Y que aquí, factorizado en GRAVITY_ROW_Y para que no
     *  puedan desincronizarse). */
    private void renderGravityRow(GuiGraphics g, int x, int y, int w, Player player, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + GRAVITY_ROW_H;

        // Caja del botón: GRAVITY_ROW_H (15px), no PANEL_ROW_H (12px) — con solo 12 el marco de
        // abajo quedaba pegado al texto de la fila siguiente ("TP bonus"), el "solapamiento"
        // real reportado en la imagen. El texto se dibuja en y+2 (no y) para quedar centrado
        // dentro de esa caja más alta en vez de pegado a su borde superior.
        g.fill(x, y - 1, x + w, y + GRAVITY_ROW_H - 1, hovered ? ZenkaiPalette.ROW_HOVER : ZenkaiPalette.INSET_BG);
        g.fill(x, y - 1, x + w, y, ZenkaiPalette.BORDER_IN);
        g.fill(x, y + GRAVITY_ROW_H - 2, x + w, y + GRAVITY_ROW_H - 1, ZenkaiPalette.BORDER_IN);
        g.fill(x, y - 1, x + 1, y + GRAVITY_ROW_H - 1, ZenkaiPalette.BORDER_IN);
        g.fill(x + w - 1, y - 1, x + w, y + GRAVITY_ROW_H - 1, ZenkaiPalette.BORDER_IN);

        double gravityMult = WeightSystem.gravityMultiplier(player);
        PanelText.onPanel(g, this.font,
                Component.translatable("screen.zenkai.training_hub.panel.gravity"),
                x + 4, y + 2, ZenkaiPalette.LABEL_ON_PANEL);
        PanelText.rightOnPanel(g, this.font, Component.literal("x" + ZenkaiNumbers.fmt2(gravityMult)),
                x + w - PANEL_RIGHT_MARGIN - 4, y + 2, ZenkaiPalette.OK_ON_PANEL);
    }

    /** Fila del popup de gravedad. `bar >= 0` dibuja además una barra bajo el texto — mismo
     *  espíritu que StatsScreen.Row, versión reducida (este popup no necesita cabeceras). */
    private record GravityRow(Component label, Component value, int color, float bar) {
        static GravityRow of(Component l, Component v, int c) { return new GravityRow(l, v, c, -1f); }
        static GravityRow bar(Component l, Component v, int c, float pct) {
            return new GravityRow(l, v, c, pct);
        }
        boolean hasBar() { return bar >= 0f; }
    }

    /** Desglose SIN la fila "Source": esa se pinta aparte como línea propia de lado a lado
     *  (ver renderGravityPopup) — con nombres largos como "Hyperbolic Time Chamber" no cabía
     *  compartiendo línea con una etiqueta "Source" sin solaparse (feedback de imagen,
     *  2026-09-10). Multiplicador cosmético, equipo físico y gravedad ambiental por separado, y
     *  el TOTAL — pedido explícito del usuario, "que al final corresponda a la suma total".
     *  equipped + ambient == el numerador de la fila Total, siempre. El valor del Total YA NO
     *  repite el porcentaje entre paréntesis (la barra de debajo ya lo enseña) — ese texto
     *  extra era la otra mitad del solapamiento original. */
    private List<GravityRow> buildGravityRows(Player player) {
        List<GravityRow> out = new ArrayList<>();
        // Lo que pesan las pesas bajo esta gravedad (equipo × g): así equipped + ambient = el total real.
        double equipped = WeightSystem.effectiveEquippedTons(player);
        double ambient = WeightSystem.ambientTons(player);
        double capacity = WeightSystem.playerCapacity(att);
        double load = att.getWeightLoad();
        String sourceKey = WeightSystem.gravitySourceNameKey(player);

        if (sourceKey != null) {
            out.add(GravityRow.of(Component.translatable("screen.zenkai.training_hub.popup.gravity.multiplier"),
                    Component.literal("x" + ZenkaiNumbers.fmt2(WeightSystem.gravityMultiplier(player))),
                    ZenkaiPalette.VALUE));
        }
        // Toneladas con ZenkaiNumbers.tons: a ×500 el total pasaba de 20 caracteres y pisaba la etiqueta.
        out.add(GravityRow.of(Component.translatable("screen.zenkai.training_hub.popup.gravity.equipped"),
                Component.literal(ZenkaiNumbers.tons(equipped) + " t"), ZenkaiPalette.TEXT));
        out.add(GravityRow.of(Component.translatable("screen.zenkai.training_hub.popup.gravity.ambient"),
                Component.literal(ZenkaiNumbers.tons(ambient) + " t"), ZenkaiPalette.TEXT));
        out.add(GravityRow.bar(Component.translatable("screen.zenkai.training_hub.popup.gravity.total"),
                Component.literal(ZenkaiNumbers.tons(equipped + ambient) + " / " + ZenkaiNumbers.tons(capacity) + " t"),
                ZenkaiPalette.SECTION_LOAD, (float) Math.min(100.0, load * 100)));
        return out;
    }

    /** Popup de detalle, MISMO formato de colores/marco que los popups laterales de StatsScreen
     *  (tres anillos BORDER_IN/BORDER_MID/POPUP_BG, título en GOLD) — pedido explícito del
     *  usuario. Se abre a la derecha del panel, igual criterio de clamp que StatsScreen. */
    private void renderGravityPopup(GuiGraphics g, int mouseX, int mouseY) {
        var player = mc.player;
        if (player == null) return;
        List<GravityRow> rows = buildGravityRows(player);
        String sourceKey = WeightSystem.gravitySourceNameKey(player);

        final int rowH = 11, barExtra = 8, sourceLineH = 11;
        int h = 7 + 13 + sourceLineH;
        for (GravityRow r : rows) h += rowH + (r.hasBar() ? barExtra : 0);
        h += 8;

        int x = Mth.clamp(panelLeft + BG_W + GRAVITY_POPUP_GAP, 2, this.width - GRAVITY_POPUP_W - 2);
        int y = panelTop + GRAVITY_ROW_Y;

        NineSlice.plateFrame(g, x, y, GRAVITY_POPUP_W, h);

        int tx = x + 8, tr = x + GRAVITY_POPUP_W - 8, ty = y + 6;
        g.drawString(this.font, ScreenTitle.styled(
                        Component.translatable("screen.zenkai.training_hub.panel.gravity")),
                tx, ty, ZenkaiPalette.GOLD, true);
        ty += 13;

        // Fuente de lado a lado, sin etiqueta compartiendo línea — "Hyperbolic Time Chamber"
        // no cabía junto a "Source:" sin solaparse (feedback de imagen), ver buildGravityRows.
        Component sourceText = sourceKey != null
                ? Component.translatable(sourceKey)
                : Component.translatable("screen.zenkai.training_hub.popup.gravity.source.none");
        g.drawString(this.font, sourceText, tx,
                ty, sourceKey != null ? ZenkaiPalette.GOLD : ZenkaiPalette.TEXT_DIM, true);
        ty += sourceLineH;

        for (GravityRow r : rows) {
            g.drawString(this.font, r.label(), tx + 6, ty + 4, ZenkaiPalette.TEXT_DIM, true);
            g.drawString(this.font, r.value(), tr - this.font.width(r.value()), ty + 4, r.color(), true);
            ty += rowH;
            if (r.hasBar()) {
                StatBar.drawOnDark(g, tx + 6, ty + 5, tr - tx - 6, StatBar.H_THIN,
                        r.bar(), 100.0, ZenkaiPalette.BAR_CONTROL);
                ty += barExtra;
            }
        }

        // Convención de ZenkaiNumbers: si alguna cifra salió compactada, el exacto va en tooltip.
        double equipped = WeightSystem.effectiveEquippedTons(player);
        double ambient = WeightSystem.ambientTons(player);
        double capacity = WeightSystem.playerCapacity(att);
        if (ZenkaiNumbers.isCompacted(equipped) || ZenkaiNumbers.isCompacted(ambient)
                || ZenkaiNumbers.isCompacted(equipped + ambient) || ZenkaiNumbers.isCompacted(capacity)) {
            g.renderComponentTooltip(this.font, List.of(
                    Component.translatable("screen.zenkai.training_hub.popup.gravity.equipped")
                            .append(": " + ZenkaiNumbers.exact(equipped) + " t"),
                    Component.translatable("screen.zenkai.training_hub.popup.gravity.ambient")
                            .append(": " + ZenkaiNumbers.exact(ambient) + " t"),
                    Component.translatable("screen.zenkai.training_hub.popup.gravity.total")
                            .append(": " + ZenkaiNumbers.exact(equipped + ambient) + " / "
                                    + ZenkaiNumbers.exact(capacity) + " t")),
                    mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (tutorial != null && tutorial.mouseClicked()) return true;
        if (button == 0 && clickHub(mouseX, mouseY)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private boolean clickHub(double mouseX, double mouseY) {
        int x = panelLeft + IN_X1;
        int w = IN_X2 - IN_X1;
        if (mouseX < x || mouseX >= x + w) return false;

        if (mouseY >= panelTop + CARD_Y && mouseY < panelTop + CARD_Y + cardH()) {
            for (int col = 0; col < 3; col++) {
                if (mouseX >= cardX(col) && mouseX < cardX(col) + CARD_W) {
                    mc.setScreen(switch (col) {
                        case 0 -> new ShadowTrainingScreen();
                        case 1 -> new MeditationScreen();
                        default -> new TargetPracticeScreen();
                    });
                    return true;
                }
            }
            return false;
        }
        if (mouseY >= panelTop + stripY() && mouseY < panelTop + stripY() + STRIP_H) {
            modsOpen = !modsOpen;
            if (!modsOpen) showGravityPopup = false;
            return true;
        }
        int gravityY = panelTop + GRAVITY_ROW_Y;
        if (modsOpen && mouseY >= gravityY && mouseY < gravityY + GRAVITY_ROW_H) {
            showGravityPopup = !showGravityPopup;
            return true;
        }
        return false;
    }
}
