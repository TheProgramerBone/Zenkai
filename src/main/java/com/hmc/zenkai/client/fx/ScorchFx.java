package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Suelo quemado donde el ki golpea o roza sin romper bloques. Solo se ve: brilla del color de la técnica, se enfría a hollín y
 * desaparece. Va por celdas de un cuarto de bloque, pegadas a las caras de arriba; si el bloque cambia, su trozo se va con él.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ScorchFx {
    private ScorchFx() {}

    private static final int CELLS = 4, LIFE = 400, FADE = 80, HOT = 50;
    private static final float R_MIN = 0.6f, R_MAX = 3.5f, LIFT = 0.012f, VIEW = 56f;
    private static final float[] SOOT = {0.07f, 0.055f, 0.045f};

    private record Tile(BlockPos pos, BlockState state, float[] alpha) {}
    private record Mark(Vec3 at, float radius, float[] glow, long start, List<Tile> tiles) {}

    private static final List<Mark> MARKS = new ArrayList<>();

    private static int cap() {
        return switch (ClientConfig.fxQuality()) { case FULL -> 48; case MEDIUM -> 24; case LOW -> 10; case OFF -> 0; };
    }

    public static void impact(Vec3 at, float radius, int rgb) { mark(at, Mth.clamp(radius * 0.7f, R_MIN, R_MAX), rgb, 2.5); }

    /** Un haz que pasa rozando el suelo. */
    public static void graze(Vec3 at, float diameter, int rgb) { mark(at, Mth.clamp(diameter * 0.45f, R_MIN, 1.4f), rgb, 1.0); }

    private static void mark(Vec3 at, float r, int rgb, double reach) {
        ClientLevel level = Minecraft.getInstance().level;
        int cap = cap();
        if (level == null || cap == 0) return;
        // Donde ya hay una marca de su tamaño no se pinta otra encima: el hollín se acumularía hasta el negro.
        long now = level.getGameTime();
        for (Mark m : MARKS) {
            if (m.radius() >= r * 0.8f && now - m.start() < LIFE / 2 && m.at().distanceToSqr(at) < m.radius() * m.radius() * 0.36) return;
        }
        int seed = level.random.nextInt();
        List<Tile> tiles = new ArrayList<>();
        for (int x = Mth.floor(at.x - r); x <= Mth.floor(at.x + r); x++) {
            for (int z = Mth.floor(at.z - r); z <= Mth.floor(at.z + r); z++) {
                BlockPos top = top(level, x, at.y + 0.6, z, reach + 0.6);
                if (top == null) continue;
                float[] alpha = new float[CELLS * CELLS];
                boolean any = false;
                for (int i = 0; i < alpha.length; i++) {
                    double cx = x + (i % CELLS + 0.5) / CELLS - at.x, cz = z + (i / CELLS + 0.5) / CELLS - at.z;
                    float d = (float) Math.sqrt(cx * cx + cz * cz) / r;
                    float ragged = d + (SoftFx.hash(seed + x * 31 + z, i) - 0.5f) * 0.45f;
                    alpha[i] = Mth.clamp((1f - ragged) * 1.2f, 0f, 0.64f);
                    any |= alpha[i] > 0.03f;
                }
                if (any) tiles.add(new Tile(top, level.getBlockState(top), alpha));
            }
        }
        if (tiles.isEmpty()) return;
        while (MARKS.size() >= cap) MARKS.remove(0);
        MARKS.add(new Mark(at, r, SoftFx.pale(SoftFx.rgb(rgb), 0.25f), now, tiles));
    }

    private static BlockPos top(ClientLevel level, int x, double y, int z, double reach) {
        for (int by = Mth.floor(y); by >= Mth.floor(y - reach); by--) {
            BlockPos pos = new BlockPos(x, by, z);
            if (!level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) continue;
            BlockPos above = pos.above();
            return level.getBlockState(above).getCollisionShape(level, above).isEmpty() && level.getFluidState(above).isEmpty() ? pos : null;
        }
        return null;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) { MARKS.clear(); return; }
        long now = level.getGameTime();
        if (MARKS.isEmpty() || now % 5 != 0) return;
        MARKS.removeIf(m -> now - m.start() > LIFE || now < m.start());
        for (Mark m : MARKS) m.tiles().removeIf(t -> level.getBlockState(t.pos()) != t.state());
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || MARKS.isEmpty()) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        Vec3 cam = e.getCamera().getPosition();
        float now = level.getGameTime() + e.getPartialTick().getGameTimeDeltaPartialTick(false);
        for (Mark m : MARKS) {
            if (m.at().distanceToSqr(cam) > VIEW * VIEW) continue;
            float age = now - m.start();
            if (age > LIFE) continue;
            float hot = Mth.clamp(1f - age / HOT, 0f, 1f), fade = Mth.clamp((LIFE - age) / FADE, 0f, 1f);
            SoftFx.paintGround(cam, age, (b, t) -> draw(b, m, hot * hot, fade));
        }
    }

    private static void draw(SoftFx.Brush b, Mark m, float hot, float fade) {
        if (b.bloom && hot < 0.02f) return;   // el hollín no brilla
        float s = 1f / CELLS;
        for (Tile t : m.tiles()) {
            double y = t.pos().getY() + 1 + LIFT;
            for (int i = 0; i < t.alpha().length; i++) {
                float a = t.alpha()[i];
                if (a < 0.03f) continue;
                // Lo del centro tarda más en enfriarse.
                float k = Mth.clamp(hot * (0.4f + 1.2f * a), 0f, 1f);
                float[] c = {Mth.lerp(k, SOOT[0], m.glow()[0]), Mth.lerp(k, SOOT[1], m.glow()[1]), Mth.lerp(k, SOOT[2], m.glow()[2])};
                float al = b.bloom ? a * k * 0.5f : a * fade;
                double x0 = t.pos().getX() + i % CELLS * s, z0 = t.pos().getZ() + i / CELLS * s;
                b.vertex(x0, y, z0, c, al);
                b.vertex(x0, y, z0 + s, c, al);
                b.vertex(x0 + s, y, z0 + s, c, al);
                b.vertex(x0 + s, y, z0, c, al);
            }
        }
    }
}
