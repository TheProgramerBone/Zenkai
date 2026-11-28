package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.compat.IrisCompat;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Rayos del BLACK FLASH (2026-11-27, pedido del usuario junto a P4.6/P4.7). Referencia: el kokusen de Jujutsu Kaisen y sus
 * versiones de mod (cursedfate/JujutsuCraft en {@code mods de referencia/}): rayos NEGROS dentados con filo ROJO que saltan del
 * punto del golpe, sobre la marcha hacia delante, y que cambian de forma varias veces en una fracción de segundo.
 *
 * <ul>
 *   <li>Cintas dentadas orientadas a cámara: filo rojo debajo y núcleo negro encima, un pelo más cerca de la cámara (sin pelea
 *       de profundidad entre los dos).</li>
 *   <li>Mezcla ALFA, nunca aditiva: el negro tiene que TAPAR lo de detrás; aditivo, el negro no suma nada y desaparece. Por eso
 *       no van por la cola de ki ni por su bloom.</li>
 *   <li>La forma se re-sortea cada {@link #RESHAPE_S} (parpadeo de rayo) y el reloj es el de {@link PostFx} (se para en pausa).</li>
 *   <li>En el punto del golpe, una estrella de impacto negra con filo rojo y un anillo rojo que se abre ({@link #impactStar}),
 *       más las chispas rojas que manda el servidor ({@code BlackFlash.fx}; el núcleo y filo en pixel art se quitaron el 2026-11-27). Sin onda de choque
 *       (emborronaba los rayos) ni fotograma de pantalla (el usuario quería el visual del golpe, no un cambio de color).</li>
 * </ul>
 * Se dibuja en AFTER_PARTICLES; con shaderpack en AFTER_LEVEL (lo anterior al compuesto del pack se pierde), como MachRings.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class BlackFlashFx {
    private BlackFlashFx() {}

    private static final double LIFE_S = 0.45;
    private static final double RESHAPE_S = 0.09;
    private static final int BOLTS = 8;
    private static final int SEGMENTS = 10;
    /** Medio ancho de las cintas; en las primeras capturas (0,07/0,13) a 4 bloques se leían como hilos. */
    private static final float CORE_W = 0.10f, RIM_W = 0.17f;
    /** Estrella de impacto: vida, re-sorteo, picos y radio (bloques) del pico largo. */
    private static final double STAR_LIFE_S = 0.18, STAR_RESHAPE_S = 0.06;
    private static final int STAR_SPIKES = 14;
    private static final float STAR_R = 1.3f;
    /** Anillo rojo: vida, radio final (bloques, más el inicial de 0,3) y segmentos. */
    private static final double RING_LIFE_S = 0.3;
    private static final float RING_R = 2.6f;
    private static final int RING_SEGMENTS = 32;

    private record Flash(Vec3 pos, Vec3 dir, double start, long seed) {}

    private static final List<Flash> FLASHES = new ArrayList<>();

    /** Arranca un Black Flash en {@code pos}; {@code dir} = atacante → víctima (cero = rayos en cualquier dirección). */
    public static void start(Vec3 pos, Vec3 dir) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (FLASHES.size() > 8) FLASHES.remove(0);
        FLASHES.add(new Flash(pos, dir.lengthSqr() < 1.0e-6 ? Vec3.ZERO : dir.normalize(), PostFx.clock(),
                mc.level.random.nextLong()));
        // SIN fogonazo aditivo: se probó un ModParticles.impact rojo (capturas 2026-11-27) y era un disco enorme cuyo bloom,
        // compuesto encima de la escena, teñía de rosa los rayos negros. El rojo ya lo ponen el filo y las partículas del servidor.
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) { FLASHES.clear(); }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        RenderLevelStageEvent.Stage stage = IrisCompat.shaderPackActive()
                ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (e.getStage() != stage || FLASHES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { FLASHES.clear(); return; }
        if (IrisCompat.renderingShadowPass()) return;

        double now = PostFx.clock();
        Vec3 cam = e.getCamera().getPosition();
        PoseStack ps = e.getPoseStack();
        // Dibujo INMEDIATO con su propio BufferBuilder, no por el BufferSource compartido: con RenderType.debugQuads() el lote
        // no se vaciaba aquí y lo acababa volcando el bloom en su target (capturas 2026-11-27: rayos rosas difuminados, sin el
        // negro, y nítidos solo con fx.quality Apagada).
        BufferBuilder vc = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        Matrix4f m = ps.last().pose();
        for (Iterator<Flash> it = FLASHES.iterator(); it.hasNext(); ) {
            Flash f = it.next();
            double age = now - f.start();
            if (age > LIFE_S || age < 0) { it.remove(); continue; }
            float t = (float) (age / LIFE_S);
            // Crecen de golpe (primer 15 %) y se apagan en el último 40 %.
            float grow = Math.min(1f, t / 0.15f);
            float alpha = t < 0.6f ? 1f : 1f - (t - 0.6f) / 0.4f;
            int a = (int) (255 * alpha);
            if (a <= 4) continue;
            impactStar(vc, m, cam, f, age);
            RandomSource rng = RandomSource.create(f.seed() + (long) (age / RESHAPE_S) * 7919L);
            Vec3[][] bolts = new Vec3[BOLTS][];
            for (int b = 0; b < BOLTS; b++) bolts[b] = boltPoints(f, rng, grow);
            // Primero TODOS los filos y luego TODOS los núcleos: rayo a rayo, el filo rojo del siguiente tapaba el núcleo negro
            // del anterior y el conjunto se leía rojo oscuro (capturas 2026-11-27).
            for (Vec3[] pts : bolts) ribbon(vc, m, cam, pts, RIM_W, 0.0, 0xD0, 0x10, 0x1A, a);
            for (Vec3[] pts : bolts) ribbon(vc, m, cam, pts, CORE_W, 0.03, 0x05, 0x00, 0x02, a);
        }
        MeshData mesh = vc.build();
        if (mesh == null) return;
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        // El ColorModulator puede venir con alfa < 1 de quien dibujó antes en este stage: los rayos salían translúcidos.
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.disableCull();
        BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    /**
     * Estrella de impacto y anillo, orientados a cámara en el punto del golpe (2026-11-27: el usuario quería más visual del
     * IMPACTO y no un fotograma de pantalla). La estrella es el «pico» de viñeta del kokusen: picos largos y cortos alternos,
     * negro con filo rojo, que se abre de golpe, se re-sortea cada {@link #STAR_RESHAPE_S} y se encoge en el primer tercio
     * de la vida; el anillo rojo fino se abre hasta ~3 bloques mientras se apaga.
     */
    private static void impactStar(VertexConsumer vc, Matrix4f m, Vec3 cam, Flash f, double age) {
        Vec3 view = f.pos().subtract(cam);
        if (view.lengthSqr() < 0.25) return; // con la cámara encima taparía la pantalla
        Vec3 fwd = view.normalize();
        Vec3 up0 = Math.abs(fwd.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 right = fwd.cross(up0).normalize();
        Vec3 up = right.cross(fwd).normalize();
        Vec3 c = view;

        float st = (float) (age / STAR_LIFE_S);
        if (st < 1f) {
            // Se abre en el primer 25 % y se encoge al 60 % de su tamaño hasta el final; opaca hasta el 70 %.
            float size = st < 0.25f ? st / 0.25f : 1f - 0.4f * (st - 0.25f) / 0.75f;
            int a = (int) (255 * (st < 0.7f ? 1f : 1f - (st - 0.7f) / 0.3f));
            RandomSource rng = RandomSource.create(f.seed() ^ ((long) (age / STAR_RESHAPE_S) * 104729L));
            float[] ang = new float[STAR_SPIKES], rad = new float[STAR_SPIKES];
            for (int i = 0; i < STAR_SPIKES; i++) {
                ang[i] = (float) ((i + (rng.nextFloat() - 0.5f) * 0.5f) * Math.PI * 2.0 / STAR_SPIKES);
                rad[i] = STAR_R * size * (i % 2 == 0 ? 0.8f + rng.nextFloat() * 0.6f : 0.25f + rng.nextFloat() * 0.15f);
            }
            // Filo rojo (un 22 % mayor) y, encima, el negro.
            fan(vc, m, c, right, up, ang, rad, 1.22f, fwd.scale(-0.02), 0xD0, 0x10, 0x1A, a);
            fan(vc, m, c, right, up, ang, rad, 1.0f, fwd.scale(-0.05), 0x05, 0x00, 0x02, a);
        }

        float rt = (float) (age / RING_LIFE_S);
        if (rt < 1f) {
            float ease = 1f - (1f - rt) * (1f - rt);
            float r0 = 0.3f + RING_R * ease;
            float w = 0.14f * (1f - rt) + 0.03f;
            int a = (int) (230 * (1f - rt));
            Vec3 push = fwd.scale(-0.01);
            for (int i = 0; i < RING_SEGMENTS; i++) {
                double a0 = i * Math.PI * 2.0 / RING_SEGMENTS, a1 = (i + 1) * Math.PI * 2.0 / RING_SEGMENTS;
                Vec3 d0 = right.scale(Math.cos(a0)).add(up.scale(Math.sin(a0)));
                Vec3 d1 = right.scale(Math.cos(a1)).add(up.scale(Math.sin(a1)));
                Vec3 base = c.add(push);
                vertex(vc, m, base.add(d0.scale(r0 - w)), 0xD0, 0x10, 0x1A, a);
                vertex(vc, m, base.add(d0.scale(r0 + w)), 0xD0, 0x10, 0x1A, a);
                vertex(vc, m, base.add(d1.scale(r0 + w)), 0xD0, 0x10, 0x1A, a);
                vertex(vc, m, base.add(d1.scale(r0 - w)), 0xD0, 0x10, 0x1A, a);
            }
        }
    }

    /** Abanico de la estrella como quads degenerados (centro, pico i, pico i+1, pico i+1): el builder es de QUADS. */
    private static void fan(VertexConsumer vc, Matrix4f m, Vec3 c, Vec3 right, Vec3 up, float[] ang, float[] rad,
                            float mul, Vec3 push, int r, int g, int b, int a) {
        Vec3 base = c.add(push);
        int n = ang.length;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            Vec3 pi = base.add(right.scale(Math.cos(ang[i]) * rad[i] * mul)).add(up.scale(Math.sin(ang[i]) * rad[i] * mul));
            Vec3 pj = base.add(right.scale(Math.cos(ang[j]) * rad[j] * mul)).add(up.scale(Math.sin(ang[j]) * rad[j] * mul));
            vertex(vc, m, base, r, g, b, a);
            vertex(vc, m, pi, r, g, b, a);
            vertex(vc, m, pj, r, g, b, a);
            vertex(vc, m, pj, r, g, b, a);
        }
    }

    private static Vec3[] boltPoints(Flash f, RandomSource rng, float grow) {
        Vec3 heading = randomUnit(rng);
        if (f.dir().lengthSqr() > 1.0e-6) {
            // Sesgo hacia delante (la dirección del golpe): ~70 % del rayo apunta por donde iba el puño.
            heading = heading.scale(0.6).add(f.dir().scale(0.9 + rng.nextDouble() * 0.6)).normalize();
        }
        double len = (2.0 + rng.nextDouble() * 2.0) * grow;
        Vec3 p = f.pos().add(randomUnit(rng).scale(0.15));
        Vec3[] pts = new Vec3[SEGMENTS + 1];
        pts[0] = p;
        Vec3 dirNow = heading;
        double step = len / SEGMENTS;
        for (int i = 1; i <= SEGMENTS; i++) {
            // Zigzag: cada tramo se tuerce al azar y vuelve hacia el rumbo general (dentado, no espiral).
            dirNow = dirNow.add(randomUnit(rng).scale(0.85)).add(heading.scale(0.6)).normalize();
            p = p.add(dirNow.scale(step));
            pts[i] = p;
        }
        return pts;
    }

    /** Cinta orientada a cámara a lo largo de {@code pts}, afinándose hacia la punta; {@code towardCam} la acerca a la cámara. */
    private static void ribbon(VertexConsumer vc, Matrix4f m, Vec3 cam, Vec3[] pts, float width, double towardCam,
                               int r, int g, int b, int a) {
        for (int i = 0; i < pts.length - 1; i++) {
            Vec3 p0 = pts[i], p1 = pts[i + 1];
            Vec3 seg = p1.subtract(p0);
            Vec3 mid = p0.add(p1).scale(0.5);
            Vec3 view = mid.subtract(cam);
            Vec3 side = seg.cross(view);
            if (side.lengthSqr() < 1.0e-8) continue;
            side = side.normalize();
            Vec3 push = view.normalize().scale(-towardCam);
            float w0 = width * (1f - (float) i / pts.length);
            float w1 = width * (1f - (float) (i + 1) / pts.length);
            Vec3 a0 = p0.subtract(cam).add(push), a1 = p1.subtract(cam).add(push);
            vertex(vc, m, a0.subtract(side.scale(w0)), r, g, b, a);
            vertex(vc, m, a0.add(side.scale(w0)), r, g, b, a);
            vertex(vc, m, a1.add(side.scale(w1)), r, g, b, a);
            vertex(vc, m, a1.subtract(side.scale(w1)), r, g, b, a);
        }
    }

    private static void vertex(VertexConsumer vc, Matrix4f m, Vec3 p, int r, int g, int b, int a) {
        vc.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(r, g, b, a);
    }

    private static Vec3 randomUnit(RandomSource rng) {
        double z = rng.nextDouble() * 2.0 - 1.0;
        double ang = rng.nextDouble() * Math.PI * 2.0;
        double s = Math.sqrt(1.0 - z * z);
        return new Vec3(s * Math.cos(ang), s * Math.sin(ang), z);
    }
}
