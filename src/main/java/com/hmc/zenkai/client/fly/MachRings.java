package com.hmc.zenkai.client.fly;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.compat.IrisCompat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Anillos de Mach (P2.6 del plan de auditorías, 2026-11-26): al entrar en SÓNICO quedan tres discos pixelados del color
 * del aura DETRÁS del jugador, perpendiculares al rumbo, fijos en el mundo, que se abren y se apagan en ~0,5 s. Los
 * dispara el mismo estampido de FlightFx (con su histéresis: no se repiten en bucle cerca del umbral).
 *
 * Quads con textura propia de píxel duro (tools/gen_mach_ring.py, filtrado NEAREST de las texturas de entidad) teñida por
 * vértice y a brillo completo. Se dibujan en AFTER_PARTICLES; con shaderpack en AFTER_LEVEL, porque lo dibujado antes del
 * compuesto del pack se pierde (lección de las armas de ki y del humo del Legendario). Al ir detrás del jugador no tapan la
 * vista en 1ª persona.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MachRings {
    private MachRings() {}

    private static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/entity/vfx/mach_ring.png");
    private static final int LIFE_TICKS = 10;
    private static final double[] BEHIND = {1.5, 3.0, 4.5};
    private static final int[] DELAY = {0, 2, 4};
    private static final float R0 = 0.7f, R1 = 2.6f;

    private record Ring(Vec3 pos, Vec3 a, Vec3 b, int rgb, long startTick) {}

    private static final List<Ring> RINGS = new ArrayList<>();

    /** Tres anillos detrás de {@code at} según el rumbo {@code dir} (unitario). */
    public static void spawn(Vec3 at, Vec3 dir, int rgb) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Vec3 up = Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 a = dir.cross(up).normalize();
        Vec3 b = dir.cross(a).normalize();
        long now = mc.level.getGameTime();
        for (int i = 0; i < BEHIND.length; i++) {
            RINGS.add(new Ring(at.subtract(dir.scale(BEHIND[i])), a, b, rgb, now + DELAY[i]));
        }
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        RenderLevelStageEvent.Stage stage = IrisCompat.shaderPackActive()
                ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (e.getStage() != stage || RINGS.isEmpty()) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null) { RINGS.clear(); return; }
        if (IrisCompat.renderingShadowPass()) return;

        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double time = mc.level.getGameTime() + partial;
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucentEmissive(TEX));
        ps.pushPose();
        Matrix4f m = ps.last().pose();
        for (Iterator<Ring> it = RINGS.iterator(); it.hasNext(); ) {
            Ring r = it.next();
            double age = time - r.startTick();
            if (age > LIFE_TICKS) { it.remove(); continue; }
            if (age < 0) continue;
            float t = (float) (age / LIFE_TICKS);
            float rad = R0 + (R1 - R0) * t;
            int alpha = (int) (230 * (1f - t) * (1f - t));
            if (alpha <= 2) continue;
            Vec3 c = r.pos().subtract(cam);
            Vec3 ax = r.a().scale(rad), bx = r.b().scale(rad);
            int cr = (r.rgb() >> 16) & 0xFF, cg = (r.rgb() >> 8) & 0xFF, cb = r.rgb() & 0xFF;
            quad(vc, m, c.subtract(ax).subtract(bx), 0, 0, cr, cg, cb, alpha);
            quad(vc, m, c.add(ax).subtract(bx), 1, 0, cr, cg, cb, alpha);
            quad(vc, m, c.add(ax).add(bx), 1, 1, cr, cg, cb, alpha);
            quad(vc, m, c.subtract(ax).add(bx), 0, 1, cr, cg, cb, alpha);
        }
        ps.popPose();
        buffers.endBatch(RenderType.entityTranslucentEmissive(TEX));
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Vec3 p, float u, float v, int r, int g, int b, int a) {
        vc.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0f, 1f, 0f);
    }
}
