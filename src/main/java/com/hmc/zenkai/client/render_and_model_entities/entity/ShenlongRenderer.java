package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.fx.ShenlongFx;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity;
import com.hmc.zenkai.content.entity.overworld.ShenLongEntity.Phase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.animation.AnimationState;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.texture.AnimatableTexture;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import software.bernie.geckolib.util.Color;
import software.bernie.geckolib.util.RenderUtil;

/**
 * Shenlong: su modelo de siempre más dos capas de luz por fase (el cuerpo dorado al nacer y al marcharse, los ojos al conceder).
 * Las texturas de las capas las deriva tools/gen_shenlong_glow.py; el pilar, los rayos y las estelas están en {@code ShenlongFx}.
 */
public class ShenlongRenderer extends GenericGeoRenderer<ShenLongEntity> {

    public ShenlongRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new Model(), 0.5f);
        addRenderLayer(new LightLayer(this));
    }

    /** Su verde se apaga conforme se hace luz: la capa SUMA, y dorado más verde daba amarillo limón. */
    @Override
    public Color getRenderColor(ShenLongEntity dragon, float partialTick, int packedLight) {
        int k = Math.round(255 * (1f - 0.9f * bodyLight(dragon.getPhase(), dragon.clipSeconds(partialTick))));
        return Color.ofOpaque(k << 16 | k << 8 | k);
    }

    /** Las esferas (centro de su bloque) y cuánto baja una vértebra mientras se la tragan, en bloques. */
    private static final float BALLS_Y = -0.75f, SWALLOW = 1.5f;

    /**
     * Regresa de cabeza, y el cuello es el PADRE de la cadena: un clip que lo llevase a escala 0 borraría el resto del cuerpo. El clip
     * lo hunde recto bajo las esferas y aquí cada vértebra que las pasa se encoge hacia ellas, solo sus cubos.
     */
    @Override
    public void renderCubesOfBone(PoseStack poseStack, GeoBone bone, VertexConsumer buffer, int packedLight, int packedOverlay, int colour) {
        if (this.animatable != null && bone.getName().equals("cara") && (this.animatable.getPhase() == Phase.GRANT || this.animatable.getPhase() == Phase.EMERGE)) {
            ShenlongFx.eyes(this.animatable, eye(poseStack, -EYE_X), eye(poseStack, EYE_X));
        }
        if (this.animatable != null && this.animatable.getPhase() == Phase.DEPART) {
            Matrix4f local = RenderUtil.invertAndMultiplyMatrices(new Matrix4f(poseStack.last().pose()), this.entityRenderTranslations);
            float y = local.transformPosition(new Vector3f(bone.getPivotX() / 16f, bone.getPivotY() / 16f, bone.getPivotZ() / 16f)).y;
            float k = 1f + (y - BALLS_Y) / SWALLOW;
            if (k <= 0.01f) return;
            if (k < 1f && Math.abs(local.determinant3x3()) > 1e-6f) {   // cabeza y patas ya van a escala 0: no hay inversa
                Vector3f balls = local.invert().transformPosition(new Vector3f(0f, BALLS_Y, 0f));
                poseStack.pushPose();
                poseStack.translate(balls.x, balls.y, balls.z);
                poseStack.scale(k, k, k);
                poseStack.translate(-balls.x, -balls.y, -balls.z);
                super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, colour);
                poseStack.popPose();
                return;
            }
        }
        super.renderCubesOfBone(poseStack, bone, buffer, packedLight, packedOverlay, colour);
    }

    /** 0..1 suave entre a y b. */
    public static float ramp(float t, float a, float b) {
        float k = Mth.clamp((t - a) / (b - a), 0f, 1f);
        return k * k * (3f - 2f * k);
    }

    /** Cuánto del cuerpo es luz. {@code t} = segundos del clip. */
    public static float bodyLight(Phase phase, float t) {
        return switch (phase) {
            case IDLE -> 0f;
            case EMERGE -> 1f - ramp(t, 3.0f, 5.6f);
            case GRANT -> 0f;
            case DEPART -> ramp(t, 1.2f, 3.6f);
        };
    }

    /** Cuánto le brillan los ojos. Al conceder dura lo que su sonido: empieza a oírse a los 0,3 s de la fase y acaba a los 2. */
    public static float eyeLight(Phase phase, float t) {
        return switch (phase) {
            case GRANT -> ramp(t, -0.05f, 0.2f) * (1f - ramp(t, 1.3f, 1.95f));
            case EMERGE -> ramp(t, 4.8f, 5.2f) * (1f - ramp(t, 5.8f, 6.5f));
            default -> 0f;
        };
    }

    /** Los ojos en el modelo (píxeles): están pintados en la cara trasera del cubo «cara», que va girado media vuelta. */
    private static final float EYE_X = 2.8f, EYE_Y = 11.6f, EYE_Z = 3.2f;

    private Vec3 eye(PoseStack poseStack, float x) {
        Matrix4f local = RenderUtil.invertAndMultiplyMatrices(new Matrix4f(poseStack.last().pose()), this.entityRenderTranslations);
        return new Vec3(local.transformPosition(new Vector3f(x / 16f, EYE_Y / 16f, EYE_Z / 16f)));
    }

    private static final class Model extends GenericGeoModel<ShenLongEntity> {
        Model() { super("shenlong", true); }

        /** Mirar al jugador PISA la cabeza del clip: durante una escena manda el clip y al final se funde con la mirada. */
        @Override
        public void setCustomAnimations(ShenLongEntity dragon, long instanceId, AnimationState<ShenLongEntity> state) {
            Phase phase = dragon.getPhase();
            float t = dragon.clipSeconds(state.getPartialTick());
            GeoBone root = getAnimationProcessor().getBone("shen_long"), head = getAnimationProcessor().getBone("head");
            // Antes de asomar no se dibuja: el fundido de entrada parte de la pose de reposo (35 bloques en línea recta). El modelo
            // es compartido entre dragones, así que también hay que volver a mostrarlo.
            if (root != null) root.setHidden(phase == Phase.EMERGE && t < 1.45f || phase == Phase.DEPART && t > 5.65f);
            if (head == null) return;
            float x = head.getRotX(), y = head.getRotY();
            super.setCustomAnimations(dragon, instanceId, state);
            float look = switch (phase) {
                case IDLE, GRANT -> 1f;
                case EMERGE -> ramp(t, 5.6f, 6.5f);
                case DEPART -> 1f - ramp(t, -0.3f, 0.3f);
            };
            head.setRotX(Mth.lerp(look, x, head.getRotX()));
            head.setRotY(Mth.lerp(look, y, head.getRotY()));
        }
    }

    private static final class LightLayer extends GeoRenderLayer<ShenLongEntity> {
        private static final ResourceLocation BODY = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/shenlong_glow.png");
        private static final ResourceLocation EYES = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/shenlong_eyes.png");

        LightLayer(GeoRenderer<ShenLongEntity> renderer) { super(renderer); }

        @Override
        public void render(PoseStack poseStack, ShenLongEntity dragon, BakedGeoModel model, RenderType renderType,
                           MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int packedLight, int packedOverlay) {
            Phase phase = dragon.getPhase();
            if (phase == Phase.IDLE) return;
            float t = dragon.clipSeconds(partialTick);
            AnimatableTexture.setAndUpdate(BODY);   // mismo fotograma que la textura base: GeckoLib solo mueve la suya
            draw(BODY, bodyLight(phase, t), 1f, 0.76f, 0.26f, poseStack, dragon, model, buffers, partialTick, packedOverlay);
            draw(EYES, eyeLight(phase, t), 1f, 1f, 1f, poseStack, dragon, model, buffers, partialTick, packedOverlay);
        }

        /** Aditivo y a plena luz: la intensidad va en el color, no en el alfa. */
        private void draw(ResourceLocation texture, float k, float r, float g, float b, PoseStack poseStack, ShenLongEntity dragon,
                          BakedGeoModel model, MultiBufferSource buffers, float partialTick, int overlay) {
            if (k <= 0.01f) return;
            // No RenderType.eyes: descarta las caras vistas por detrás, y la aleta de la cola está pintada por una sola (salía negra).
            RenderType type = RenderType.energySwirl(texture, 0f, 0f);
            getRenderer().reRender(model, poseStack, buffers, dragon, type, buffers.getBuffer(type), partialTick,
                    LightTexture.FULL_BRIGHT, overlay, FastColor.ARGB32.colorFromFloat(1f, r * k, g * k, b * k));
        }
    }
}
