package com.hmc.zenkai.compat.patchouli;

import net.neoforged.fml.ModList;

/**
 * Puente OPCIONAL con Patchouli (P6.7, «Manual técnico»). Mismo patrón que {@code PonderCompat}: ninguna firma pública de esta
 * clase nombra tipos de Patchouli ni de cliente, así que se puede consultar desde cualquier lado.
 *
 * Qué hay sin Patchouli: nada. El libro son datos ({@code data/zenkai/patchouli_books/tecnologia/book.json} y
 * {@code assets/zenkai/patchouli_books/}) que solo Patchouli lee; el ítem del libro es {@code patchouli:guide_book} (de Patchouli,
 * no nuestro: sin el mod no existe y no puede quedar un ítem roto) y su receta va condicionada a {@code mod_loaded patchouli}.
 * Las páginas propias ({@link ChainComponent}, {@link FluidReactionsComponent}) las instancia Patchouli por reflexión en el
 * cliente a partir del nombre de clase del JSON: ninguna clase común las nombra.
 */
public final class PatchouliCompat {
    private PatchouliCompat() {}

    private static final boolean LOADED = ModList.get().isLoaded("patchouli");

    public static boolean isLoaded() {
        return LOADED;
    }

    /** El «Manual técnico» como ítem, en la pestaña creativa; sin Patchouli no hace nada. */
    public static void addBook(net.minecraft.world.item.CreativeModeTab.Output output) {
        if (!LOADED) return;
        output.accept(vazkii.patchouli.api.PatchouliAPI.get().getBookStack(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(com.hmc.zenkai.Zenkai.MOD_ID, "tecnologia")));
    }

    /** Escuchas de cliente (vaciar la caché de cadenas al llegar recetas nuevas). Llamar solo desde el setup de cliente. */
    public static void registerClient() {
        if (!LOADED) return;
        GuideCache.registerListeners();
    }
}
