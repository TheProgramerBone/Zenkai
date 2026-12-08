package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.capsule.CapsuleChest;
import com.hmc.zenkai.feature.capsule.CapsuleChestContent;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Cápsula-baúl (0.7.2): clic derecho sobre un contenedor lo guarda entero con su contenido; con ella llena, clic derecho
 * sobre un bloque lo pone al lado (en el hueco pulsado si se puede reemplazar). NO hereda CapsuleItem: no tiene zona, ni
 * bloque de cápsula, ni se lanza. La lógica (y sus rechazos) vive en {@link CapsuleChest}; aquí solo el gesto.
 * Llena no se apila con nada: cada una lleva su id de archivo. Vacía se apila hasta 16, como las Hoi-Poi.
 */
public class CapsuleChestItem extends Item {

    public CapsuleChestItem(Properties props) {
        super(props.stacksTo(16));
    }

    @Override
    public @NotNull InteractionResult useOn(@NotNull UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        if (level.isClientSide) return InteractionResult.SUCCESS;
        ServerLevel sl = (ServerLevel) level;
        ItemStack stack = ctx.getItemInHand();

        CapsuleChest.Outcome out;
        if (CapsuleChest.isFull(stack)) {
            BlockPos clicked = ctx.getClickedPos();
            BlockPos at = level.getBlockState(clicked).canBeReplaced() ? clicked : clicked.relative(ctx.getClickedFace());
            out = CapsuleChest.release(sl, at, player.getDirection().getOpposite(), player, stack);
        } else {
            // De una pila se separa UNA cápsula para llenarla; las vacías se quedan en la mano.
            ItemStack one = stack.getCount() > 1 ? stack.copyWithCount(1) : stack;
            out = CapsuleChest.capture(sl, ctx.getClickedPos(), player, one);
            if (out == CapsuleChest.Outcome.OK && one != stack) {
                stack.shrink(1);
                if (!player.getInventory().add(one)) player.drop(one, false);
            }
        }
        if (out != CapsuleChest.Outcome.OK && player instanceof ServerPlayer sp) {
            NoticePacket.send(sp, Component.translatable(out.langKey()));
        }
        return out == CapsuleChest.Outcome.OK ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx,
                                @NotNull List<Component> tip, @NotNull TooltipFlag flag) {
        CapsuleChestContent c = stack.get(ModDataComponents.CAPSULE_CHEST_CONTENT.get());
        if (c == null) {
            tip.add(Component.translatable("item.zenkai.capsule_chest.desc.empty").withStyle(ChatFormatting.GRAY));
            return;
        }
        Component block = BuiltInRegistries.BLOCK.get(c.block()).getName();
        tip.add(Component.translatable("item.zenkai.capsule_chest.summary", block, ZenkaiNumbers.screen((long) c.items()))
                .withStyle(ChatFormatting.GOLD));
        tip.add(Component.translatable("item.zenkai.capsule_chest.desc.full").withStyle(ChatFormatting.GRAY));
    }
}
