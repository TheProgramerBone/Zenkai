package com.hmc.zenkai.content.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

import java.util.List;

/** Ítem de la lámina imitadora: un BlockItem con las instrucciones en el tooltip (una línea corta por paso). */
public class CopycatSheetItem extends BlockItem {

    public CopycatSheetItem(Block block, Properties props) {
        super(block, props);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, ctx, lines, flag);
        for (int i = 1; i <= 3; i++) {
            lines.add(Component.translatable("tooltip.zenkai.copycat_sheet." + i).withStyle(ChatFormatting.GRAY));
        }
    }
}
