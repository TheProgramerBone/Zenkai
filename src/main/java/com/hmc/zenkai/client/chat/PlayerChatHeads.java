package com.hmc.zenkai.client.chat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.FaceThumbnails;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.master.MasterChat;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.hair.HairCatalog;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/**
 * La cabeza del PERSONAJE delante de lo que escribe cada jugador en el chat. Al llegar el mensaje se le antepone un hueco marcado
 * (carácter {@code MARK} de la fuente {@code zenkai:chat_heads}, con el nombre como inserción), y al pintar el renglón
 * ({@code ChatHeadMixin}) se dibuja encima la cara compuesta por {@link FaceThumbnails}. El hueco viaja dentro del texto, así que
 * aguanta el corte de renglones y el historial sin llevar cuentas aparte. Con Chat Heads instalado no hace nada.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class PlayerChatHeads {
    private PlayerChatHeads() {}

    private static final int MARK = 0xE101;

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent.Player event) {
        if (ModList.get().isLoaded("chat_heads")) return;
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(event.getSender());
        if (info == null) return;
        // La inserción es el nombre: el mismo resultado que mayúsculas + clic sobre el nombre de vanilla.
        Component mark = Component.literal(String.valueOf((char) MARK))
                .withStyle(Style.EMPTY.withFont(MasterChat.FONT).withInsertion(info.getProfile().getName()));
        event.setMessage(Component.empty().append(mark).append(event.getMessage()));
    }

    /** Pinta las cabezas de los huecos que haya en el renglón que empieza en ({@code x}, {@code y}). */
    public static void draw(GuiGraphics g, Font font, FormattedCharSequence line, int x, int y, int color) {
        float[] pen = {x};
        line.accept((index, style, cp) -> {
            if (cp == MARK && MasterChat.FONT.equals(style.getFont()) && style.getInsertion() != null) {
                head(g, style.getInsertion(), (int) pen[0], y, (color >>> 24) / 255f);
            }
            pen[0] += font.getSplitter().stringWidth(FormattedCharSequence.codepoint(cp, style));
            return true;
        });
    }

    private static void head(GuiGraphics g, String name, int x, int y, float alpha) {
        Minecraft mc = Minecraft.getInstance();
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(name);
        if (info == null) return;
        Player player = mc.level == null ? null : mc.level.getPlayerByUUID(info.getProfile().getId());

        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        // La miniatura mide 16: a la mitad quedan dos texeles por punto, como las cabezas de los maestros.
        g.pose().scale(0.5f, 0.5f, 1f);
        if (player instanceof AbstractClientPlayer && PlayerStatsAttachment.get(player).isRaceChosen()) {
            character(g, player, alpha);
        } else {
            // Sin raza todavía, o demasiado lejos para conocer su aspecto: la skin.
            g.setColor(1f, 1f, 1f, alpha);
            PlayerFaceRenderer.draw(g, info.getSkin(), 0, 0, 16);
            g.setColor(1f, 1f, 1f, 1f);
        }
        g.pose().popPose();
    }

    /** La misma cabeza (cara y pelo) en otro sitio: {@code size} px de lado, múltiplo de 8. La usa la rueda. */
    public static void drawCharacter(GuiGraphics g, Player player, int x, int y, int size) {
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1f);
        character(g, player, 1f);
        g.pose().popPose();
    }

    private static void character(GuiGraphics g, Player player, float alpha) {
        FaceThumbnails.draw(g, player, 0, 0, alpha);
        hair(g, player, alpha);
    }

    /**
     * Un solo corte para cualquier peinado, el de Steve, en el color de pelo que se lleve (o el de la forma): a 8 puntos un
     * peinado en 3D no se distingue. Calvos y razas sin peinados, sin nada.
     */
    private static void hair(GuiGraphics g, Player player, float alpha) {
        PlayerVisualAttachment vis = PlayerVisualAttachment.get(player);
        Race race = PlayerStatsAttachment.get(player).getRace();
        if (PlayerVisualAttachment.HAIR_NONE.equals(vis.getHairStyleId()) || HairCatalog.options(race).isEmpty()) return;
        FormDef form = FormDef.get(player.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
        int rgb = form != null ? form.hairRgb(vis.getHairColorRgb()) : vis.getHairColorRgb();
        int color = (Math.round(alpha * 255) << 24) | (rgb & 0xFFFFFF);
        g.fill(0, 0, 16, 4, color);
        g.fill(0, 4, 2, 6, color);
        g.fill(14, 4, 16, 6, color);
    }
}
