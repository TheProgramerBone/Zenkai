package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.KiCondenserMenu;
import com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kicondenser.CondenserMath;
import com.hmc.zenkai.feature.telemetry.MachineHistory;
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
 * Condensador de Ki (0.7.2 §3.8). Barras a la izquierda (FE, Ki Normal y el tanque estrecho de trazas) y el panel de
 * lectura con la producción y CADA multiplicador que la forma, o la gráfica. Fondo: tools/gen_ki_condenser_screen.py.
 */
public class KiCondenserScreen extends KiMachineScreen<KiCondenserMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/ki_condenser.png");
    private static final ResourceLocation LENS_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_lens.png");

    private static final int TRACE_X = 66, TRACE_W = 8;
    private static final int ON_X = 177, ON_Y = 35, ON_W = 62, ON_H = 14;
    private static final int VIEW_X = 187, VIEW_Y = 4, VIEW_W = 52, VIEW_H = 13;
    private static final int LEFT = 92, RIGHT = 233;
    private static final int GRAPH_X = 112, GRAPH_Y = 75, GRAPH_W = MachineHistory.SAMPLES, GRAPH_H = 50;
    /** Tope mínimo del eje, en mB por segundo. */
    private static final int GRAPH_FLOOR = 5;

    private TechButton onButton, viewButton;
    private boolean graphView;

    /** Solo para las capturas automáticas: fuerza la vista en el próximo refresco. */
    @Nullable private static Boolean devView;

    public static void devSetGraphView(boolean v) { devView = v; }

    public KiCondenserScreen(KiCondenserMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected ResourceLocation background() { return BG; }

    @Override
    protected @Nullable ResourceLocation workGhost(int handlerIndex) {
        return handlerIndex == KiCondenserBlockEntity.SLOT_LENS ? LENS_GHOST : null;
    }

    @Override protected String tankTipKey() { return "screen.zenkai.ki_condenser.tank.tip"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.ki_condenser.tank.tip"; }

    @Override
    protected @Nullable String slotKey(int slotIndex) {
        return slotIndex == KiCondenserBlockEntity.UPGRADES.length ? "screen.zenkai.ki_condenser.slot.lens" : null;
    }

    @Override
    protected String fluidSlotKey(boolean second) {
        return second ? "screen.zenkai.ki_condenser.slot.trace" : "screen.zenkai.fluid_slot";
    }

    @Override
    protected void init() {
        super.init();
        onButton = new TechButton(leftPos + ON_X, topPos + ON_Y, ON_W, ON_H, Component.empty(), TechButton.Kind.SECONDARY,
                () -> {
                    if (minecraft != null && minecraft.gameMode != null) {
                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, KiCondenserMenu.BUTTON_TOGGLE);
                    }
                });
        viewButton = new TechButton(leftPos + VIEW_X, topPos + VIEW_Y, VIEW_W, VIEW_H, Component.empty(),
                TechButton.Kind.SECONDARY, () -> {
                    graphView = !graphView;
                    refresh();
                });
        addRenderableWidget(onButton);
        addRenderableWidget(viewButton);
        refresh();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    private void refresh() {
        if (devView != null) {
            graphView = devView;
            devView = null;
        }
        onButton.setMessage(Component.translatable(menu.isOn() ? "screen.zenkai.machine.on" : "screen.zenkai.machine.off"));
        viewButton.setMessage(Component.translatable(graphView ? "screen.zenkai.machine.view_reading"
                : "screen.zenkai.machine.view_graph"));
    }

    private Component rate() {
        return Component.literal(ZenkaiNumbers.fmt2(menu.rateCenti() / 100.0) + " mB/s");
    }

    private static Component times(double factor) {
        return Component.literal("×" + ZenkaiNumbers.fmt2(factor));
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isWorking());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        drawMachineBars(g, menu.isWorking());
        drawKiTank(g, TRACE_X, BAR_Y, TRACE_W, barH(), menu.traceAmount() / (float) KiCondenserBlockEntity.TRACE_CAPACITY,
                menu.traceAmount() > 0 ? sprite(KiEnergyType.SUPER) : null);

        if (graphView) {
            int[] hist = menu.history();
            int scale = MachineHistory.niceScale(historyMax(hist), GRAPH_FLOOR);
            drawHistoryFrame(g, LEFT, RIGHT, 62, 130, Component.translatable("screen.zenkai.ki_condenser.history"), rate(),
                    ZenkaiTechPalette.MAXED_ON_SCREEN, scale);
            drawHistory(g, GRAPH_X, GRAPH_Y, GRAPH_W, GRAPH_H, hist, scale, HISTORY_GREEN_BODY, ZenkaiTechPalette.LED_GREEN);
            return;
        }
        labelValue(g, LEFT, RIGHT, 62, Component.translatable("screen.zenkai.ki_condenser.production"), rate(),
                ZenkaiTechPalette.MAXED_ON_SCREEN);
        g.fill(LEFT, 73, RIGHT, 74, ZenkaiTechPalette.SEG_OFF);

        int text = ZenkaiTechPalette.TEXT_ON_SCREEN;
        KiEnergyType lens = menu.lens();
        labelValue(g, LEFT, RIGHT, 78, Component.translatable("screen.zenkai.ki_condenser.lens."
                + (lens == null ? "none" : lens.name().toLowerCase(java.util.Locale.ROOT))),
                times(CondenserMath.lensFactor(lens)), text);
        CondenserMath.Environment env = menu.environment();
        labelValue(g, LEFT, RIGHT, 90, Component.translatable(env.langKey()), times(env.factor), text);
        labelValue(g, LEFT, RIGHT, 102, Component.translatable(menu.night() ? "screen.zenkai.ki_condenser.night"
                : "screen.zenkai.ki_condenser.day"), times(menu.night() ? CondenserMath.NIGHT : 1.0), text);
        labelValue(g, LEFT, RIGHT, 114, Component.translatable("screen.zenkai.ki_condenser.upgrades"),
                times(menu.speedStep()), text);
        if (env.traces()) {
            labelValue(g, LEFT, RIGHT, 129, Component.translatable("screen.zenkai.ki_condenser.traces"),
                    Component.literal("1:" + ZenkaiNumbers.screen((long) CondenserMath.TRACE_EVERY_MB)),
                    ZenkaiTechPalette.KI_SUPER);
        }
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        if (inside(lmx, lmy, TRACE_X - 1, BAR_Y - 1, TRACE_W + 2, barH() + 2)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.ki_condenser.trace_tank")
                            .withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.traceAmount()) + " / "
                            + ZenkaiNumbers.exact((long) KiCondenserBlockEntity.TRACE_CAPACITY) + " mB")),
                    TipLine.of(Component.translatable("screen.zenkai.ki_condenser.trace_tank.tip",
                                    ZenkaiNumbers.screen((long) CondenserMath.TRACE_EVERY_MB))
                            .withStyle(ChatFormatting.GRAY))));
            return;
        }
        if (graphView && historyTooltip(g, mouseX, mouseY, GRAPH_X, GRAPH_Y, GRAPH_W, GRAPH_H, menu.history(), "mB/s",
                ZenkaiTechPalette.LED_GREEN)) {
            return;
        }
        machineTooltip(g, mouseX, mouseY);
    }
}
