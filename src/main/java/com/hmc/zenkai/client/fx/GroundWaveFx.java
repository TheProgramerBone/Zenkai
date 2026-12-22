package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.registry.ModSounds;
import com.hmc.zenkai.Zenkai;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Onda de un impacto ENORME, pegada al terreno: sube y baja con él, se para en las paredes y en los precipicios, y arrastra polvo.
 * Rápida al salir y lenta al final (radio ∝ t^0,6). El temblor y el retumbo llegan a la cámara cuando llega ella.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class GroundWaveFx {
    private GroundWaveFx() {}

    /** Radio de efectos desde el que un impacto levanta la onda. */
    public static final float MIN_RADIUS = 5f;
    private static final int SPOKES = 44;
    private static final float REACH = 2.4f, REACH_MAX = 26f, LIFE = 1.0f, POWER = 0.6f, SHAKE_RANGE = 24f;
    /** Escalón que sube y que baja entre bloque y bloque; más es pared o precipicio. */
    private static final int STEP_UP = 2, STEP_DOWN = 4;

    private static final class Wave {
        Vec3 at;
        float reach;
        float[][] ground;
        double start, arrives;
        boolean heard;
    }

    private static final List<Wave> WAVES = new ArrayList<>();

    public static void start(Vec3 at, float radius, int rgb, double delay) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null || radius < MIN_RADIUS) return;
        Float floor = surface(level, at.x, at.y + 0.5, at.z, 0, Mth.ceil(radius) + 1);
        if (floor == null) return;
        Wave w = new Wave();
        w.at = new Vec3(at.x, floor, at.z);
        w.reach = Math.min(REACH_MAX, radius * REACH);
        w.start = PostFx.clock() + delay;
        w.ground = map(level, w.at, Mth.ceil(w.reach) + 2);
        double d = mc.gameRenderer.getMainCamera().getPosition().distanceTo(at);
        w.arrives = LIFE * Math.pow(Math.min(1.0, d / w.reach), 1.0 / POWER);
        w.heard = d > SHAKE_RANGE;
        if (d < SHAKE_RANGE) CameraTremor.shake((float) (1.0 - d / SHAKE_RANGE), delay + w.arrives);
        if (WAVES.size() > 3) WAVES.remove(0);
        WAVES.add(w);
        float[] c = SoftFx.pale(SoftFx.rgb(rgb), 0.45f);
        SoftFx.add(w.at, 1f, delay, LIFE, (b, age) -> draw(b, w, c, age / LIFE));
    }

    /** Altura del suelo en cada radio, bloque a bloque; NaN = la onda no pasa de ahí. */
    private static float[][] map(ClientLevel level, Vec3 at, int len) {
        float[][] out = new float[SPOKES + 1][len + 1];
        for (int s = 0; s < SPOKES; s++) {
            double ang = s * Math.PI * 2 / SPOKES;
            float y = (float) at.y;
            for (int i = 0; i <= len; i++) {
                Float g = Float.isNaN(y) ? null : surface(level, at.x + Math.cos(ang) * i, y + 0.05, at.z + Math.sin(ang) * i, STEP_UP, STEP_DOWN);
                out[s][i] = y = g == null ? Float.NaN : g;
            }
        }
        out[SPOKES] = out[0];
        return out;
    }

    private static Float surface(ClientLevel level, double x, double y, double z, int up, int down) {
        for (int dy = up; dy >= -down; dy--) {
            BlockPos pos = BlockPos.containing(x, y + dy, z);
            BlockState st = level.getBlockState(pos);
            VoxelShape shape = st.getCollisionShape(level, pos);
            if (shape.isEmpty()) continue;
            if (dy == up && up > 0) return null;   // pared más alta que el escalón
            return (float) (pos.getY() + shape.max(Direction.Axis.Y));
        }
        return null;
    }

    private static float height(float[] spoke, float r) {
        int i = Mth.clamp((int) r, 0, spoke.length - 2);
        // Escalón seco entre dos bloques, no una rampa que atraviese la esquina.
        float a = spoke[i], b = spoke[i + 1], f = Mth.clamp((r - i - 0.4f) / 0.2f, 0f, 1f);
        return a + (b - a) * f;
    }

    private static void draw(SoftFx.Brush b, Wave w, float[] c, float t) {
        float r = w.reach * (float) Math.pow(t, POWER), fade = (1f - t) * (1f - t);
        float curtain = 0.25f + 1.1f * (1f - t), skirt = Math.min(r, 0.8f + w.reach * 0.16f);
        float a = 0.85f * fade * (b.bloom ? 0.5f : 1f);
        for (int s = 0; s < SPOKES; s++) {
            double a0 = s * Math.PI * 2 / SPOKES, a1 = (s + 1) * Math.PI * 2 / SPOKES;
            float y0 = height(w.ground[s], r) + 0.05f, y1 = height(w.ground[s + 1], r) + 0.05f;
            if (Float.isNaN(y0) || Float.isNaN(y1)) continue;
            double x0 = w.at.x + Math.cos(a0) * r, z0 = w.at.z + Math.sin(a0) * r, x1 = w.at.x + Math.cos(a1) * r, z1 = w.at.z + Math.sin(a1) * r;
            b.vertex(x0, y0, z0, c, a);
            b.vertex(x0, y0 + curtain, z0, c, 0f);
            b.vertex(x1, y1 + curtain, z1, c, 0f);
            b.vertex(x1, y1, z1, c, a);
            float in = r - skirt, yi0 = height(w.ground[s], in) + 0.05f, yi1 = height(w.ground[s + 1], in) + 0.05f;
            if (Float.isNaN(yi0) || Float.isNaN(yi1)) continue;
            b.vertex(w.at.x + Math.cos(a0) * in, yi0, w.at.z + Math.sin(a0) * in, c, 0f);
            b.vertex(x0, y0, z0, c, a * 0.8f);
            b.vertex(x1, y1, z1, c, a * 0.8f);
            b.vertex(w.at.x + Math.cos(a1) * in, yi1, w.at.z + Math.sin(a1) * in, c, 0f);
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        if (WAVES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { WAVES.clear(); return; }
        double now = PostFx.clock();
        var rnd = mc.level.random;
        WAVES.removeIf(w -> now - w.start > LIFE);
        for (Wave w : WAVES) {
            if (now < w.start) continue;
            float t = (float) (now - w.start) / LIFE, r = w.reach * (float) Math.pow(t, POWER);
            if (!w.heard && now - w.start >= w.arrives) {
                w.heard = true;
                mc.level.playLocalSound(w.at.x, w.at.y, w.at.z, ModSounds.KI_IMPACT_LARGE.get(), SoundSource.PLAYERS, 0.8f, 0.5f, false);
            }
            for (int i = 0; i < 4; i++) {
                int s = rnd.nextInt(SPOKES);
                float y = height(w.ground[s], Math.max(0f, r - 0.5f));
                if (Float.isNaN(y)) continue;
                double ang = s * Math.PI * 2 / SPOKES;
                Vec3 out = new Vec3(Math.cos(ang), 0, Math.sin(ang));
                KiSmoke.spawn(KiSmoke.DUST, new Vec3(w.at.x, y + 0.1, w.at.z).add(out.scale(Math.max(0f, r - 0.5f))),
                        out.scale(3.0 * (1f - t)).add(0, 0.5 + rnd.nextDouble() * 0.6, 0), 0.3f + rnd.nextFloat() * 0.25f, 2.4f,
                        1f + rnd.nextFloat() * 0.6f, 0x9C9286, 0.8f * (1f - 0.6f * t), 0.2f, 0.3f);
            }
        }
    }
}
