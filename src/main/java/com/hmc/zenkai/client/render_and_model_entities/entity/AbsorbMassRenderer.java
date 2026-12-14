package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.content.entity.technique.AbsorbMassEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import software.bernie.geckolib.util.Color;

/**
 * Masa de la absorción del Majin ({@link AbsorbMassEntity}): una gota de carne con la punta de su antena, teñida con el
 * color de piel del dueño (modelo, textura y animaciones de {@code tools/gen_absorb_mass.py}). Con una presa se estira
 * hacia arriba hasta cerrarse por completo a su alrededor, a su tamaño; desde que cierra, la presa no se dibuja
 * ({@code AbsorbHiddenMixin}). Para volver, el capullo se recoge en una bola chica.
 */
public class AbsorbMassRenderer extends GenericGeoRenderer<AbsorbMassEntity> {

    /** Hueco interior y alto total del capullo cerrado del modelo, en bloques. */
    private static final float INNER_WIDTH = 18f / 16f;
    private static final float INNER_HEIGHT = 26f / 16f;

    /** Altura del centro de la bola de vuelta en el modelo, en bloques. */
    private static final float BALL_HEIGHT = 1f;

    public AbsorbMassRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new GenericGeoModel<>("absorb_mass", false, false), 0.6f);
    }

    @Override
    public void render(@NotNull AbsorbMassEntity e, float yaw, float pt, @NotNull PoseStack pose,
                       @NotNull MultiBufferSource buffers, int light) {
        pose.pushPose();
        boolean returning = e.phase() == AbsorbMassEntity.RETURNING;
        if (e.isCarrying() || returning) {
            // 0 = capullo a la medida de la presa; 1 = bola chica centrada en la entidad.
            float k = returning ? Mth.clamp(e.phaseAge(pt) / AbsorbMassEntity.COLLAPSE_TICKS, 0, 1) : 0;
            float sx = e.isCarrying() ? Math.max(0.55f, e.preyWidth() * 1.3f / INNER_WIDTH) : 1;
            float sy = e.isCarrying() ? Math.max(0.5f, e.preyHeight() * 1.12f / INNER_HEIGHT) : 1;
            float center = e.getBbHeight() * 0.5f;
            // La base del capullo llega a los pies de la presa; la bola del modelo está a 1 bloque de la base.
            float cocoonY = e.isCarrying() ? center - e.preyHeight() * 0.56f : center - BALL_HEIGHT;
            pose.translate(0, Mth.lerp(k, cocoonY, center - BALL_HEIGHT), 0);
            float flat = Mth.lerp(k, sx, 1);
            pose.scale(flat, Mth.lerp(k, sy, 1), flat);
        }
        // GeckoLib solo gira solo a las criaturas vivas: el rumbo de la masa se aplica aquí.
        pose.mulPose(Axis.YP.rotationDegrees(-Mth.rotLerp(pt, e.yRotO, e.getYRot())));
        super.render(e, yaw, pt, pose, buffers, light);
        pose.popPose();
    }

    @Override
    public Color getRenderColor(AbsorbMassEntity e, float pt, int light) {
        int rgb = e.rgb();
        return Color.ofRGB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }
}
