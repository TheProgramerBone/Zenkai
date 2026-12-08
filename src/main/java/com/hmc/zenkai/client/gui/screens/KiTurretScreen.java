package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.menu.KiTurretMenu;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pantalla de la torreta de ki (0.7.2; maqueta «A» aprobada por el usuario el 2026-12-07): FE y tanque de Ki de la base,
 * la ranura de la lente con su silueta y un panel de lectura con la lente, el daño, el alcance, la cadencia y los hostiles
 * a tiro. Cinco mejoras. Fondo == tools/gen_lens_machine_screens.py; cifras por ZenkaiNumbers.
 */
public class KiTurretScreen extends KiMachineScreen<KiTurretMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/ki_turret.png");
    private static final ResourceLocation LENS_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_lens.png");

    /** Panel (96,30)-(218,137) == gen_lens_machine_screens.py; texto con 5 px de margen. */
    private static final int INFO_X = 101, INFO_Y = 36, INFO_LH = 11, INFO_R = 213;

    public KiTurretScreen(KiTurretMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected ResourceLocation background() { return BG; }
    @Override protected String tankTipKey() { return "screen.zenkai.ki_turret.tank.tip"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.ki_turret.no_tolerance"; }

    @Override
    protected @Nullable ResourceLocation workGhost(int handlerIndex) {
        return handlerIndex == KiTurretBlockEntity.SLOT_LENS ? LENS_GHOST : null;
    }

    @Override
    protected @Nullable String slotKey(int idx) {
        return idx == menu.upgradeSlotCount() ? "screen.zenkai.ki_turret.slot.lens" : null;
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isFiring());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        drawMachineBars(g, menu.isFiring());
        Component lensLabel = Component.translatable("screen.zenkai.ki_turret.lens_label");
        PanelText.onPanel(g, font, PanelText.fit(font, lensLabel, 40),
                KiTurretMenu.LENS_X + 8 - Math.min(40, font.width(lensLabel)) / 2, KiTurretMenu.LENS_Y + 20,
                ZenkaiTechPalette.LABEL_ON_CHASSIS);

        int tier = menu.tier();
        KiEnergyType t = tier < 0 ? null : KiEnergyType.byOrdinal(tier);
        int y = INFO_Y;
        row(g, y, "screen.zenkai.ki_turret.lens", t == null ? Component.literal("—")
                : Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF)), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.ki_turret.damage", Component.literal(tier < 0 ? "—" : ZenkaiNumbers.screen(ServerConfig.turretDamage(tier))),
                tier < 0 ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.ki_turret.range", Component.literal(ZenkaiNumbers.screen((long) KiTurretBlockEntity.RANGE) + " m"),
                ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.ki_turret.rate", Component.literal(ZenkaiNumbers.screen(1200L / menu.interval()) + " /min"),
                ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.ki_turret.targets", Component.literal(ZenkaiNumbers.screen((long) menu.targets())),
                menu.targets() > 0 ? ZenkaiTechPalette.DENIED_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH + 4;

        Component status;
        int color;
        KiEnergyType tank = menu.tankType();
        if (tier < 0) { status = Component.translatable("screen.zenkai.ki_turret.status.no_lens"); color = ZenkaiTechPalette.DENIED_ON_SCREEN; }
        else if (tank == null || menu.tankAmount() < KiTurretBlockEntity.MB_PER_SHOT) {
            status = Component.translatable("screen.zenkai.ki_turret.status.no_fluid"); color = ZenkaiTechPalette.DENIED_ON_SCREEN;
        } else if (menu.energy() < KiTurretBlockEntity.fePerShot(tier)) {
            status = Component.translatable("screen.zenkai.ki_turret.status.no_energy"); color = ZenkaiTechPalette.DENIED_ON_SCREEN;
        } else if (menu.isFiring()) { status = Component.translatable("screen.zenkai.ki_turret.status.firing"); color = ZenkaiTechPalette.OK_ON_SCREEN; }
        else { status = Component.translatable("screen.zenkai.ki_turret.status.watching"); color = ZenkaiTechPalette.OK_ON_SCREEN; }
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
        machineTooltip(g, mouseX, mouseY);
    }
}
