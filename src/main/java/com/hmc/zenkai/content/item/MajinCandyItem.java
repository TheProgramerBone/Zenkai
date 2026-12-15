package com.hmc.zenkai.content.item;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import com.hmc.zenkai.feature.race.MajinCatalog;
import com.hmc.zenkai.feature.race.PreySweet;
import com.hmc.zenkai.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * El caramelo y el chocolate del Rayo de caramelo: comida para cualquiera; a un Majin le da además una pila de masa, y a
 * quien lo hizo, el premio entero de la presa (PreySweet), como si la absorbiera en ese momento.
 *
 * APILADO: los datos de la presa se quitan en cuanto no sirven (otro jugador, o la especie ya cobrada y sin ser
 * Legendario), así el dulce vuelve a ser uno cualquiera y se junta de 16 en 16.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public class MajinCandyItem extends Item {

    public MajinCandyItem(Properties properties) {
        super(properties);
    }

    /** ¿En manos de {@code p} este dulce todavía paga más que una pila de masa? */
    public static boolean worthKeeping(Player p, PreySweet sweet) {
        if (!p.getUUID().equals(sweet.maker())) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        if (att.getRace() != Race.MAJIN) return false;
        // El Legendario (Devorador) roba poder con cualquier presa, también de especie ya cobrada.
        return att.isLegendary()
                || !att.flags().getAbsorbedTypes().contains(MajinCatalog.key(sweet.type(), sweet.race()));
    }

    private static void strip(Player p, ItemStack stack) {
        PreySweet sweet = stack.get(ModDataComponents.PREY_SWEET.get());
        if (sweet != null && !worthKeeping(p, sweet)) stack.remove(ModDataComponents.PREY_SWEET.get());
    }

    /** ANTES de entrar al inventario, para que se junte con los que ya lleva. */
    @SubscribeEvent
    public static void onPickup(ItemEntityPickupEvent.Pre e) {
        if (!(e.getPlayer() instanceof ServerPlayer sp) || e.getItemEntity().hasPickUpDelay()) return;
        ItemStack stack = e.getItemEntity().getItem();
        if (stack.getItem() instanceof MajinCandyItem) strip(sp, stack);
    }

    /** Lo sacado de un cofre, o lo que dejó de servir estando ya en el inventario. */
    @Override
    public void inventoryTick(@NotNull ItemStack stack, @NotNull Level level, @NotNull Entity holder, int slot, boolean selected) {
        if (holder instanceof ServerPlayer sp) strip(sp, stack);
    }

    @Override
    public @NotNull ItemStack finishUsingItem(@NotNull ItemStack stack, @NotNull Level level, @NotNull LivingEntity user) {
        if (user instanceof ServerPlayer sp && PlayerStatsAttachment.get(sp).getRace() == Race.MAJIN) {
            PreySweet sweet = stack.get(ModDataComponents.PREY_SWEET.get());
            if (sweet != null && sweet.maker().equals(sp.getUUID())) {
                MajinAbsorption.reward(sp, new MajinAbsorption.Prey(sweet.type(),
                        MajinCatalog.preyName(sweet.type(), sweet.race()), sweet.powerLevel(), sweet.race()));
            } else {
                MajinAbsorption.addMass(sp);
                sp.displayClientMessage(Component.translatable("messages.zenkai.candy.mass",
                        MajinAbsorption.liveStacks(sp)), true);
                PlayerLifeCycle.sync(sp);
            }
        }
        return super.finishUsingItem(stack, level, user);
    }

    @Override
    public @NotNull Component getName(@NotNull ItemStack stack) {
        PreySweet sweet = stack.get(ModDataComponents.PREY_SWEET.get());
        return sweet == null ? super.getName(stack)
                : Component.translatable(getDescriptionId(stack) + ".of", MajinCatalog.preyName(sweet.type(), sweet.race()));
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext context, @NotNull List<Component> lines,
                                @NotNull TooltipFlag flag) {
        lines.add(Component.translatable("item.zenkai.majin_candy.mass").withStyle(ChatFormatting.LIGHT_PURPLE));
        if (stack.has(ModDataComponents.PREY_SWEET.get())) {
            lines.add(Component.translatable("item.zenkai.majin_candy.prey").withStyle(ChatFormatting.GOLD));
        }
    }
}
