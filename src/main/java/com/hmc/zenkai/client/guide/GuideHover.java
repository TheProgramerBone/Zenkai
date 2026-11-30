package com.hmc.zenkai.client.guide;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Objeto bajo el ratón en una página propia del Manual técnico (compat con Patchouli), para que JEI pueda abrir sus recetas
 * con R / U (ver {@code JeiCompat.registerGuiHandlers}). Clase neutra a propósito: no nombra tipos de Patchouli ni de JEI,
 * así cada compat la usa sin cargar la otra.
 *
 * Se apunta en cada fotograma que el ratón está sobre un objeto y caduca sola: si han pasado más de 100 ms o la pantalla
 * abierta ya no es la del libro, no hay nada bajo el ratón.
 */
public final class GuideHover {
    private GuideHover() {}

    private static ItemStack stack = ItemStack.EMPTY;
    private static @Nullable Screen screen;
    private static long at;

    public static void set(ItemStack s, Screen on) {
        stack = s;
        screen = on;
        at = System.nanoTime();
    }

    public static ItemStack current() {
        if (stack.isEmpty() || screen == null || Minecraft.getInstance().screen != screen) return ItemStack.EMPTY;
        if (System.nanoTime() - at > 100_000_000L) return ItemStack.EMPTY;
        return stack;
    }
}
