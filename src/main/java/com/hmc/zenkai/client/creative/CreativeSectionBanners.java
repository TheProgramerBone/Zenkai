package com.hmc.zenkai.client.creative;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.mixin.client.CreativeModeInventoryScreenAccessor;
import com.hmc.zenkai.registry.CreativeSection;
import com.hmc.zenkai.registry.ModCreativeModeTabs;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ContainerScreenEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Carteles de sección de la pestaña creativa: cada sección va precedida de una fila de ranuras
 * vacías y encima se pinta su sprite animado con el título. Con texto en el buscador no hay
 * secciones: los resultados se ven seguidos, como en cualquier pestaña.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CreativeSectionBanners {
    private static final int COLUMNS = 9;
    private static final int VISIBLE_ROWS = 5;
    private static final int CELL = 18;
    /** Esquina de la rejilla dentro de la ventana creativa. */
    private static final int GRID_X = 8;
    private static final int GRID_Y = 17;
    /** Hueco para el título entre los emblemas del cartel. */
    private static final int TITLE_WIDTH = 124;

    /** Fila de cada cartel dentro de la lista rellenada. */
    private static final Map<Integer, CreativeSection> ROWS = new LinkedHashMap<>();
    private static int firstRow;

    private CreativeSectionBanners() {}

    private static boolean zenkaiTab() {
        return CreativeModeInventoryScreenAccessor.zenkai$selectedTab() == ModCreativeModeTabs.CREATIVE_MODE_ITEMS.get();
    }

    public static void setFirstRow(int row) {
        firstRow = row;
    }

    /** Intercala las filas vacías. Se llama en cada scroll, así que no puede rellenar dos veces. */
    public static void layout(NonNullList<ItemStack> items) {
        if (!zenkaiTab()) {
            ROWS.clear();
            return;
        }
        // Ya rellenada: empieza por la fila vacía del primer cartel.
        if (!ROWS.isEmpty() && !items.isEmpty() && items.get(0).isEmpty()) return;

        ROWS.clear();
        CreativeModeTab tab = ModCreativeModeTabs.CREATIVE_MODE_ITEMS.get();
        if (!sameContent(items, tab)) return;

        // Orden estable por sección: lo que otro mod añade al final de la pestaña se une a la
        // primera en vez de quedar colgando de la última.
        List<ItemStack> sorted = new ArrayList<>(items);
        sorted.sort(Comparator.comparing(CreativeSectionBanners::sectionOf));

        List<ItemStack> out = new ArrayList<>(sorted.size() + CreativeSection.values().length * COLUMNS * 2);
        CreativeSection current = null;
        for (ItemStack stack : sorted) {
            CreativeSection section = sectionOf(stack);
            if (section != current) {
                while (out.size() % COLUMNS != 0) out.add(ItemStack.EMPTY);
                ROWS.put(out.size() / COLUMNS, section);
                for (int i = 0; i < COLUMNS; i++) out.add(ItemStack.EMPTY);
                current = section;
            }
            out.add(stack);
        }
        items.clear();
        items.addAll(out);
    }

    private static CreativeSection sectionOf(ItemStack stack) {
        String namespace = BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace();
        if (namespace.equals("patchouli")) return CreativeSection.DEV;
        return namespace.equals(Zenkai.MOD_ID) ? CreativeSection.of(stack.getItem()) : CreativeSection.ADVENTURE;
    }

    /** True si la lista es la pestaña entera y en su orden (es decir, no es una búsqueda filtrada). */
    private static boolean sameContent(NonNullList<ItemStack> items, CreativeModeTab tab) {
        if (items.size() != tab.getDisplayItems().size()) return false;
        Iterator<ItemStack> expected = tab.getDisplayItems().iterator();
        for (ItemStack stack : items) {
            if (stack != expected.next()) return false;
        }
        return true;
    }

    /** Después de las ranuras y antes de los tooltips, con la matriz ya en la esquina de la ventana. */
    @SubscribeEvent
    public static void onForeground(ContainerScreenEvent.Render.Foreground event) {
        if (!(event.getContainerScreen() instanceof CreativeModeInventoryScreen) || !zenkaiTab()) return;
        GuiGraphics graphics = event.getGuiGraphics();
        Font font = Minecraft.getInstance().font;
        ROWS.forEach((row, section) -> {
            int visible = row - firstRow;
            if (visible < 0 || visible >= VISIBLE_ROWS) return;
            int y = GRID_Y + visible * CELL;
            graphics.blitSprite(section.banner(), GRID_X, y, COLUMNS * CELL, CELL);
            Component title = Component.translatable(section.langKey());
            drawTitle(graphics, font, title, y, section.textColor(), section.outlineColor());
        });
    }

    /** Centrado entre los dos emblemas; una traducción que no quepa se encoge en vez de pisarlos. */
    private static void drawTitle(GuiGraphics graphics, Font font, Component title, int y, int color, int outline) {
        int width = font.width(title);
        float scale = Math.min(1f, (float) TITLE_WIDTH / width);
        graphics.pose().pushPose();
        graphics.pose().translate(GRID_X + (COLUMNS * CELL - width * scale) / 2f, y + 9 - 4 * scale, 0);
        graphics.pose().scale(scale, scale, 1);
        if (outline >= 0) {
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    if (dx != 0 || dy != 0) graphics.drawString(font, title, dx, dy, outline, false);
                }
            }
        }
        graphics.drawString(font, title, 0, 0, color, outline < 0);
        graphics.pose().popPose();
    }
}
