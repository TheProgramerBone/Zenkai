package com.hmc.zenkai.client.render_and_model_entities.entity;

import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxColors;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxCompositeRenderer;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxFrameQueue;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxGeometry;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxProfile;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxRenderTypes;
import com.hmc.zenkai.content.entity.technique.CandyBeamEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Rayo de caramelo: zigzag de ki rosa con núcleo claro, con el mismo pipeline de tubos que las armas de ki. Los quiebros
 * cambian cada dos ticks (chisporrotea) y se apaga en los últimos.
 */
public class CandyBeamRenderer extends EntityRenderer<CandyBeamEntity> {

    /** Largo de cada tramo recto, desvío lateral y radio del tubo, en bloques. */
    private static final double SEGMENT = 1.1, OFFSET = 0.28;
    private static final float RADIUS = 0.055F;

    public CandyBeamRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
    }

    /** Del origen al extremo, con quiebros alternados. Cada tramo lleva dos puntos junto a las esquinas para que no se redondee. */
    private static List<Vec3> zigzag(Vec3 end, long seed) {
        Random rng = new Random(seed);
        Vec3 dir = end.normalize();
        Vec3 side = dir.cross(Math.abs(dir.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = side.cross(dir).normalize();
        int n = Math.max(3, (int) Math.round(end.length() / SEGMENT));
        List<Vec3> corners = new ArrayList<>(n + 1);
        corners.add(Vec3.ZERO);
        for (int i = 1; i < n; i++) {
            double amp = OFFSET * (0.6 + rng.nextDouble() * 0.6) * (i % 2 == 0 ? -1 : 1);
            corners.add(end.scale((double) i / n).add(up.scale(amp)).add(side.scale((rng.nextDouble() - 0.5) * OFFSET)));
        }
        corners.add(end);
        List<Vec3> pts = new ArrayList<>(n * 3 + 1);
        for (int i = 0; i < n; i++) {
            Vec3 a = corners.get(i), b = corners.get(i + 1);
            pts.add(a);
            pts.add(a.lerp(b, 0.08));
            pts.add(a.lerp(b, 0.92));
        }
        pts.add(end);
        return pts;
    }

    @Override
    public void render(@NotNull CandyBeamEntity e, float yaw, float pt, @NotNull PoseStack pose,
                       @NotNull MultiBufferSource buffers, int light) {
        if (!KiVfxRenderTypes.available()) return;
        Vec3 end = e.end();
        if (end.lengthSqr() < 0.04) return;
        KiVfxGeometry.TubePath path = KiVfxGeometry.tubePath(zigzag(end, e.getId() * 31L + (int) (e.age(pt) / 2F)), 0F, 0.2F);
        if (path == null) return;
        float alpha = Mth.clamp((CandyBeamEntity.LIFE - e.age(pt)) / 4F, 0F, 1F);
        int rgb = e.rgb();
        float r = ((rgb >> 16) & 0xFF) / 255F, g = ((rgb >> 8) & 0xFF) / 255F, b = (rgb & 0xFF) / 255F;
        Vec3 fromCam = e.position().subtract(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition());
        KiVfxFrameQueue.submit(pose, fromCam, (ps, buf) -> {
            KiVfxColors.begin(-1);
            KiVfxRenderTypes.resetAxis();
            KiVfxCompositeRenderer.renderColumn(buf, KiVfxProfile.KI_WEAPON, ps, path, RADIUS, 1F, r, g, b, alpha, false, 1F);
        });
    }

    @Override
    public @NotNull ResourceLocation getTextureLocation(@NotNull CandyBeamEntity e) {
        return KiVfxRenderTypes.BALL_TEXTURE;
    }

    @Override
    public boolean shouldRender(@NotNull CandyBeamEntity e, @NotNull net.minecraft.client.renderer.culling.Frustum f,
                                double x, double y, double z) {
        return true;
    }
}
