package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.TechHeader;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.menu.TransmissionBeaconMenu;
import com.hmc.zenkai.feature.beacon.BeaconRenamePacket;
import com.hmc.zenkai.feature.beacon.TransmissionBeacons;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pantalla de la baliza de Transmisión (0.7.2; maqueta «A» aprobada por el usuario el 2026-12-07): campo de nombre en la
 * cabecera (como la cápsula Hoi-Poi; se manda al cerrar si cambió), la ranura de la lente con su silueta y un panel de
 * lectura con la lente, el coste del salto, cuántas balizas tienes y dónde está. Fondo == tools/gen_lens_machine_screens.py.
 */
public class TransmissionBeaconScreen extends KiMachineScreen<TransmissionBeaconMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/transmission_beacon.png");
    private static final ResourceLocation LENS_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_lens.png");

    /** Panel de lectura (55,30)-(232,137) == gen_lens_machine_screens.py; texto con 5 px de margen. */
    private static final int INFO_X = 60, INFO_Y = 36, INFO_LH = 11, INFO_R = 226;
    private static final int NAME_X1 = 256 - 1 - TechHeader.PLATE_X, NAME_GAP = 6;

    private EditBox nameBox;
    private boolean renameSent;
    private int nameX0;

    public TransmissionBeaconScreen(TransmissionBeaconMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    @Override protected ResourceLocation background() { return BG; }
    @Override protected String tankTipKey() { return "screen.zenkai.transmission_beacon.title"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.transmission_beacon.title"; }

    @Override
    protected @Nullable ResourceLocation slotGhost(int handlerIndex) { return LENS_GHOST; }

    @Override
    protected @Nullable String slotKey(int idx) {
        return idx == 0 ? "screen.zenkai.transmission_beacon.slot.lens" : null;
    }

    @Override
    protected void init() {
        super.init();
        nameX0 = TechHeader.plateRight(font, TechHeader.styled(title)) + 1 + NAME_GAP;
        String typed = nameBox != null ? nameBox.getValue() : menu.initialName();
        nameBox = new EditBox(font, leftPos + nameX0 + 4, topPos + TechHeader.TITLE_Y, NAME_X1 - nameX0 - 6, 9,
                Component.translatable("screen.zenkai.transmission_beacon.name"));
        nameBox.setBordered(false);
        nameBox.setMaxLength(BeaconRenamePacket.MAX_LENGTH);
        nameBox.setTextColor(ZenkaiTechPalette.TITLE);
        nameBox.setHint(Component.translatable("screen.zenkai.transmission_beacon.name_hint").withStyle(ChatFormatting.DARK_GRAY));
        nameBox.setValue(typed);
        addRenderableWidget(nameBox);
    }

    /** Placa del nombre, como la de la cápsula Hoi-Poi: aquí para quedar DEBAJO del EditBox (que va con los widgets). */
    @Override
    protected void renderBg(@NotNull GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        super.renderBg(g, partialTick, mouseX, mouseY);
        int x0 = leftPos + nameX0, x1 = leftPos + NAME_X1;
        int y0 = topPos + TechHeader.PLATE_Y, y1 = topPos + TechHeader.PLATE_Y + TechHeader.PLATE_H - 1;
        g.fill(x0, y0, x1 + 1, y1 + 1, 0xFF0A0C10);
        g.fill(x0 + 1, y0 + 1, x1, y1, nameBox != null && nameBox.isFocused() ? 0xFF1A202C : 0xFF12161E);
    }

    /** Con el campo activo, las teclas del inventario (E, números) escriben en él y no cierran ni mueven nada. */
    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (nameBox != null && nameBox.isFocused() && key != 256) return nameBox.keyPressed(key, scan, mods) || true;
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        if (!renameSent && nameBox != null && !nameBox.getValue().strip().equals(menu.initialName().strip())) {
            renameSent = true;
            PacketDistributor.sendToServer(new BeaconRenamePacket(menu.pos(), nameBox.getValue().strip()));
        }
        super.removed();
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        int tier = menu.tier();
        drawHeader(g, null);   // sin piloto: su sitio lo ocupa el campo del nombre (el estado va en el panel)
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);

        int y = INFO_Y;
        KiEnergyType t = tier < 0 ? null : KiEnergyType.byOrdinal(tier);
        Component lens = t == null ? Component.literal("—")
                : Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF));
        row(g, y, "screen.zenkai.transmission_beacon.lens", lens, ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        Component cost = tier < 0 ? Component.literal("—")
                : Component.literal(ZenkaiNumbers.screen(Math.round(TransmissionBeacons.costFactor(tier) * 100)) + " %");
        row(g, y, "screen.zenkai.transmission_beacon.cost", cost,
                tier < 0 ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.OK_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.transmission_beacon.count",
                Component.literal(ZenkaiNumbers.screen((long) menu.ownerCount()) + " / " + ZenkaiNumbers.screen((long) menu.maxBeacons())),
                ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.transmission_beacon.where", Component.literal(ZenkaiNumbers.screen((long) menu.pos().getX()) + ", "
                        + ZenkaiNumbers.screen((long) menu.pos().getY()) + ", " + ZenkaiNumbers.screen((long) menu.pos().getZ())),
                ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH + 4;

        Component status = Component.translatable(tier < 0 ? "screen.zenkai.transmission_beacon.status.no_lens"
                : "screen.zenkai.transmission_beacon.status.ready");
        int color = tier < 0 ? ZenkaiTechPalette.DENIED_ON_SCREEN : ZenkaiTechPalette.OK_ON_SCREEN;
        for (FormattedCharSequence line : font.split(status, INFO_R - INFO_X)) {
            if (y > 128) break;
            g.drawString(font, line, INFO_X, y, color, false);
            y += INFO_LH - 1;
        }
    }

    private void row(GuiGraphics g, int y, String key, Component value, int color) {
        int room = INFO_R - INFO_X - font.width(value) - 4;
        com.hmc.zenkai.client.gui.PanelText.onDark(g, font,
                com.hmc.zenkai.client.gui.PanelText.fit(font, Component.translatable(key), room), INFO_X, y, ZenkaiTechPalette.DIM_ON_SCREEN);
        com.hmc.zenkai.client.gui.PanelText.rightOnDark(g, font, value, INFO_R, y, color);
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        // Fila del coste: el ki que le costará el salto a QUIEN MIRA, con su nivel de Transmisión Instantánea.
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY), tier = menu.tier();
        if (tier >= 0 && minecraft != null && minecraft.player != null
                && inside(lmx, lmy, INFO_X, INFO_Y + INFO_LH - 1, INFO_R - INFO_X, INFO_LH)) {
            double ki = com.hmc.zenkai.feature.skills.SkillEffects.instantTransmissionKiCost(minecraft.player)
                    * TransmissionBeacons.costFactor(tier);
            drawTooltip(g, mouseX, mouseY, java.util.List.of(TipLine.of(Component.translatable(
                    "screen.zenkai.transmission_beacon.cost.tip", ZenkaiNumbers.screen(ki)))));
            return;
        }
        emptySlotTooltip(g, mouseX, mouseY);
    }
}
