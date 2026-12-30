package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekJellyfishEntity;
import com.hmc.zenkai.content.entity.namek.NamekNautilusEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import net.minecraft.client.renderer.texture.OverlayTexture;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;

/** Renderers de los dos mobs de cueva de Namek y sus luces. */
public final class NamekCaveRenderers {
    private NamekCaveRenderers() {}

    private static final ResourceLocation NAUTILUS_GLOW =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/namek_nautilus_glow.png");

    /** El farol brilla solo encendido: apagarlo es el aviso de que va a caer. */
    public static GenericGeoRenderer<NamekNautilusEntity> nautilus(EntityRendererProvider.Context ctx) {
        var renderer = new GenericGeoRenderer<NamekNautilusEntity>(ctx, new GenericGeoModel<>("namek_nautilus"), 0.5f) {
            @Override
            public void render(@NotNull NamekNautilusEntity entity, float yaw, float partialTick, @NotNull PoseStack pose,
                               @NotNull MultiBufferSource buffers, int light) {
                super.render(entity, yaw, partialTick, pose, buffers, light);
                if (entity.isClimbing()) thread(entity, partialTick, pose, buffers, light);
            }
        };
        renderer.addRenderLayer(new GeoRenderLayer<>(renderer) {
            @Override
            public void render(PoseStack pose, NamekNautilusEntity entity, BakedGeoModel model, RenderType type,
                               MultiBufferSource buffers, VertexConsumer buffer, float partialTick, int light, int overlay) {
                if (!entity.isLit()) return;
                RenderType glow = RenderType.eyes(NAUTILUS_GLOW);
                getRenderer().reRender(model, pose, buffers, entity, glow, buffers.getBuffer(glow), partialTick,
                        LightTexture.FULL_BRIGHT, overlay, -1);
            }
        });
        return renderer;
    }

    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/misc/white.png");
    /** Hasta dónde se busca el techo del que cuelga el hilo, y medio grosor de este. */
    private static final int THREAD_REACH = 40;
    private static final float THREAD_HALF = 0.035F;

    /** El hilo por el que trepa: dos tiras cruzadas desde la boca hasta el techo. */
    private static void thread(NamekNautilusEntity entity, float partialTick, PoseStack pose, MultiBufferSource buffers, int light) {
        var at = entity.getPosition(partialTick);
        var probe = new BlockPos.MutableBlockPos();
        double top = Double.NaN;
        for (int y = (int) Math.floor(at.y + entity.getBbHeight()), end = y + THREAD_REACH; y < end; y++) {
            probe.set(at.x, y, at.z);
            if (entity.level().getBlockState(probe).isFaceSturdy(entity.level(), probe, net.minecraft.core.Direction.DOWN)) {
                top = y - at.y;
                break;
            }
        }
        if (Double.isNaN(top)) return;
        var last = pose.last();
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(WHITE));
        float low = 0.9F, high = (float) top;
        for (int strip = 0; strip < 2; strip++) {
            float dx = strip == 0 ? THREAD_HALF : 0, dz = strip == 0 ? 0 : THREAD_HALF;
            float[][] quad = {{-dx, low, -dz}, {dx, low, dz}, {dx, high, dz}, {-dx, high, -dz}};
            for (float[] v : quad) {
                out.addVertex(last, v[0], v[1], v[2]).setColor(214, 160, 170, 255).setUv(v[1] == low ? 0 : 1, 0)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(last, 0, 1, 0);
            }
        }
    }

    /** La medusa se ve a plena luz mientras no esté asustada. */
    public static GenericGeoRenderer<NamekJellyfishEntity> jellyfish(EntityRendererProvider.Context ctx) {
        return new GenericGeoRenderer<>(ctx, new GenericGeoModel<>("namek_jellyfish", false, true), 0.2f) {
            @Override
            protected int getBlockLightLevel(@NotNull NamekJellyfishEntity entity, @NotNull BlockPos pos) {
                return entity.isLit() ? 15 : super.getBlockLightLevel(entity, pos);
            }
        };
    }
}
