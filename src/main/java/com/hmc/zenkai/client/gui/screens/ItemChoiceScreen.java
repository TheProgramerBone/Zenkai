package com.hmc.zenkai.client.gui.screens;

import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.feature.master.ItemChoiceService.Choice;
import com.hmc.zenkai.network.MasterChoicePacket;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Qué objeto le das al maestro: tu inventario tal como está, con lo que vale encendido y lo demás apagado, y cada zona con su
 * rótulo. Arriba lo equipado (armadura, mano secundaria y lo que valga de Curios); debajo las tres filas y la barra rápida.
 */
class ItemChoiceScreen extends MasterSubScreen {

    private static final int CELL = 20, COLS = 9, ROW_SPACE = 4, OFF_GAP = 6;

    /** Siluetas vanilla de las casillas vacías de lo equipado: casco, pechera, pantalón, botas y mano secundaria. */
    private static final String[] EMPTY = {"helmet", "chestplate", "leggings", "boots", "shield"};

    /** Una casilla: su hueco, lo que se ve y la elección que representa (null = no vale). */
    private record Cell(int x, int y, ItemStack stack, @Nullable Choice choice) {}

    private final String masterId, serviceId;
    private final int entityId;
    private final List<Choice> choices;
    private final List<Cell> cells = new ArrayList<>();
    private @Nullable Choice selected;

    ItemChoiceScreen(MasterScreen parent, Component title, String masterId, int entityId, String serviceId, List<Choice> choices) {
        super(parent, title);
        this.masterId = masterId;
        this.entityId = entityId;
        this.serviceId = serviceId;
        this.choices = choices;
        this.selected = choices.size() == 1 ? choices.get(0) : null;
    }

    @Override
    protected void init() {
        super.init();
        cells.clear();
        if (minecraft == null || minecraft.player == null) return;
        Inventory inv = minecraft.player.getInventory();
        int x0 = left();
        int y = equippedTop();
        // Armadura de cabeza a pies (39..36), mano secundaria (40) y lo que valga de Curios.
        int col = 0;
        for (int slot : new int[]{39, 38, 37, 36, 40}) {
            add(x0 + col * CELL + (slot == 40 ? OFF_GAP : 0), y, inv.getItem(slot), slot);
            col++;
        }
        for (Choice c : choices) {
            if (c.slot() < 0 && col < COLS - 1) cells.add(new Cell(x0 + col++ * CELL + OFF_GAP, y, c.stack(), c));
        }
        for (int i = 9; i < 36; i++) add(x0 + (i - 9) % COLS * CELL, bagTop() + (i - 9) / COLS * CELL, inv.getItem(i), i);
        for (int i = 0; i < COLS; i++) add(x0 + i * CELL, hotbarTop(), inv.getItem(i), i);
    }

    private int left()        { return listLeft() + (areaRight() - listLeft() - COLS * CELL) / 2; }
    private static Component labelText(String key) { return Component.translatable("screen.zenkai.master.choice." + key); }
    private int labelH(String key) { return font.split(labelText(key), COLS * CELL).size() * MasterScreen.LINE; }
    private int equippedTop() { return contentTop() + labelH("equipped") + 2; }
    private int bagTop()      { return equippedTop() + CELL + ROW_SPACE + labelH("inventory"); }
    private int hotbarTop()   { return bagTop() + 3 * CELL + ROW_SPACE + labelH("hotbar"); }

    /** Líneas de más de los rótulos y del nombre del objeto elegido (se reservan dos para el más largo). */
    @Override
    protected int extraHeight() {
        int name = 1;
        for (Choice c : choices) name = Math.max(name, font.split(c.stack().getHoverName(), areaRight() - listLeft()).size());
        return labelH("equipped") + labelH("inventory") + labelH("hotbar") - 3 * MasterScreen.LINE + (name - 1) * MasterScreen.LINE;
    }

    private void add(int x, int y, ItemStack stack, int slot) {
        Choice choice = choices.stream().filter(c -> c.slot() == slot).findFirst().orElse(null);
        cells.add(new Cell(x, y, stack, choice));
    }

    @Override protected Component acceptLabel() { return Component.translatable("screen.zenkai.master.choice.use"); }

    @Override protected boolean canAccept() { return selected != null; }

    @Override protected void accept() {
        if (selected != null) {
            PacketDistributor.sendToServer(new MasterChoicePacket(masterId, entityId, serviceId, selected.slot(), selected.curio()));
        }
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY) {
        label(g, "equipped", equippedTop());
        label(g, "inventory", bagTop());
        label(g, "hotbar", hotbarTop());
        Cell hovered = null;
        for (int k = 0; k < cells.size(); k++) {
            Cell c = cells.get(k);
            boolean on = c.choice() != null;
            boolean chosen = on && c.choice() == selected;
            MasterScreen.frame(g, c.x(), c.y(), CELL, CELL,
                    chosen ? ZenkaiPalette.MASTER_BORDER_MID : ZenkaiPalette.MASTER_DIALOG_PANEL,
                    chosen ? ZenkaiPalette.GOLD : on ? ZenkaiPalette.OK : ZenkaiPalette.MASTER_BORDER_IN);
            // Las cinco primeras son las de lo equipado, en el orden de EMPTY.
            if (k < EMPTY.length && c.stack().isEmpty()) silhouette(g, EMPTY[k], c.x() + 2, c.y() + 2);
            g.renderItem(c.stack(), c.x() + 2, c.y() + 2);
            g.renderItemDecorations(font, c.stack(), c.x() + 2, c.y() + 2);
            if (!on && !c.stack().isEmpty()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 250);
                g.fill(c.x() + 1, c.y() + 1, c.x() + CELL - 1, c.y() + CELL - 1, 0xB0000000);
                g.pose().popPose();
            }
            if (mouseX >= c.x() && mouseX < c.x() + CELL && mouseY >= c.y() && mouseY < c.y() + CELL) hovered = c;
        }
        if (selected != null) {
            List<FormattedCharSequence> name = font.split(selected.stack().getHoverName(), areaRight() - listLeft());
            int y = buttonsTop() - 3 - name.size() * MasterScreen.LINE;
            for (FormattedCharSequence line : name) {
                g.drawString(font, line, (listLeft() + areaRight() - font.width(line)) / 2, y, ZenkaiPalette.TEXT, true);
                y += MasterScreen.LINE;
            }
        }
        if (hovered != null && !hovered.stack().isEmpty()) g.renderTooltip(font, hovered.stack(), mouseX, mouseY);
    }

    private void label(GuiGraphics g, String key, int rowTop) {
        MasterScreen.wrapped(g, font, labelText(key), left(), rowTop - labelH(key), COLS * CELL, ZenkaiPalette.TEXT_OFF);
    }

    /** La silueta vanilla, a media fuerza sobre el ciruela. */
    private static void silhouette(GuiGraphics g, String slot, int x, int y) {
        RenderSystem.enableBlend();
        g.setColor(1f, 1f, 1f, 0.5f);
        g.blit(ResourceLocation.withDefaultNamespace("textures/item/empty_armor_slot_" + slot + ".png"), x, y, 0, 0, 16, 16, 16, 16);
        g.setColor(1f, 1f, 1f, 1f);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (Cell c : cells) {
                if (c.choice() != null && mouseX >= c.x() && mouseX < c.x() + CELL && mouseY >= c.y() && mouseY < c.y() + CELL) {
                    selected = c.choice();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
