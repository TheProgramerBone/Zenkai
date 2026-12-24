package com.hmc.zenkai.content.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Consumer;

/** Bebida que regala un maestro para usarla cuando haga falta (leche de Roshi, frasco de Vegeta). Devuelve la botella. */
public class MasterDrinkItem extends Item {

    private final Consumer<ServerPlayer> onDrink;

    public MasterDrinkItem(Properties properties, Consumer<ServerPlayer> onDrink) {
        super(properties);
        this.onDrink = onDrink;
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx, @NotNull List<Component> lines,
                                @NotNull TooltipFlag flag) {
        // Dos renglones cortos: un tooltip de ítem no se parte solo.
        lines.add(Component.translatable(getDescriptionId() + ".desc").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(getDescriptionId() + ".desc2").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public @NotNull UseAnim getUseAnimation(@NotNull ItemStack stack) { return UseAnim.DRINK; }

    @Override
    public int getUseDuration(@NotNull ItemStack stack, @NotNull LivingEntity entity) { return 32; }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public @NotNull ItemStack finishUsingItem(@NotNull ItemStack stack, @NotNull Level level, @NotNull LivingEntity entity) {
        if (entity instanceof ServerPlayer sp) onDrink.accept(sp);
        return entity instanceof Player p ? ItemUtils.createFilledResult(stack, p, new ItemStack(Items.GLASS_BOTTLE)) : stack;
    }
}
