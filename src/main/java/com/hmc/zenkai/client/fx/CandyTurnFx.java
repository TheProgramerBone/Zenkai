package com.hmc.zenkai.client.fx;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Lado cliente del Rayo de caramelo: qué entidades se están volviendo dulce y cómo se ven (se tiñen de chocolate y al
 * final se encogen). Lo aplica CandyTurnRenderMixin sobre cualquier entidad, también las de GeckoLib.
 */
public final class CandyTurnFx {
    private CandyTurnFx() {}

    /** Multiplicadores del color con el teñido completo. */
    private static final float R = 0.60f, G = 0.36f, B = 0.20f;
    /** Fracciones de la duración: hasta dónde llega el teñido y desde dónde encoge. */
    private static final float TINT_END = 0.4f, SHRINK_START = 0.4f;
    private static final float MIN_SCALE = 0.25f;
    /** Margen tras el final por si no llega el aviso de cierre (entidad que sale de vista). */
    private static final int GRACE_TICKS = 10;

    private record State(long start, int ticks, float slow) {}

    private static final Map<Integer, State> ACTIVE = new HashMap<>();

    /** {@code slow} > 1 solo en la vista previa de /zkvfx. */
    public static void start(int entityId, int ticks, float slow) {
        var level = Minecraft.getInstance().level;
        if (ticks <= 0 || level == null) ACTIVE.remove(entityId);
        else ACTIVE.put(entityId, new State(level.getGameTime(), ticks, slow));
    }

    /** Avance 0..1 de la conversión de {@code entity}, o -1 si no se está convirtiendo. */
    public static float progress(Entity entity, float partialTick) {
        if (ACTIVE.isEmpty()) return -1f;
        State s = ACTIVE.get(entity.getId());
        if (s == null) return -1f;
        float age = (entity.level().getGameTime() - s.start() + partialTick) / s.slow();
        if (age < 0 || age > s.ticks() + GRACE_TICKS) {
            ACTIVE.remove(entity.getId());
            return -1f;
        }
        return Math.min(1f, age / s.ticks());
    }

    public static float scale(float progress) {
        float k = Math.max(0f, (progress - SHRINK_START) / (1f - SHRINK_START));
        return 1f - (1f - MIN_SCALE) * k;
    }

    public static MultiBufferSource tint(MultiBufferSource buffer, float progress) {
        float k = Math.min(1f, progress / TINT_END);
        float r = 1f - (1f - R) * k, g = 1f - (1f - G) * k, b = 1f - (1f - B) * k;
        return type -> new Tinted(buffer.getBuffer(type), r, g, b);
    }

    private record Tinted(VertexConsumer to, float r, float g, float b) implements VertexConsumer {
        @Override
        public @NotNull VertexConsumer addVertex(float x, float y, float z) {
            to.addVertex(x, y, z);
            return this;
        }

        @Override
        public @NotNull VertexConsumer setColor(int red, int green, int blue, int alpha) {
            to.setColor((int) (red * r), (int) (green * g), (int) (blue * b), alpha);
            return this;
        }

        @Override
        public @NotNull VertexConsumer setUv(float u, float v) {
            to.setUv(u, v);
            return this;
        }

        @Override
        public @NotNull VertexConsumer setUv1(int u, int v) {
            to.setUv1(u, v);
            return this;
        }

        @Override
        public @NotNull VertexConsumer setUv2(int u, int v) {
            to.setUv2(u, v);
            return this;
        }

        @Override
        public @NotNull VertexConsumer setNormal(float x, float y, float z) {
            to.setNormal(x, y, z);
            return this;
        }
    }
}
