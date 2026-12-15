package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.client.gui.widgets.SideConfigWidget;
import com.hmc.zenkai.feature.sideconfig.PortGroup;
import com.hmc.zenkai.feature.sideconfig.PortMachine;
import com.hmc.zenkai.feature.sideconfig.SideConfigPacket;
import com.hmc.zenkai.feature.sideconfig.SideConfigurable;
import com.hmc.zenkai.feature.sideconfig.SideModeConfigurable;
import com.hmc.zenkai.feature.transport.SideMode;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Pestaña de PUERTOS (tira izquierda de las máquinas): de arriba abajo, el canal (una fila de iconos), la cruz de caras
 * ({@link SideConfigWidget}), la leyenda de colores de ESA máquina y el interruptor «Expulsar» del canal. Sirve para las
 * máquinas de puertos por grupo ({@link PortMachine}) y para las de transporte con pantalla (Motor de Ki).
 *
 * El estado se lee del block entity del cliente; cada clic solo PIDE el cambio.
 */
public final class PortsSideTab implements TechPanelScreen.SideTab {

    /** Ancho del contenido: la cruz (64) y 4 px de aire a cada lado para la leyenda. */
    private static final int CONTENT_W = 72;
    private static final int ICON_CELL = 20, ICON_GAP = 2, GAP = 4;
    private static final int LINE = 10, SWATCH = 9, EJECT_H = 14;
    /** Celdas de icons.png (tools/gen_port_icons.py): puertos, y luego un icono por canal en el orden del enum. */
    private static final int ICON_V = 220, HEAD_U = 0, CHANNEL_U = 20;

    private final BlockPos pos;
    private final Direction front;
    private final SideConfigWidget cross;
    private SideConfigurable.Channel channel = SideConfigurable.Channel.ENERGY;

    public PortsSideTab(BlockPos pos, Direction front) {
        this.pos = pos;
        this.front = front;
        this.cross = new SideConfigWidget(pos, front, channel);
    }

    /** La pestaña de la máquina de {@code pos}, o null si no tiene puertos o los lleva todos fijos (las cámaras). */
    @Nullable
    public static PortsSideTab of(@Nullable BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (pos == null || mc.level == null || mc.player == null
                || !(mc.level.getBlockEntity(pos) instanceof SideConfigurable cfg)) return null;
        if (cfg instanceof PortMachine m && m.ownPorts().spec().fixed()) return null;
        // Frente de la cruz: el de la máquina; el motor no cuenta lados, así que mira hacia quien abre.
        Direction front = cfg instanceof PortMachine m ? m.portFront() : mc.player.getDirection().getOpposite();
        return new PortsSideTab(pos, front);
    }

    @Nullable
    private SideConfigurable target() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null && mc.level.getBlockEntity(pos) instanceof SideConfigurable c ? c : null;
    }

    private static Font font() { return Minecraft.getInstance().font; }

    // ── Contenido ────────────────────────────────────────────────────────────

    private record Legend(int color, List<FormattedCharSequence> lines) {}

    private List<Legend> legend(SideConfigurable cfg) {
        List<Legend> out = new ArrayList<>();
        if (cfg instanceof PortMachine m) {
            for (PortGroup g : m.ports().spec().legend(channel)) out.add(entry(g.color(), g.langKey()));
        } else {
            // «Desconectada» no cabe en la tira: la leyenda usa la palabra de las demás máquinas.
            for (SideMode sm : SideMode.values()) {
                out.add(entry(SideModeConfigurable.color(sm),
                        sm == SideMode.NONE ? PortGroup.NONE.langKey() : sm.langKey()));
            }
        }
        return out;
    }

    private static Legend entry(int color, String key) {
        return new Legend(color, font().split(Component.translatable(key), CONTENT_W - SWATCH - 3));
    }

    private boolean canEject(SideConfigurable cfg) {
        return cfg instanceof PortMachine m && m.ports().spec().canEject(channel);
    }

    private static int legendH(List<Legend> legend) {
        int h = 0;
        for (Legend l : legend) h += l.lines().size() * LINE + 1;
        return h;
    }

    private static int crossTop(int y) { return y + ICON_CELL + GAP; }

    private static int legendTop(int y) { return crossTop(y) + SideConfigWidget.H + GAP; }

    private int ejectTop(int y, SideConfigurable cfg) { return legendTop(y) + legendH(legend(cfg)) + GAP; }

    private static int iconsLeft(int x, int count) {
        return x + (CONTENT_W - (count * ICON_CELL + (count - 1) * ICON_GAP)) / 2;
    }

    private static int crossLeft(int x) { return x + (CONTENT_W - SideConfigWidget.W) / 2; }

    @Override public int bodyW() { return CONTENT_W + 10; }

    @Override
    public int bodyH() {
        SideConfigurable cfg = target();
        if (cfg == null) return ICON_CELL;
        fixChannel(cfg);
        int h = legendTop(0) + legendH(legend(cfg));
        return canEject(cfg) ? h + GAP + EJECT_H : h;
    }

    private void fixChannel(SideConfigurable cfg) {
        if (!cfg.sideChannels().contains(channel)) {
            channel = cfg.sideChannels().get(0);
            cross.setChannel(channel);
        }
    }

    @Override public int iconU() { return HEAD_U; }
    @Override public int iconV() { return ICON_V; }
    @Override public Component title() { return Component.translatable("screen.zenkai.ports.title"); }

    @Override
    public void drawBody(GuiGraphics g, int x, int y, int mx, int my) {
        SideConfigurable cfg = target();
        if (cfg == null) return;
        fixChannel(cfg);

        List<SideConfigurable.Channel> channels = cfg.sideChannels();
        int ix = iconsLeft(x, channels.size());
        for (SideConfigurable.Channel c : channels) {
            boolean sel = c == channel;
            boolean hover = inside(mx, my, ix, y, ICON_CELL, ICON_CELL);
            g.fill(ix, y, ix + ICON_CELL, y + ICON_CELL, sel ? ZenkaiTechPalette.CYAN_HI : ZenkaiTechPalette.EDGE_DARK);
            g.fill(ix + 1, y + 1, ix + ICON_CELL - 1, y + ICON_CELL - 1, ZenkaiTechPalette.SCREEN_BG);
            if (hover && !sel) g.fill(ix + 1, y + 1, ix + ICON_CELL - 1, y + ICON_CELL - 1, 0x30FFFFFF);
            RenderSystem.enableBlend();
            g.setColor(1f, 1f, 1f, 1f);
            g.blit(SideTabColumn.icons(), ix, y, CHANNEL_U + c.ordinal() * ICON_CELL, ICON_V, ICON_CELL, ICON_CELL, 256, 256);
            ix += ICON_CELL + ICON_GAP;
        }

        cross.setPosition(crossLeft(x), crossTop(y));
        cross.render(g, mx, my);

        int ly = legendTop(y);
        for (Legend l : legend(cfg)) {
            g.fill(x, ly, x + SWATCH, ly + SWATCH, ZenkaiTechPalette.EDGE_DARK);
            g.fill(x + 1, ly + 1, x + SWATCH - 1, ly + SWATCH - 1, l.color());
            for (FormattedCharSequence line : l.lines()) {
                g.drawString(font(), line, x + SWATCH + 3, ly + 1, ZenkaiTechPalette.BODY_ON_CHASSIS, false);
                ly += LINE;
            }
            ly += 1;
        }

        if (canEject(cfg)) {
            PortMachine m = (PortMachine) cfg;
            boolean on = m.ports().ejects(channel);
            int by = ejectTop(y, cfg);
            boolean hover = inside(mx, my, x, by, CONTENT_W, EJECT_H);
            g.fill(x, by, x + CONTENT_W, by + EJECT_H, ZenkaiTechPalette.EDGE_DARK);
            g.fill(x + 1, by + 1, x + CONTENT_W - 1, by + EJECT_H - 1, ZenkaiTechPalette.SCREEN_BG);
            if (hover) g.fill(x + 1, by + 1, x + CONTENT_W - 1, by + EJECT_H - 1, 0x30FFFFFF);
            Component label = Component.translatable(on ? "screen.zenkai.ports.eject.on" : "screen.zenkai.ports.eject.off");
            PanelText.onDark(g, font(), label, x + (CONTENT_W - font().width(label) + 1) / 2, by + 3,
                    on ? ZenkaiTechPalette.OK_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        }
    }

    @Override
    public boolean click(int x, int y, int mx, int my) {
        SideConfigurable cfg = target();
        if (cfg == null) return false;
        List<SideConfigurable.Channel> channels = cfg.sideChannels();
        int ix = iconsLeft(x, channels.size());
        for (SideConfigurable.Channel c : channels) {
            if (inside(mx, my, ix, y, ICON_CELL, ICON_CELL)) {
                channel = c;
                cross.setChannel(c);
                Minecraft.getInstance().getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                        .forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
                return true;
            }
            ix += ICON_CELL + ICON_GAP;
        }
        cross.setPosition(crossLeft(x), crossTop(y));
        if (cross.mouseClicked(mx, my, 0)) return true;
        if (canEject(cfg) && inside(mx, my, x, ejectTop(y, cfg), CONTENT_W, EJECT_H)) {
            PacketDistributor.sendToServer(new SideConfigPacket(pos, channel.ordinal(), SideConfigPacket.TOGGLE_EJECT, false));
        }
        return true;   // el cuerpo es opaco: un clic en él no pasa a lo de debajo
    }

    /** Solo capturas de desarrollo: elige el canal i de los que tenga la máquina (fuera de rango, el último). */
    void devSelect(int i) {
        SideConfigurable cfg = target();
        if (cfg == null) return;
        channel = cfg.sideChannels().get(Math.min(i, cfg.sideChannels().size() - 1));
        cross.setChannel(channel);
    }

    /** Clic derecho sobre la cruz: el modo anterior. */
    boolean rightClick(double mx, double my) { return cross.mouseClicked(mx, my, 1); }

    @Override
    public List<Component> tooltip(int x, int y, int mx, int my) {
        SideConfigurable cfg = target();
        if (cfg == null) return List.of();
        int ix = iconsLeft(x, cfg.sideChannels().size());
        for (SideConfigurable.Channel c : cfg.sideChannels()) {
            if (inside(mx, my, ix, y, ICON_CELL, ICON_CELL)) return List.of(Component.translatable(c.langKey()));
            ix += ICON_CELL + ICON_GAP;
        }
        cross.setPosition(crossLeft(x), crossTop(y));
        List<Component> lines = cross.tooltip(mx, my);
        if (!lines.isEmpty()) return lines;
        if (canEject(cfg) && inside(mx, my, x, ejectTop(y, cfg), CONTENT_W, EJECT_H)) {
            return List.of(Component.translatable("screen.zenkai.ports.eject.tip").withStyle(ChatFormatting.GRAY));
        }
        return List.of();
    }

    private static boolean inside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
