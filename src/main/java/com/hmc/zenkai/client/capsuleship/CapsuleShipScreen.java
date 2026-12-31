package com.hmc.zenkai.client.capsuleship;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.content.entity.misc.CapsuleShipEntity;
import com.hmc.zenkai.feature.capsuleship.CapsuleShipActionPacket;
import com.hmc.zenkai.feature.spacepod.SpacePodDestination;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.entity.Mob;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.hmc.zenkai.feature.capsuleship.ShipCargo;
import com.hmc.zenkai.util.ZenkaiNumbers;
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
    /** La columna derecha alterna entre tripulación y carga. */
    private boolean showCargo;

    private static final int TAB_H = 16, TAB_W = 74, CELL = 34, PER_ROW = 4;
    /** La carga son dos filas de iconos y el botón de bajar a todos. */
    private static final int CARGO_H = 2 * CELL + 30;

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
        if (showCargo) return null;
        List<Player> crew = ship.crew();
        int row = CapsuleShipClient.rowHeight(height, crew.size());
        for (int i = 0; i < crew.size(); i++) {
            int y = panelTop() + 23 + i * row;
            if (mx >= crewX() + CREW_W + 3 && mx < crewX() + CREW_W + 13 && my >= y - 1 && my < y + 9
                    && !crew.get(i).getUUID().equals(ship.captain())) {
                return crew.get(i);
            }
        }
        return null;
    }

    private int panelTop() { return top + TAB_H + 2; }

    private int tabX(int i) { return crewX() + i * (TAB_W + 2); }

    /** 0 tripulación, 1 carga, -1 ninguna. */
    private int tabAt(double mx, double my) {
        if (my < top || my >= top + TAB_H) return -1;
        for (int i = 0; i < 2; i++) if (mx >= tabX(i) && mx < tabX(i) + TAB_W) return i;
        return -1;
    }

    private int cellX(int i) { return crewX() + (CREW_W - PER_ROW * CELL) / 2 + (i % PER_ROW) * CELL; }

    private int cellY(int i) { return panelTop() + 5 + (i / PER_ROW) * CELL; }

    @Nullable
    private Mob cargoAt(double mx, double my) {
        if (!showCargo) return null;
        List<Mob> cargo = ship.cargo();
        for (int i = 0; i < cargo.size(); i++) {
            if (mx >= cellX(i) && mx < cellX(i) + CELL - 1 && my >= cellY(i) && my < cellY(i) + CELL - 1) return cargo.get(i);
        }
        return null;
    }

    private boolean onUnloadAll(double mx, double my) {
        int y = panelTop() + CARGO_H - 21;
        return showCargo && !ship.cargo().isEmpty() && mx >= crewX() + PAD && mx < crewX() + CREW_W - PAD
                && my >= y && my < y + 16;
    }

    private void button(GuiGraphics g, int x, int y, int w, Component label, boolean on, boolean hovered) {
        g.fill(x, y, x + w, y + 16, ZenkaiTechPalette.SEG_OFF);
        if (on || hovered) g.fill(x, y, x + w, y + 16, ZenkaiTechPalette.SELECT_VEIL);
        g.renderOutline(x, y, w, 16, on ? ZenkaiTechPalette.CYAN_HI : ZenkaiTechPalette.STEEL_DARK);
        PanelText.centeredOnDark(g, font, label, x + w / 2, y + 4,
                on || hovered ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.DIM_ON_SCREEN);
    }

    /** Miniatura del animal ajustada a su celda, de tres cuartos. Se le devuelve su postura después. */
    private void miniature(GuiGraphics g, Mob mob, int x, int y) {
        float scale = (CELL - 8) / Math.max(0.6f, Math.max(mob.getBbHeight(), mob.getBbWidth() * 1.3f));
        float body = mob.yBodyRot, bodyO = mob.yBodyRotO, head = mob.yHeadRot, headO = mob.yHeadRotO;
        float yaw = mob.getYRot(), pitch = mob.getXRot();
        mob.yBodyRot = mob.yBodyRotO = mob.yHeadRot = mob.yHeadRotO = 210f;
        mob.setYRot(210f);
        mob.setXRot(0f);
        g.enableScissor(x + 1, y + 1, x + CELL - 2, y + CELL - 2);
        InventoryScreen.renderEntityInInventory(g, x + (CELL - 1) / 2f, y + (CELL - 1) / 2f, scale,
                new Vector3f(0f, mob.getBbHeight() / 2f, 0f), new Quaternionf().rotateZ((float) Math.PI), null, mob);
        g.disableScissor();
        mob.yBodyRot = body;
        mob.yBodyRotO = bodyO;
        mob.yHeadRot = head;
        mob.yHeadRotO = headO;
        mob.setYRot(yaw);
        mob.setXRot(pitch);
    }

    private void cargoPanel(GuiGraphics g, int mouseX, int mouseY) {
        CapsuleShipClient.panel(g, crewX(), panelTop(), CREW_W, CARGO_H);
        List<Mob> cargo = ship.cargo();
        Mob hovered = cargoAt(mouseX, mouseY);
        for (int i = 0; i < ShipCargo.CAPACITY; i++) {
            int x = cellX(i), y = cellY(i);
            g.fill(x, y, x + CELL - 1, y + CELL - 1, ZenkaiTechPalette.SEG_OFF);
            if (i >= cargo.size()) continue;
            if (cargo.get(i) == hovered) g.fill(x, y, x + CELL - 1, y + CELL - 1, ZenkaiTechPalette.SELECT_VEIL);
            miniature(g, cargo.get(i), x, y);
        }
        int y = panelTop() + CARGO_H - 21;
        if (cargo.isEmpty()) {
            PanelText.centeredOnDark(g, font, Component.translatable("screen.zenkai.capsule_ship.cargo_empty"),
                    crewX() + CREW_W / 2, y + 4, ZenkaiTechPalette.DIM_ON_SCREEN);
        } else {
            button(g, crewX() + PAD, y, CREW_W - 2 * PAD, Component.translatable("screen.zenkai.capsule_ship.unload_all"),
                    false, onUnloadAll(mouseX, mouseY));
        }
        if (hovered != null) {
            g.renderTooltip(font, Component.translatable("screen.zenkai.capsule_ship.kick", hovered.getDisplayName()),
                    mouseX, mouseY);
        }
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

        button(g, tabX(0), top, TAB_W, Component.translatable("screen.zenkai.capsule_ship.tab.crew"),
                !showCargo, tabAt(mouseX, mouseY) == 0);
        button(g, tabX(1), top, TAB_W, Component.translatable("screen.zenkai.capsule_ship.tab.cargo",
                        ZenkaiNumbers.screen((long) ship.cargo().size()), ZenkaiNumbers.screen((long) ShipCargo.CAPACITY)),
                showCargo, tabAt(mouseX, mouseY) == 1);
        if (showCargo) {
            cargoPanel(g, mouseX, mouseY);
            return;
        }
        CapsuleShipClient.crewList(g, minecraft, ship, crewX(), panelTop(), CREW_W);
        List<Player> crew = ship.crew();
        int row = CapsuleShipClient.rowHeight(height, crew.size());
        Player hoveredKick = kickAt(mouseX, mouseY);
        for (int i = 0; i < crew.size(); i++) {
            if (crew.get(i).getUUID().equals(ship.captain())) continue;
            g.drawString(font, "x", crewX() + CREW_W + 5, panelTop() + 23 + i * row, crew.get(i) == hoveredKick ? 0xFFFF6A5A : 0xFF96A8B2);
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
            int tab = tabAt(mouseX, mouseY);
            if (tab >= 0) {
                showCargo = tab == 1;
                return true;
            }
            Mob animal = cargoAt(mouseX, mouseY);
            if (animal != null) {
                send(CapsuleShipActionPacket.UNLOAD, animal.getUUID().toString());
                return true;
            }
            if (onUnloadAll(mouseX, mouseY)) {
                send(CapsuleShipActionPacket.UNLOAD, "");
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
