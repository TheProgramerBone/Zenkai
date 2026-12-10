package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.NineSlice;
import com.hmc.zenkai.client.gui.PanelText;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.feature.chamber.CupoView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;

/**
 * Pestaña lateral del CUPO de una cámara multibloque (0.7.2; maqueta 03 aprobada el 2026-12-09): el plano visto desde la
 * puerta con una casilla por columna (gris libre, ámbar fijado a la espera, color de la máquina trabajando), quién ocupa
 * cada una, cuántos esperan de pie, el estado de la puerta y el botón de cerrar y empezar (o abrir y soltar). El icono de la
 * pestaña es el propio plano en pequeño. Cifras por ZenkaiNumbers; el texto largo se recorta con tooltip.
 */
public final class CupoSideTab implements TechPanelScreen.SideTab {

    /** Ancho del contenido (pantalla oscura dentro de la bandeja); el cuerpo mide W + 10 (margen 4 + 4 y borde 2). */
    private static final int W = 124, CELL = 14, GAP = 2, PLAN = 3 * (CELL + GAP) - GAP, ROW = 10;
    private static final int AMBER = 0xFFE6B428;

    private final Font font;
    private final IntUnaryOperator data;
    private final IntSupplier used, max;
    private final BooleanSupplier doorOpen;
    private final int workColor;
    private final Runnable pressDoor;

    public CupoSideTab(Font font, IntUnaryOperator data, IntSupplier used, IntSupplier max, BooleanSupplier doorOpen,
                       int workColor, Runnable pressDoor) {
        this.font = font;
        this.data = data;
        this.used = used;
        this.max = max;
        this.doorOpen = doorOpen;
        this.workColor = workColor;
        this.pressDoor = pressDoor;
    }

    @Override public int bodyW() { return W + 10; }

    private int occupants() {
        List<Integer> ids = new ArrayList<>();
        int n = CupoView.width(data);
        for (int c = 0; c < n * n; c++) {
            if (CupoView.state(data, c) == CupoView.FREE) continue;
            int id = CupoView.entityId(data, c);
            if (!ids.contains(id)) ids.add(id);
        }
        return ids.size();
    }

    @Override
    public int bodyH() {
        int n = CupoView.width(data);
        return 18 + Math.max(n * (CELL + GAP) - GAP, (occupants() + 1) * ROW) + 8 + 11 + 4 + 18 + 6;
    }

    @Override public Component title() { return Component.translatable("screen.zenkai.cupo.title"); }

    @Override
    public boolean alert() {
        if (!doorOpen.getAsBoolean()) return false;
        return CupoView.standing(data) > 0 || occupants() > 0;
    }

    private int color(int state) {
        return state == CupoView.WAITING ? AMBER : state == CupoView.WORKING ? workColor : 0xFF2A3342;
    }

    @Override
    public void drawIcon(GuiGraphics g, int x, int y) {   // el plano en pequeño, centrado en la celda de 20x20
        int n = CupoView.width(data);
        int cell = n == 1 ? 12 : n == 2 ? 7 : 4, gap = n == 1 ? 0 : 1;
        int total = n * cell + (n - 1) * gap, ox = x + (20 - total) / 2, oy = y + (20 - total) / 2;
        for (int r = 0; r < n; r++) for (int c = 0; c < n; c++) {
            int px = ox + c * (cell + gap), py = oy + (n - 1 - r) * (cell + gap);   // fila 0 = la puerta, abajo
            g.fill(px, py, px + cell, py + cell, color(CupoView.state(data, r * n + c)));
        }
    }

    @Override
    public void drawBody(GuiGraphics g, int x, int y, int mx, int my) {
        int n = CupoView.width(data);
        int h = bodyH();
        // Fondo oscuro de lectura sobre el interior de la placa.
        g.fill(x, y, x + W, y + h, ZenkaiTechPalette.SCREEN_BG);
        int u = used.getAsInt(), m = max.getAsInt();
        PanelText.onDark(g, font, Component.translatable("screen.zenkai.cupo.title"), x + 6, y + 6, ZenkaiTechPalette.TEXT_ON_SCREEN);
        PanelText.rightOnDark(g, font, Component.literal(com.hmc.zenkai.util.ZenkaiNumbers.screen((long) u) + " / "
                + com.hmc.zenkai.util.ZenkaiNumbers.screen((long) m)), x + W - 6, y + 6,
                u >= m ? ZenkaiTechPalette.MAXED_ON_SCREEN : ZenkaiTechPalette.TEXT_ON_SCREEN);

        int planTop = y + 18;
        List<Integer> order = new ArrayList<>();
        List<Integer> orderState = new ArrayList<>();
        for (int r = 0; r < n; r++) for (int c = 0; c < n; c++) {
            int cell = r * n + c, st = CupoView.state(data, cell);
            int px = x + 6 + c * (CELL + GAP), py = planTop + (n - 1 - r) * (CELL + GAP);
            g.fill(px, py, px + CELL, py + CELL, color(st));
            if (st != CupoView.FREE) {
                int id = CupoView.entityId(data, cell);
                if (!order.contains(id)) { order.add(id); orderState.add(st); }
                String num = Integer.toString(order.indexOf(id) + 1);
                g.drawString(font, num, px + (CELL - font.width(num)) / 2 + 1, py + 3, 0xFF12161E, false);
            }
        }
        // Lista: el número de cada ocupante y su nombre (recortado; tooltip del nombre entero no hace falta en 6 px de margen).
        int lx = x + 6 + PLAN + 8, ly = planTop;
        int room = x + W - 6 - lx;
        for (int i = 0; i < order.size(); i++) {
            Entity e = Minecraft.getInstance().level == null ? null : Minecraft.getInstance().level.getEntity(order.get(i));
            Component name = e == null ? Component.literal("—") : e.getName();
            Component line = Component.literal((i + 1) + " ").append(name);
            PanelText.onDark(g, font, PanelText.fit(font, line, room), lx, ly, orderState.get(i) == CupoView.WAITING ? AMBER : ZenkaiTechPalette.TEXT_ON_SCREEN);
            ly += ROW;
        }
        int standing = CupoView.standing(data);
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable("screen.zenkai.cupo.standing",
                com.hmc.zenkai.util.ZenkaiNumbers.screen((long) standing)), room), lx, ly, ZenkaiTechPalette.DIM_ON_SCREEN);

        int sepY = planTop + Math.max(n * (CELL + GAP) - GAP, (order.size() + 1) * ROW) + 4;
        g.fill(x + 6, sepY, x + W - 6, sepY + 1, 0xFF2A3342);
        boolean open = doorOpen.getAsBoolean();
        PanelText.onDark(g, font, PanelText.fit(font, Component.translatable(open ? "screen.zenkai.cupo.door_open" : "screen.zenkai.cupo.door_closed"), W - 12),
                x + 6, sepY + 4, ZenkaiTechPalette.DIM_ON_SCREEN);
        int by = sepY + 15;
        boolean hover = mx >= x + 6 && mx < x + W - 6 && my >= by && my < by + 18;
        NineSlice.techButton(g, x + 6, by, W - 12, 18);
        if (hover) g.fill(x + 7, by + 1, x + W - 7, by + 17, 0x30FFFFFF);
        Component label = Component.translatable(open ? "screen.zenkai.cupo.close_start" : "screen.zenkai.cupo.open_release");
        PanelText.centeredOnDark(g, font, PanelText.fit(font, label, W - 18), x + W / 2, by + 5, ZenkaiTechPalette.CYAN_HI);
    }

    @Override
    public boolean click(int x, int y, int mx, int my) {
        int n = CupoView.width(data);
        int planTop = y + 18;
        int sepY = planTop + Math.max(n * (CELL + GAP) - GAP, (occupants() + 1) * ROW) + 4;
        int by = sepY + 15;
        if (mx >= x + 6 && mx < x + W - 6 && my >= by && my < by + 18) {
            pressDoor.run();
            return true;
        }
        return false;
    }
}
