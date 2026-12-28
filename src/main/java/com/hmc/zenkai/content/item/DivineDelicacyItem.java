package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.master.DivineVisit;
import com.hmc.zenkai.feature.notice.NoticePacket;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** Tarta de Fresas con Helado: su olor trae a Whis y a Bills un rato. No se come: es para ellos. */
public class DivineDelicacyItem extends Item {
    public DivineDelicacyItem(Properties props) { super(props); }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer sp)) return InteractionResultHolder.success(stack);
        Component why = DivineVisit.invite(sp);
        if (why != null) {
            NoticePacket.send(sp, why);
            return InteractionResultHolder.fail(stack);
        }
        stack.consume(1, sp);
        sp.getCooldowns().addCooldown(this, 100);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx, @NotNull List<Component> lines, @NotNull TooltipFlag flag) {
        lines.add(Component.translatable("item.zenkai.divine_delicacy.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
        lines.add(Component.translatable("item.zenkai.divine_delicacy.desc2").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
