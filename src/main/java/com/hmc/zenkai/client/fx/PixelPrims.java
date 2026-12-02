package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.compose.AuraComposeShaders;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxFrameQueue;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxTuning;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.feature.technique.vfx.PixelPrimSpec;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/**
 * Primitivas pixeladas (P4.1, 2026-11-29): anillo, trazo y disco ENCAJADOS EN UNA REJILLA DE TEXELS, del color del aura, dentro de
 * la cola diferida del ki ({@link KiVfxFrameQueue}: mundo + bloom, también con shaderpack). Las dispara
 * {@code PixelPrimsPacket} desde un efecto de {@code zenkai_vfx_effects/} con lista {@code primitives}.
 * <p>
 * POR QUÉ GEOMETRÍA Y NO UN SHADER: cada primitiva se rasteriza en la CPU sobre su propio plano en celdas de {@code texel} bloques
 * y se emite un quad por TRAMO de fila (anillo de radio 1,5 a 1/16 ≈ 100 quads). El borde es duro por construcción (no hay medio
 * píxel posible: las aristas caen en la rejilla) y usa el RenderType de cintas que ya va por la cola, así que no depende de que
 * compile otro shader ni de cómo lo trate un shaderpack. La rejilla del eje {@code view} gira con la cámara: los píxeles quedan
 * alineados con la pantalla.
 * <p>
 * Reloj: {@link PostFx#clock()} (se para en pausa y obedece a {@link PostFx#slowMotion}). La opacidad baja en tres escalones en la
 * segunda mitad de la vida (sin degradado continuo, como el humo). Opción {@code fx.pixel_prims}; con {@code fx.quality} Apagada no
 * se dibuja nada y en Baja el tope de primitivas vivas baja a la mitad.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class PixelPrims {
    private PixelPrims() {}

    private static final int MAX_LIVE = 256;

    /** Una primitiva viva. Posición: fija ({@code px,py,pz}) o pegada a la entidad {@code anchorId} según {@code spec.anchor}. */
    private static final class Live {
        PixelPrimSpec spec;
        double px, py, pz;
        float dx, dy, dz;
        int anchorId;
        double start;
        float life, rFrom, rTo, angle;
        int rgb;
    }

    private static final List<Live> LIVE = new ArrayList<>();

    /** Búfer plano de quads (16 floats: 4 vértices + rgba), reutilizado entre fotogramas; la tarea de la cola lo lee dos veces. */
    private static final class Quads {
        float[] data = new float[16 * 512];
        int size;

        void reset() { size = 0; }

        int grow() {
            if (size + 16 > data.length) data = java.util.Arrays.copyOf(data, data.length * 2);
            int o = size;
            size += 16;
            return o;
        }
    }

    private static final Quads QUADS = new Quads();

    public static int liveCount() { return LIVE.size(); }

    public static void clear() { LIVE.clear(); }

    private static int cap() {
        return ClientConfig.fxQuality() == EffectsQuality.LOW ? MAX_LIVE / 2 : MAX_LIVE;
    }

    public static boolean enabled() {
        return ClientConfig.fxPixelPrims() && ClientConfig.fxQuality() != EffectsQuality.OFF;
    }

    /** Dispara las primitivas de un efecto. {@code rgb} = color del aura del atacante; {@code level} = nivel de carga (0 = ninguno). */
    public static void spawn(List<PixelPrimSpec> specs, double x, double y, double z, float dx, float dy, float dz,
                             int rgb, int anchorId, int level) {
        if (!enabled()) return;
        double now = PostFx.clock();
        int seed = (int) (now * 997) ^ anchorId * 31;
        for (PixelPrimSpec s : specs) {
            int count = Math.max(1, Math.round(s.count() + s.countPerLevel() * level));
            float life = s.life() * Math.max(0.5f, 1f - s.lifePerLevel() * level);
            float rMul = 1f + s.radiusPerLevel() * level;
            for (int i = 0; i < count && LIVE.size() < cap(); i++) {
                Live l = new Live();
                l.spec = s;
                l.px = x; l.py = y; l.pz = z;
                l.dx = dx; l.dy = dy; l.dz = dz;
                l.anchorId = anchorId;
                l.start = now + i * s.delay();
                l.life = life;
                l.rFrom = s.radiusFrom() * rMul;
                l.rTo = s.radiusTo() * rMul;
                // Trazos repartidos por la vuelta con un poco de azar (estable por disparo, no por fotograma).
                l.angle = (i + 0.35f * hash(seed, i)) * Mth.TWO_PI / count;
                l.rgb = s.color() == PixelPrimSpec.AURA ? rgb : s.color();
                LIVE.add(l);
            }
        }
    }

    private static float hash(int seed, int i) {
        int h = seed * 374761393 + i * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        return ((h ^ (h >>> 16)) & 0xFFFF) / 65535f;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { LIVE.clear(); benchHold(0, null); }

    // ── Banco de VFX (preset p41 del puente): emisores que se repiten solos ──
    private static int benchCount;
    private static Vec3 benchAt;
    private static double benchNext;

    /** Solo para el banco: {@code count} emisores repetidos alrededor de {@code at} (0 = parar). */
    public static void benchHold(int count, Vec3 at) {
        benchCount = Math.max(0, count);
        benchAt = at;
        benchNext = 0;
        if (benchCount == 0) LIVE.clear();
    }

    private static void tickBench() {
        if (benchCount <= 0 || benchAt == null) return;
        double now = PostFx.clock();
        if (now < benchNext) return;
        benchNext = now + 0.4;
        var charge = com.hmc.zenkai.feature.technique.vfx.ZenkaiVfxRegistry.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "physical_charge/heavy_blow_level"));
        var fin = com.hmc.zenkai.feature.technique.vfx.ZenkaiVfxRegistry.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "physical_impact/combo_finisher"));
        if (charge == null || fin == null) return;
        for (int i = 0; i < benchCount; i++) {
            double a = i * Mth.TWO_PI / benchCount;
            double x = benchAt.x + Math.cos(a) * 3, y = benchAt.y + (i % 3) * 0.6 - 0.6, z = benchAt.z + Math.sin(a) * 3;
            spawn((i & 1) == 0 ? charge.primitives() : fin.primitives(), x, y, z, 0f, 0f, 1f, 0x3FA9FF, -1, 4);
        }
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        tickBench();
        if (LIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !enabled()) { LIVE.clear(); return; }
        double now = PostFx.clock();
        LIVE.removeIf(l -> now - l.start > l.life);
        if (LIVE.isEmpty()) return;

        Camera camera = e.getCamera();
        Vec3 cam = camera.getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        Vector3f left = camera.getLeftVector(), up = camera.getUpVector();

        // Fuera de la tarea (corre dos veces: mundo y bloom): se resuelve aquí cada instante en UN búfer plano de floats que se
        // reutiliza entre fotogramas (16 por quad). Con un float[] por quad, 250 primitivas costaban ~1,5 ms de CPU en el banco.
        QUADS.reset();
        for (Live l : LIVE) {
            double age = now - l.start;
            if (age < 0) continue;
            emit(l, (float) (age / l.life), age, mc, cam, pt, left, up, QUADS);
        }
        if (QUADS.size == 0) return;
        final float[] qa = QUADS.data;
        final int qn = QUADS.size;
        KiVfxFrameQueue.submit(e.getPoseStack(), Vec3.ZERO, (ps, buf) -> {
            float w = KiVfxFrameQueue.bloomPass() ? KiVfxTuning.get(KiVfxTuning.Param.PX_BLOOM, (com.hmc.zenkai.feature.technique.KiTechniqueType) null) : 1f;
            if (w <= 0.004f) return;
            VertexConsumer vc = buf.getBuffer(AuraComposeShaders.ribbons());
            Matrix4f m = ps.last().pose();
            for (int o = 0; o < qn; o += 16) {
                float r = qa[o + 12], g = qa[o + 13], b = qa[o + 14], a = qa[o + 15] * w;
                vc.addVertex(m, qa[o], qa[o + 1], qa[o + 2]).setColor(r, g, b, a);
                vc.addVertex(m, qa[o + 3], qa[o + 4], qa[o + 5]).setColor(r, g, b, a);
                vc.addVertex(m, qa[o + 6], qa[o + 7], qa[o + 8]).setColor(r, g, b, a);
                vc.addVertex(m, qa[o + 9], qa[o + 10], qa[o + 11]).setColor(r, g, b, a);
            }
            buf.endBatch(AuraComposeShaders.ribbons());
        });
    }

    /** Centro de la primitiva relativo a la cámara, o null si su ancla ya no existe. */
    private static Vec3 center(Live l, Minecraft mc, float pt) {
        PixelPrimSpec s = l.spec;
        Vec3 base = new Vec3(l.px, l.py, l.pz);
        if (s.anchor() != PixelPrimSpec.Anchor.NONE && l.anchorId >= 0) {
            Entity ent = mc.level.getEntity(l.anchorId);
            if (ent == null) return null;
            Vec3 pos = ent.getPosition(pt);
            float yaw = (ent instanceof net.minecraft.world.entity.LivingEntity le
                    ? Mth.rotLerp(pt, le.yBodyRotO, le.yBodyRot) : ent.getYRot()) * Mth.DEG_TO_RAD;
            double fx = -Mth.sin(yaw), fz = Mth.cos(yaw);   // delante del cuerpo
            double rx = -Mth.cos(yaw), rz = -Mth.sin(yaw);  // su lado derecho
            float h = ent.getBbHeight();
            base = switch (s.anchor()) {
                // Puño derecho de la pose de carga (cintura girada atrás, puño junto a la cadera).
                case FIST_RIGHT -> pos.add(rx * 0.4 - fx * 0.2, h * 0.47, rz * 0.4 - fz * 0.2);
                case CHEST -> pos.add(fx * 0.3, h * 0.62, fz * 0.3);
                default -> pos;
            };
        }
        if (s.offset() != 0f) base = base.add(l.dx * s.offset(), l.dy * s.offset(), l.dz * s.offset());
        return base;
    }

    private static void emit(Live l, float k, double age, Minecraft mc, Vec3 cam, float pt, Vector3f left, Vector3f up,
                             Quads out) {
        PixelPrimSpec s = l.spec;
        Vec3 c = center(l, mc, pt);
        if (c == null) return;
        float ox = (float) (c.x - cam.x), oy = (float) (c.y - cam.y), oz = (float) (c.z - cam.z);

        // Base del plano (u, v).
        float ux, uy, uz, vx, vy, vz;
        switch (s.axis()) {
            case UP -> { ux = 1; uy = 0; uz = 0; vx = 0; vy = 0; vz = 1; }
            case LOOK -> {
                float nx = l.dx, ny = l.dy, nz = l.dz;
                float nl = Mth.sqrt(nx * nx + ny * ny + nz * nz);
                if (nl < 1.0e-4f) { nx = 0; ny = 1; nz = 0; } else { nx /= nl; ny /= nl; nz /= nl; }
                // u = n × arriba (o × x si la dirección es vertical); v = u × n.
                float ax = 0, ay = 1, az = 0;
                if (Math.abs(ny) > 0.95f) { ax = 1; ay = 0; }
                ux = ny * az - nz * ay; uy = nz * ax - nx * az; uz = nx * ay - ny * ax;
                float ul = Mth.sqrt(ux * ux + uy * uy + uz * uz);
                ux /= ul; uy /= ul; uz /= ul;
                vx = uy * nz - uz * ny; vy = uz * nx - ux * nz; vz = ux * ny - uy * nx;
            }
            default -> { ux = left.x(); uy = left.y(); uz = left.z(); vx = up.x(); vy = up.y(); vz = up.z(); }
        }

        float t = s.texel() * KiVfxTuning.get(KiVfxTuning.Param.PX_TEXEL, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
        t = Math.max(1f / 64f, t);
        boolean implode = l.rTo < l.rFrom;
        // Implosión: acelera al final (se lo traga el puño); explosión: frena al final.
        float e = implode ? k * k : 1f - (1f - k) * (1f - k);
        float r = Mth.lerp(e, l.rFrom, l.rTo);
        // Opacidad: entera la primera mitad y luego tres escalones (pixel art: nada de degradado continuo).
        float fade = Math.min(1f, (1f - k) * 2f);
        float alpha = s.alpha() * KiVfxTuning.get(KiVfxTuning.Param.PX_ALPHA, (com.hmc.zenkai.feature.technique.KiTechniqueType) null)
                * (float) Math.ceil(fade * 3f) / 3f;
        if (alpha <= 0.01f) return;
        float cr = ((l.rgb >> 16) & 0xFF) / 255f, cg = ((l.rgb >> 8) & 0xFF) / 255f, cb = (l.rgb & 0xFF) / 255f;
        float lift = KiVfxTuning.get(KiVfxTuning.Param.PX_CORE, (com.hmc.zenkai.feature.technique.KiTechniqueType) null);
        float[] col = {cr, cg, cb, alpha};
        float[] core = {Mth.lerp(lift, cr, 1f), Mth.lerp(lift, cg, 1f), Mth.lerp(lift, cb, 1f), alpha};
        Plane p = new Plane(ox, oy, oz, ux, uy, uz, vx, vy, vz, t);

        switch (s.type()) {
            case RING -> {
                float w = Math.max(t, snap(s.width(), t));
                ring(p, r, w, col, out);
                if (s.core() > 0f) ring(p, r, Math.max(t, snap(w * s.core(), t)), core, out);
            }
            case DISC -> {
                ring(p, r, -1f, col, out);
                // El disco interior es lo que más se lee de noche: blanco con alfa de escalón salía gris. Un poco más blanco y
                // más opaco que el resto de franjas interiores (2026-12-01, pedido del usuario: «aclaralo un poco»).
                if (s.core() > 0f) {
                    float hot = Mth.lerp(0.5f, lift, 1f);
                    float[] discCore = {Mth.lerp(hot, cr, 1f), Mth.lerp(hot, cg, 1f), Mth.lerp(hot, cb, 1f), Math.min(1f, alpha + 0.2f)};
                    ring(p, r * s.core(), -1f, discCore, out);
                }
            }
            case STREAK -> {
                float a = l.angle + (float) (s.spin() * Mth.DEG_TO_RAD * age);
                float len = s.length() * (implode ? Math.min(1f, 0.35f + r / Math.max(0.01f, l.rFrom)) : 1f);
                float r0 = Math.max(0f, r), r1 = r0 + len;
                streak(p, Mth.cos(a), Mth.sin(a), r0, r1, Math.max(t, snap(s.width(), t)), s.core() > 0f ? core : col, out);
            }
        }
    }

    private static float snap(float v, float t) { return Math.round(v / t) * t; }

    /** Plano de la primitiva: centro relativo a la cámara, ejes u/v unitarios y lado de celda. */
    private record Plane(float ox, float oy, float oz, float ux, float uy, float uz, float vx, float vy, float vz, float t) {
        void quad(float x0, float x1, float y0, float y1, float[] col, Quads out) {
            int o = out.grow();
            float[] q = out.data;
            put(q, o, x0, y0); put(q, o + 3, x1, y0); put(q, o + 6, x1, y1); put(q, o + 9, x0, y1);
            q[o + 12] = col[0]; q[o + 13] = col[1]; q[o + 14] = col[2]; q[o + 15] = col[3];
        }

        private void put(float[] q, int i, float x, float y) {
            q[i] = ox + ux * x + vx * y;
            q[i + 1] = oy + uy * x + vy * y;
            q[i + 2] = oz + uz * x + vz * y;
        }
    }

    /**
     * Anillo de radio medio {@code r} y grosor {@code w} (w &lt; 0 = disco de radio r), fila a fila: en cada fila de celdas se
     * calcula analíticamente qué celdas tienen el CENTRO dentro y se emite un quad por tramo (dos tramos por fila en el anillo).
     */
    private static void ring(Plane p, float r, float w, float[] col, Quads out) {
        float t = p.t();
        float rOut = w < 0 ? r : r + w * 0.5f;
        float rIn = w < 0 ? -1f : r - w * 0.5f;
        if (rOut < t * 0.5f) return;
        int rows = (int) Math.ceil(rOut / t);
        for (int j = -rows; j < rows; j++) {
            float y = (j + 0.5f) * t;
            float yy = y * y;
            if (yy > rOut * rOut) continue;
            float xOut = Mth.sqrt(rOut * rOut - yy);
            int iOut = (int) Math.floor(xOut / t - 0.5f);   // última celda (lado +) con el centro dentro
            if (iOut < 0) continue;
            float y0 = j * t, y1 = y0 + t;
            if (rIn <= 0f || yy >= rIn * rIn) {
                p.quad(-(iOut + 1) * t, (iOut + 1) * t, y0, y1, col, out);
                continue;
            }
            float xIn = Mth.sqrt(rIn * rIn - yy);
            int iIn = (int) Math.ceil(xIn / t - 0.5f);       // primera celda (lado +) fuera del hueco
            if (iIn > iOut) continue;
            p.quad(iIn * t, (iOut + 1) * t, y0, y1, col, out);
            p.quad(-(iOut + 1) * t, -iIn * t, y0, y1, col, out);
        }
    }

    /** Trazo radial de r0 a r1 en la dirección (cx, cy) del plano, en escalera de celdas (sin diagonales suaves). */
    private static void streak(Plane p, float cx, float cy, float r0, float r1, float w, float[] col, Quads out) {
        float t = p.t();
        int cells = Math.max(1, Math.round(w / t));
        if (cells % 2 == 0) cells++; // impar: el trazo queda centrado en su celda y sus bordes caen en la rejilla
        float half = cells * t * 0.5f;
        int lastI = Integer.MIN_VALUE, lastJ = Integer.MIN_VALUE;
        float step = t * 0.5f;
        for (float d = r0; d <= r1; d += step) {
            int i = (int) Math.floor(cx * d / t), j = (int) Math.floor(cy * d / t);
            if (i == lastI && j == lastJ) continue;
            lastI = i; lastJ = j;
            float x = (i + 0.5f) * t, y = (j + 0.5f) * t;
            p.quad(x - half, x + half, y - half, y + half, col, out);
        }
    }
}
