package com.hmc.zenkai.feature.inventory;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BundleItem;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.List;

/**
 * Ordenar y mover ítems hechos SOLO con clics de vanilla: el servidor valida cada uno como si lo diera el jugador, así
 * que no hay packet propio ni forma de duplicar. El cliente pasa su {@code gameMode.handleInventoryMouseClick}; los
 * gametests pasan {@code menu.clicked}. Ninguna función actúa con algo ya cogido en el cursor.
 */
public final class InventoryActions {
    private InventoryActions() {}

    /** Un clic sobre la ranura {@code slot} del menú. */
    @FunctionalInterface
    public interface Clicker {
        void click(int slot, int button, ClickType type);
    }

    public static final int LEFT = 0, RIGHT = 1;

    private static void pickup(Clicker c, Slot s, int button) { c.click(s.index, button, ClickType.PICKUP); }

    private static boolean same(ItemStack a, ItemStack b) { return ItemStack.isSameItemSameComponents(a, b); }

    /** Junta las pilas sueltas y deja {@code slots} en el orden de {@code order}, sin huecos en medio. */
    public static void sort(AbstractContainerMenu menu, List<Slot> slots, Comparator<ItemStack> order, Clicker c) {
        if (!menu.getCarried().isEmpty()) return;
        // 1) Juntar: cada pila rellena a las iguales que tiene delante.
        for (int i = 1; i < slots.size(); i++) {
            Slot from = slots.get(i);
            for (int j = 0; j < i && !from.getItem().isEmpty(); j++) {
                Slot to = slots.get(j);
                ItemStack into = to.getItem();
                if (into.isEmpty() || !same(into, from.getItem()) || into.getCount() >= to.getMaxStackSize(into)) continue;
                pickup(c, from, LEFT);
                pickup(c, to, LEFT);
                if (!menu.getCarried().isEmpty()) pickup(c, from, LEFT);
            }
        }
        // 2) Colocar: a cada puesto se le trae la pila que le toca de las que quedan detrás.
        Comparator<ItemStack> full = order.thenComparing(Comparator.comparingInt(ItemStack::getCount).reversed());
        List<ItemStack> wanted = slots.stream().map(s -> s.getItem().copy()).filter(s -> !s.isEmpty()).sorted(full).toList();
        for (int i = 0; i < wanted.size(); i++) {
            ItemStack want = wanted.get(i);
            Slot to = slots.get(i);
            if (matches(to.getItem(), want)) continue;
            for (int j = i + 1; j < slots.size(); j++) {
                Slot from = slots.get(j);
                if (!matches(from.getItem(), want)) continue;
                pickup(c, from, LEFT);
                pickup(c, to, LEFT);
                if (!menu.getCarried().isEmpty()) pickup(c, from, LEFT);
                break;
            }
        }
    }

    private static boolean matches(ItemStack a, ItemStack b) { return a.getCount() == b.getCount() && same(a, b); }

    /** Pasa al otro lado (shift-clic) cada pila de {@code from} cuyo ítem ya esté en {@code to}. */
    public static void moveMatching(AbstractContainerMenu menu, List<Slot> from, List<Slot> to, Clicker c) {
        if (!menu.getCarried().isEmpty()) return;
        var present = to.stream().map(s -> s.getItem().getItem()).filter(i -> i != net.minecraft.world.item.Items.AIR)
                .collect(java.util.stream.Collectors.toSet());
        for (Slot s : from)
            if (!s.getItem().isEmpty() && present.contains(s.getItem().getItem())) c.click(s.index, LEFT, ClickType.QUICK_MOVE);
    }

    /** Si el arrastre derecho puede dejar uno de {@code carried} en esta ranura. */
    public static boolean canDropOne(Slot slot, ItemStack carried) {
        if (carried.isEmpty() || carried.getItem() instanceof BundleItem || !slot.mayPlace(carried)) return false;
        ItemStack in = slot.getItem();
        return in.isEmpty() || same(in, carried) && in.getCount() < slot.getMaxStackSize(in);
    }

    /**
     * Pasa UNA unidad de {@code from} a la primera ranura de {@code to} que la admita (antes las que ya tienen ese
     * ítem). Si {@code from} no dejaría devolver el resto (salida de receta o de máquina) no hace nada.
     */
    public static boolean moveOne(AbstractContainerMenu menu, Slot from, List<Slot> to, Clicker c) {
        ItemStack stack = from.getItem();
        if (!menu.getCarried().isEmpty() || stack.isEmpty() || !from.mayPlace(stack)) return false;
        Slot dest = to.stream().filter(s -> !s.getItem().isEmpty() && canDropOne(s, stack)).findFirst()
                .orElseGet(() -> to.stream().filter(s -> s.getItem().isEmpty() && canDropOne(s, stack)).findFirst().orElse(null));
        if (dest == null) return false;
        pickup(c, from, LEFT);
        if (menu.getCarried().isEmpty()) return false;
        pickup(c, dest, RIGHT);
        if (!menu.getCarried().isEmpty()) pickup(c, from, LEFT);
        return true;
    }

    /** Trae UNA unidad igual a la de {@code target} desde {@code others} (empezando por el final). */
    public static boolean pullOne(AbstractContainerMenu menu, Slot target, List<Slot> others, Clicker c) {
        ItemStack in = target.getItem();
        if (in.isEmpty() || in.getCount() >= target.getMaxStackSize(in)) return false;
        for (int i = others.size() - 1; i >= 0; i--)
            if (same(others.get(i).getItem(), in) && moveOne(menu, others.get(i), List.of(target), c)) return true;
        return false;
    }
}
