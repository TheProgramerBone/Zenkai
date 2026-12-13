package com.hmc.zenkai.client.render_and_model_entities.blockentity;

import com.hmc.zenkai.Zenkai;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import com.hmc.zenkai.feature.telemetry.MonitorLayout;

/**
 * Monitores pintados en los bloques (P6.5): la g de la consola de gravedad y el % de la cámara de contención, dibujados
 * a la RESOLUCIÓN DE LA TEXTURA (un texel de la textura 2x = 1/32 de bloque) con un atlas de glifos propio
 * ({@code machine_monitor_glyphs.png}, tools/gen_machine_monitor_glyphs.py). Un quad por glifo, no por píxel.
 *
 * POR QUÉ ASÍ:
 *   - RenderType.text: prueba de profundidad como un cartel de vanilla (NO se ve a través de los bloques, que es el
 *     fallo del plan) y luz plena (la pantalla brilla sin depender de la luz del sitio). Con Iris pasa por su programa
 *     de texto, como los carteles.
 *   - Presupuesto: solo se pinta una cara que mira a la cámara, a menos de {@link #MAX_DIST} bloques, y como mucho
 *     {@link #MAX_PER_FRAME} monitores por fotograma entre las dos máquinas, LOS MÁS CERCANOS. Primero se probó un
 *     contador «los primeros que pidan»: con 45 cámaras a la vista, algunas de delante salían vacías y otras del fondo
 *     con la cifra (el orden de dibujo no es el de distancia; captura del puente). Ahora cada fotograma apunta las
 *     candidatas con su distancia y el siguiente pinta las más próximas: un fotograma de retraso, invisible. Más lejos los glifos de 1/32 de bloque ya
 *     no se distinguen; la textura base trae la pantalla vacía, así que de lejos se ve apagada y no con un dato falso.
 *
 * Las coordenadas de cada pantalla van en un {@link Plane}: origen en la esquina de arriba a la izquierda de la pintura
 * (texel 0,0 tal como la ve quien mira la cara), un eje por texel hacia la derecha y otro hacia abajo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MachineMonitor {
    private MachineMonitor() {}

    public static final ResourceLocation ATLAS =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "textures/block/machines/machine_monitor_glyphs.png");
    private static final float ATLAS_W = 128f, ATLAS_H = 8f, CELL = 8f;
    /** Alto de cada glifo en texeles. */
    public static final int GLYPH_H = 5;

    /** Índices del atlas: los define MonitorLayout (común), aquí solo se reexportan. */
    public static final int G_X = MonitorLayout.G_X, G_SPHERE = MonitorLayout.G_SPHERE, G_SOLID = MonitorLayout.G_SOLID;

    public static final double MAX_DIST = 24.0;
    public static final int MAX_PER_FRAME = 32;
    /** Separación sobre la cara para que no parpadee contra ella (una fracción de texel). */
    public static final float LIFT = 0.002f;

    /** Candidatas de este fotograma (clave de cara → distancia²) y las elegidas en el anterior. */
    private static final java.util.HashMap<Long, Double> candidates = new java.util.HashMap<>();
    private static final java.util.HashSet<Long> allowed = new java.util.HashSet<>();

    @SubscribeEvent
    public static void onFrameStart(RenderFrameEvent.Pre e) {
        allowed.clear();
        if (candidates.size() <= MAX_PER_FRAME) {
            allowed.addAll(candidates.keySet());
        } else {
            candidates.entrySet().stream().sorted(java.util.Map.Entry.comparingByValue())
                    .limit(MAX_PER_FRAME).forEach(en -> allowed.add(en.getKey()));
        }
        candidates.clear();
    }

    /** Clave de una cara de monitor: posición del bloque y un índice de cara (0, 1…) por máquina. */
    public static long key(net.minecraft.core.BlockPos pos, int face) { return pos.asLong() * 4 + face; }

    /**
     * Sin shaderpack, RenderType.text (sin sombreado por cara: el color sale tal cual). Con Iris + Complementary el programa
     * de texto lo trata como emisivo y lo BLANQUEA (el «63%» azul salía blanco, captura del puente 2026-11-29); como
     * entidad recortada con luz plena conserva el color del tipo de Ki. Los dos prueban profundidad: nunca a través de bloques.
     */
    public static RenderType renderType() {
        return com.hmc.zenkai.compat.IrisCompat.shaderPackActive()
                ? RenderType.entityCutoutNoCull(ATLAS) : RenderType.text(ATLAS);
    }

    /**
     * ¿Se pinta este monitor en este fotograma? Cara de frente a la cámara (normal en espacio de mundo), dentro de la
     * distancia y entre las {@link #MAX_PER_FRAME} más cercanas del fotograma anterior (ver onFrameStart).
     */
    public static boolean allow(long key, Vec3 faceCenter, Vector3f worldNormal) {
        // En el pase de sombras del shaderpack no se pinta (una sombra de glifos no aporta) ni cuenta como candidata.
        if (com.hmc.zenkai.compat.IrisCompat.renderingShadowPass()) return false;
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double dx = cam.x - faceCenter.x, dy = cam.y - faceCenter.y, dz = cam.z - faceCenter.z;
        double d2 = dx * dx + dy * dy + dz * dz;
        if (d2 > MAX_DIST * MAX_DIST) return false;
        if (dx * worldNormal.x() + dy * worldNormal.y() + dz * worldNormal.z() <= 0) return false;
        candidates.put(key, d2);
        return allowed.contains(key);
    }

    public static int width(int glyph) { return MonitorLayout.width(glyph); }

    /**
     * Plano de una pantalla: punto(tx, ty) = origen + u·tx + v·ty, en el espacio de la pose; {@code n} es la normal
     * hacia fuera (la usa el render de entidad con shaderpack; el de texto la ignora).
     */
    public record Plane(com.mojang.blaze3d.vertex.PoseStack.Pose pose, Vector3f o, Vector3f u, Vector3f v, Vector3f n) {
        Matrix4f m() { return pose.pose(); }

        Vector3f at(float tx, float ty) {
            return new Vector3f(o).add(u.x() * tx, u.y() * tx, u.z() * tx).add(v.x() * ty, v.y() * ty, v.z() * ty);
        }
    }

    /** Un glifo con su esquina de arriba a la izquierda en el texel (tx, ty). */
    public static void glyph(VertexConsumer vc, Plane p, int glyph, int tx, int ty, int argb) {
        int w = width(glyph);
        float u0 = glyph * CELL / ATLAS_W, u1 = (glyph * CELL + w) / ATLAS_W, v1 = GLYPH_H / ATLAS_H;
        quad(vc, p, tx, ty, tx + w, ty + GLYPH_H, u0, 0f, u1, v1, argb);
    }

    /** Fila de glifos desde el texel (tx, ty). */
    public static void text(VertexConsumer vc, Plane p, int[] glyphs, int tx, int ty, int gap, int argb) {
        int x = tx;
        for (int g : glyphs) {
            glyph(vc, p, g, x, ty, argb);
            x += width(g) + gap;
        }
    }

    /** Rectángulo lleno de {@code w}×{@code h} texeles (barras y medidores). */
    public static void rect(VertexConsumer vc, Plane p, int tx, int ty, int w, int h, int argb) {
        if (w <= 0 || h <= 0) return;
        float u0 = G_SOLID * CELL / ATLAS_W + 0.5f / ATLAS_W, u1 = (G_SOLID * CELL + 7.5f) / ATLAS_W;
        quad(vc, p, tx, ty, tx + w, ty + h, u0, 0.5f / ATLAS_H, u1, 7.5f / ATLAS_H, argb);
    }

    private static void quad(VertexConsumer vc, Plane p, float x0, float y0, float x1, float y1,
                             float u0, float v0, float u1, float v1, int argb) {
        Vector3f a = p.at(x0, y0), b = p.at(x0, y1), c = p.at(x1, y1), d = p.at(x1, y0);
        // Overlay y normal solo existen en el formato de entidad; en el de texto BufferBuilder los ignora.
        int light = LightTexture.FULL_BRIGHT, ov = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        Vector3f n = p.n();
        vc.addVertex(p.m(), a.x(), a.y(), a.z()).setColor(argb).setUv(u0, v0).setOverlay(ov).setLight(light).setNormal(p.pose(), n.x(), n.y(), n.z());
        vc.addVertex(p.m(), b.x(), b.y(), b.z()).setColor(argb).setUv(u0, v1).setOverlay(ov).setLight(light).setNormal(p.pose(), n.x(), n.y(), n.z());
        vc.addVertex(p.m(), c.x(), c.y(), c.z()).setColor(argb).setUv(u1, v1).setOverlay(ov).setLight(light).setNormal(p.pose(), n.x(), n.y(), n.z());
        vc.addVertex(p.m(), d.x(), d.y(), d.z()).setColor(argb).setUv(u1, v0).setOverlay(ov).setLight(light).setNormal(p.pose(), n.x(), n.y(), n.z());
    }
}
