package com.hmc.zenkai.client.capsuleship;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.feature.capsuleship.CapsuleShipActionPacket;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Panel del capitán: destinos (mismo marco que el menú galáctico), quién puede subir y, al lado, la tripulación
 * con su botón de expulsar.
 */
public class CapsuleShipScreen extends Screen {

    private static final int W = 210, H = 180, CREW_W = 150, GAP = 6, ROW_H = 24, TOP = 26, PAD = 10, ICON = 20;
    /** Tres botones que llenan justo el ancho útil: 3×62 + 2×2 = 190. */
    private static final int ACCESS_W = 62, ACCESS_GAP = 2, STRIP_GAP = 4, STRIP_H = 39;
    private static final ResourceLocation BG = ResourceLocation
            .fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/screens/galactic_menu.png");
    private static final ResourceLocation ICONS = ResourceLocation
            .fromNamespaceAndPath(Zenkai.MOD_ID, "textures/gui/icons_instant_transmision.png");

    private final CapsuleShipEntity ship;
    private int left, top;

    public CapsuleShipScreen(CapsuleShipEntity ship) {
        super(Component.translatable("screen.zenkai.capsule_ship"));
        this.ship = ship;
    }

    @Override
    protected void init() {
        left = Math.max(0, (width - W - GAP - CREW_W) / 2);
        top = Math.max(0, (height - H - STRIP_GAP - STRIP_H) / 2);
    }

    @Override
    public void tick() {
        if (minecraft == null || minecraft.player == null || minecraft.player.getVehicle() != ship
                || ship.isTravelling() || !minecraft.player.getUUID().equals(ship.captain())) {
            onClose();
        }
    }

    private void send(int action, String arg) {
        if (minecraft != null && minecraft.getConnection() != null) {
            minecraft.getConnection().send(new CapsuleShipActionPacket(action, arg));
        }
    }

    private boolean here(SpacePodDestination d) {
        return minecraft != null && minecraft.level != null && minecraft.level.dimension().equals(d.dimension());
    }

    private int rowTop(int i) { return top + TOP + i * ROW_H; }

    private boolean inRow(int i, double mx, double my) {
        return mx >= left + PAD - 2 && mx <= left + W - PAD && my >= rowTop(i) && my < rowTop(i) + ROW_H - 1;
    }

    /** Franja propia BAJO el marco: dentro van solo los destinos, que crecerán y llevarán barra de scroll (pedido del usuario). */
    private int stripTop() { return top + H + STRIP_GAP; }

    private int accessTop() { return stripTop() + 17; }

    private int accessX(int i) { return left + PAD + i * (ACCESS_W + ACCESS_GAP); }

    /** Botón de «quién puede subir» bajo el ratón, o null. */
    private CapsuleShipEntity.Access accessAt(double mx, double my) {
        if (my < accessTop() || my >= accessTop() + 16) return null;
        for (CapsuleShipEntity.Access a : CapsuleShipEntity.Access.values()) {
            if (mx >= accessX(a.ordinal()) && mx < accessX(a.ordinal()) + ACCESS_W) return a;
        }
        return null;
    }

    private int crewX() { return left + W + GAP; }

    /** Fila de la tripulación cuyo botón de expulsar está bajo el ratón, o null. */
    private Player kickAt(double mx, double my) {
        List<Player> crew = ship.crew();
        int row = CapsuleShipClient.rowHeight(height, crew.size());
        for (int i = 0; i < crew.size(); i++) {
            int y = top + 23 + i * row;
            if (mx >= crewX() + CREW_W + 3 && mx < crewX() + CREW_W + 13 && my >= y - 1 && my < y + 9
                    && !crew.get(i).getUUID().equals(ship.captain())) {
                return crew.get(i);
            }
        }
        return null;
    }

    @Override
    public void renderBackground(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(g, mouseX, mouseY, partialTick);
        g.blit(BG, left, top, W, H, 0, 0, W, H, W, H);
    }

    @Override
    public void render(@NotNull GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (minecraft == null) return;
        PanelText.centeredOnDark(g, font, title, left + W / 2, top + PAD, ZenkaiTechPalette.TITLE);

        SpacePodDestination[] all = SpacePodDestination.values();
        for (int i = 0; i < all.length; i++) {
            boolean available = !here(all[i]);
            boolean hovered = available && inRow(i, mouseX, mouseY);
            int y = rowTop(i);
            if (hovered) g.fill(left + PAD - 2, y, left + W - PAD, y + ROW_H - 1, ZenkaiTechPalette.SELECT_VEIL);
            if (!available) g.setColor(0.55F, 0.55F, 0.55F, 1F);
            // Mismas celdas que el menú galáctico: Tierra (0,0) y Namek (1,1).
            int cell = all[i] == SpacePodDestination.EARTH ? 0 : ICON;
            g.blit(ICONS, left + PAD, y + 2, cell, cell, ICON, ICON, 256, 256);
            if (!available) g.setColor(1F, 1F, 1F, 1F);
            PanelText.onDark(g, font, Component.translatable(all[i].nameKey()), left + PAD + ICON + 6, y + 8,
                    !available ? ZenkaiTechPalette.DIM_ON_SCREEN
                            : hovered ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.OK_ON_SCREEN);
            g.fill(left + PAD - 2, y + ROW_H - 1, left + W - PAD, y + ROW_H, ZenkaiTechPalette.ROW_SEP);
        }

        CapsuleShipClient.panel(g, left, stripTop(), W, STRIP_H);
        PanelText.centeredOnDark(g, font, Component.translatable("screen.zenkai.capsule_ship.access"),
                left + W / 2, stripTop() + 5, ZenkaiTechPalette.TEXT_ON_SCREEN);
        CapsuleShipEntity.Access hoveredAccess = accessAt(mouseX, mouseY);
        for (CapsuleShipEntity.Access a : CapsuleShipEntity.Access.values()) {
            boolean on = a == ship.access();
            int x = accessX(a.ordinal()), y = accessTop();
            g.fill(x, y, x + ACCESS_W, y + 16, ZenkaiTechPalette.SEG_OFF);
            if (on || a == hoveredAccess) g.fill(x, y, x + ACCESS_W, y + 16, ZenkaiTechPalette.SELECT_VEIL);
            g.renderOutline(x, y, ACCESS_W, 16, on ? ZenkaiTechPalette.CYAN_HI : ZenkaiTechPalette.STEEL_DARK);
            PanelText.centeredOnDark(g, font, Component.translatable("screen.zenkai.capsule_ship.access." + a.id()),
                    x + ACCESS_W / 2, y + 4, on ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
        }

        CapsuleShipClient.crewList(g, minecraft, ship, crewX(), top, CREW_W);
        List<Player> crew = ship.crew();
        int row = CapsuleShipClient.rowHeight(height, crew.size());
        Player hoveredKick = kickAt(mouseX, mouseY);
        for (int i = 0; i < crew.size(); i++) {
            if (crew.get(i).getUUID().equals(ship.captain())) continue;
            g.drawString(font, "x", crewX() + CREW_W + 5, top + 23 + i * row, crew.get(i) == hoveredKick ? 0xFFFF6A5A : 0xFF96A8B2);
        }
        if (hoveredKick != null) {
            g.renderTooltip(font, Component.translatable("screen.zenkai.capsule_ship.kick",
                    hoveredKick.getGameProfile().getName()), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            SpacePodDestination[] all = SpacePodDestination.values();
            for (int i = 0; i < all.length; i++) {
                if (inRow(i, mouseX, mouseY) && !here(all[i])) {
                    send(CapsuleShipActionPacket.LAUNCH, all[i].id());
                    onClose();
                    return true;
                }
            }
            CapsuleShipEntity.Access access = accessAt(mouseX, mouseY);
            if (access != null) {
                send(CapsuleShipActionPacket.SET_ACCESS, access.id());
                return true;
            }
            Player kicked = kickAt(mouseX, mouseY);
            if (kicked != null) {
                send(CapsuleShipActionPacket.KICK, kicked.getUUID().toString());
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
