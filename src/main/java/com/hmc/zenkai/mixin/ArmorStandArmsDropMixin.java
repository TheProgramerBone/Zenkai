package com.hmc.zenkai.mixin;

import com.hmc.zenkai.registry.ModItems;

import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Un soporte CON BRAZOS devuelve el ítem con brazos al romperlo (vanilla suelta el liso y se perdían los palos). */
@Mixin(ArmorStand.class)
public abstract class ArmorStandArmsDropMixin {

    @ModifyArg(method = "brokenByPlayer", index = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;popResource(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/item/ItemStack;)V"))
    private ItemStack zenkai$dropWithArms(ItemStack drop) {
        if (!((ArmorStand) (Object) this).isShowArms() || !drop.is(Items.ARMOR_STAND)) return drop;
        ItemStack armed = new ItemStack(ModItems.ARMED_ARMOR_STAND.get(), drop.getCount());
        if (drop.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) {
            armed.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME,
                    drop.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME));
        }
        return armed;
    }
}
