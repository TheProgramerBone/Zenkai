package com.hmc.zenkai.client.gui.inventory;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.inventory.InventoryActions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Comodidades de inventario (2026-12-20): botones de ordenar A-Z y mover lo repetido (inventario de supervivencia y de
 * creativo, cofres y shulkers) y
 * tres gestos de ratón en cualquier pantalla con ranuras salvo la creativa: arrastrar con clic derecho deja uno por
 * ranura, Shift + arrastrar mueve cada pila tocada y la rueda pasa de uno en uno. Con Mouse Tweaks o Nemo's Inventory
 * Sorting instalados, lo equivalente de Zenkai se apaga.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class InventoryQol {
    private InventoryQol() {}

    private static final boolean TWEAKS = !ModList.get().isLoaded("mousetweaks");
    private static final boolean BUTTONS = !ModList.get().isLoaded("nemos_inventory_sorting");
    private static final int SIZE = 9;

    private static boolean rmbDrag, shiftDrag;
    @Nullable private static Slot last;
    private static double scroll;

    // ── Botones ────────────────────────────────────────────────────────────────────

    @SubscribeEvent
    static void onInit(ScreenEvent.Init.Post e) {
        rmbDrag = shiftDrag = false;
        scroll = 0;
        if (!BUTTONS || !(e.getScreen() instanceof AbstractContainerScreen<?> s)) return;
        boolean sort = ClientConfig.inventorySortButton();
        boolean move = ClientConfig.inventoryMoveButtons();
        if (s instanceof CreativeModeInventoryScreen creative) {
            if (!sort) return;
            // Solo en su pestaña de inventario (ver onRender); encima de la rejilla, como en supervivencia.
            QolButton button = new QolButton(s, Glyph.SORT, 0, () -> 42, () -> sortCreative());
            button.visible = creative.isInventoryOpen();
            e.addListener(button);
        } else if (s instanceof InventoryScreen) {
            // A la altura de la mano secundaria, pegado al borde derecho de la rejilla.
            if (sort) e.addListener(new QolButton(s, Glyph.SORT, 0, () -> 72, () -> sort(s, true)));
        } else if (s instanceof ContainerScreen || s instanceof ShulkerBoxScreen) {
            // Sin el de ordenar, las flechas ocupan su sitio en el borde.
            int column = sort ? 1 : 0;
            if (sort) {
                e.addListener(new QolButton(s, Glyph.SORT, 0, () -> 5, () -> sort(s, false)));
                e.addListener(new QolButton(s, Glyph.SORT, 0, () -> s.getYSize() - 95, () -> sort(s, true)));
            }
            if (move) {
                e.addListener(new QolButton(s, Glyph.DOWN, column, () -> 5, () -> moveMatching(s, false)));
                e.addListener(new QolButton(s, Glyph.UP, column, () -> s.getYSize() - 95, () -> moveMatching(s, true)));
            }
        }
    }

    /** Cambiar de pestaña en el creativo no vuelve a crear la pantalla: la visibilidad se decide cada fotograma. */
    @SubscribeEvent
    static void onRender(ScreenEvent.Render.Pre e) {
        if (!(e.getScreen() instanceof CreativeModeInventoryScreen creative)) return;
        for (var child : creative.children())
            if (child instanceof QolButton button) button.visible = creative.isInventoryOpen();
    }

    private enum Glyph {
        SORT("sort"), DOWN("move_down"), UP("move_up");
        final String key;
        Glyph(String key) { this.key = "screen.zenkai.inventory." + key; }
    }

    private static final class QolButton extends Button {
        private final AbstractContainerScreen<?> screen;
        private final Glyph glyph;
        private final int column;
        private final java.util.function.IntSupplier top;

        QolButton(AbstractContainerScreen<?> screen, Glyph glyph, int column, java.util.function.IntSupplier top,
                  Runnable action) {
            super(0, 0, SIZE, SIZE, Component.empty(), b -> action.run(), DEFAULT_NARRATION);
            this.screen = screen;
            this.glyph = glyph;
            this.column = column;
            this.top = top;
            setTooltip(Tooltip.create(Component.translatable(glyph.key)));
            place();
        }

        /** Sin foco: tras el clic se quedaba resaltado aunque el ratón ya estuviera en otra parte. */
        @Override
        public boolean isFocused() {
            return false;
        }

        /** Se recoloca cada fotograma: el libro de recetas desplaza el panel después de crear los botones. */
        private void place() {
            setPosition(screen.getGuiLeft() + 169 - SIZE - column * (SIZE + 2), screen.getGuiTop() + top.getAsInt());
        }

        /** Tinta suelta sobre el panel, sin placa; el fondo suave solo sale con el ratón encima. */
        @Override
        protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partial) {
            place();
            int x = getX(), y = getY();
            if (isHovered()) g.fill(x, y, x + SIZE, y + SIZE, 0xFFA0A0A0);
            int c = isHovered() ? 0xFFFFFFFF : 0xFF6E6E6E;
            switch (glyph) {
                case SORT -> { // tres renglones que se acortan
                    g.fill(x + 1, y + 2, x + 8, y + 3, c);
                    g.fill(x + 1, y + 4, x + 6, y + 5, c);
                    g.fill(x + 1, y + 6, x + 4, y + 7, c);
                }
                case DOWN -> { // flecha simétrica respecto a la columna central
                    g.fill(x + 4, y + 2, x + 5, y + 7, c);
                    g.fill(x + 2, y + 4, x + 3, y + 5, c);
                    g.fill(x + 6, y + 4, x + 7, y + 5, c);
                    g.fill(x + 3, y + 5, x + 6, y + 6, c);
                }
                case UP -> {
                    g.fill(x + 4, y + 2, x + 5, y + 7, c);
                    g.fill(x + 3, y + 3, x + 6, y + 4, c);
                    g.fill(x + 2, y + 4, x + 3, y + 5, c);
                    g.fill(x + 6, y + 4, x + 7, y + 5, c);
                }
            }
        }
    }

    // ── Grupos de ranuras ──────────────────────────────────────────────────────────

    private static List<Slot> slots(AbstractContainerMenu menu, java.util.function.Predicate<Slot> filter) {
        List<Slot> out = new ArrayList<>();
        for (Slot s : menu.slots) if (s.isActive() && filter.test(s)) out.add(s);
        return out;
    }

    private static boolean inPlayer(Slot s, int from, int to) {
        return s.container instanceof Inventory && s.getContainerSlot() >= from && s.getContainerSlot() < to;
    }

    /** Las 27 del inventario (la barra rápida no se toca) o las del contenedor. */
    private static List<Slot> group(AbstractContainerMenu menu, boolean player) {
        return slots(menu, s -> player ? inPlayer(s, 9, 36) : !(s.container instanceof Inventory));
    }

    /** El "otro lado" para la rueda: en el inventario propio es la barra rápida frente a las 27. */
    private static List<Slot> otherSide(AbstractContainerScreen<?> screen, Slot slot) {
        AbstractContainerMenu menu = screen.getMenu();
        boolean mine = inPlayer(slot, 0, 36);
        if (screen instanceof InventoryScreen)
            return slots(menu, s -> slot.container instanceof Inventory && slot.getContainerSlot() < 9
                    ? inPlayer(s, 9, 36) : mine ? inPlayer(s, 0, 9) : inPlayer(s, 9, 36));
        return slots(menu, s -> mine ? !(s.container instanceof Inventory) : inPlayer(s, 0, 36));
    }

    private static InventoryActions.Clicker clicker(AbstractContainerScreen<?> screen) {
        Minecraft mc = Minecraft.getInstance();
        return (slot, button, type) ->
                mc.gameMode.handleInventoryMouseClick(screen.getMenu().containerId, slot, button, type, mc.player);
    }

    private static void sort(AbstractContainerScreen<?> screen, boolean player) {
        sort(screen.getMenu(), group(screen.getMenu(), player), clicker(screen));
    }

    /**
     * La pantalla creativa tiene un menú propio cuyos índices el servidor no conoce: se ordena sobre el inventario del
     * jugador y cada cambio viaja por el oyente creativo (igual que hace vanilla en esa pestaña).
     */
    private static void sortCreative() {
        var player = Minecraft.getInstance().player;
        var menu = player.inventoryMenu;
        sort(menu, group(menu, true), (slot, button, type) -> {
            menu.clicked(slot, button, type, player);
            menu.broadcastChanges();
        });
    }

    private static void sort(AbstractContainerMenu menu, List<Slot> slots, InventoryActions.Clicker clicker) {
        Collator collator = Collator.getInstance(Locale.getDefault());
        Comparator<ItemStack> byName = (a, b) -> collator.compare(a.getHoverName().getString(), b.getHoverName().getString());
        InventoryActions.sort(menu, slots,
                byName.thenComparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()))
                        .thenComparing(s -> s.getComponentsPatch().toString()),
                clicker);
    }

    private static void moveMatching(AbstractContainerScreen<?> screen, boolean fromPlayer) {
        InventoryActions.moveMatching(screen.getMenu(), group(screen.getMenu(), fromPlayer),
                group(screen.getMenu(), !fromPlayer), clicker(screen));
    }

    // ── Gestos de ratón ────────────────────────────────────────────────────────────

    @Nullable
    private static AbstractContainerScreen<?> tweakable(Screen screen) {
        return TWEAKS && screen instanceof AbstractContainerScreen<?> s && !(s instanceof CreativeModeInventoryScreen)
                && !Minecraft.getInstance().player.isSpectator() ? s : null;
    }

    @SubscribeEvent
    static void onPress(ScreenEvent.MouseButtonPressed.Pre e) {
        rmbDrag = shiftDrag = false;
        AbstractContainerScreen<?> s = tweakable(e.getScreen());
        if (s == null) return;
        Slot slot = s.getSlotUnderMouse();
        ItemStack carried = s.getMenu().getCarried();
        if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT && slot != null
                && InventoryActions.canDropOne(slot, carried)) {
            // Sustituye al reparto de vanilla (que no repite ranura): aquí cada entrada deja uno.
            clicker(s).click(slot.index, InventoryActions.RIGHT, ClickType.PICKUP);
            rmbDrag = true;
            last = slot;
            e.setCanceled(true);
        } else if (e.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT && carried.isEmpty() && Screen.hasShiftDown()) {
            shiftDrag = true;
            last = slot; // la primera la mueve el propio shift-clic de vanilla
        }
    }

    @SubscribeEvent
    static void onDrag(ScreenEvent.MouseDragged.Pre e) {
        AbstractContainerScreen<?> s = tweakable(e.getScreen());
        if (s == null || !(rmbDrag || shiftDrag)) return;
        if (rmbDrag) e.setCanceled(true);
        // La ranura se calcula del ratón: getSlotUnderMouse es la del último fotograma.
        Slot slot = slotAt(s, e.getMouseX(), e.getMouseY());
        if (slot == last) return;
        last = slot;
        if (slot == null) return;
        if (rmbDrag) {
            if (InventoryActions.canDropOne(slot, s.getMenu().getCarried()))
                clicker(s).click(slot.index, InventoryActions.RIGHT, ClickType.PICKUP);
        } else if (Screen.hasShiftDown() && slot.hasItem()) {
            clicker(s).click(slot.index, InventoryActions.LEFT, ClickType.QUICK_MOVE);
        }
    }

    @Nullable
    private static Slot slotAt(AbstractContainerScreen<?> screen, double mouseX, double mouseY) {
        double x = mouseX - screen.getGuiLeft(), y = mouseY - screen.getGuiTop();
        for (Slot s : screen.getMenu().slots)
            if (s.isActive() && x >= s.x - 1 && x < s.x + 17 && y >= s.y - 1 && y < s.y + 17) return s;
        return null;
    }

    @SubscribeEvent
    static void onRelease(ScreenEvent.MouseButtonReleased.Pre e) {
        if (rmbDrag && e.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) e.setCanceled(true);
        rmbDrag = shiftDrag = false;
    }

    @SubscribeEvent
    static void onScroll(ScreenEvent.MouseScrolled.Pre e) {
        AbstractContainerScreen<?> s = tweakable(e.getScreen());
        if (s == null) return;
        Slot slot = slotAt(s, e.getMouseX(), e.getMouseY());
        if (slot == null || !slot.hasItem() || !s.getMenu().getCarried().isEmpty()) return;
        e.setCanceled(true);
        if (scroll * e.getScrollDeltaY() < 0) scroll = 0;
        scroll += e.getScrollDeltaY();
        List<Slot> others = otherSide(s, slot);
        for (; scroll <= -1; scroll++) InventoryActions.moveOne(s.getMenu(), slot, others, clicker(s));
        for (; scroll >= 1; scroll--) InventoryActions.pullOne(s.getMenu(), slot, others, clicker(s));
    }
}
