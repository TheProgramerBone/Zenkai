package com.hmc.zenkai.content.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Bloque de «Dev Tools»: su tooltip dice qué hace y cómo se usa ({@code tooltip.zenkai.tool.<id>[.use]}). */
public class ServerToolItem extends BlockItem {

    public ServerToolItem(Block block, Properties props) { super(block, props); }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx, @NotNull List<Component> lines, @NotNull TooltipFlag flag) {
        String key = "tooltip.zenkai.tool." + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(this).getPath();
        lines.add(Component.translatable(key).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(key + ".use").withStyle(ChatFormatting.GOLD));
        super.appendHoverText(stack, ctx, lines, flag);
    }
}
