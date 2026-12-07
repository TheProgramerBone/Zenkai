package com.hmc.zenkai.feature.kichamber;

import com.hmc.zenkai.content.item.GenesVaccineItem;
import com.hmc.zenkai.feature.advancement.ZenkaiTriggers;
import com.hmc.zenkai.registry.ModEffects;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Vacuna y antibiótico de genes sobre MOBS (clic derecho). Va en el evento y no en Item#interactLivingEntity porque ese
 * solo llega si el mob no usa el clic antes, y un caballo o un aldeano se lo quedan.
 */
@EventBusSubscriber(modid = com.hmc.zenkai.Zenkai.MOD_ID)
public final class GenesMedicine {
    private GenesMedicine() {}

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract e) {
        if (!(e.getTarget() instanceof Mob mob)) return;
        ItemStack stack = e.getItemStack();
        boolean vaccine = stack.is(ModItems.GENES_VACCINE.get());
        if (!vaccine && !stack.is(ModItems.GENES_ANTIBIOTIC.get())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.sidedSuccess(e.getLevel().isClientSide));
        if (e.getEntity() instanceof ServerPlayer sp) apply(sp, mob, stack, vaccine, e.getHand());
    }

    private static void apply(ServerPlayer player, Mob mob, ItemStack stack, boolean vaccine, InteractionHand hand) {
        if (vaccine) {
            if (mob.hasEffect(ModEffects.GENES_ESTABILIZADOS)) {
                player.displayClientMessage(Component.translatable("messages.zenkai.genes_vaccine.already_mob"), true);
                return;
            }
            if (!mob.addEffect(new MobEffectInstance(ModEffects.GENES_ESTABILIZADOS,
                    GenesVaccineItem.DURATION_TICKS, 0, false, true, true))) return;
        } else {
            if (!mob.hasEffect(ModEffects.GENES_REBROTANDO)) {
                player.displayClientMessage(Component.translatable("messages.zenkai.genes_antibiotic.not_needed_mob"), true);
                return;
            }
            mob.removeEffect(ModEffects.GENES_REBROTANDO);
            mob.setHealth(mob.getMaxHealth());
        }
        // Que se note sobre QUIÉN actuó: partículas del color de la medicina en el animal, su nombre en pantalla y el gesto.
        mob.level().playSound(null, mob.blockPosition(), SoundEvents.BOTTLE_EMPTY, SoundSource.NEUTRAL, 0.8f, 1.2f);
        ServerLevel level = player.serverLevel();
        level.sendParticles(ColorParticleOption.create(ParticleTypes.ENTITY_EFFECT, vaccine ? 0xFF5FD3C8 : 0xFFF2A93B),
                mob.getX(), mob.getY(0.6), mob.getZ(), 24, mob.getBbWidth() * 0.5, mob.getBbHeight() * 0.3,
                mob.getBbWidth() * 0.5, 0.0);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, mob.getX(), mob.getY(0.9), mob.getZ(), 8,
                mob.getBbWidth() * 0.4, 0.2, mob.getBbWidth() * 0.4, 0.0);
        player.displayClientMessage(Component.translatable(vaccine
                ? "messages.zenkai.genes_vaccine.done_mob" : "messages.zenkai.genes_antibiotic.done_mob",
                mob.getDisplayName()), true);
        PacketDistributor.sendToPlayer(player, new GenesInjectionPacket(vaccine, hand == InteractionHand.OFF_HAND));
        ZenkaiTriggers.MILESTONE.get().trigger(player, vaccine
                ? ZenkaiTriggers.Kinds.GENES_VACCINATED : ZenkaiTriggers.Kinds.GENES_CURED);
        ZenkaiTriggers.MILESTONE.get().trigger(player, ZenkaiTriggers.Kinds.GENES_ANIMAL);
        if (player.hasInfiniteMaterials()) return;
        stack.shrink(1);
        ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
        if (!player.getInventory().add(bottle)) player.drop(bottle, false);
    }
}
