package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.face.FaceExpression;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.race.RaceRenderTypes;
import com.hmc.zenkai.feature.race.face.FaceCatalog;
import com.hmc.zenkai.feature.race.face.FaceCategory;
import com.hmc.zenkai.feature.race.face.FaceLayer;
import com.hmc.zenkai.feature.race.face.FacePartDef;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoAnimatable;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

import java.util.List;

/**
 * Cara de un NPC con los rasgos del MISMO catálogo que usan los jugadores, con parpadeo. El modelo trae huesos
 * planos {@code face_eyes} y {@code face_mouth} (sin grosor, delante de la cara) cuya UV apunta a la cara canónica
 * (16,16)-(31,31) de una textura de 256; en la textura del NPC esa zona es transparente y aquí se pinta encima cada
 * capa del rasgo. Un modelo puede traer solo uno de los dos: Bills lleva la boca pintada en el hocico, porque ese plano
 * parpadeaba contra él y su boca no cambia nunca. Los genera {@code tools/gen_dioses.py}.
 */
public class NpcFaceLayer<T extends Entity & GeoAnimatable> extends GeoRenderLayer<T> {

    /**
     * Rasgos (ids del catálogo sin namespace; null = ninguno) y tintes del personaje. {@code ownEyes}: nombre de la entidad si sus
     * ojos en escena son texturas propias ya coloreadas ({@code <entidad>_eyes_<rasgo>.png}); los del catálogo llevan la
     * esclerótica blanca. {@code closed} no la tiene y sale siempre del catálogo.
     */
    public record Face(String eyes, String mouth, int irisRgb, int hairRgb, int skinRgb, @Nullable String ownEyes) {
        public Face(String eyes, String mouth, int irisRgb, int hairRgb, int skinRgb) {
            this(eyes, mouth, irisRgb, hairRgb, skinRgb, null);
        }
    }

    private final Face face;

    public NpcFaceLayer(GeoRenderer<T> renderer, Face face) {
        super(renderer);
        this.face = face;
    }

    /** Renderer genérico de maestro con su cara puesta. */
    public static <T extends Entity & GeoAnimatable> GenericGeoRenderer<T> renderer(
            EntityRendererProvider.Context ctx, String name, Face face) {
        return renderer(ctx, name, name, face);
    }

    /** Con la animación de otro archivo ({@code anim}): varios personajes pueden compartir la misma. */
    public static <T extends Entity & GeoAnimatable> GenericGeoRenderer<T> renderer(
            EntityRendererProvider.Context ctx, String name, String anim, Face face) {
        GenericGeoRenderer<T> r = new GenericGeoRenderer<>(ctx, new GenericGeoModel<>(name, name, anim, true, false), 0.5f);
        r.addRenderLayer(new NpcFaceLayer<>(r, face));
        return r;
    }

    /** El personaje peleando: su textura sobre un cuerpo con los huesos y los clips de los luchadores. */
    public static <T extends Entity & GeoAnimatable> GenericGeoRenderer<T> fighter(
            EntityRendererProvider.Context ctx, String model, String texture, Face face) {
        GenericGeoRenderer<T> r = new GenericGeoRenderer<>(ctx, new GenericGeoModel<>(model, texture, "zenkai_animations", true, false), 0.5f);
        r.addRenderLayer(new NpcFaceLayer<>(r, face));
        return r;
    }

    @Override
    public void renderForBone(PoseStack poseStack, T animatable, GeoBone bone, RenderType renderType,
                              MultiBufferSource bufferSource, VertexConsumer buffer, float partialTick,
                              int packedLight, int packedOverlay) {
        FaceCategory category = switch (bone.getName()) {
            case "face_eyes" -> FaceCategory.EYES;
            case "face_mouth" -> FaceCategory.MOUTH;
            default -> null;
        };
        if (category == null || animatable.isInvisible()) return;
        String name = category == FaceCategory.EYES ? face.eyes() : face.mouth();
        if (name == null) return;
        // En una escena de servicio, el gesto que toca (MasterFaces) en vez del rasgo de siempre.
        var gesture = com.hmc.zenkai.client.face.MasterFaces.now(animatable);
        String acted = gesture == null ? null : category == FaceCategory.EYES ? gesture.eyes() : gesture.mouth();
        if (acted != null && category == FaceCategory.EYES && face.ownEyes() != null && !acted.equals("closed")) {
            RenderType rt = RaceRenderTypes.viewOffset(ResourceLocation.fromNamespaceAndPath(
                    Zenkai.MOD_ID, "textures/entity/" + face.ownEyes() + "_eyes_" + acted + ".png"));
            getRenderer().renderCubesOfBone(poseStack, bone, bufferSource.getBuffer(rt), packedLight, packedOverlay, 0xFFFFFFFF);
            bufferSource.getBuffer(renderType);
            return;
        }
        if (acted != null) name = acted;
        FacePartDef part = FaceCatalog.get(ResourceLocation.fromNamespaceAndPath(
                Zenkai.MOD_ID, category.key() + "/" + name));
        if (part == null) return;

        boolean shut = category == FaceCategory.EYES && acted == null && ClientConfig.faceExpressions()
                && FaceExpression.blinking(animatable.getId(), partialTick);
        // La raza solo elige variantes dibujadas por raza, y estos personajes no tienen ninguna.
        List<FaceLayer> layers = FaceExpression.layersFor(shut
                ? new FaceExpression.State(FaceExpression.Expression.BLINK, FaceExpression.Expression.NEUTRAL)
                : FaceExpression.State.NEUTRAL, category, part, Race.HUMAN);
        for (FaceLayer layer : layers) {
            RenderType rt = RaceRenderTypes.viewOffset(layer.texture());
            getRenderer().renderCubesOfBone(poseStack, bone, bufferSource.getBuffer(rt), packedLight,
                    packedOverlay, 0xFF000000 | tint(layer));
        }
        // Se devuelve el buffer del modelo: el resto de huesos sigue en su RenderType.
        bufferSource.getBuffer(renderType);
    }

    private int tint(FaceLayer layer) {
        return switch (layer.color()) {
            case NONE -> 0xFFFFFF;
            case SKIN -> face.skinRgb();
            case EYE, EYE_LEFT, EYE_RIGHT -> face.irisRgb();
            case HAIR -> face.hairRgb();
            case FIXED -> layer.fixedRgb();
        };
    }
}
