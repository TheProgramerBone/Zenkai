package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.creative.CreativeSectionBanners;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Deja libres las filas de los carteles de la pestaña de Zenkai. Se hace en la lista del menú y no
 * en la de la pestaña porque vainilla no admite stacks vacíos en el contenido de una pestaña.
 * {@code scrollTo} es por donde pasa cada cambio de contenido (pestaña, búsqueda) y cada scroll.
 */
@Mixin(CreativeModeInventoryScreen.ItemPickerMenu.class)
public abstract class CreativeItemPickerMenuMixin {
    @Shadow @Final public NonNullList<ItemStack> items;

    @Shadow protected abstract int getRowIndexForScroll(float scrollOffs);

    @Inject(method = "scrollTo", at = @At("HEAD"))
    private void zenkai$sections(float pos, CallbackInfo ci) {
        CreativeSectionBanners.layout(items);
        CreativeSectionBanners.setFirstRow(getRowIndexForScroll(pos));
    }
}
