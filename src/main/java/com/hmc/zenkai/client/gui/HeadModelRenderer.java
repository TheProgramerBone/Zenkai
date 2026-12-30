package com.hmc.zenkai.client.gui;

import com.hmc.zenkai.client.FaceRemapTextures;
import com.hmc.zenkai.client.face.FormFaces;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.LegendaryEyes;
import com.hmc.zenkai.feature.race.HairCode;
import com.hmc.zenkai.feature.race.MajinFormLook;
import com.hmc.zenkai.feature.race.hair.HairCatalog;
import com.hmc.zenkai.feature.race.hair.HairStyleDef;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.RaceBodyResolver;
import com.hmc.zenkai.feature.race.body.BodyCatalog;
import com.hmc.zenkai.feature.race.face.FaceCatalog;
import com.hmc.zenkai.feature.race.face.FaceCategory;
import com.hmc.zenkai.feature.race.face.FaceLayer;
import com.hmc.zenkai.feature.race.face.FacePartDef;
import com.hmc.zenkai.feature.race.face.FaceRegion;
import com.hmc.zenkai.feature.race.face.RaceFaceTraits;
import com.hmc.zenkai.feature.race.layer.FaceOverlayGeoLayer;
import com.hmc.zenkai.feature.race.layer.GeoLayerArmorItem;
import com.hmc.zenkai.feature.race.layer.RaceLayerDiscovery;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.util.RenderUtil;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.hmc.zenkai.feature.race.RaceTextureUtil.resourceExists;

/**
 * La cabeza de cualquier raza tal como se ve de frente: los cubos de SU modelo (antenas, orejas, casco, cuernos y
 * apéndice incluidos) en proyección ortográfica, con la piel, las capas de tinte y los rasgos del cuerpo 3D. La usan el
 * chat y la rueda. Sin modelo que pintar (skin vanilla), quien llama usa la cara plana de {@link FaceThumbnails}.
 *
 * <p>Manda la CARA: el primer cubo del hueso {@code head} mide siempre lo pedido y lo que sobresalga de la caja se corta.
 * El peinado 3D no se pinta (el corte fijo lo pone quien llama).
 *
 * <p>No pasa por el renderer de GeckoLib (necesita una entidad y su animación): recorre el modelo horneado con las
 * rotaciones de reposo, así la pose del jugador no mueve la miniatura. Ignora armadura y scouter.
 */
public final class HeadModelRenderer {
    private HeadModelRenderer() {}

    /** Un quad visible de frente: x, y en píxeles de modelo (y hacia abajo), z creciente hacia quien mira. */
    private record Face(float[] x, float[] y, float[] z, float[] u, float[] v, float shade) {}

    /**
     * Dibuja la cabeza con la cara (cuadrada, de {@code size} píxeles de GUI) en ({@code faceX}, {@code faceY}), cortando lo
     * que salga de la caja {@code x0,y0 - x1,y1}. {@code false} si este jugador no la lleva (skin vanilla o modelo sin
     * cargar): quien llama pinta entonces la cara plana.
     */
    public static boolean draw(GuiGraphics g, Player player, float faceX, float faceY, float size,
                               float x0, float y0, float x1, float y1, float brightness, float alpha) {
        Race race = PlayerStatsAttachment.get(player).getRace();
        PlayerVisualAttachment vis = PlayerVisualAttachment.get(player);
        if (!com.hmc.zenkai.feature.race.RaceSkinSlots.renderRaceSkin(player, vis)) return false;
        ItemStack head = RaceBodyResolver.resolve(player, EquipmentSlot.HEAD);
        if (!(head.getItem() instanceof GeoLayerArmorItem geo)) return false;
        BakedGeoModel model = GeckoLibCache.getBakedModels().get(geo.getModelPath());
        GeoBone root = model == null ? null : model.getBone("head").orElse(null);
        if (root == null || root.getCubes().isEmpty()) return false;

        List<Face> faces = new ArrayList<>();
        collect(root, new PoseStack(), hiddenBones(race, vis), appendages(), MajinFormLook.appendageScale(player), faces);
        if (faces.isEmpty()) return false;
        // La cara: el frente del primer cubo de la cabeza (el primero que se recoge).
        Face face = faces.get(0);
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE;
        for (int i = 0; i < 4; i++) {
            minX = Math.min(minX, face.x[i]);
            maxX = Math.max(maxX, face.x[i]);
            minY = Math.min(minY, face.y[i]);
        }
        float scale = size / (maxX - minX);

        g.flush();
        // El recorte va en coordenadas de pantalla: se le aplica a mano la pose (el chat la trae movida y escalada).
        Matrix4f outer = g.pose().last().pose();
        Vector3f from = outer.transformPosition(new Vector3f(x0, y0, 0f));
        Vector3f to = outer.transformPosition(new Vector3f(x1, y1, 0f));
        g.enableScissor((int) Math.floor(from.x), (int) Math.floor(from.y), (int) Math.ceil(to.x), (int) Math.ceil(to.y));
        g.pose().pushPose();
        g.pose().translate(faceX - minX * scale, faceY - minY * scale, 2f);
        // La profundidad va muy aplastada: solo ordena las piezas entre sí, sin salirse de su capa de la GUI.
        g.pose().scale(scale, scale, 0.1f);
        Matrix4f matrix = g.pose().last().pose();
        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);

        FormDef form = FormDef.get(player.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
        // Mismo color base que GeoLayerArmorRenderer.getRenderColor.
        int formSkin = form == null ? -1 : form.layerColor(0);
        int skin = switch (geo.getColorChannel()) {
            case SKIN -> formSkin >= 0 ? formSkin : MajinFormLook.skin(player, vis.getSkinColorRgb());
            case HAIR -> vis.getHairColorRgb();
            default -> 0xFFFFFF;
        };
        pass(matrix, faces, geo.resolveTexture(head), skin, brightness, alpha);
        if (geo.hasBodyTint()) {
            for (RaceLayerDiscovery.Layer layer : RaceLayerDiscovery.layersFor(geo)) {
                if (layer.index() == 0 || !layer.visibleFor(player, geo)) continue;
                pass(matrix, faces, layer.texture(), layer.rgb(player), brightness, alpha);
            }
        }
        ResourceLocation formId = player.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        // El Oozaru trae su cara pintada: sin rasgos del catálogo, como en el cuerpo 3D.
        if (!FormIds.OOZARU.equals(formId) && !FormIds.SUPER_OOZARU.equals(formId)) {
            features(matrix, faces, player, vis, geo, race, form, brightness, alpha);
        }

        g.pose().popPose();
        g.disableScissor();
        return true;
    }

    /** Marcas y rasgos de la cara, en el orden de {@link FaceOverlayGeoLayer} y recolocados a la región de este modelo. */
    private static void features(Matrix4f matrix, List<Face> faces, Player player, PlayerVisualAttachment vis,
                                 GeoLayerArmorItem geo, Race race, FormDef form, float brightness, float alpha) {
        FaceRegion region = FaceRemapTextures.regionFor(geo.getModelPath());
        // Pelo plano ("texture"): pintado sobre la cabeza entera, sin recolocar.
        if (!HairCode.isCustom(vis.getHairStyleId())) {
            var hair = HairCatalog.effectiveStyle(vis.getHairStyle(), form == null ? null : form.id(), race);
            if (hair != null && hair.representation() == HairStyleDef.Representation.TEXTURE
                    && resourceExists(hair.texture())) {
                pass(matrix, faces, hair.texture(), HairCatalog.tintRgb(hair, vis.getHairColorRgb(), form),
                        brightness, alpha);
            }
        }
        int eyes = LegendaryEyes.rgb(player);
        for (ResourceLocation mark : vis.getMarkings()) {
            ResourceLocation src = FaceOverlayGeoLayer.markingTexture(mark);
            if (!resourceExists(src)) continue;
            ResourceLocation tex = FaceRemapTextures.remap(src, region);
            if (tex != null) pass(matrix, faces, tex, 0xFFFFFF, brightness, alpha);
        }
        ResourceLocation formId = player.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId();
        for (FaceCategory category : FaceCategory.values()) {
            FacePartDef part = FaceCatalog.get(vis.getFacePart(category));
            if (part == null) continue;
            part = FormFaces.override(formId, category, part, race);
            for (FaceLayer layer : part.layersFor(race)) {
                if (!RaceFaceTraits.shows(race, category, layer) || !resourceExists(layer.texture())) continue;
                if (form != null && form.hidesBrows()
                        && (category == FaceCategory.EYEBROWS || layer.eyebrow())) continue;
                ResourceLocation tex = FaceRemapTextures.remap(layer.texture(), region);
                if (tex == null) continue;
                int rgb = layer.resolveRgb(vis, form, eyes, category == FaceCategory.EYES);
                if (layer.color() == FaceLayer.Color.SKIN) {
                    rgb = RaceFaceTraits.shadeSkin(race, FaceRemapTextures.skinFeatureRgb(geo, player, rgb));
                }
                pass(matrix, faces, tex, rgb, brightness, alpha);
            }
        }
    }

    /** Huesos de las opciones de cuerpo que el jugador NO eligió (mismo criterio que GeoLayerArmorRenderer.preRender). */
    private static Set<String> hiddenBones(Race race, PlayerVisualAttachment vis) {
        Map<String, String> chosen = BodyCatalog.resolveAll(race, vis.getBodyOptions());
        Set<String> hidden = new HashSet<>();
        for (var def : BodyCatalog.all()) {
            if (!def.name().equals(chosen.get(def.category()))) hidden.addAll(def.bones());
        }
        return hidden;
    }

    /** Huesos raíz de las opciones de cabeza: el apéndice del Majin crece o se recoge según la forma. */
    private static Set<String> appendages() {
        Set<String> bones = new HashSet<>();
        for (var def : BodyCatalog.all()) {
            if (BodyCatalog.HEAD.equals(def.category())) bones.addAll(def.bones());
        }
        return bones;
    }

    private static void collect(GeoBone bone, PoseStack pose, Set<String> hidden, Set<String> appendages,
                                float appendageScale, List<Face> out) {
        if (hidden.contains(bone.getName())) return;
        pose.pushPose();
        // La rotación de reposo: el modelo es compartido y puede venir animado del último pintado.
        var rest = bone.getInitialSnapshot();
        float rx = rest == null ? bone.getRotX() : rest.getRotX();
        float ry = rest == null ? bone.getRotY() : rest.getRotY();
        float rz = rest == null ? bone.getRotZ() : rest.getRotZ();
        RenderUtil.translateToPivotPoint(pose, bone);
        pose.mulPose(new org.joml.Quaternionf().rotationZYX(rz, ry, rx));
        if (appendages.contains(bone.getName())) pose.scale(appendageScale, appendageScale, appendageScale);
        RenderUtil.translateAwayFromPivotPoint(pose, bone);
        for (GeoCube cube : bone.getCubes()) {
            pose.pushPose();
            RenderUtil.translateToPivotPoint(pose, cube);
            RenderUtil.rotateMatrixAroundCube(pose, cube);
            RenderUtil.translateAwayFromPivotPoint(pose, cube);
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                Vector3f normal = pose.last().normal().transform(new Vector3f(quad.normal())).normalize();
                if (normal.z > -0.05f) continue; // mira hacia atrás o de canto
                float[] x = new float[4], y = new float[4], z = new float[4], u = new float[4], v = new float[4];
                GeoVertex[] vertices = quad.vertices();
                for (int i = 0; i < 4; i++) {
                    Vector3f p = pose.last().pose().transformPosition(new Vector3f(vertices[i].position()));
                    // De frente: la x y la y del modelo van al revés que las de la pantalla, y el frente es -z.
                    x[i] = -p.x * 16f;
                    y[i] = -p.y * 16f;
                    z[i] = -p.z * 16f;
                    u[i] = vertices[i].texU();
                    v[i] = vertices[i].texV();
                }
                out.add(new Face(x, y, z, u, v, 0.75f + 0.25f * -normal.z));
            }
            pose.popPose();
        }
        for (GeoBone child : bone.getChildBones()) collect(child, pose, hidden, appendages, appendageScale, out);
        pose.popPose();
    }

    /** Pinta las mismas caras con otra textura y color: a igual profundidad gana la última pasada. */
    private static void pass(Matrix4f matrix, List<Face> faces, ResourceLocation texture, int rgb, float brightness,
                             float alpha) {
        RenderSystem.setShaderTexture(0, texture);
        BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Face f : faces) {
            float light = f.shade * brightness;
            int r = Math.round(((rgb >> 16) & 0xFF) * light);
            int gr = Math.round(((rgb >> 8) & 0xFF) * light);
            int b = Math.round((rgb & 0xFF) * light);
            for (int i = 0; i < 4; i++) {
                buffer.addVertex(matrix, f.x[i], f.y[i], f.z[i]).setUv(f.u[i], f.v[i])
                        .setColor(r, gr, b, Math.round(alpha * 255));
            }
        }
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.enableCull();
    }
}
