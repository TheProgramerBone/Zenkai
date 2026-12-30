package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.layer.BlockAndItemGeoLayer;

/** Namekiano de aldea: su modelo, el globo de charla sobre la cabeza y, en un intercambio, el objeto en la mano derecha. */
public class NamekianRenderer extends GenericGeoRenderer<NamekianEntity> {
    /** Globo de 24x27 px en la esquina de una textura de 32 ({@code tools/gen_talk_bubble.py}); el dibujo va centrado en su papel. */
    private static final ResourceLocation BUBBLE =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/vfx/talk_bubble.png");
    private static final float W = 24f, H = 27f, PAPER_CENTER = 16f, PIXEL = 0.025f;
    private static final double SHOW_RANGE_SQR = 24.0 * 24.0;

    public NamekianRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new NamekianGeoModel(), 0.5f);
        addRenderLayer(new GivenItemLayer(this));
    }

    @Override
    public void render(@NotNull NamekianEntity entity, float yaw, float partial, @NotNull PoseStack pose, @NotNull MultiBufferSource buffers, int light) {
        super.render(entity, yaw, partial, pose, buffers, light);
        releasePose();
        ItemStack topic = entity.getBubble();
        if (topic.isEmpty() || entity.isGiving() || entity.isInvisible() || this.entityRenderDispatcher.distanceToSqr(entity) > SHOW_RANGE_SQR) return;
        float age = entity.bubbleAge(partial) / 5f;
        // Brota con un pequeño rebote.
        float grow = age >= 1f ? 1f : Mth.sin(Mth.clamp(age, 0f, 1f) * Mth.PI * 0.65f) / Mth.sin(Mth.PI * 0.65f);
        if (grow <= 0f) return;
        pose.pushPose();
        pose.translate(0, entity.getBbHeight() + (this.shouldShowName(entity) ? 0.55 : 0.2), 0);
        pose.mulPose(this.entityRenderDispatcher.cameraOrientation());
        pose.scale(PIXEL * grow, PIXEL * grow, PIXEL * grow);
        var m = pose.last().pose();
        var vc = buffers.getBuffer(RenderType.text(BUBBLE));
        float u = W / 32f, v = H / 32f;
        vc.addVertex(m, -W / 2, H, 0f).setColor(-1).setUv(0f, 0f).setLight(light);
        vc.addVertex(m, -W / 2, 0f, 0f).setColor(-1).setUv(0f, v).setLight(light);
        vc.addVertex(m, W / 2, 0f, 0f).setColor(-1).setUv(u, v).setLight(light);
        vc.addVertex(m, W / 2, H, 0f).setColor(-1).setUv(u, 0f).setLight(light);
        pose.translate(0f, PAPER_CENTER, 0.6f);
        // Solo se aplasta la posición. La normal se pone a mano: el mundo ilumina desde arriba y un dibujo que mira a la cámara salía
        // oscuro sobre el papel. El frente pasa a mirar arriba; en un bloque, además ladeado para que sus dos costados no se igualen.
        pose.last().pose().scale(16f, 16f, 0.05f);
        var items = Minecraft.getInstance().getItemRenderer();
        boolean block = items.getModel(topic, entity.level(), null, entity.getId()).usesBlockLight();
        pose.last().normal().rotationZ(block ? 0.4f : 0f).rotateX(-Mth.HALF_PI);
        items.renderStatic(topic, ItemDisplayContext.GUI, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, entity.level(), entity.getId());
        pose.popPose();
    }

    /**
     * Devuelve al reposo los huesos que {@link NamekianGeoModel} mueve por código. El modelo es uno para la aldea entera y GeckoLib solo
     * repone un hueso que nadie haya tocado: sin esto, el gesto de uno se le quedaba puesto al siguiente que se dibujaba.
     */
    private void releasePose() {
        for (String name : new String[]{"right_arm", "left_arm", "waist", "head"}) {
            GeoBone bone = getGeoModel().getAnimationProcessor().getBone(name);
            if (bone == null || bone.getInitialSnapshot() == null) continue;
            bone.setRotX(bone.getInitialSnapshot().getRotX());
            bone.setRotY(bone.getInitialSnapshot().getRotY());
            bone.setRotZ(bone.getInitialSnapshot().getRotZ());
            bone.resetStateChanges();
        }
    }

    /** Lo que tiende al otro en el intercambio, en la palma. */
    private static final class GivenItemLayer extends BlockAndItemGeoLayer<NamekianEntity> {
        GivenItemLayer(NamekianRenderer renderer) {
            super(renderer, (bone, e) -> !bone.getName().equals("right_arm") ? null
                    : e.isGiving() && !e.getBubble().isEmpty() ? e.getBubble()
                    : e.getMainHandItem().is(net.minecraft.world.item.Items.FISHING_ROD) ? e.getMainHandItem() : null, (bone, e) -> null);
        }

        @Override
        protected ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, NamekianEntity e) { return ItemDisplayContext.GROUND; }

        @Override
        protected void renderStackForBone(PoseStack pose, GeoBone bone, ItemStack stack, NamekianEntity e, MultiBufferSource buffers,
                                          float partial, int light, int overlay) {
            // La capa llega con el giro del hueso puesto DOS veces (la pila ya lo traía y la capa lo repite): se quita una, se baja
            // del hombro a la punta del brazo y se quita la otra para que el objeto quede de pie en la palma.
            var undo = com.mojang.math.Axis.XP.rotation(-bone.getRotX());
            pose.mulPose(undo);
            pose.translate(-0.06f, -0.66f, 0f);
            pose.mulPose(undo);
            pose.translate(0f, 0.08f, 0f);
            super.renderStackForBone(pose, bone, stack, e, buffers, partial, light, overlay);
        }
    }
}
