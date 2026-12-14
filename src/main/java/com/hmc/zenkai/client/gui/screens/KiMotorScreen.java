package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.buttons.TechButton;
import com.hmc.zenkai.compat.create.KiMotorActionPacket;
import com.hmc.zenkai.compat.create.KiMotorControl;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Inventory;
import com.hmc.zenkai.client.gui.menu.KiMotorMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pantalla del Motor de Ki (compat con Create). Familia TECNOLÓGICA. Desde la 0.7.2 tiene MENÚ ({@link KiMotorMenu}: la
 * ranura de la batería y el inventario) y por eso extiende TechPanelScreen como las demás máquinas. Sus puertos viven en la
 * tira de la izquierda (PortsSideTab), con el vocabulario de transporte.
 *
 * QUÉ SALE DE DÓNDE. El estado se lee cada frame del block entity del CLIENTE, que el servidor
 * mantiene al día con sendData (al cambiar un ajuste y cada 10 ticks si se movió el FE, el tanque,
 * la carga o el ritmo). Cada botón solo manda un KiMotorActionPacket; el cambio se ve cuando
 * vuelve el sendData, así la pantalla nunca enseña un ajuste que el servidor rechazó.
 * Solo nombra KiMotorControl (sin clases de Create).
 *
 * LAYOUT (256x256, fondo == tools/gen_ki_motor_screen.py):
 *   arriba izquierda   barra de FE y tanque de ki (pozos heredados de la cámara de contención);
 *   columna central    modo, sentido y las cuatro velocidades;
 *   pantalla derecha   lectura: modo, RPM, capacidad, carga, FE, FE/t, ki y estado;
 *   bandeja inferior   el inventario del jugador.
 *
 * Render-order: variante A (renderBackground = dim de vanilla + panel; render = widgets + texto).
 */
public class KiMotorScreen extends TechPanelScreen<KiMotorMenu> {

    private static final ResourceLocation BG =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/ki_motor.png");
    // ── Layout (coordenadas LOCALES del PNG) ─────────────────────────────────

    /** == pozos de ki_chamber.png (gen_ki_chamber_screen.py), heredados por gen_ki_motor_screen.py. */
    private static final int BAR_X = 18, BAR_Y = 32, BAR_W = 16, BAR_H = 104;
    private static final int TANK_X = 42, TANK_Y = 32;

    /** Columna central (== MID_X0..MID_X1 de gen_ki_motor_screen.py). */
    private static final int MID_X = 63, MID_W = 52, MID_BTN_H = 18;
    private static final int MODE_Y = 32, REVERSE_Y = 54;
    // Subidas 4 px y botones de 14 (antes 78/90/16) para dejar sitio al hueco de la batería debajo (KiMotorMenu.BAT_Y).
    private static final int RPM_LABEL_Y = 74, RPM_Y = 84, RPM_W = 25, RPM_H = 14, RPM_GAP = 2;

    /** Pantalla de lectura. */
    private static final int INFO_X = 126, INFO_Y = 36, INFO_LH = 11, INFO_RIGHT = 236;

    private final BlockPos pos;
    private static final ResourceLocation BATTERY_GHOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/slot/empty_upgrade_battery.png");
    private TechButton modeButton, reverseButton;
    private final TechButton[] rpmButtons = new TechButton[KiMotorControl.RPM_STEPS.length];
    @Nullable private PortsSideTab motorPorts;

    public KiMotorScreen(KiMotorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        this.pos = menu.pos();
    }

    /** El motor no tiene candado: la posición de sus puertos sale del menú. */
    @Override
    protected List<SideTab> leftTabs() {
        if (motorPorts == null) motorPorts = PortsSideTab.of(pos);
        return motorPorts == null ? List.of() : List.of(motorPorts);
    }

    /** Para el arnés de capturas (client/dev): abre la pantalla sin pasar por el servidor. */
    public static KiMotorScreen forShots(BlockPos pos) {
        var mc = net.minecraft.client.Minecraft.getInstance();
        Component title = Component.translatable("block.zenkai.ki_motor");
        return new KiMotorScreen(new KiMotorMenu(0, mc.player.getInventory(), pos, new net.neoforged.neoforge.items.ItemStackHandler(1)),
                mc.player.getInventory(), title);
    }

    @Override
    protected ResourceLocation background() { return BG; }

    /** Silueta de la ranura de batería vacía (como la de las demás máquinas). */
    @Override
    protected @Nullable ResourceLocation slotGhost(int handlerIndex) { return handlerIndex == 0 ? BATTERY_GHOST : null; }

    @Nullable
    private KiMotorControl motor() {
        if (minecraft == null || minecraft.level == null) return null;
        return minecraft.level.getBlockEntity(pos) instanceof KiMotorControl m ? m : null;
    }

    private void send(int action, int arg) {
        PacketDistributor.sendToServer(new KiMotorActionPacket(pos, action, arg));
    }

    @Override
    protected void init() {
        super.init();   // leftPos/topPos de la familia

        modeButton = addRenderableWidget(new TechButton(leftPos + MID_X, topPos + MODE_Y, MID_W, MID_BTN_H,
                Component.empty(), TechButton.Kind.PRIMARY, () -> {
                    KiMotorControl m = motor();
                    if (m == null) return;
                    KiMotorControl.Mode next = m.mode() == KiMotorControl.Mode.MOTOR
                            ? KiMotorControl.Mode.GENERATOR : KiMotorControl.Mode.MOTOR;
                    send(KiMotorActionPacket.SET_MODE, next.ordinal());
                }));
        reverseButton = addRenderableWidget(new TechButton(leftPos + MID_X, topPos + REVERSE_Y, MID_W, MID_BTN_H,
                Component.empty(), TechButton.Kind.SECONDARY, () -> send(KiMotorActionPacket.TOGGLE_REVERSE, 0)));

        for (int i = 0; i < rpmButtons.length; i++) {
            final int step = i;
            int bx = leftPos + MID_X + (i % 2) * (RPM_W + RPM_GAP);
            int by = topPos + RPM_Y + (i / 2) * (RPM_H + RPM_GAP);
            rpmButtons[i] = addRenderableWidget(new TechButton(bx, by, RPM_W, RPM_H,
                    Component.literal(String.valueOf(KiMotorControl.RPM_STEPS[i])), TechButton.Kind.SECONDARY,
                    () -> send(KiMotorActionPacket.SET_SPEED, step)));
        }

        refresh();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        refresh();   // si el bloque desapareció, el menú ya se cierra solo por stillValid
    }

    /** Único sitio que decide el texto y el estado de cada botón. */
    private void refresh() {
        KiMotorControl m = motor();
        if (m == null) return;
        boolean motorMode = m.mode() == KiMotorControl.Mode.MOTOR;
        // Texto corto aparte del de la lectura: «Generador» no cabe en 52 px.
        modeButton.setMessage(Component.translatable(motorMode
                ? "screen.zenkai.ki_motor.mode.button.motor" : "screen.zenkai.ki_motor.mode.button.generator"));
        reverseButton.setMessage(Component.translatable(m.reversed()
                ? "screen.zenkai.ki_motor.reverse_on" : "screen.zenkai.ki_motor.reverse_off"));
        // El sentido y la velocidad solo mandan en modo motor: en generador gira lo que diga la red.
        reverseButton.active = motorMode;
        for (int i = 0; i < rpmButtons.length; i++) {
            rpmButtons[i].active = motorMode && i != m.speedStep();
        }
    }

    // ── Dibujo ───────────────────────────────────────────────────────────────

    /** Los tooltips van en coordenadas absolutas, por encima de los ítems. */
    @Override
    protected void renderFloating(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        KiMotorControl m = motor();
        if (m != null) renderTooltips(g, m, mouseX, mouseY);
    }

    /** Todo el contenido propio, en coordenadas LOCALES (vanilla traslada al panel antes de llamar). */
    @Override
    protected void renderLabels(@NotNull GuiGraphics g, int mouseX, int mouseY) {
        KiMotorControl m = motor();
        if (m == null) return;
        renderContent(g, m);
    }

    private void renderContent(GuiGraphics g, KiMotorControl m) {
        boolean motorMode = m.mode() == KiMotorControl.Mode.MOTOR;
        boolean running = motorMode ? m.active() : m.feRateX10() > 0;

        com.hmc.zenkai.client.gui.TechHeader.draw(g, font, this.title, running);   // placa al título + LED (2026-11-23)

        drawVBar(g, BAR_X, BAR_Y, BAR_W, BAR_H, fraction(m.fe(), m.feCapacity()),
                running ? ZenkaiTechPalette.LED_GREEN_MID : ZenkaiTechPalette.BAR_FILL);
        FluidStack ki = m.kiFluid();
        KiEnergyType kiType = ki.isEmpty() ? null : KiEnergyType.ofFluid(ki.getFluid());
        drawKiTank(g, TANK_X, TANK_Y, BAR_W, BAR_H, fraction(ki.getAmount(), m.kiCapacity()),
                kiType == null ? null : ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID,
                        com.hmc.zenkai.util.AssetPaths.block(kiType.fluidName() + "_still")));

        // Columna central: etiqueta de la velocidad sobre la carcasa (oscuro, sin sombra).
        PanelText.onPanel(g, font, Component.translatable("screen.zenkai.ki_motor.speed"),
                MID_X, RPM_LABEL_Y, motorMode ? ZenkaiTechPalette.LABEL_ON_CHASSIS : ZenkaiTechPalette.MUTED_ON_CHASSIS);

        // Pantalla de lectura.
        int y = INFO_Y;
        y = infoRow(g, y, "screen.zenkai.ki_motor.info.mode", Component.translatable(motorMode
                ? "screen.zenkai.ki_motor.mode.motor" : "screen.zenkai.ki_motor.mode.generator"),
                ZenkaiTechPalette.MAXED_ON_SCREEN);
        y = infoRow(g, y, "screen.zenkai.ki_motor.info.rpm",
                Component.literal(motorMode ? (m.reversed() ? "-" : "") + m.rpm() + " RPM" : "—"),
                motorMode ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        int su = motorMode ? ServerConfig.kiMotorRatedSu() : ServerConfig.kiMotorGeneratorImpact();
        y = infoRow(g, y, motorMode ? "screen.zenkai.ki_motor.info.capacity" : "screen.zenkai.ki_motor.info.impact",
                Component.literal(motorMode ? su + " SU" : su + " SU/RPM"), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y = infoRow(g, y, "screen.zenkai.ki_motor.info.load",
                Component.literal(motorMode && m.active() ? m.loadPercent() + " %" : "—"),
                motorMode && m.active() ? ZenkaiTechPalette.TEXT_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        y += 4;
        y = infoRow(g, y, "screen.zenkai.ki_motor.info.fe",
                Component.literal(ZenkaiNumbers.screen((long) m.fe()) + " FE"), ZenkaiTechPalette.TEXT_ON_SCREEN);
        y = infoRow(g, y, motorMode ? "screen.zenkai.ki_motor.info.consumption" : "screen.zenkai.ki_motor.info.production",
                Component.literal(m.feRateX10() > 0 ? formatRate(m.feRateX10()) + " FE/t" : "—"),
                m.feRateX10() > 0 ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        y = infoRow(g, y, "screen.zenkai.ki_motor.info.ki",
                Component.literal(ZenkaiNumbers.screen((long) ki.getAmount()) + " mB"),
                kiType == null ? ZenkaiTechPalette.DIM_ON_SCREEN : kiType.argb());
        y += 6;
        PanelText.onDark(g, font, statusLine(m), INFO_X, y, statusColor(m));

        drawInventoryLabel(g, KiMotorMenu.INV_X, 157);
    }

    private static String formatRate(int x10) {
        return x10 % 10 == 0 ? String.valueOf(x10 / 10) : String.format(Locale.ROOT, "%.1f", x10 / 10.0);
    }

    private static float fraction(int v, int max) {
        return max <= 0 ? 0f : Math.max(0f, Math.min(1f, v / (float) max));
    }


    /** Lo que pasa AHORA, por orden de gravedad. */
    private Component statusLine(KiMotorControl m) {
        if (m.mode() == KiMotorControl.Mode.MOTOR) {
            if (m.active()) return Component.translatable("screen.zenkai.ki_motor.status.running");
            return Component.translatable("screen.zenkai.ki_motor.status.no_energy");
        }
        if (m.feRateX10() > 0) {
            return Component.translatable(m.fe() >= m.feCapacity()
                    ? "screen.zenkai.ki_motor.status.full" : "screen.zenkai.ki_motor.status.generating");
        }
        return Component.translatable("screen.zenkai.ki_motor.status.no_rotation");
    }

    private int statusColor(KiMotorControl m) {
        boolean ok = m.mode() == KiMotorControl.Mode.MOTOR ? m.active() : m.feRateX10() > 0;
        return ok ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DENIED_ON_SCREEN;
    }

    private int infoRow(GuiGraphics g, int y, String key, Component value, int valueColor) {
        PanelText.onDark(g, font, Component.translatable(key), INFO_X, y, ZenkaiTechPalette.DIM_ON_SCREEN);
        PanelText.rightOnDark(g, font, value, INFO_RIGHT, y, valueColor);
        return y + INFO_LH;
    }

    // ── Tooltips (coordenadas absolutas) ─────────────────────────────────────

    private void renderTooltips(GuiGraphics g, KiMotorControl m, int mouseX, int mouseY) {
        int lx = mouseX - leftPos, ly = mouseY - topPos;
        List<Component> lines = new ArrayList<>();

        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()
                && menu.slots.indexOf(hoveredSlot) == KiMotorMenu.BATTERY_SLOT) {
            lines.add(Component.translatable("screen.zenkai.ki_motor.slot.battery").withStyle(ChatFormatting.BOLD));
            lines.add(Component.translatable("screen.zenkai.ki_motor.slot.battery.desc1").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("screen.zenkai.ki_motor.slot.battery.desc2").withStyle(ChatFormatting.GRAY));
        } else if (inside(lx, ly, BAR_X - 1, BAR_Y - 1, BAR_W + 2, BAR_H + 2)) {
            lines.add(Component.translatable("screen.zenkai.ki_motor.info.fe").withStyle(ChatFormatting.BOLD));
            lines.add(Component.literal(m.fe() + " / " + m.feCapacity() + " FE"));
        } else if (inside(lx, ly, TANK_X - 1, TANK_Y - 1, BAR_W + 2, BAR_H + 2)) {
            FluidStack ki = m.kiFluid();
            KiEnergyType t = ki.isEmpty() ? null : KiEnergyType.ofFluid(ki.getFluid());
            lines.add(t == null
                    ? Component.translatable("screen.zenkai.ki_motor.tank_empty").withStyle(ChatFormatting.BOLD)
                    : Component.translatable(t.langKey()).withStyle(s -> s.withColor(t.argb() & 0xFFFFFF).withBold(true)));
            lines.add(Component.literal(ki.getAmount() + " / " + m.kiCapacity() + " mB"));
            if (t != null) {
                lines.add(Component.translatable("screen.zenkai.ki_motor.tank_rate", t.fePerMb())
                        .withStyle(ChatFormatting.GRAY));
            }
        } else if (modeButton.isMouseOver(mouseX, mouseY)) {
            lines.add(Component.translatable("screen.zenkai.ki_motor.mode.tip.motor").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("screen.zenkai.ki_motor.mode.tip.generator").withStyle(ChatFormatting.GRAY));
        }
        if (!lines.isEmpty()) g.renderComponentTooltip(font, lines, mouseX, mouseY);
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
