package com.hmc.zenkai.client.chat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.FaceThumbnails;
import com.hmc.zenkai.client.gui.HeadModelRenderer;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.master.MasterChat;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.RaceSkinSlots;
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
 *
 * <p>La cabeza es la de su modelo ({@link HeadModelRenderer}); el hueco de Namekiano y Arcosiano son dos marcas seguidas,
 * para que asomen orejas y cuernos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class PlayerChatHeads {
    private PlayerChatHeads() {}

    private static final int MARK = 0xE101;

    @SubscribeEvent
    public static void onChat(ClientChatReceivedEvent.Player event) {
        if (!ClientConfig.chatPlayerHeads() || ModList.get().isLoaded("chat_heads")) return;
        var connection = Minecraft.getInstance().getConnection();
        PlayerInfo info = connection == null ? null : connection.getPlayerInfo(event.getSender());
        if (info == null) return;
        // La inserción es el nombre: el mismo resultado que mayúsculas + clic sobre el nombre de vanilla.
        var level = Minecraft.getInstance().level;
        Player sender = level == null ? null : level.getPlayerByUUID(event.getSender());
        boolean wide = sender != null && showsCharacter(sender)
                && (PlayerStatsAttachment.get(sender).getRace() == Race.NAMEKIAN
                || PlayerStatsAttachment.get(sender).getRace() == Race.ARCOSIAN);
        Component mark = Component.literal(String.valueOf((char) MARK).repeat(wide ? 2 : 1))
                .withStyle(Style.EMPTY.withFont(MasterChat.FONT).withInsertion(info.getProfile().getName()));
        event.setMessage(Component.empty().append(mark).append(event.getMessage()));
    }

    /** Las frases de maestros llegan ya con su cabeza puesta por el servidor: sin ella se quita el primer trozo. */
    @SubscribeEvent
    public static void onMasterLine(ClientChatReceivedEvent.System event) {
        if (ClientConfig.chatMasterHeads() || event.isOverlay()) return;
        var parts = event.getMessage().getSiblings();
        if (parts.isEmpty() || !MasterChat.FONT.equals(parts.getFirst().getStyle().getFont())) return;
        var line = Component.empty().withStyle(event.getMessage().getStyle());
        parts.subList(1, parts.size()).forEach(line::append);
        event.setMessage(line);
    }

    /** Pinta las cabezas de los huecos que haya en el renglón que empieza en ({@code x}, {@code y}). */
    public static void draw(GuiGraphics g, Font font, FormattedCharSequence line, int x, int y, int color) {
        float[] pen = {x};
        // Las marcas seguidas son un solo hueco: {inicio, ancho} del que se está leyendo.
        float[] hole = {0, 0};
        String[] owner = {null};
        line.accept((index, style, cp) -> {
            float advance = font.getSplitter().stringWidth(FormattedCharSequence.codepoint(cp, style));
            if (cp == MARK && MasterChat.FONT.equals(style.getFont()) && style.getInsertion() != null) {
                if (owner[0] == null) {
                    owner[0] = style.getInsertion();
                    hole[0] = pen[0];
                    hole[1] = 0;
                }
                hole[1] += advance;
            } else if (owner[0] != null) {
                head(g, owner[0], (int) hole[0], y, (int) hole[1], (color >>> 24) / 255f);
                owner[0] = null;
            }
            pen[0] += advance;
            return true;
        });
        if (owner[0] != null) head(g, owner[0], (int) hole[0], y, (int) hole[1], (color >>> 24) / 255f);
    }

    private static void head(GuiGraphics g, String name, int x, int y, int width, float alpha) {
        Minecraft mc = Minecraft.getInstance();
        PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(name);
        if (info == null) return;
        Player player = mc.level == null ? null : mc.level.getPlayerByUUID(info.getProfile().getId());
        boolean raced = player instanceof AbstractClientPlayer && showsCharacter(player);
        // Cara de 8 puntos centrada en el hueco (menos sus 2 de aire); arriba y abajo, un punto de margen para lo que asome.
        if (raced) {
            int left = x + (width - 10) / 2;
            if (HeadModelRenderer.draw(g, player, left, y, 8, x, y - 1, x + width - 2, y + 9, 1f, alpha)) {
                hairCut(g, player, left, y, 8, 1f, alpha);
                return;
            }
        }

        RenderSystem.enableBlend();
        g.pose().pushPose();
        // En un hueco ancho sin modelo que pintar, la cara plana va centrada.
        g.pose().translate(x + Math.max(0, width - 10) / 2, y, 0);
        // La miniatura mide 16: a la mitad quedan dos texeles por punto, como las cabezas de los maestros.
        g.pose().scale(0.5f, 0.5f, 1f);
        if (raced) {
            character(g, player, alpha);
        } else {
            // Sin raza todavía, con la skin vanilla, o demasiado lejos para conocer su aspecto: la skin.
            g.setColor(1f, 1f, 1f, alpha);
            PlayerFaceRenderer.draw(g, info.getSkin(), 0, 0, 16);
            g.setColor(1f, 1f, 1f, 1f);
        }
        g.pose().popPose();
    }

    /**
     * La misma cabeza en otro sitio: {@code size} px de lado, múltiplo de 8. La usa la rueda, con {@code brightness} para
     * apagarla. La de modelo asoma hasta un cuarto por los lados y por arriba (cuernos, antenas).
     */
    public static void drawCharacter(GuiGraphics g, Player player, int x, int y, int size, float brightness) {
        if (player instanceof AbstractClientPlayer client && !showsCharacter(player)) {
            g.setColor(brightness, brightness, brightness, 1f);
            PlayerFaceRenderer.draw(g, client.getSkin(), x, y, size);
            g.setColor(1f, 1f, 1f, 1f);
            return;
        }
        float extra = size / 4f;
        if (HeadModelRenderer.draw(g, player, x, y, size, x - extra, y - extra, x + size + extra, y + size,
                brightness, 1f)) {
            hairCut(g, player, x, y, size, brightness, 1f);
            return;
        }
        RenderSystem.enableBlend();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(size / 16f, size / 16f, 1f);
        character(g, player, 1f);
        g.pose().popPose();
        // La miniatura plana fija su propio color: para apagarla se le pone un velo encima (es un cuadrado exacto).
        if (brightness < 1f) g.fill(x, y, x + size, y + size, ((int) ((1f - brightness) * 255) << 24) | 0x101014);
    }

    /**
     * ¿Se le ve como personaje? Con la skin vanilla puesta no: su cara es la de la skin, sin rasgos ni corte de pelo encima
     * (se pintaban sobre ella y salían dos cabezas mezcladas).
     */
    private static boolean showsCharacter(Player player) {
        return PlayerStatsAttachment.get(player).isRaceChosen()
                && RaceSkinSlots.renderRaceSkin(player, PlayerVisualAttachment.get(player));
    }

    private static void character(GuiGraphics g, Player player, float alpha) {
        FaceThumbnails.draw(g, player, 0, 0, alpha);
        hair(g, player, 1f, alpha);
    }

    /** El corte de pelo por delante de la cabeza de modelo, sobre su cara de {@code size} de lado. */
    private static void hairCut(GuiGraphics g, Player player, int x, int y, int size, float brightness, float alpha) {
        g.pose().pushPose();
        g.pose().translate(x, y, 5f);
        g.pose().scale(size / 16f, size / 16f, 1f);
        hair(g, player, brightness, alpha);
        g.pose().popPose();
    }

    /**
     * Un solo corte para cualquier peinado, el de Steve, en el color de pelo que se lleve (o el de la forma): a 8 puntos un
     * peinado en 3D no se distingue. Calvos y razas sin peinados, sin nada.
     */
    private static void hair(GuiGraphics g, Player player, float brightness, float alpha) {
        PlayerVisualAttachment vis = PlayerVisualAttachment.get(player);
        Race race = PlayerStatsAttachment.get(player).getRace();
        if (PlayerVisualAttachment.HAIR_NONE.equals(vis.getHairStyleId()) || HairCatalog.options(race).isEmpty()) return;
        var formId = player.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        // El Oozaru es otra cabeza: el corte le taparía la cara.
        if (FormIds.OOZARU.equals(formId) || FormIds.SUPER_OOZARU.equals(formId)) return;
        FormDef form = FormDef.get(formId);
        int rgb = form != null ? form.hairRgb(vis.getHairColorRgb()) : vis.getHairColorRgb();
        int color = (Math.round(alpha * 255) << 24) | (Math.round(((rgb >> 16) & 0xFF) * brightness) << 16)
                | (Math.round(((rgb >> 8) & 0xFF) * brightness) << 8) | Math.round((rgb & 0xFF) * brightness);
        g.fill(0, 0, 16, 4, color);
        g.fill(0, 4, 2, 6, color);
        g.fill(14, 4, 16, 6, color);
    }
}
