package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.CommonPanel;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ScreenTitle;
import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.buttons.BackIconButton;
import com.hmc.zenkai.client.gui.buttons.PlayIconButton;
import com.hmc.zenkai.client.gui.widgets.TrainingWidgets;
import com.hmc.zenkai.feature.training.StartTargetPracticePacket;
import com.hmc.zenkai.feature.training.TrainingInfoRequestPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Opciones del Tiro al blanco (dificultad y duración). El juego pasa en el mundo ({@code TargetPractice}): Start cierra la
 * pantalla y empieza la cuenta atrás; con una ronda en marcha, la termina. El resultado sale en el aviso de arriba.
 */
public class TargetPracticeScreen extends Screen implements TrainingMinigameScreen {

    private static final int[] STEPS_PCT = {50, 75, 100, 125, 150, 175, 200};

    /** Los mismos pasos que Meditación. */
    private static final int[] DURATION_STEPS_SEC = {15, 30, 45, 60, 90, 120};
    /** Y de la primera línea del texto de intro: el «?» de la esquina (20 px) acaba en y=37. */
    private static final int INTRO_Y = 40;
    private int durationIndex = 1; // arranca en 30s

    // El beige real de common_screen.png va de x=12 a x=244 (muestreado píxel a píxel, ver
    // TrainingHubScreen) — 10/245 se metían 2px dentro del marco por cada lado.
    private static final int IN_X1 = CommonPanel.IN_X1;
    private static final int IN_X2 = CommonPanel.IN_X2;

    private int stepIndex = 2; // arranca en 100%
    private Integer introRecord = null;
    private Integer introPotential = null;

    private int panelLeft, panelTop;
    private int panelW, panelH;
    private List<FormattedCharSequence> introLines;
    /** Y (relativo al panel) del stepper de dificultad — calculado UNA VEZ a partir de las
     *  líneas de intro reales, con una franja fija reservada para potencial/récord aunque el
     *  packet todavía no haya respondido, así los botones nunca "saltan" cuando llega el dato
     *  (mismo problema que ya documentó ShadowTrainingScreen para su propio stepper). */
    private int stepperY;

    public TargetPracticeScreen() {
        super(Component.translatable("screen.zenkai.training_hub.row.target_practice"));
    }

    @Override
    protected void init() {
        var w = CommonPanel.fitAxis(this.width, CommonPanel.MARGIN, CommonPanel.MARGIN);
        // Misma reserva inferior que ZenkaiMenuScreen (TrainingHub y Shadow): con CommonPanel.MARGIN el panel
        // quedaba 5 px de GUI más abajo y saltaba al entrar desde el hub (medido con ScreenShots, 2026-10-29).
        var h = CommonPanel.fitAxis(this.height, CommonPanel.TITLE_RESERVE, ZenkaiMenuScreen.TAB_RESERVE);
        panelW = w.size();
        panelH = h.size();
        panelLeft = w.pos();
        panelTop = h.pos();
        // 4 px de aire por lado: partido a panelW - 24 (232 px) el texto centrado llegaba a los dos bordes del beige (231 px).
        introLines = this.font.split(
                Component.translatable("screen.zenkai.target_practice.intro.short"), (IN_X2 - IN_X1) - 8);
        stepperY = INTRO_Y + introLines.size() * 10 + 6;
        buildWidgets();
        requestInfo();
    }

    /** (Re)pide récord y TP potencial al abrir y cada vez que cambia una opción. */
    private void requestInfo() {
        introRecord = null;
        introPotential = null;
        PacketDistributor.sendToServer(new TrainingInfoRequestPacket(
                TrainingInfoRequestPacket.TARGET_PRACTICE, DURATION_STEPS_SEC[durationIndex] * 20,
                STEPS_PCT[stepIndex] / 100f));
    }

    private void buildWidgets() {
        this.clearWidgets();
        // Back en icono atlas / Start en ▶ — mismos íconos ya existentes que
        // ShadowTrainingScreen/MeditationScreen, con tooltip (pedido explícito del usuario) para
        // que el icono solo no tenga que explicarse por sí mismo.
        BackIconButton backBtn = new BackIconButton(
                CommonPanel.iconLeft(panelLeft), CommonPanel.iconBottom(panelTop, panelH), CommonPanel.ICON, this::onClose);
        backBtn.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.back")));
        addRenderableWidget(backBtn);

        PlayIconButton startBtn = new PlayIconButton(
                CommonPanel.iconRight(panelLeft), CommonPanel.iconBottom(panelTop, panelH), CommonPanel.ICON, this::startSession);
        startBtn.setTooltip(Tooltip.create(Component.translatable("screen.zenkai.target_practice.start")));
        addRenderableWidget(startBtn);
        addRenderableWidget(com.hmc.zenkai.client.gui.buttons.HelpIconButton.hint(
                CommonPanel.iconRight(panelLeft), CommonPanel.iconTop(panelTop), CommonPanel.ICON, Component.translatable("screen.zenkai.target_practice.intro")));

        // Dos fichas de opción (plantilla de Training): dificultad y duración de sesión.
        int chipY = panelTop + stepperY;
        addRenderableWidget(new TrainingWidgets.OptionChip(panelLeft + TrainingWidgets.CHIP_X, chipY,
                Component.translatable("screen.zenkai.training.difficulty"),
                () -> Component.literal(STEPS_PCT[stepIndex] + "%"), this::decrease, this::increase));
        addRenderableWidget(new TrainingWidgets.OptionChip(panelLeft + TrainingWidgets.CHIP_X,
                chipY + TrainingWidgets.CHIP_H + TrainingWidgets.CHIP_GAP,
                Component.translatable("screen.zenkai.training.length"),
                () -> Component.translatable("screen.zenkai.meditation.session_length_value", DURATION_STEPS_SEC[durationIndex]),
                this::decreaseDuration, this::increaseDuration));
    }

    private void decrease() { stepIndex = Math.max(0, stepIndex - 1); requestInfo(); }
    private void increase() { stepIndex = Math.min(STEPS_PCT.length - 1, stepIndex + 1); requestInfo(); }

    private void decreaseDuration() { durationIndex = Math.max(0, durationIndex - 1); requestInfo(); }
    private void increaseDuration() { durationIndex = Math.min(DURATION_STEPS_SEC.length - 1, durationIndex + 1); requestInfo(); }

    private void startSession() {
        PacketDistributor.sendToServer(new StartTargetPracticePacket(DURATION_STEPS_SEC[durationIndex], STEPS_PCT[stepIndex] / 100f));
        Minecraft.getInstance().setScreen(null);
    }

    @Override
    public void onTrainingInfoReceived(int record, int potentialTp) {
        introRecord = record;
        introPotential = potentialTp;
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(new TrainingHubScreen());
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        CommonPanel.blit(g, panelLeft, panelTop, panelW, panelH);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        ScreenTitle.drawAbovePanel(g, this.font, this.title, panelLeft + panelW / 2, panelTop);
        int cx = panelLeft + panelW / 2;
        int ty = panelTop + INTRO_Y;
        for (var line : introLines) {
            PanelText.onPanel(g, this.font, line, cx - this.font.width(line) / 2, ty, ZenkaiPalette.MUTED_ON_PANEL);
            ty += 10;
        }
        TrainingWidgets.footer(g, this.font, panelLeft, panelTop, panelH, introPotential, introRecord);
    }

    @Override public boolean isPauseScreen() { return false; }
}
