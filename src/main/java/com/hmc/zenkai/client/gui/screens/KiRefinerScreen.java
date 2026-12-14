package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.KiRefinerMenu;
import com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kirefine.KiRefiningRecipe;
import com.hmc.zenkai.feature.telemetry.MachineHistory;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Refinador de Ki (0.7.2 §3.8). De izquierda a derecha: FE, entrada y siembra · lente, catalizador, avance y el panel
 * con el destino y lo que falta · salida. El estado sale de las MISMAS reglas que usa la máquina
 * ({@link KiRefinerBlockEntity#evaluate}). Fondo: tools/gen_ki_refiner_screen.py.
 */
public class KiRefinerScreen extends KiMachineScreen<KiRefinerMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/ki_refiner.png");
    private static final ResourceLocation LENS_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_lens.png");
    private static final ResourceLocation CRYSTAL_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_namek_crystal.png");

    private static final int SEED_X = 66, SEED_W = 8, OUT_X = 222, OUT_W = 16;
    public static final int PROG_X = 126, PROG_Y = 40, PROG_W = 30, PROG_H = 6;
    private static final int ON_X = 160, ON_Y = 35, ON_W = 56, ON_H = 14;
    private static final int MODE_X = 141, VIEW_X = 191, HEAD_Y = 4, MODE_W = 46, VIEW_W = 48, HEAD_H = 13;
    private static final int LEFT = 90, RIGHT = 210;
    private static final int USE_Y = KiRefinerMenu.LENS_Y + 18, USE_W = 16, USE_H = 3;
    private static final int GRAPH_X = 100, GRAPH_Y = 75, GRAPH_W = MachineHistory.SAMPLES, GRAPH_H = 50;
    private static final int GRAPH_FLOOR = 100;

    private TechButton onButton, modeButton, viewButton;
    private boolean graphView;

    /** Solo para las capturas automáticas: fuerza la vista en el próximo refresco. */
    @Nullable private static Boolean devView;

    public static void devSetGraphView(boolean v) { devView = v; }

    public KiRefinerScreen(KiRefinerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected ResourceLocation background() { return BG; }

    @Override
    protected @Nullable ResourceLocation workGhost(int handlerIndex) {
        return handlerIndex == KiRefinerBlockEntity.SLOT_LENS ? LENS_GHOST
                : handlerIndex == KiRefinerBlockEntity.SLOT_CATALYST ? CRYSTAL_GHOST : null;
    }

    @Override protected String tankTipKey() { return "screen.zenkai.ki_refiner.tank.tip"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.ki_refiner.tank.tip"; }

    @Override
    protected @Nullable String slotKey(int slotIndex) {
        int lens = KiRefinerBlockEntity.UPGRADES.length;
        return slotIndex == lens ? "screen.zenkai.ki_refiner.slot.lens"
                : slotIndex == lens + 1 ? "screen.zenkai.ki_refiner.slot.catalyst" : null;
    }

    @Override
    protected String fluidSlotKey(boolean second) {
        return second ? "screen.zenkai.ki_refiner.slot.seed" : "screen.zenkai.fluid_slot";
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    @Override
    protected void init() {
        super.init();
        onButton = new TechButton(leftPos + ON_X, topPos + ON_Y, ON_W, ON_H, Component.empty(), TechButton.Kind.SECONDARY,
                () -> press(KiRefinerMenu.BUTTON_TOGGLE));
        modeButton = new TechButton(leftPos + MODE_X, topPos + HEAD_Y, MODE_W, HEAD_H, Component.empty(),
                TechButton.Kind.SECONDARY, () -> press(KiRefinerMenu.BUTTON_MODE));
        viewButton = new TechButton(leftPos + VIEW_X, topPos + HEAD_Y, VIEW_W, HEAD_H, Component.empty(),
                TechButton.Kind.SECONDARY, () -> {
                    graphView = !graphView;
                    refresh();
                });
        addRenderableWidget(onButton);
        addRenderableWidget(modeButton);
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
        modeButton.setMessage(Component.translatable(menu.upMode() ? "screen.zenkai.ki_refiner.up"
                : "screen.zenkai.ki_refiner.down"));
        viewButton.setMessage(Component.translatable(graphView ? "screen.zenkai.machine.view_reading"
                : "screen.zenkai.machine.view_graph"));
    }

    // ── Lo que hará la máquina (mismas reglas que el servidor) ───────────────

    private @Nullable KiRefiningRecipe recipe() {
        if (minecraft == null || minecraft.level == null) return null;
        return KiRefiningRecipe.select(minecraft.level.getRecipeManager(), menu.upMode(), menu.tankType(), menu.lens())
                .map(h -> h.value()).orElse(null);
    }

    private KiRefinerBlockEntity.State state(@Nullable KiRefiningRecipe r) {
        boolean any = r != null || minecraft != null && minecraft.level != null
                && KiRefiningRecipe.anyFor(minecraft.level.getRecipeManager(), menu.upMode(), menu.tankType());
        int cost = 0;
        if (r != null) {
            int step = Math.max(0, Math.min(menu.speedStep(), r.ticks() - menu.progress()));
            cost = KiRefinerBlockEntity.cost(r, menu.progress(), step);
        }
        return KiRefinerBlockEntity.evaluate(menu.contents(), r, any, cost);
    }

    private Component stateText(KiRefinerBlockEntity.State s, @Nullable KiRefiningRecipe r) {
        String key = "screen.zenkai.ki_refiner.state." + s.name().toLowerCase(Locale.ROOT);
        if (s == KiRefinerBlockEntity.State.READY) {
            return Component.translatable(menu.isWorking() ? "screen.zenkai.ki_refiner.state.working" : key);
        }
        KiRefiningRecipe.KiAmount seed = r == null ? null : r.seed().orElse(null);
        if (s == KiRefinerBlockEntity.State.SEED_MISSING && seed != null) {
            return Component.translatable(key + "." + seed.ki().name().toLowerCase(Locale.ROOT),
                    ZenkaiNumbers.screen((long) seed.amount()));
        }
        if (s == KiRefinerBlockEntity.State.SEED_MISMATCH && menu.seedType() != null) {
            return Component.translatable(key + "." + menu.seedType().name().toLowerCase(Locale.ROOT));
        }
        if (s == KiRefinerBlockEntity.State.NO_CATALYST && r != null && r.catalyst().isPresent()) {
            ItemStack[] items = r.catalyst().get().getItems();
            if (items.length > 0) return Component.translatable(key, items[0].getHoverName());
        }
        if (s == KiRefinerBlockEntity.State.NOT_ENOUGH_INPUT && r != null) {
            return Component.translatable(key, ZenkaiNumbers.screen((long) r.inputAmount()));
        }
        return Component.translatable(key);
    }

    private static Component mb(long v) { return Component.literal(ZenkaiNumbers.screen(v) + " mB"); }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isWorking());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        drawMachineBars(g, menu.isWorking());
        KiEnergyType seed = menu.seedType(), out = menu.outputType();
        drawKiTank(g, SEED_X, BAR_Y, SEED_W, barH(), menu.seedAmount() / (float) KiRefinerBlockEntity.SEED_CAPACITY,
                seed == null ? null : sprite(seed));
        drawKiTank(g, OUT_X, BAR_Y, OUT_W, barH(), menu.outputAmount() / (float) menu.outputCapacity(),
                out == null ? null : sprite(out));
        drawBar(g, PROG_X, PROG_Y, PROG_W, PROG_H, menu.progressFraction());

        KiRefiningRecipe r = recipe();
        int left = menu.catalystLeft();
        if (left > 0) {
            int of = r != null && r.catalyst().isPresent() ? Math.max(left, r.catalystBatches()) : left;
            drawBar(g, KiRefinerMenu.CATALYST_X, USE_Y, USE_W, USE_H, left / (float) of);
        }
        if (graphView) {
            int[] hist = menu.history();
            int scale = MachineHistory.niceScale(historyMax(hist), GRAPH_FLOOR);
            drawHistoryFrame(g, LEFT, RIGHT, 62, 130, Component.translatable("screen.zenkai.ki_refiner.history"),
                    mb(hist.length == 0 ? 0 : hist[hist.length - 1]), ZenkaiTechPalette.MAXED_ON_SCREEN, scale);
            drawHistory(g, GRAPH_X, GRAPH_Y, GRAPH_W, GRAPH_H, hist, scale, HISTORY_GREEN_BODY, ZenkaiTechPalette.LED_GREEN);
            return;
        }
        KiEnergyType target = r == null ? null : r.outputKi();
        labelValue(g, LEFT, RIGHT, 62, Component.translatable("screen.zenkai.ki_refiner.target"),
                target == null ? Component.literal("—") : Component.translatable("screen.zenkai.ki_refiner.ki."
                        + target.name().toLowerCase(Locale.ROOT)),
                target == null ? ZenkaiTechPalette.DIM_ON_SCREEN : 0xFF000000 | (target.argb() & 0xFFFFFF));
        g.fill(LEFT, 73, RIGHT, 74, ZenkaiTechPalette.SEG_OFF);

        KiRefinerBlockEntity.State s = state(r);
        int color = s == KiRefinerBlockEntity.State.READY ? ZenkaiTechPalette.MAXED_ON_SCREEN
                : s == KiRefinerBlockEntity.State.OFF ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN;
        List<FormattedCharSequence> lines = font.split(stateText(s, r), RIGHT - LEFT);
        for (int i = 0; i < Math.min(3, lines.size()); i++) g.drawString(font, lines.get(i), LEFT, 78 + i * 10, color, true);

        if (r != null) {
            int text = ZenkaiTechPalette.TEXT_ON_SCREEN;
            labelValue(g, LEFT, RIGHT, 108, Component.translatable("screen.zenkai.ki_refiner.uses"), mb(r.inputAmount()), text);
            labelValue(g, LEFT, RIGHT, 119, Component.translatable("screen.zenkai.ki_refiner.makes"), mb(r.outputAmount()), text);
            labelValue(g, LEFT, RIGHT, 130, Component.translatable("screen.zenkai.ki_refiner.energy"),
                    Component.literal(ZenkaiNumbers.screen((long) r.energy()) + " FE"), text);
        }
    }

    private void tankTooltip(GuiGraphics g, int mouseX, int mouseY, String key, @Nullable KiEnergyType t, int amount,
                             int capacity) {
        Component name = t == null ? Component.translatable(key)
                : Component.translatable(key).append(": ")
                .append(Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF)));
        drawTooltip(g, mouseX, mouseY, List.of(
                TipLine.of(name.copy().withStyle(ChatFormatting.BOLD)),
                TipLine.of(Component.literal(ZenkaiNumbers.exact((long) amount) + " / "
                        + ZenkaiNumbers.exact((long) capacity) + " mB")),
                TipLine.of(Component.translatable(key + ".tip").withStyle(ChatFormatting.GRAY))));
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        if (inside(lmx, lmy, SEED_X - 1, BAR_Y - 1, SEED_W + 2, barH() + 2)) {
            tankTooltip(g, mouseX, mouseY, "screen.zenkai.ki_refiner.seed_tank", menu.seedType(), menu.seedAmount(),
                    KiRefinerBlockEntity.SEED_CAPACITY);
            return;
        }
        if (inside(lmx, lmy, OUT_X - 1, BAR_Y - 1, OUT_W + 2, barH() + 2)) {
            tankTooltip(g, mouseX, mouseY, "screen.zenkai.ki_refiner.output_tank", menu.outputType(), menu.outputAmount(),
                    menu.outputCapacity());
            return;
        }
        if (menu.catalystLeft() > 0 && inside(lmx, lmy, KiRefinerMenu.CATALYST_X - 1, USE_Y - 1, USE_W + 2, USE_H + 2)) {
            drawTooltip(g, mouseX, mouseY, List.of(TipLine.of(Component.translatable(
                    "screen.zenkai.ki_refiner.catalyst_left", ZenkaiNumbers.screen((long) menu.catalystLeft())))));
            return;
        }
        if (graphView) {
            if (historyTooltip(g, mouseX, mouseY, GRAPH_X, GRAPH_Y, GRAPH_W, GRAPH_H, menu.history(), "mB",
                    ZenkaiTechPalette.LED_GREEN)) return;
        } else {
            KiRefiningRecipe r = recipe();
            // La FE del lote puede salir compactada: la cifra exacta, al pasar el ratón.
            if (r != null && ZenkaiNumbers.isCompacted(r.energy()) && inside(lmx, lmy, LEFT, 129, RIGHT - LEFT, 10)) {
                drawTooltip(g, mouseX, mouseY, List.of(
                        TipLine.of(Component.literal(ZenkaiNumbers.exact((long) r.energy()) + " FE"))));
                return;
            }
        }
        machineTooltip(g, mouseX, mouseY);
    }
}
