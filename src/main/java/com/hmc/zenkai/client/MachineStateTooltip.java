package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/** Marca el ítem de una máquina que lleva su estado dentro, para no confundirlo con una nueva. */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MachineStateTooltip {
    private MachineStateTooltip() {}

    @SubscribeEvent
    public static void onTooltip(ItemTooltipEvent e) {
        if (!(e.getItemStack().getItem() instanceof BlockItem item) || !e.getItemStack().has(DataComponents.BLOCK_ENTITY_DATA)) return;
        if (!Zenkai.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(item).getNamespace())) return;
        e.getToolTip().add(Component.translatable("tooltip.zenkai.machine_state").withStyle(ChatFormatting.AQUA));
    }
}
