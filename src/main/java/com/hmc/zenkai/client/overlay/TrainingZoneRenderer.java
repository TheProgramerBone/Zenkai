package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.feature.training.TrainingHudPacket;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Borde de la zona de una prueba en el mundo (oleadas y tiro), con bloques de holograma como los de la cámara de gravedad: un
 * anillo en el suelo que se ve siempre y una pared alternada que aparece al acercarse. Cian dentro, rojo si ya se ha salido.
 * Solo lo ve quien hace la prueba, y sin prueba no cuesta nada.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class TrainingZoneRenderer {
    private TrainingZoneRenderer() {}

    /** A cuántos bloques del borde empieza a verse la pared, y cuánto sube y baja respecto al jugador. */
    private static final double NEAR = 16.0;
    private static final int WALL_UP = 9, WALL_DOWN = 6;
    private static final float INSET = 0.1f;

    private static double cachedX = Double.NaN, cachedZ, cachedR;
    /** Celdas del borde, en pares x, z. */
    private static int[] ring = {};

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        TrainingHudPacket.Zone zone = TrainingHud.zone();
        Minecraft mc = Minecraft.getInstance();
        if (zone == null || mc.level == null || mc.player == null) return;
        if (cachedX != zone.x() || cachedZ != zone.z() || cachedR != zone.radius()) rebuild(zone);

        Vec3 cam = event.getCamera().getPosition();
        Vec3 me = mc.player.getPosition(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        var buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.debugQuads());
        Matrix4f m = event.getPoseStack().last().pose();
        int color = zone.left() >= 0 ? ZenkaiTechPalette.LED_RED : ZenkaiTechPalette.CYAN;
        float pulse = 0.38f + 0.08f * (float) Math.sin(mc.level.getGameTime() * 0.15);
        int floor = Mth.floor(zone.y() + 0.01), from = Mth.floor(me.y) - WALL_DOWN, to = Mth.floor(me.y) + WALL_UP;
        for (int i = 0; i < ring.length; i += 2) {
            int x = ring[i], z = ring[i + 1];
            cube(vc, m, cam, x, floor, z, color, pulse);
            double away = Math.hypot(x + 0.5 - me.x, z + 0.5 - me.z);
            if (away > NEAR) continue;
            for (int y = from; y <= to; y++) {
                if (y == floor || (x + y + z & 1) != 0) continue;
                float near = 1f - (float) (Math.sqrt(away * away + (y - me.y) * (y - me.y)) / NEAR);
                if (near > 0.05f) cube(vc, m, cam, x, y, z, color, pulse * near);
            }
        }
        buffers.endBatch(RenderType.debugQuads());
    }

    private static void rebuild(TrainingHudPacket.Zone zone) {
        cachedX = zone.x();
        cachedZ = zone.z();
        cachedR = zone.radius();
        var cells = new java.util.LinkedHashSet<Long>();
        int steps = (int) Math.ceil(zone.radius() * 2 * Math.PI * 2);
        for (int i = 0; i < steps; i++) {
            double a = 2 * Math.PI * i / steps;
            cells.add(net.minecraft.world.level.ChunkPos.asLong(Mth.floor(zone.x() + Math.cos(a) * zone.radius()),
                    Mth.floor(zone.z() + Math.sin(a) * zone.radius())));
        }
        ring = new int[cells.size() * 2];
        int n = 0;
        for (long c : cells) {
            ring[n++] = net.minecraft.world.level.ChunkPos.getX(c);
            ring[n++] = net.minecraft.world.level.ChunkPos.getZ(c);
        }
    }

    private static void cube(VertexConsumer vc, Matrix4f m, Vec3 cam, int bx, int by, int bz, int argb, float alpha) {
        float x0 = (float) (bx - cam.x) + INSET, x1 = x0 + 1f - 2f * INSET;
        float y0 = (float) (by - cam.y) + INSET, y1 = y0 + 1f - 2f * INSET;
        float z0 = (float) (bz - cam.z) + INSET, z1 = z0 + 1f - 2f * INSET;
        int c = argb & 0xFFFFFF | (int) (Mth.clamp(alpha, 0f, 1f) * 255) << 24;
        quad(vc, m, c, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(vc, m, c, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(vc, m, c, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(vc, m, c, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(vc, m, c, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(vc, m, c, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, int c, float... p) {
        for (int i = 0; i < 12; i += 3) vc.addVertex(m, p[i], p[i + 1], p[i + 2]).setColor(c);
    }
}
