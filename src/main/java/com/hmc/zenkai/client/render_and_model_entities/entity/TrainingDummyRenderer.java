package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.content.entity.misc.TrainingDummyEntity;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * Muñeco de entrenamiento. Modelo y textura de {@code tools/gen_training_dummy.py}. Sobre la cabeza dibuja el panel de
 * daño (variante A de {@code tools/mock_dummy_panel.py}): DPS grande en dorado, «Último · Total» y «golpes · DEF».
 * Es texto del mundo (como un nametag), no HUD: no depende del GUI Scale. Sin datos, solo la DEF. Todas las cifras
 * pasan por {@link ZenkaiNumbers}. Se sacude al recibir un golpe (el cliente ya recibe el evento de daño de vanilla).
 */
public class TrainingDummyRenderer extends GenericGeoRenderer<TrainingDummyEntity> {

    private static final int GOLD = 0xFFD24A, WHITE = 0xFFFFFF, GREY = 0xAAB0BA;
    /** Distancia² a la que deja de dibujarse el panel (24 bloques). */
    private static final double TEXT_RANGE_SQ = 24.0 * 24.0;

    public TrainingDummyRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new GenericGeoModel<>("training_dummy"), 0.5f);
    }

    @Override
    public void render(TrainingDummyEntity e, float yaw, float partialTick, PoseStack pose,
                       MultiBufferSource buffer, int light) {
        pose.pushPose();
        if (e.hurtTime > 0) {
            float t = Mth.clamp((e.hurtTime - partialTick) / Math.max(1, e.hurtDuration), 0f, 1f);
            pose.mulPose(Axis.ZP.rotationDegrees(Mth.sin(t * Mth.PI * 3f) * 9f * t));
        }
        super.render(e, yaw, partialTick, pose, buffer, light);
        pose.popPose();
        if (entityRenderDispatcher.distanceToSqr(e) <= TEXT_RANGE_SQ) drawPanel(e, pose, buffer);
    }

    private void drawPanel(TrainingDummyEntity e, PoseStack pose, MultiBufferSource buffer) {
        Font font = getFont();
        pose.pushPose();
        pose.translate(0.0, e.getBbHeight() + 1.0, 0.0);
        pose.mulPose(entityRenderDispatcher.cameraOrientation());
        pose.scale(0.025f, -0.025f, 0.025f);
        String def = ZenkaiNumbers.screen((long) e.defense());
        if (e.hits() <= 0) {
            line(font, pose, buffer, Component.translatable("entity.zenkai.training_dummy.def_only", def), GREY, 1.0f, 26f);
        } else {
            line(font, pose, buffer, Component.translatable("entity.zenkai.training_dummy.dps", ZenkaiNumbers.screen((double) e.dps())), GOLD, 1.4f, 0f);
            line(font, pose, buffer, Component.translatable("entity.zenkai.training_dummy.last_total",
                    ZenkaiNumbers.screen((long) e.lastHit()), ZenkaiNumbers.screen(e.total())), WHITE, 1.0f, 15f);
            line(font, pose, buffer, Component.translatable("entity.zenkai.training_dummy.hits_def",
                    ZenkaiNumbers.screen((long) e.hits()), def), GREY, 1.0f, 26f);
        }
        pose.popPose();
    }

    /** Una línea centrada; {@code y} en unidades de texto, hacia abajo. */
    private static void line(Font font, PoseStack pose, MultiBufferSource buffer, Component text, int rgb, float scale, float y) {
        pose.pushPose();
        pose.scale(scale, scale, 1f);
        Matrix4f m = pose.last().pose();
        float x = -font.width(text) / 2f;
        font.drawInBatch(text, x, y / scale, 0xFF000000 | rgb, true, m, buffer, Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
    }
}
