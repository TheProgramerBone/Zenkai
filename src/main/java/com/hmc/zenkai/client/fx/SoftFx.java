package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.compose.AuraComposeShaders;
import com.hmc.zenkai.client.render_and_model_entities.kivfx.KiVfxFrameQueue;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

/**
 * Efectos cortos de ki hechos de luz suave (lenguas, aros, cintas que se funden en los bordes), por la cola diferida del ki: entran
 * en su orden y en su bloom. El tiempo es el de {@link PostFx#clock()}, así que obedecen a la cámara lenta de {@code /zkvfx}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SoftFx {
    private SoftFx() {}

    private static final int MAX = 48;
    /** Con la cámara dentro, un efecto no puede llenar la pantalla. */
    private static final float NEAR_FADE = 1.6f;

    /** {@code age} en segundos. Se llama dos veces por fotograma (mundo y bloom): no puede tener efectos laterales. */
    public interface Painter { void paint(Brush b, float age); }

    private record Fx(Vec3 at, float reach, double start, float life, Painter painter) {}

    private static final List<Fx> LIVE = new ArrayList<>();

    /** {@code reach}: su tamaño en bloques. Visto desde más cerca que eso se atenúa: quien lo recibe tiene que seguir viendo. */
    public static void add(Vec3 at, float reach, double delay, float life, Painter painter) {
        if (LIVE.size() >= MAX) LIVE.remove(0);
        LIVE.add(new Fx(at, reach, PostFx.clock() + delay, life, painter));
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { LIVE.clear(); }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone e) { LIVE.clear(); }

    /** Antes del stage en que KiVfxBloomPipeline vacía la cola, como KiBeamAfterglow. */
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || LIVE.isEmpty()) return;
        if (Minecraft.getInstance().level == null) { LIVE.clear(); return; }
        double now = PostFx.clock();
        LIVE.removeIf(f -> now - f.start() > f.life());
        Vec3 cam = e.getCamera().getPosition();
        for (Fx f : LIVE) {
            if (now < f.start()) continue;
            float k = Mth.clamp((float) f.at().distanceTo(cam) / Math.max(0.1f, f.reach() * 1.8f), 0.2f, 1f);
            paint(f.at(), cam, (float) (now - f.start()), k * k, f.painter());
        }
    }

    /** Encola un dibujo suelto de este fotograma (lo que ya tiene quien lo siga, como la boca de un haz). */
    public static void paint(Vec3 at, Vec3 cam, float age, float opacity, Painter painter) {
        paint(at.subtract(cam), cam, painter, age, opacity);
    }

    /** Lo pegado al suelo: antes que cualquier haz. Ordenado por su centro, el hollín se pintaba ENCIMA del ki que lo tapaba. */
    public static void paintGround(Vec3 cam, float age, Painter painter) {
        paint(new Vec3(0, 4096, 0), cam, painter, age, 1f);
    }

    private static void paint(Vec3 order, Vec3 cam, Painter painter, float age, float opacity) {
        KiVfxFrameQueue.submit(new PoseStack(), order, (ps, buf) -> {
            VertexConsumer vc = buf.getBuffer(AuraComposeShaders.ribbons());
            painter.paint(new Brush(vc, ps.last().pose(), cam, opacity, KiVfxFrameQueue.bloomPass()), age);
            buf.endBatch(AuraComposeShaders.ribbons());
        });
    }

    public static float[] rgb(int c) { return new float[]{((c >> 16) & 0xFF) / 255f, ((c >> 8) & 0xFF) / 255f, (c & 0xFF) / 255f}; }

    public static float[] pale(float[] c, float k) {
        return new float[]{Mth.lerp(k, c[0], 1f), Mth.lerp(k, c[1], 1f), Mth.lerp(k, c[2], 1f)};
    }

    /** Dos perpendiculares a {@code dir}. */
    public static Vec3[] basis(Vec3 dir) {
        Vec3 side = dir.cross(Math.abs(dir.y) < 0.95 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0)).normalize();
        return new Vec3[]{side, side.cross(dir).normalize()};
    }

    public static float hash(int seed, int i) {
        int h = seed * 73856093 ^ i * 19349663;
        h = (h ^ h >>> 13) * 0x5bd1e995;
        return ((h ^ h >>> 15) & 0xFFFF) / 65535f;
    }

    /** Pinceles en coordenadas de MUNDO. */
    public static final class Brush {
        private final VertexConsumer vc;
        private final Matrix4f m;
        private final Vec3 cam;
        private final float opacity;
        public final boolean bloom;

        private Brush(VertexConsumer vc, Matrix4f m, Vec3 cam, float opacity, boolean bloom) {
            this.vc = vc;
            this.m = m;
            this.cam = cam;
            this.opacity = opacity;
            this.bloom = bloom;
        }

        /** Vértice tal cual, para mallas propias (onda y marca del suelo). */
        public void vertex(double x, double y, double z, float[] c, float a) {
            vc.addVertex(m, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z)).setColor(c[0], c[1], c[2], Mth.clamp(a * opacity, 0f, 1f));
        }

        private void vertex(Vec3 p, float[] c, float a) {
            float near = Mth.clamp((float) p.distanceTo(cam) / NEAR_FADE - 0.25f, 0f, 1f);
            vertex(p.x, p.y, p.z, c, a * near * (bloom ? 0.6f : 1f));
        }

        /** Cinta de cara a la cámara: opaca en el eje y nula en los bordes. {@code w} = medio ancho en cada punto. */
        public void ribbon(Vec3[] pts, float[] w, float[] c, float[] alpha) {
            Vec3[] side = new Vec3[pts.length];
            for (int i = 0; i < pts.length; i++) {
                Vec3 along = pts[Math.min(i + 1, pts.length - 1)].subtract(pts[Math.max(i - 1, 0)]);
                Vec3 s = along.cross(pts[i].subtract(cam));
                side[i] = s.lengthSqr() < 1.0e-9 ? new Vec3(0, 1, 0) : s.normalize();
            }
            for (int i = 0; i < pts.length - 1; i++) {
                for (int k = -1; k <= 1; k += 2) {
                    vertex(pts[i], c, alpha[i]);
                    vertex(pts[i].add(side[i].scale(k * w[i])), c, 0f);
                    vertex(pts[i + 1].add(side[i + 1].scale(k * w[i + 1])), c, 0f);
                    vertex(pts[i + 1], c, alpha[i + 1]);
                }
            }
        }

        /** Lengua de luz: nace estrecha, engorda y acaba en punta, con el corazón claro. */
        public void tongue(Vec3 from, Vec3 dir, float len, float width, float[] c, float alpha) {
            if (alpha <= 0.01f || len <= 0.01f) return;
            final int n = 7;
            Vec3[] pts = new Vec3[n];
            float[] w = new float[n], core = new float[n], a = new float[n], ca = new float[n];
            for (int i = 0; i < n; i++) {
                float t = i / (float) (n - 1);
                pts[i] = from.add(dir.scale(len * t));
                w[i] = width * Mth.sin(Mth.PI * (float) Math.pow(0.12 + 0.88 * t, 0.7));
                core[i] = w[i] * 0.45f;
                a[i] = alpha * (1f - 0.75f * t);
                ca[i] = alpha * (1f - t) * 0.9f;
            }
            ribbon(pts, w, c, a);
            ribbon(pts, core, pale(c, 0.75f), ca);
        }

        /** Aro en el plano (u, v), fundido por dentro y por fuera. */
        public void ring(Vec3 at, Vec3 u, Vec3 v, float r, float width, float[] c, float alpha) {
            if (alpha <= 0.01f || r <= 0.01f) return;
            int n = Mth.clamp(Math.round(16 + r * 6f), 20, 48);
            Vec3 d0 = u;
            for (int i = 1; i <= n; i++) {
                double ang = i * Math.PI * 2.0 / n;
                Vec3 d1 = u.scale(Math.cos(ang)).add(v.scale(Math.sin(ang)));
                float in = Math.max(0f, r - width);
                band(at, d0, d1, in, r, c, 0f, alpha);
                band(at, d0, d1, r, r + width * 0.5f, c, alpha, 0f);
                d0 = d1;
            }
        }

        private void band(Vec3 at, Vec3 d0, Vec3 d1, float r0, float r1, float[] c, float a0, float a1) {
            vertex(at.add(d0.scale(r0)), c, a0);
            vertex(at.add(d0.scale(r1)), c, a1);
            vertex(at.add(d1.scale(r1)), c, a1);
            vertex(at.add(d1.scale(r0)), c, a0);
        }
    }
}
