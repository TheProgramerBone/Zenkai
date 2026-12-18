package com.hmc.zenkai.client.gui.screens.wishes;

import com.hmc.zenkai.client.gui.ZenkaiPalette;
import com.hmc.zenkai.client.gui.screens.ShenronPanelScreen;
import com.hmc.zenkai.client.gui.screens.WishIcons;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.wishes.WishTrainingPointsPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Deseo de puntos de entrenamiento.
 * Era la pantalla más pobre del lote: fondo vanilla, un título arriba y dos botones
 * grises, sin UNA sola línea de texto. El jugador pedía "ser más poderoso" y no sabía qué iba a
 * recibir ni cuánto tenía ya.
 * Ahora muestra el TP actual y lo que va a dar: el TP que cuestan hoy los puntos configurados
 * ({@code training_points.points} de ServerConfig, que llega sincronizado al cliente).
 */
public class TrainingPointsWishScreen extends ShenronPanelScreen {

    public TrainingPointsWishScreen(Screen parent) {
        super(Component.translatable("screen.zenkai.wish.training_points"), parent);
    }


    @Override protected net.minecraft.world.item.ItemStack wishIcon() { return WishIcons.trainingPoints(); }

    @Override
    protected void initContent() { /* solo el pie de página estándar */ }

    @Override
    protected void onConfirm() {
        var conn = Minecraft.getInstance().getConnection();
        if (conn != null) conn.send(new WishTrainingPointsPayload());
        onClose();
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int y = drawWishHeader(g, panelTop + CONTENT_TOP + 2);

        y = drawWrappedOnPanel(g, Component.translatable("screen.zenkai.wish.training_points.desc"),
                y, ZenkaiPalette.SHENRON_TEXT);

        y += 12;
        drawDivider(g, y);
        y += 10;

        if (mc.player != null) {
            PlayerStatsAttachment st = PlayerStatsAttachment.get(mc.player);
            int points = ServerConfig.trainingPointsWishPoints();
            y = drawWrappedOnPanel(g, Component.translatable("screen.zenkai.wish.training_points.estimate",
                            com.hmc.zenkai.util.ZenkaiNumbers.screen((long) st.tpForPoints(points)),
                            com.hmc.zenkai.util.ZenkaiNumbers.screen((long) points)),
                    y, ZenkaiPalette.SHENRON_TEXT);
            y += 4;
            drawCenteredOnPanel(g,
                    Component.translatable("screen.zenkai.wish.training_points.current",
                            com.hmc.zenkai.util.ZenkaiNumbers.screen(st.getTP())),
                    y, ZenkaiPalette.SHENRON_TEXT);
        }
    }
}