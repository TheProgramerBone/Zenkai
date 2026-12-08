package com.hmc.zenkai.client.barrier;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Cúpula del generador de barrera (0.7.2, arte PROVISIONAL): esfera translúcida del color de la lente, en un lote de
 * debugQuads tras lo translúcido (patrón de GravityHologramRenderer). Visualización según el modo del generador:
 * Siempre, Al colocar (los 10 s siguientes a encenderse o cambiar de modo) u Oculta; en cualquier modo, un golpe la
 * hace destellar un segundo y con la integridad baja se tiñe de rojo (los «daños» se ven aunque esté oculta).
 *
 * RENDIMIENTO: 24×12 caras por cúpula, solo para generadores a menos de radio + 64 bloques. Apagada no cuesta nada.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class BarrierDomeRenderer {
    private BarrierDomeRenderer() {}

    private static final int SEG_LON = 24, SEG_LAT = 12;
    private static final double VIEW_MARGIN = 64.0;

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (BarrierGeneratorBlockEntity.CLIENT_LOADED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);

        PoseStack ps = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = null;
        Matrix4f m = ps.last().pose();

        for (BarrierGeneratorBlockEntity be : BarrierGeneratorBlockEntity.CLIENT_LOADED) {
            if (be.isRemoved() || !be.isActive() || be.getLevel() != mc.level) continue;
            int r = be.clientRadius();
            if (r <= 0) continue;
            Vec3 c = Vec3.atCenterOf(be.getBlockPos());
            if (c.distanceTo(mc.player.position()) > r + VIEW_MARGIN) continue;

            float hp = be.clientIntegrityFraction();
            long sinceHit = now - be.lastHit();
            float flash = sinceHit >= 0 && sinceHit < 20 ? 1f - (sinceHit + partial) / 20f : 0f;
            float damage = 1f - hp;
            boolean shown = switch (be.mode()) {
                case BarrierGeneratorBlockEntity.MODE_HIDDEN -> false;
                case BarrierGeneratorBlockEntity.MODE_ON_PLACE -> now < be.showUntil();
                default -> true;
            };
            float alpha = (shown ? 0.10f : 0f) + 0.30f * flash + (damage > 0.5f ? 0.08f * damage : 0f);
            if (alpha <= 0.005f) continue;
            if (shown && be.mode() == BarrierGeneratorBlockEntity.MODE_ON_PLACE) {
                alpha *= Mth.clamp((be.showUntil() - now) / 40f, 0f, 1f);   // se apaga en los 2 últimos segundos
            }

            KiEnergyType t = be.clientTier() < 0 ? KiEnergyType.BASE : KiEnergyType.byOrdinal(be.clientTier());
            int rgb = t.argb();
            float red = ((rgb >> 16) & 0xFF) / 255f, green = ((rgb >> 8) & 0xFF) / 255f, blue = (rgb & 0xFF) / 255f;
            // Con daño se va al rojo.
            red = Mth.lerp(damage, red, 1f);
            green = Mth.lerp(damage, green, 0.25f);
            blue = Mth.lerp(damage, blue, 0.25f);

            if (vc == null) vc = buffers.getBuffer(RenderType.debugQuads());
            sphere(vc, m, c.subtract(cam), r, red, green, blue, Math.min(0.6f, alpha));
        }
        if (vc != null) buffers.endBatch(RenderType.debugQuads());
    }

    private static void sphere(VertexConsumer vc, Matrix4f m, Vec3 o, float r, float red, float green, float blue, float a) {
        for (int i = 0; i < SEG_LAT; i++) {
            double t0 = Math.PI * i / SEG_LAT - Math.PI / 2, t1 = Math.PI * (i + 1) / SEG_LAT - Math.PI / 2;
            for (int j = 0; j < SEG_LON; j++) {
                double p0 = 2 * Math.PI * j / SEG_LON, p1 = 2 * Math.PI * (j + 1) / SEG_LON;
                v(vc, m, o, r, t0, p0, red, green, blue, a);
                v(vc, m, o, r, t1, p0, red, green, blue, a);
                v(vc, m, o, r, t1, p1, red, green, blue, a);
                v(vc, m, o, r, t0, p1, red, green, blue, a);
            }
        }
    }

    private static void v(VertexConsumer vc, Matrix4f m, Vec3 o, float r, double lat, double lon,
                          float red, float green, float blue, float a) {
        float x = (float) (o.x + r * Math.cos(lat) * Math.cos(lon));
        float y = (float) (o.y + r * Math.sin(lat));
        float z = (float) (o.z + r * Math.cos(lat) * Math.sin(lon));
        vc.addVertex(m, x, y, z).setColor(red, green, blue, a);
    }
}
