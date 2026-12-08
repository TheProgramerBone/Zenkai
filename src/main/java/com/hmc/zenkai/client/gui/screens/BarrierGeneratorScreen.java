package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.client.gui.menu.BarrierGeneratorMenu;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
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
 * la ranura de la lente con su silueta, un panel de lectura con lente, radio, integridad, consumo y estado, y en la
 * cabecera el botón de visualización (Siempre / Al colocar / Oculta). Tres mejoras. Fondo == tools/gen_lens_machine_screens.py.
 */
public class BarrierGeneratorScreen extends KiMachineScreen<BarrierGeneratorMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/barrier_generator.png");
    private static final ResourceLocation LENS_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_lens.png");

    /** Panel (66,30)-(218,137) == gen_lens_machine_screens.py; texto con 5 px de margen. */
    private static final int INFO_X = 71, INFO_Y = 36, INFO_LH = 11, INFO_R = 213;
    /** Botón de visualización, a la derecha de la cabecera (alineado con el borde del panel). */
    private static final int MODE_W = 66, MODE_H = 14, MODE_X = 218 - MODE_W, MODE_Y = 4;

    private TechButton modeButton;

    public BarrierGeneratorScreen(BarrierGeneratorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected ResourceLocation background() { return BG; }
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
        modeButton = new TechButton(leftPos + MODE_X, topPos + MODE_Y, MODE_W, MODE_H, modeLabel(),
                TechButton.Kind.SECONDARY, () -> {
                    if (minecraft != null && minecraft.gameMode != null) {
                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, BarrierGeneratorMenu.BTN_MODE);
                    }
                });
        addRenderableWidget(modeButton);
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
        if (modeButton != null) modeButton.setMessage(PanelText.fit(font, modeLabel(), MODE_W - 6));
        drawHeader(g, menu.isActive());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        drawVBar(g, BAR_X, BAR_Y, BAR_W, BAR_H, menu.energyFraction(),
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
                : ZenkaiNumbers.screen((long) BarrierGeneratorBlockEntity.RADIUS[tier]) + " m"), ZenkaiTechPalette.TEXT_ON_SCREEN);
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

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        if (inside(lmx, lmy, MODE_X, MODE_Y, MODE_W, MODE_H)) {
            String id = modeId(menu.mode());
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.mode." + id).withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.mode." + id + ".desc").withStyle(ChatFormatting.GRAY)),
                    TipLine.of(Component.translatable("screen.zenkai.barrier_generator.mode.click").withStyle(ChatFormatting.DARK_GRAY))));
            return;
        }
        if (inside(lmx, lmy, BAR_X - 1, BAR_Y - 1, BAR_W + 2, BAR_H + 2)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable("screen.zenkai.ki_chamber.fe").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.energy()) + " / "
                            + ZenkaiNumbers.exact((long) menu.energyCapacity()) + " FE"))));
            return;
        }
        emptySlotTooltip(g, mouseX, mouseY);
    }
}
