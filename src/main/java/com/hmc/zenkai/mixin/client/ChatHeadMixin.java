package com.hmc.zenkai.mixin.client;

import com.hmc.zenkai.client.chat.PlayerChatHeads;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Dibuja la cabeza del jugador en cada renglón del chat que lleve su hueco (ver {@link PlayerChatHeads}). */
@Mixin(ChatComponent.class)
public class ChatHeadMixin {

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphics;drawString(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;III)I"))
    private int zenkai$drawHeads(GuiGraphics g, Font font, FormattedCharSequence line, int x, int y, int color,
                                 Operation<Integer> original) {
        int end = original.call(g, font, line, x, y, color);
        PlayerChatHeads.draw(g, font, line, x, y, color);
        return end;
    }
}
