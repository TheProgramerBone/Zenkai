package com.hmc.zenkai.client.capsule;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.compose.AuraComposeShaders;
import com.hmc.zenkai.client.fx.EffectsQuality;
import com.hmc.zenkai.client.fx.PostFx;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxFrameQueue;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.capsule.CapsuleTier;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Dibujo del escaneo por capas de las cápsulas (P6.6). Geometría en CPU por la cola diferida del ki
 * ({@link KiVfxFrameQueue}, RenderType de cintas, como las primitivas pixeladas de P4.1): bloom incluido y visible con
 * shaderpack sin depender de otro shader. Bordes en la rejilla de texels (1/16 de bloque), opacidad continua.
 *
 * PLANO DE LUZ (elegido por el usuario en la maqueta del 2026-11-29 frente a «contorno de capa» y «chispas al borde»):
 * lámina translúcida con retícula de puntos (2×2 texels en cada cruce de la rejilla de bloques) y marco claro de 2 texels
 * que sube, franjas en las paredes de la zona justo bajo el plano, y un destello suave en cada bloque al aparecer. Color del
 * METAL de la cápsula ({@link CapsuleTier#rgb}, el mismo del holograma y el contorno; también decisión del usuario).
 *
 * Centrado en la ZONA real de la cápsula (cubo de lado 2r+1 centrado en ella), no en lo construido, para que coincida con
 * el contorno y el holograma que el jugador ya vio. Coste: la lámina son ~(lado−1)² puntos (484 quads en netherita) y los
 * destellos, una cara de arriba y las exteriores por bloque durante 0,3 s (cientos a la vez en un suelo de 23x23).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CapsuleRevealRenderer {
    private CapsuleRevealRenderer() {}

    private static final float TX = 1f / 16f;
    /** Lo que se separa el plano de la cara de arriba de una capa recién revelada (z-fighting). */
    private static final float LIFT = 0.02f;
    private static final double MAX_DIST_SQ = 160.0 * 160.0;
    /** Vida del destello con el que entra cada bloque (segundos del reloj de efectos). */
    private static final double BLOCK_FLASH_S = 0.3;

    /** Búfer plano: 12 floats de posición, rgba y peso en el bloom (17 por quad); reutilizado entre fotogramas. */
    private static float[] data = new float[17 * 1024];
    private static int size;

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        CapsuleRevealClient.update();
        if (CapsuleRevealClient.ACTIVE.isEmpty()) return;
        if (ClientConfig.fxQuality() == EffectsQuality.OFF) return;   // los bloques siguen apareciendo por capas
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Camera camera = e.getCamera();
        Vec3 cam = camera.getPosition();
        double now = PostFx.clock();
        size = 0;
        for (CapsuleRevealClient.Reveal r : CapsuleRevealClient.ACTIVE) {
            if (r.level != mc.level) continue;
            double cx = r.min.getX() + r.side / 2.0, cz = r.min.getZ() + r.side / 2.0;
            if (cam.distanceToSqr(cx, r.min.getY() + r.side / 2.0, cz) > MAX_DIST_SQ) continue;
            emit(r, now, cam);
        }
        if (size == 0) return;
        final float[] q = data;
        final int n = size;
        KiVfxFrameQueue.submit(e.getPoseStack(), Vec3.ZERO, (ps, buf) -> {
            boolean bloom = KiVfxFrameQueue.bloomPass();
            VertexConsumer vc = buf.getBuffer(AuraComposeShaders.ribbons());
            Matrix4f m = ps.last().pose();
            for (int o = 0; o < n; o += 17) {
                float a = q[o + 15] * (bloom ? q[o + 16] : 1f);
                if (a <= 0.004f) continue;
                float rr = q[o + 12], g = q[o + 13], b = q[o + 14];
                vc.addVertex(m, q[o], q[o + 1], q[o + 2]).setColor(rr, g, b, a);
                vc.addVertex(m, q[o + 3], q[o + 4], q[o + 5]).setColor(rr, g, b, a);
                vc.addVertex(m, q[o + 6], q[o + 7], q[o + 8]).setColor(rr, g, b, a);
                vc.addVertex(m, q[o + 9], q[o + 10], q[o + 11]).setColor(rr, g, b, a);
            }
            buf.endBatch(AuraComposeShaders.ribbons());
        });
    }

    // ------------------------------------------------------------------ escaneo

    private static void emit(CapsuleRevealClient.Reveal r, double now, Vec3 cam) {
        double t = r.ticks(now);
        // Envolvente: entera mientras sube y fundido continuo al terminar (2026-11-29: con escalones se veía «trabado»).
        float env = 1f;
        if (!Double.isNaN(r.finishedAt)) env = steps(1.0 - (now - r.finishedAt) / CapsuleRevealClient.TAIL_S);
        if (env <= 0f) return;
        int[] pal = palette(r.tier);
        float x0 = (float) (r.min.getX() - cam.x), z0 = (float) (r.min.getZ() - cam.z);
        float x1 = x0 + r.side, z1 = z0 + r.side;
        // Altura continua: redondeada a texels el plano subía a saltos de 1/16 (trabado a 60 fps, 2026-11-29).
        float h = (float) (r.min.getY() + r.plan.planeAt(t) - cam.y) + LIFT;
        float bottom = (float) (r.min.getY() + r.plan.yFrom() - cam.y);
        blockFlashes(r, now, cam, pal);
        // Al terminar, el plano se queda arriba y se funde con env (antes desaparecía de golpe).
        sheet(x0, z0, x1, z1, h, pal[2], 0.16f * env, 0.2f);
        dots(x0, z0, r.side, h + 0.002f, pal[0], 0.6f * env);
        frame(x0, z0, x1, z1, h + 0.004f, pal, env);
        curtain(x0, z0, x1, z1, h, bottom, pal, env);
    }

    /**
     * Destello de cada bloque al aparecer: una cáscara clara un pelo más grande que el bloque que se apaga en
     * {@link #BLOCK_FLASH_S}. Tapa el salto de «no está» a «está» (lo que el usuario veía trabado) en las tres variantes.
     * Purga aquí los anotados que ya se apagaron.
     */
    private static void blockFlashes(CapsuleRevealClient.Reveal r, double now, Vec3 cam, int[] pal) {
        var pos = r.recentPos;
        var at = r.recentAt;
        int old = 0;
        while (old < at.size() && now - at.getDouble(old) > BLOCK_FLASH_S) old++;
        if (old > 0) { pos.removeElements(0, old); at.removeElements(0, old); }
        float g = 0.012f;
        for (int i = 0; i < pos.size(); i++) {
            double k = (now - at.getDouble(i)) / BLOCK_FLASH_S;
            // Tenue y con poco bloom: en un suelo de 23x23 aparecen cientos a la vez y, con 0,6 y las seis caras, se sumaban
            // en un bloque cian macizo con shaderpack (secuencia del 2026-11-29).
            float a = (float) ((1.0 - k) * (1.0 - k)) * 0.3f;
            if (a <= 0.01f) continue;
            long l = pos.getLong(i);
            int bx = net.minecraft.core.BlockPos.getX(l), by = net.minecraft.core.BlockPos.getY(l), bz = net.minecraft.core.BlockPos.getZ(l);
            int ly = by - r.min.getY(), cx = bx - r.min.getX(), cz = bz - r.min.getZ();
            if (ly < 0 || ly >= r.side) continue;
            var mask = r.mask[ly];
            int c0 = cx * 64 + cz;
            float x0 = (float) (bx - cam.x) - g, y0 = (float) (by - cam.y) - g, z0 = (float) (bz - cam.z) - g;
            float x1 = x0 + 1 + 2 * g, y1 = y0 + 1 + 2 * g, z1 = z0 + 1 + 2 * g;
            int c = pal[0];
            // Arriba siempre (la capa de encima aún no está); lados solo hacia fuera de la capa: entre vecinos se solaparían.
            hquad(x0, z0, x1, z1, y1, c, a, 0.15f);
            if (cz == 0 || !mask.get(c0 - 1)) zquad(x0, x1, y0, y1, z0, c, a * 0.7f, 0.1f);
            if (cz == 63 || !mask.get(c0 + 1)) zquad(x0, x1, y0, y1, z1, c, a * 0.7f, 0.1f);
            if (cx == 0 || !mask.get(c0 - 64)) xquad(z0, z1, y0, y1, x0, c, a * 0.7f, 0.1f);
            if (cx == 63 || !mask.get(c0 + 64)) xquad(z0, z1, y0, y1, x1, c, a * 0.7f, 0.1f);
        }
    }

    /** Lámina translúcida que cubre la planta de la zona. */
    private static void sheet(float x0, float z0, float x1, float z1, float y, int rgb, float a, float bloom) {
        hquad(x0, z0, x1, z1, y, rgb, a, bloom);
    }

    /** Retícula de puntos (2×2 texels) en cada cruce interior de la rejilla de bloques: la «retícula» de las máquinas. */
    private static void dots(float x0, float z0, int side, float y, int rgb, float a) {
        float d = TX;
        for (int i = 1; i < side; i++) {
            for (int j = 1; j < side; j++) {
                float cx = x0 + i, cz = z0 + j;
                hquad(cx - d, cz - d, cx + d, cz + d, y, rgb, a, 0.6f);
            }
        }
    }

    /** Marco de 2 texels por dentro del borde: filo claro por fuera y el tono medio por dentro. */
    private static void frame(float x0, float z0, float x1, float z1, float y, int[] pal, float env) {
        float w = TX;
        ring(x0, z0, x1, z1, y, w, pal[0], 0.95f * env, 1f);
        ring(x0 + w, z0 + w, x1 - w, z1 - w, y, w, pal[1], 0.85f * env, 0.8f);
    }

    /** Banda rectangular de grosor {@code w} por dentro del rectángulo. */
    private static void ring(float x0, float z0, float x1, float z1, float y, float w, int rgb, float a, float bloom) {
        hquad(x0, z0, x1, z0 + w, y, rgb, a, bloom);
        hquad(x0, z1 - w, x1, z1, y, rgb, a, bloom);
        hquad(x0, z0 + w, x0 + w, z1 - w, y, rgb, a, bloom);
        hquad(x1 - w, z0 + w, x1, z1 - w, y, rgb, a, bloom);
    }

    /** Franjas en las cuatro paredes de la zona justo bajo el plano: tres escalones de 2 texels que se apagan hacia abajo. */
    private static void curtain(float x0, float z0, float x1, float z1, float h, float bottom, int[] pal, float env) {
        float band = 2 * TX;
        float[] alpha = {0.55f, 0.32f, 0.16f};
        for (int i = 0; i < 3; i++) {
            float top = h - i * band, lo = Math.max(bottom, top - band);
            if (lo >= top) break;
            int c = i == 0 ? pal[0] : pal[1];
            float a = alpha[i] * env;
            zquad(x0, x1, lo, top, z0, c, a, 0.5f);
            zquad(x0, x1, lo, top, z1, c, a, 0.5f);
            xquad(z0, z1, lo, top, x0, c, a, 0.5f);
            xquad(z0, z1, lo, top, x1, c, a, 0.5f);
        }
    }

    // ------------------------------------------------------------------ primitivas

    private static void hquad(float x0, float z0, float x1, float z1, float y, int rgb, float a, float bloom) {
        put(x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1, rgb, a, bloom);
    }

    /** Quad vertical en un plano de z constante. */
    private static void zquad(float x0, float x1, float y0, float y1, float z, int rgb, float a, float bloom) {
        put(x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z, rgb, a, bloom);
    }

    /** Quad vertical en un plano de x constante. */
    private static void xquad(float z0, float z1, float y0, float y1, float x, int rgb, float a, float bloom) {
        put(x, y0, z0, x, y0, z1, x, y1, z1, x, y1, z0, rgb, a, bloom);
    }

    private static void put(float ax, float ay, float az, float bx, float by, float bz,
                            float cx, float cy, float cz, float dx, float dy, float dz, int rgb, float a, float bloom) {
        if (size + 17 > data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
        float[] q = data;
        int o = size;
        q[o] = ax; q[o + 1] = ay; q[o + 2] = az;
        q[o + 3] = bx; q[o + 4] = by; q[o + 5] = bz;
        q[o + 6] = cx; q[o + 7] = cy; q[o + 8] = cz;
        q[o + 9] = dx; q[o + 10] = dy; q[o + 11] = dz;
        q[o + 12] = ((rgb >> 16) & 0xFF) / 255f;
        q[o + 13] = ((rgb >> 8) & 0xFF) / 255f;
        q[o + 14] = (rgb & 0xFF) / 255f;
        q[o + 15] = a;
        q[o + 16] = bloom;
        size += 17;
    }

    /** [filo claro, tono medio, relleno] a partir del color del metal de la cápsula. */
    private static int[] palette(int tier) {
        int rgb = CapsuleTier.byOrdinal(tier).rgb;
        return new int[]{lighten(rgb, 0.45f), rgb, rgb};
    }

    private static int lighten(int rgb, float k) {
        int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        r = (int) Mth.lerp(k, r, 255); g = (int) Mth.lerp(k, g, 255); b = (int) Mth.lerp(k, b, 255);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Fundido continuo con suavizado (smoothstep). Se llamaba en escalones de a tercios por el pixel art de P4.1; el
     * usuario lo vio «lento y trabado» (2026-11-29) y pidió que fluyera: la forma sigue en la rejilla de texels, la
     * opacidad ya no.
     */
    private static float steps(double v) {
        if (v <= 0) return 0f;
        double x = Math.min(1.0, v);
        return (float) (x * x * (3.0 - 2.0 * x));
    }
}
