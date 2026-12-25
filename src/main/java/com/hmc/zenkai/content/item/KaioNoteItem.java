package com.hmc.zenkai.content.item;

import com.hmc.zenkai.feature.master.KaioNote;
import com.hmc.zenkai.registry.ModDataComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;

import java.util.List;

/** La nota de Kaio-sama: qué estructura es, en qué dimensión y dónde. Clic derecho la pasa al chat para copiarla. */
public class KaioNoteItem extends Item {

    public KaioNoteItem(Properties properties) { super(properties); }

    @Override
    public void appendHoverText(@NotNull ItemStack stack, @NotNull TooltipContext ctx, @NotNull List<Component> lines,
                                @NotNull TooltipFlag flag) {
        KaioNote note = stack.get(ModDataComponents.KAIO_NOTE.get());
        if (note == null) return;
        lines.add(KaioNote.structureName(note.structure()).copy().withStyle(ChatFormatting.GOLD));
        Component by = note.requestedBy();
        if (by != null) lines.add(by.copy().withStyle(ChatFormatting.GRAY));
        lines.add(KaioNote.dimensionName(note.dimension()).copy().withStyle(ChatFormatting.GRAY));
        lines.add(note.coords().copy().withStyle(ChatFormatting.WHITE));
        lines.add(Component.translatable("item.zenkai.kaio_note.use").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public @NotNull InteractionResultHolder<ItemStack> use(@NotNull Level level, @NotNull Player player, @NotNull InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        KaioNote note = stack.get(ModDataComponents.KAIO_NOTE.get());
        if (note == null) return InteractionResultHolder.pass(stack);
        if (!level.isClientSide) {
            Component coords = note.coords().copy().withStyle(st -> st.withColor(ChatFormatting.GREEN).withUnderlined(true)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, note.x() + " " + note.z()))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.copy.click"))));
            player.sendSystemMessage(Component.translatable("messages.zenkai.kaio_note", KaioNote.structureName(note.structure()),
                    KaioNote.dimensionName(note.dimension()), coords));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }
}
