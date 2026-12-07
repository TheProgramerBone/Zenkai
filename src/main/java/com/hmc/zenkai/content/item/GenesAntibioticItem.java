package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * Antibiótico de genes (rebote de la cámara de contención de ki, 0.7.2): se usa DURANTE «Genes rebrotando» y lo quita
 * entero. En un mob, además, le devuelve la vida (GenesMedicine). Es el premio caro: con él se puede volver a rendir sin
 * esperar, a cambio de agua curativa y sangre cada vez (decisión del usuario 2026-12-07).
 */
public class GenesAntibioticItem extends Item {
    public GenesAntibioticItem(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx,
                                @NotNull java.util.List<Component> lines, @NotNull net.minecraft.world.item.TooltipFlag flag) {
        lines.add(Component.translatable("item.zenkai.genes_antibiotic.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    public @NotNull UseAnim getUseAnimation(@NotNull ItemStack stack) { return UseAnim.BLOCK; }

    @Override
    public int getUseDuration(@NotNull ItemStack stack, @NotNull LivingEntity entity) { return 32; }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.hasEffect(ModEffects.GENES_REBROTANDO)) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("messages.zenkai.genes_antibiotic.not_needed"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public @NotNull ItemStack finishUsingItem(@NotNull ItemStack stack, @NotNull Level level, @NotNull LivingEntity entity) {
        if (!level.isClientSide && entity.hasEffect(ModEffects.GENES_REBROTANDO)) {
            entity.removeEffect(ModEffects.GENES_REBROTANDO);
            if (entity instanceof Player p) PlayerStatsAttachment.get(p).pools().setRebound(false);
        }
        if (entity instanceof net.minecraft.server.level.ServerPlayer sp) {
            level.playSound(null, sp.blockPosition(), net.minecraft.sounds.SoundEvents.BOTTLE_EMPTY,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.2f);
            sp.displayClientMessage(Component.translatable("messages.zenkai.genes_antibiotic.done"), true);
            com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp,
                    com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.GENES_CURED);
        }
        if (entity instanceof Player p && p.hasInfiniteMaterials()) return stack;
        stack.shrink(1);
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        if (stack.isEmpty()) return bottle;
        if (entity instanceof Player p && !p.getInventory().add(bottle)) p.drop(bottle, false);
        return stack;
    }
}
