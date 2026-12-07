package com.hmc.zenkai.content.item;

import com.hmc.zenkai.registry.ModEffects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

/**
 * Vacuna de genes (rebote de la cámara de contención de ki, 0.7.2): clic derecho sostenido para inyectarla. Da
 * «Genes estabilizados» durante {@link #DURATION_TICKS}; el siguiente rebote que aplique la cámara gasta ese efecto y
 * suma la mitad de tiempo. Si ya se está vacunado no se gasta otra. En mobs: GenesMedicine.
 * Devuelve una botella vacía, como el agua curativa de la que se hace.
 */
public class GenesVaccineItem extends Item {
    /** 10 minutos. */
    public static final int DURATION_TICKS = 12_000;

    public GenesVaccineItem(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx,
                                @NotNull java.util.List<Component> lines, @NotNull net.minecraft.world.item.TooltipFlag flag) {
        lines.add(Component.translatable("item.zenkai.genes_vaccine.desc").withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    @Override
    public @NotNull UseAnim getUseAnimation(@NotNull ItemStack stack) { return UseAnim.BLOCK; }

    @Override
    public int getUseDuration(@NotNull ItemStack stack, @NotNull LivingEntity entity) { return 32; }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.hasEffect(ModEffects.GENES_ESTABILIZADOS)) {
            if (!level.isClientSide) player.displayClientMessage(Component.translatable("messages.zenkai.genes_vaccine.already"), true);
            return InteractionResultHolder.fail(stack);
        }
        player.startUsingItem(hand);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public @NotNull ItemStack finishUsingItem(@NotNull ItemStack stack, @NotNull Level level, @NotNull LivingEntity entity) {
        if (!level.isClientSide) {
            entity.addEffect(new MobEffectInstance(ModEffects.GENES_ESTABILIZADOS, DURATION_TICKS, 0, false, true, true));
        }
        if (entity instanceof net.minecraft.server.level.ServerPlayer sp) {
            level.playSound(null, sp.blockPosition(), net.minecraft.sounds.SoundEvents.BOTTLE_EMPTY,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.2f);
            sp.displayClientMessage(Component.translatable("messages.zenkai.genes_vaccine.done"), true);
            com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp,
                    com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.GENES_VACCINATED);
        }
        if (entity instanceof Player p && p.hasInfiniteMaterials()) return stack;
        stack.shrink(1);
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        if (stack.isEmpty()) return bottle;
        if (entity instanceof Player p && !p.getInventory().add(bottle)) p.drop(bottle, false);
        return stack;
    }
}
