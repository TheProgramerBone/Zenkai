package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * La despedida de las siete esferas: cada una sube encendida y, al salir disparada, deja su estela. Sigue la posición REAL que dibuja
 * {@code AllDragonBallsRenderer} en cada fotograma (nada de tiempos copiados del clip), así que vale para el modelo de la Tierra, el
 * de Namek y cualquiera que los sustituya. Cuando el bloque desaparece, la luz sigue su camino y se apaga a lo lejos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class DragonBallsAwayFx {
    private DragonBallsAwayFx() {}

    private static final int GOLD = 0xFFC83C;
    private static final float[] RGB = SoftFx.rgb(GOLD), PALE = SoftFx.pale(RGB, 0.8f);
    private static final float TRAIL = 0.4f, COAST = 1.1f;
    /** Separación del centro (bloques) a partir de la cual ya van lanzadas: girando juntas no pasan de 2. */
    private static final float APART = 2.6f;

    private record Sample(Vec3 at, double time) {}

    private static final class Ball {
        final Deque<Sample> path = new ArrayDeque<>();
        Vec3 now = Vec3.ZERO, velocity = Vec3.ZERO;
        double seen, born;
    }

    private static final class Group {
        final Ball[] balls = new Ball[7];
        boolean shot;
    }

    private static final Map<BlockPos, Group> GROUPS = new HashMap<>();

    /** Una vez por bola y pasada de render (con shaderpack hay dos por fotograma: la segunda no añade nada). */
    public static void track(BlockPos block, int index, Vec3 at) {
        if (index < 0 || index >= 7 || ClientConfig.fxQuality() == EffectsQuality.OFF) return;
        Group g = GROUPS.computeIfAbsent(block.immutable(), k -> new Group());
        double t = PostFx.clock();
        Ball b = g.balls[index];
        if (b == null) { b = g.balls[index] = new Ball(); b.born = t; }
        b.now = at;
        b.seen = t;
        Sample last = b.path.peekLast();
        if (last != null && t - last.time() < 0.02) return;
        b.path.addLast(new Sample(at, t));
        // Medida sobre una décima de segundo: entre dos fotogramas seguidos baila demasiado.
        for (Sample s : b.path) {
            if (t - s.time() > 0.12) continue;
            if (t > s.time()) b.velocity = at.subtract(s.at()).scale(1 / (t - s.time()));
            break;
        }
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { GROUPS.clear(); }

    /** Con los bloques ya dibujados (posiciones de ESTE fotograma) y antes de que se vacíe la cola del ki. */
    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES || GROUPS.isEmpty()) return;
        if (Minecraft.getInstance().level == null) { GROUPS.clear(); return; }
        double t = PostFx.clock();
        Vec3 cam = e.getCamera().getPosition();
        GROUPS.values().removeIf(g -> !paint(g, t, cam));
    }

    private static boolean paint(Group g, double t, Vec3 cam) {
        boolean alive = false;
        Vec3 sum = Vec3.ZERO;
        int n = 0;
        for (Ball b : g.balls) {
            if (b == null) continue;
            float gone = (float) (t - b.seen);
            boolean flying = g.shot;
            // Sin el bloque: si iba lanzada sigue recta; si no (lo han roto, o ha salido de la vista), se apaga y ya.
            if (gone > (flying ? COAST : 0.1f)) continue;
            alive = true;
            if (gone > 0.05f) b.path.addLast(new Sample(b.now.add(b.velocity.scale(gone)), t));
            while (b.path.size() > 2 && t - b.path.peekFirst().time() > TRAIL) b.path.removeFirst();
            Vec3 at = gone > 0.05f ? b.path.peekLast().at() : b.now;
            sum = sum.add(at);
            n++;
            float a = Mth.clamp((float) (t - b.born) / 0.4f, 0f, 1f) * (1f - Mth.clamp(gone / COAST, 0f, 1f));
            drawBall(b, at, cam, a, flying);
        }
        if (n == 0) return alive;
        Vec3 mid = sum.scale(1.0 / n);
        KiLights.add(mid, GOLD, 14f, g.shot ? 0.3f : 0.8f);
        if (!g.shot) {
            for (Ball b : g.balls) g.shot |= b != null && Math.hypot(b.now.x - mid.x, b.now.z - mid.z) > APART;
            if (g.shot) SoftFx.add(mid, 4f, 0, 0.45f, (br, age) -> {
                float k = age / 0.45f;
                ShenlongFx.glow(br, mid, 2f + 5f * k, PALE, 0.9f * (1f - k));
            });
        }
        return alive;
    }

    private static void drawBall(Ball b, Vec3 at, Vec3 cam, float alpha, boolean flying) {
        if (alpha <= 0.01f) return;
        List<Vec3> path = new ArrayList<>();
        for (Sample s : b.path) path.add(s.at());
        path.add(at);
        Vec3[] pts = path.toArray(Vec3[]::new);
        int n = pts.length;
        float width = flying ? 0.45f : 0.16f, strength = alpha * (flying ? 1f : 0.55f);
        float[] wide = new float[n], thin = new float[n], a = new float[n];
        for (int i = 0; i < n; i++) {
            float u = n == 1 ? 1f : i / (float) (n - 1);
            wide[i] = width * (0.1f + 0.9f * u);
            thin[i] = wide[i] * 0.4f;
            a[i] = strength * u;
        }
        SoftFx.paint(at, cam, 0f, 1f, (br, age) -> {
            br.ribbon(pts, wide, RGB, a);
            br.ribbon(pts, thin, PALE, a);
            ShenlongFx.glow(br, at, flying ? 0.9f : 0.75f, RGB, strength);
        });
    }
}
