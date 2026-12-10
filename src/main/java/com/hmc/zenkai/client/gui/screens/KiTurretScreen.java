package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import net.minecraft.ChatFormatting;
import java.util.List;
import com.hmc.zenkai.client.gui.menu.KiTurretMenu;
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

    /**
     * Panel (96,30)-(238,137) == gen_lens_machine_screens.py; texto con 5 px de margen. Llega a 238 desde que las mejoras se
     * fueron a la tira lateral (2026-12-09): 8 px hasta el borde, los mismos que hay a la izquierda hasta la barra de FE.
     */
    private static final int INFO_X = 101, INFO_Y = 36, INFO_LH = 11, INFO_R = 233;

    public KiTurretScreen(KiTurretMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
    }

    private static final ResourceLocation BG_MODULE =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/ki_turret_module.png");
    /** Botón de página, en la cabecera (mismo sitio que el de visualización de la barrera). */
    private static final int PAGE_W = 66, PAGE_H = 14, PAGE_X = 238 - PAGE_W, PAGE_Y = 4;
    /** Tres ajustes en fila, centrados en el panel. */
    private static final int SET_W = 74, SET_H = 14, SET_GAP = 4, SET_X = 128 - (3 * SET_W + 2 * SET_GAP) / 2, SET_Y = 31;
    private static final int XP_W = 120, XP_H = 14, XP_X = 128 - XP_W / 2, XP_Y = 129;

    private static final String[] TARGET_IDS = { "hostile", "defend" };
    private static final String[] PRIORITY_IDS = { "nearest", "strongest", "weakest" };
    private static final String[] REDSTONE_IDS = { "ignore", "with_signal", "without_signal" };
    private static final String[] MODULE_SLOT_IDS = { "range", "collector", "storage", "crit", "looting", "lens_effect", "multishot" };

    private TechButton pageButton, targetButton, priorityButton, redstoneButton, xpButton;

    @Override protected ResourceLocation background() { return modulePage() ? BG_MODULE : BG; }

    private boolean modulePage() { return menu.tab() == KiTurretMenu.TAB_MODULE; }
    @Override protected String tankTipKey() { return "screen.zenkai.ki_turret.tank.tip"; }
    @Override protected String noToleranceKey() { return "screen.zenkai.ki_turret.no_tolerance"; }

    @Override
    protected @Nullable ResourceLocation workGhost(int handlerIndex) {
        if (handlerIndex == KiTurretBlockEntity.SLOT_LENS) return LENS_GHOST;
        if (handlerIndex == KiTurretBlockEntity.SLOT_MODULE) return ghost("module");
        int n = handlerIndex - KiTurretBlockEntity.SLOT_RANGE;
        return n >= 0 && n < MODULE_SLOT_IDS.length ? ghost(MODULE_SLOT_IDS[n]) : null;
    }

    private static ResourceLocation ghost(String id) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_upgrade_turret_" + id + ".png");
    }

    @Override
    protected void init() {
        super.init();
        pageButton = addRenderableWidget(new TechButton(leftPos + PAGE_X, topPos + PAGE_Y, PAGE_W, PAGE_H, Component.empty(),
                TechButton.Kind.SECONDARY, this::switchPage));
        targetButton = setting(0, KiTurretMenu.BTN_TARGET);
        priorityButton = setting(1, KiTurretMenu.BTN_PRIORITY);
        redstoneButton = setting(2, KiTurretMenu.BTN_REDSTONE);
        xpButton = addRenderableWidget(new TechButton(leftPos + XP_X, topPos + XP_Y, XP_W, XP_H, Component.empty(),
                TechButton.Kind.PRIMARY, () -> press(KiTurretMenu.BTN_XP)));
        refresh();
    }

    private TechButton setting(int column, int button) {
        return addRenderableWidget(new TechButton(leftPos + SET_X + column * (SET_W + SET_GAP), topPos + SET_Y, SET_W, SET_H,
                Component.empty(), TechButton.Kind.SECONDARY, () -> press(button)));
    }

    private void switchPage() {
        int page = modulePage() ? KiTurretMenu.TAB_MAIN : KiTurretMenu.TAB_MODULE;
        menu.setTab(page);   // en cliente a mano: el botón vanilla solo llega al servidor
        press(page == KiTurretMenu.TAB_MODULE ? KiTurretMenu.BTN_PAGE_MODULE : KiTurretMenu.BTN_PAGE_MAIN);
        refresh();
    }

    private void press(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();
    }

    private void refresh() {
        boolean module = modulePage();
        pageButton.visible = menu.hasModule();
        pageButton.setMessage(PanelText.fit(font, Component.translatable(module
                ? "screen.zenkai.ki_turret.page.back" : "screen.zenkai.ki_turret.page.module"), PAGE_W - 6));
        targetButton.visible = priorityButton.visible = redstoneButton.visible = xpButton.visible = module;
        targetButton.setMessage(option("target", TARGET_IDS, menu.targetMode()));
        priorityButton.setMessage(option("priority", PRIORITY_IDS, menu.priority()));
        redstoneButton.setMessage(option("redstone", REDSTONE_IDS, menu.redstoneMode()));
        xpButton.setMessage(PanelText.fit(font, Component.translatable("screen.zenkai.ki_turret.xp.claim",
                ZenkaiNumbers.screen((long) menu.storedXp())), XP_W - 6));
        xpButton.active = menu.storedXp() > 0;
    }

    private Component option(String kind, String[] ids, int value) {
        String id = ids[Math.max(0, Math.min(ids.length - 1, value))];
        return PanelText.fit(font, Component.translatable("screen.zenkai.ki_turret." + kind + "." + id), SET_W - 6);
    }

    @Override
    protected @Nullable String slotKey(int idx) {
        if (idx == KiTurretBlockEntity.SLOT_LENS) return "screen.zenkai.ki_turret.slot.lens";
        if (idx == KiTurretBlockEntity.SLOT_MODULE) return "screen.zenkai.ki_turret.slot.module";
        int n = idx - KiTurretBlockEntity.SLOT_RANGE;
        return n >= 0 && n < MODULE_SLOT_IDS.length ? "screen.zenkai.ki_turret.slot." + MODULE_SLOT_IDS[n] : null;
    }

    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        drawHeader(g, menu.isFiring());
        drawInventoryLabel(g, INV_LABEL_X, INV_LABEL_Y);
        if (modulePage()) {
            // Filas de botín aún cerradas, veladas.
            for (int i = menu.lootCapacity(); i < KiTurretBlockEntity.LOOT_SLOTS; i++) {
                if (!menu.machineStack(KiTurretBlockEntity.LOOT_FIRST + i).isEmpty()) continue;
                int x = KiTurretMenu.LOOT_X + i % 9 * 18, y = KiTurretMenu.LOOT_Y + i / 9 * 18;
                g.fill(x, y, x + 16, y + 16, 0x90202428);
            }
            return;
        }
        drawMachineBars(g, menu.isFiring());
        Component lensLabel = Component.translatable("screen.zenkai.ki_turret.lens_label");
        PanelText.onPanel(g, font, PanelText.fit(font, lensLabel, 40),
                KiTurretMenu.LENS_X + 8 - Math.min(40, font.width(lensLabel)) / 2, KiTurretMenu.LENS_Y + 20,
                ZenkaiTechPalette.LABEL_ON_CHASSIS);

        Component moduleLabel = Component.translatable("screen.zenkai.ki_turret.module_label");
        PanelText.onPanel(g, font, PanelText.fit(font, moduleLabel, 40),
                KiTurretMenu.MODULE_X + 8 - Math.min(40, font.width(moduleLabel)) / 2, KiTurretMenu.MODULE_Y + 20,
                ZenkaiTechPalette.LABEL_ON_CHASSIS);

        int tier = menu.tier();
        KiEnergyType t = tier < 0 ? null : KiEnergyType.byOrdinal(tier);
        int y = INFO_Y;
        row(g, y, "screen.zenkai.ki_turret.lens", t == null ? Component.literal("—")
                : Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF)), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        // «mín.» = manda el suelo de la lente: sin la marca, desbloquear una forma y no ver cambio parecía un fallo.
        Component damage = tier < 0 ? Component.literal("—") : atFloor(tier)
                ? Component.translatable("screen.zenkai.ki_turret.damage.floor_mark", ZenkaiNumbers.screen(menu.damage()))
                : Component.literal(ZenkaiNumbers.screen(menu.damage()));
        row(g, y, "screen.zenkai.ki_turret.damage", damage,
                tier < 0 ? ZenkaiTechPalette.DIM_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN);
        y += INFO_LH;
        row(g, y, "screen.zenkai.ki_turret.range", Component.literal(ZenkaiNumbers.screen((long) menu.range()) + " m"),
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
        if (menu.offByRedstone()) { status = Component.translatable("screen.zenkai.ki_turret.status.redstone"); color = ZenkaiTechPalette.DIM_ON_SCREEN; }
        else if (tier < 0) { status = Component.translatable("screen.zenkai.ki_turret.status.no_lens"); color = ZenkaiTechPalette.DENIED_ON_SCREEN; }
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

    private boolean atFloor(int tier) {
        return KiTurretBlockEntity.ownerDamage(tier, menu.ownerPower()) <= com.hmc.zenkai.config.ServerConfig.turretDamage(tier);
    }

    /** Desglose del daño al pasar por su fila: mínimo de la lente, parte del dueño y cuánto Poder de Ki falta. */
    private boolean damageTooltip(GuiGraphics g, int mouseX, int mouseY) {
        int tier = menu.tier();
        if (tier < 0 || !inside(localMouseX(mouseX), localMouseY(mouseY), INFO_X, INFO_Y + INFO_LH - 2, INFO_R - INFO_X, INFO_LH)) {
            return false;
        }
        String k = "screen.zenkai.ki_turret.damage.";
        int power = menu.ownerPower();
        List<TipLine> lines = new java.util.ArrayList<>();
        lines.add(TipLine.of(Component.translatable(k + "title").withStyle(ChatFormatting.BOLD)));
        lines.add(TipLine.of(Component.translatable(k + "floor",
                ZenkaiNumbers.screen((double) com.hmc.zenkai.config.ServerConfig.turretDamage(tier)))));
        if (power <= 0) {
            lines.add(TipLine.of(Component.translatable(k + "unread").withStyle(ChatFormatting.RED)));
        } else {
            lines.add(TipLine.of(Component.translatable(k + "owner",
                    ZenkaiNumbers.screen(KiTurretBlockEntity.ownerDamage(tier, power)))));
            lines.add(TipLine.of(Component.translatable(k + "power", ZenkaiNumbers.screen((long) power))));
        }
        if (atFloor(tier)) {
            lines.add(TipLine.of(Component.translatable(k + "needed",
                    ZenkaiNumbers.screen((long) Math.floor(KiTurretBlockEntity.powerToBeatFloor(tier)) + 1)).withStyle(ChatFormatting.YELLOW)));
        }
        lines.add(TipLine.of(Component.translatable(k + "rule").withStyle(ChatFormatting.GRAY)));
        drawTooltip(g, mouseX, mouseY, lines);
        return true;
    }

    private void row(GuiGraphics g, int y, String key, Component value, int color) {
        int room = INFO_R - INFO_X - font.width(value) - 4;
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable(key), room), INFO_X, y, ZenkaiTechPalette.DIM_ON_SCREEN);
        PanelText.rightOnDark(g, font, value, INFO_R, y, color);
    }

    @Override
    protected void renderFloating(GuiGraphics g, int mouseX, int mouseY) {
        if (!modulePage()) {
            if (!damageTooltip(g, mouseX, mouseY)) machineTooltip(g, mouseX, mouseY);
            return;
        }
        int lmx = localMouseX(mouseX), lmy = localMouseY(mouseY);
        String[] kinds = { "target", "priority", "redstone" };
        String[][] ids = { TARGET_IDS, PRIORITY_IDS, REDSTONE_IDS };
        int[] values = { menu.targetMode(), menu.priority(), menu.redstoneMode() };
        for (int i = 0; i < kinds.length; i++) {
            if (!inside(lmx, lmy, SET_X + i * (SET_W + SET_GAP), SET_Y, SET_W, SET_H)) continue;
            String key = "screen.zenkai.ki_turret." + kinds[i];
            String id = ids[i][Math.min(ids[i].length - 1, values[i])];
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.translatable(key).withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable(key + "." + id)),
                    TipLine.of(Component.translatable(key + "." + id + ".desc").withStyle(ChatFormatting.GRAY))));
            return;
        }
        if (inside(lmx, lmy, XP_X, XP_Y, XP_W, XP_H)) {
            drawTooltip(g, mouseX, mouseY, List.of(
                    TipLine.of(Component.literal(ZenkaiNumbers.exact((long) menu.storedXp()) + " XP").withStyle(ChatFormatting.BOLD)),
                    TipLine.of(Component.translatable("screen.zenkai.ki_turret.xp.tip").withStyle(ChatFormatting.GRAY))));
            return;
        }
        emptySlotTooltip(g, mouseX, mouseY);
    }
}
