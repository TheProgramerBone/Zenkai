package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.menu.RecoveryTankMenu;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Pantalla del Tanque de recuperación (0.7.2; maqueta «A» aprobada por el usuario el 2026-12-07): barra de FE, un solo
 * medidor de fluido (agua o agua curativa, con su tinte: TechPanelScreen.drawFluidTank), la ranura del cristal de Namek
 * con su silueta y el panel de lectura con el paciente, su body y stamina, el ritmo y lo que le queda al cristal. Columna
 * de dos mejoras (almacenamiento y batería). Fondo == tools/gen_recovery_tank_screen.py; cifras por ZenkaiNumbers.
 */
public class RecoveryTankScreen extends KiMachineScreen<RecoveryTankMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/recovery_tank.png");
    private static final ResourceLocation CRYSTAL_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_namek_crystal.png");

    // ── Layout (== tools/gen_recovery_tank_screen.py) ────────────────────────
    private static final int INFO_X = 101, INFO_Y = 36, INFO_LH = 11;
    private static final int INFO_W = INFO_RIGHT - INFO_X;

    public RecoveryTankScreen(RecoveryTankMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected String tankTipKey() { return "screen.zenkai.recovery_tank.tank.tip"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.recovery_tank.tank.tip"; }   // no usa ki: nunca sale

    @Override
    protected ResourceLocation background() { return BG; }

    @Override
    protected @Nullable ResourceLocation workGhost(int handlerIndex) {
        return handlerIndex == RecoveryTankBlockEntity.SLOT_CRYSTAL ? CRYSTAL_GHOST : null;
    }

    private Fluid fluid() {
        return switch (menu.fluidKind()) {
            case 1 -> Fluids.WATER;
            case 2 -> ModFluids.HEALING_WATER.get();
            default -> Fluids.EMPTY;
        };
    }

    private List<SideTab> tabs;

    @Override
    protected List<SideTab> sideTabs() {
        if (tabs == null) {
            tabs = new java.util.ArrayList<>(super.sideTabs());
            tabs.add(new CupoSideTab(font, menu::cupoData, menu::cupoUsed, menu::cupoMax, menu::doorOpenData,
                    ZenkaiTechPalette.LED_GREEN, () -> {
                        if (minecraft != null && minecraft.gameMode != null) {
                            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, RecoveryTankMenu.BTN_DOOR);
                        }
                    }));
        }
        return tabs;
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isHealing());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        drawVBar(g, BAR_X, BAR_Y, BAR_W, barH(), menu.energyFraction(),
                menu.isHealing() ? ZenkaiTechPalette.LED_GREEN_MID : ZenkaiTechPalette.BAR_FILL);
        drawFluidTank(g, TANK_X, BAR_Y, BAR_W, barH(), fluid(), menu.tankFraction());
        // Etiqueta bajo la ranura del cristal, centrada en ella (carcasa: oscuro, sin sombra).
        Component crystal = Component.translatable("screen.zenkai.recovery_tank.crystal");
        PanelText.onPanel(g, font, PanelText.fit(font, crystal, 40),
                RecoveryTankMenu.CRYSTAL_X + 8 - Math.min(40, font.width(crystal)) / 2, RecoveryTankMenu.CRYSTAL_Y + 20,
                ZenkaiTechPalette.LABEL_ON_CHASSIS);

        int y = INFO_Y;
        int count = menu.patientCount();
        if (count <= 1) {
            // Un solo paciente: nombre, body y stamina, como siempre.
            Entity patient = patientEntity(0);
            Component name = patient == null ? Component.literal("—") : patient.getName();
            infoRow(g, INFO_X, y, "screen.zenkai.recovery_tank.patient", name,
                    patient == null ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN);
            y += INFO_LH;
            if (menu.isOccupied()) {
                infoRow(g, INFO_X, y, "screen.zenkai.recovery_tank.body", percent(menu.bodyPercent()), ZenkaiTechPalette.TEXT_ON_SCREEN);
                y += INFO_LH;
                infoRow(g, INFO_X, y, "screen.zenkai.recovery_tank.stamina", percent(menu.staminaPercent()), ZenkaiTechPalette.TEXT_ON_SCREEN);
                y += INFO_LH;
            }
        } else {
            // Varios: la cuenta y una fila por paciente (nombre y «cuerpo / resistencia»); los que no caben, «+N más».
            infoRow(g, INFO_X, y, "screen.zenkai.recovery_tank.cupo",
                    Component.literal(ZenkaiNumbers.screen((long) menu.cupoUsed()) + " / " + ZenkaiNumbers.screen((long) menu.cupoMax())),
                    ZenkaiTechPalette.TEXT_ON_SCREEN);
            y += INFO_LH;
            int shown = Math.min(count, RecoveryTankMenu.SHOWN);
            for (int i = 0; i < shown; i++) {
                Entity p = patientEntity(i);
                infoRow(g, INFO_X, y, p == null ? Component.literal("—") : p.getName(), ZenkaiTechPalette.TEXT_ON_SCREEN,
                        pairPercent(i), ZenkaiTechPalette.OK_ON_SCREEN);
                y += INFO_LH;
            }
            if (count > shown) {
                g.drawString(font, Component.translatable("screen.zenkai.recovery_tank.more", ZenkaiNumbers.screen((long) (count - shown))),
                        INFO_X, y, ZenkaiTechPalette.DIM_ON_SCREEN, false);
                y += INFO_LH;
            }
        }
        double rate = menu.isHealing() ? menu.ratePercent()
                : RecoveryTankBlockEntity.ratePercent(menu.fluidKind(), menu.crystalBurning()
                        || !menu.machineStack(RecoveryTankBlockEntity.UPGRADES.length).isEmpty());
        infoRow(g, INFO_X, y, "screen.zenkai.recovery_tank.rate",
                Component.literal(ZenkaiNumbers.screen(rate) + " %/s"),
                menu.fluidKind() == 0 ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.OK_ON_SCREEN);
        y += INFO_LH;
        infoRow(g, INFO_X, y, "screen.zenkai.recovery_tank.crystal_time",
                Component.literal(menu.crystalBurning() ? ZenkaiNumbers.screen((long) menu.crystalSeconds()) + " s" : "—"),
                menu.crystalBurning() ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        y += INFO_LH + 4;

        // Estado, partido en renglones (regla: ningún texto de GUI en una sola línea larga).
        Component status;
        int color;
        if (menu.isHealing()) { status = Component.translatable("screen.zenkai.recovery_tank.status.healing"); color = ZenkaiTechPalette.OK_ON_SCREEN; }
        else if (menu.isFilling() && menu.fluidKind() != 0) { status = Component.translatable("screen.zenkai.recovery_tank.status.filling"); color = ZenkaiTechPalette.OK_ON_SCREEN; }
        else if (menu.isDraining()) { status = Component.translatable("screen.zenkai.recovery_tank.status.draining"); color = ZenkaiTechPalette.OK_ON_SCREEN; }
        else if (!menu.isOccupied()) { status = Component.translatable("screen.zenkai.recovery_tank.status.empty"); color = ZenkaiTechPalette.DIM_ON_SCREEN; }
        else if (menu.fluidKind() == 0) { status = Component.translatable("screen.zenkai.recovery_tank.status.no_fluid"); color = ZenkaiTechPalette.DENIED_ON_SCREEN; }
        else { status = Component.translatable("screen.zenkai.recovery_tank.status.no_energy"); color = ZenkaiTechPalette.DENIED_ON_SCREEN; }
        for (FormattedCharSequence line : font.split(status, INFO_W)) {
            if (y > 128) break;
            g.drawString(font, line, INFO_X, y, color, false);
            y += INFO_LH - 1;
        }
    }

    @Nullable
    private Entity patientEntity(int i) {
        int id = menu.patientEntityId(i);
        return minecraft == null || minecraft.level == null || id < 0 ? null : minecraft.level.getEntity(id);
    }

    /** «cuerpo / resistencia %» de la fila de un paciente. */
    private Component pairPercent(int i) {
        int b = menu.patientBody(i), s = menu.patientStamina(i);
        if (b < 0 || s < 0) return Component.literal("—");
        return Component.literal(ZenkaiNumbers.screen((long) b) + " / " + ZenkaiNumbers.screen((long) s) + " %");
    }

    private static Component percent(int pct) {
        return Component.literal(pct < 0 ? "—" : ZenkaiNumbers.screen((long) pct) + " %");
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        // El medidor de fluido: nombre del fluido y cifras exactas (el común de la base solo sabe de Ki).
        if (inside(lmx, lmy, TANK_X - 1, BAR_Y - 1, BAR_W + 2, barH() + 2)) {
            Fluid f = fluid();
            Component head = f == Fluids.EMPTY ? Component.translatable("screen.zenkai.ki_chamber.tank_empty")
                    : new FluidStack(f, 1).getHoverName();
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(head.copy().withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.tankAmount()) + " / "
                            + ZenkaiNumbers.exact((long) menu.tankCapacity()) + " mB")),
                    TipLine.of(Component.translatable(tankTipKey()).withStyle(ChatFormatting.GRAY))));
            return;
        }
        // Fila de un paciente (varios dentro): el nombre entero (puede ir recortado) con su cuerpo y su resistencia.
        int count = menu.patientCount();
        if (count > 1 && lmx >= INFO_X && lmx < INFO_RIGHT) {
            int row = (lmy - (INFO_Y + INFO_LH)) / INFO_LH;
            if (lmy >= INFO_Y + INFO_LH && row >= 0 && row < Math.min(count, RecoveryTankMenu.SHOWN)) {
                Entity p = patientEntity(row);
                drawTooltip(g, mouseX, mouseY, List.of(
                        TipLine.of((p == null ? Component.literal("—") : p.getName()).copy().withStyle(ChatFormatting.BOLD)),
                        TipLine.of(Component.translatable("screen.zenkai.recovery_tank.body").append(": ").append(percent(menu.patientBody(row)))),
                        TipLine.of(Component.translatable("screen.zenkai.recovery_tank.stamina").append(": ").append(percent(menu.patientStamina(row))))));
                return;
            }
        }
        machineTooltip(g, mouseX, mouseY);
    }

    @Override
    protected @Nullable String slotKey(int idx) {
        return idx == RecoveryTankBlockEntity.UPGRADES.length ? "screen.zenkai.recovery_tank.slot.crystal" : null;
    }
}
