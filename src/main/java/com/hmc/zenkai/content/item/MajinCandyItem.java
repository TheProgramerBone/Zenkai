package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** El caramelo y el chocolate del Rayo de caramelo: comida para cualquiera; a un Majin le da además una pila de masa. */
public class MajinCandyItem extends Item {

    public MajinCandyItem(Properties properties) {
        super(properties);
    }

    @Override
    public @NotNull ItemStack finishUsingItem(@NotNull ItemStack stack, @NotNull Level level, @NotNull LivingEntity user) {
        if (user instanceof ServerPlayer sp && PlayerStatsAttachment.get(sp).getRace() == Race.MAJIN) {
            MajinAbsorption.addMass(sp);
            sp.displayClientMessage(Component.translatable("messages.zenkai.candy.mass",
                    MajinAbsorption.liveStacks(sp)), true);
            PlayerLifeCycle.sync(sp);
        }
        return super.finishUsingItem(stack, level, user);
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext context, @NotNull List<Component> lines,
                                @NotNull TooltipFlag flag) {
        lines.add(Component.translatable("item.zenkai.majin_candy.mass").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
