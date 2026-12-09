package com.hmc.zenkai.client.barrier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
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
 * Cúpula del generador de barrera (0.7.2): esfera translúcida SIEMPRE del color de la lente
 * ({@link KiEnergyType#lensRgb()}), en un lote de debugQuads tras lo translúcido (patrón de GravityHologramRenderer).
 * Visualización según el modo del generador: Siempre, Al colocar (los 10 s siguientes a encenderse o cambiar de modo) u
 * Oculta; en cualquier modo, un golpe la hace destellar un segundo (los «daños» se ven aunque esté oculta).
 *
 * Señal de daño (§3.8, decisión del usuario 2026-12-08): HUECOS + PARPADEO, nunca un cambio de color. Antes viraba al
 * rojo y se confundía con la Divina (carmesí). Ahora la fracción de paneles apagados = el daño, elegidos por un hash fijo
 * de la posición del generador y del panel (los huecos no saltan de sitio al cambiar la integridad: crecen), y por
 * debajo del {@link #FLICKER_BELOW} de integridad la cúpula parpadea.
 *
 * RENDIMIENTO: 24×12 caras por cúpula, solo para generadores a menos de radio + 64 bloques y
 * como mucho {@link #MAX_DOMES} a la vez. Apagada no cuesta nada.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class BarrierDomeRenderer {
    private BarrierDomeRenderer() {}

    private static final int SEG_LON = 24, SEG_LAT = 12;
    private static final double VIEW_MARGIN = 64.0;
    /**
     * Cúpulas que se pintan a la vez, las más cercanas. Constante: es un tope de rendimiento (con shaderpack cada una cuesta
     * ~0,5 ms de GPU y 64 dejaban ~20 FPS; decisión del usuario, 2026-12-08). Una recién golpeada destella aunque no entre.
     */
    private static final int MAX_DOMES = 8;
    /** Por debajo de esta fracción de integridad, la cúpula parpadea. */
    private static final float FLICKER_BELOW = 0.25f;
    /** Onda del golpe: cuánto dura, hasta dónde llega (bloques sobre la cúpula) y su grosor. */
    private static final int RIPPLE_TICKS = 14, RIPPLE_SEGMENTS = 20;
    private static final float RIPPLE_REACH = 5.0f, RIPPLE_WIDTH = 0.7f;

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        if (BarrierGeneratorBlockEntity.CLIENT_LOADED.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        long now = mc.level.getGameTime();
        com.hmc.zenkai.client.fx.GpuProfiler.begin(com.hmc.zenkai.client.fx.GpuProfiler.Stage.BARRIER_DOME);
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);

        PoseStack ps = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = null;
        int drawn = 0;
        Matrix4f m = ps.last().pose();

        for (BarrierGeneratorBlockEntity be : nearestFirst(mc)) {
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
            if (drawn >= MAX_DOMES && flash <= 0f) continue;
            drawn++;
            if (shown && be.mode() == BarrierGeneratorBlockEntity.MODE_ON_PLACE) {
                alpha *= Mth.clamp((be.showUntil() - now) / 40f, 0f, 1f);   // se apaga en los 2 últimos segundos
            }

            KiEnergyType t = be.clientTier() < 0 ? KiEnergyType.BASE : KiEnergyType.byOrdinal(be.clientTier());
            int rgb = t.lensRgb();
            float red = ((rgb >> 16) & 0xFF) / 255f, green = ((rgb >> 8) & 0xFF) / 255f, blue = (rgb & 0xFF) / 255f;
            // Parpadeo irregular con la integridad baja: uno de cada cinco pares de ticks casi se apaga.
            if (hp < FLICKER_BELOW && Math.floorMod((now >> 1) * 7 + be.getBlockPos().hashCode(), 5) == 0) alpha *= 0.25f;

            if (vc == null) vc = buffers.getBuffer(RenderType.debugQuads());
            sphere(vc, m, c.subtract(cam), r, red, green, blue, Math.min(0.6f, alpha), damage, be.getBlockPos().asLong());
            float age = sinceHit + partial;
            Vec3 hit = be.hitOffset();
            if (sinceHit >= 0 && age < RIPPLE_TICKS && hit.lengthSqr() > 1.0e-4) {
                ripple(vc, m, c.subtract(cam), r, hit.normalize(), age / RIPPLE_TICKS, red, green, blue);
            }
        }
        if (vc != null) buffers.endBatch(RenderType.debugQuads());
        com.hmc.zenkai.client.fx.GpuProfiler.end(com.hmc.zenkai.client.fx.GpuProfiler.Stage.BARRIER_DOME);
    }

    /** Los generadores cargados, de la cúpula más cercana a la más lejana (estar dentro cuenta como distancia cero). */
    private static List<BarrierGeneratorBlockEntity> nearestFirst(Minecraft mc) {
        Vec3 eye = mc.gameRenderer.getMainCamera().getPosition();
        List<BarrierGeneratorBlockEntity> out = new ArrayList<>(BarrierGeneratorBlockEntity.CLIENT_LOADED);
        if (out.size() <= MAX_DOMES) return out;
        out.sort(Comparator.<BarrierGeneratorBlockEntity>comparingDouble(
                        be -> Math.max(0, Vec3.atCenterOf(be.getBlockPos()).distanceTo(eye) - be.clientRadius()))
                .thenComparingDouble(be -> Vec3.atCenterOf(be.getBlockPos()).distanceToSqr(eye)));
        return out;
    }

    private static void sphere(VertexConsumer vc, Matrix4f m, Vec3 o, float r, float red, float green, float blue, float a,
                               float damage, long seed) {
        for (int i = 0; i < SEG_LAT; i++) {
            double t0 = Math.PI * i / SEG_LAT - Math.PI / 2, t1 = Math.PI * (i + 1) / SEG_LAT - Math.PI / 2;
            for (int j = 0; j < SEG_LON; j++) {
                if (damage > 0 && panelHash(seed, i, j) < damage) continue;   // hueco
                double p0 = 2 * Math.PI * j / SEG_LON, p1 = 2 * Math.PI * (j + 1) / SEG_LON;
                v(vc, m, o, r, t0, p0, red, green, blue, a);
                v(vc, m, o, r, t1, p0, red, green, blue, a);
                v(vc, m, o, r, t1, p1, red, green, blue, a);
                v(vc, m, o, r, t0, p1, red, green, blue, a);
            }
        }
    }

    /** Anillo que se abre sobre la cúpula desde el punto del golpe ({@code dir}), desvaneciéndose. */
    private static void ripple(VertexConsumer vc, Matrix4f m, Vec3 o, float r, Vec3 dir, float t, float red, float green, float blue) {
        Vec3 side = dir.cross(Math.abs(dir.y) > 0.95 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        Vec3 up = side.cross(dir);
        double inner = t * RIPPLE_REACH / r, outer = inner + RIPPLE_WIDTH / r;
        float a = 0.75f * (1f - t);
        float rr = r * 1.003f;   // un pelo por fuera, sin parpadeo contra la propia cúpula
        for (int i = 0; i < RIPPLE_SEGMENTS; i++) {
            double p0 = 2 * Math.PI * i / RIPPLE_SEGMENTS, p1 = 2 * Math.PI * (i + 1) / RIPPLE_SEGMENTS;
            ring(vc, m, o, rr, dir, side, up, inner, p0, red, green, blue, a);
            ring(vc, m, o, rr, dir, side, up, outer, p0, red, green, blue, a);
            ring(vc, m, o, rr, dir, side, up, outer, p1, red, green, blue, a);
            ring(vc, m, o, rr, dir, side, up, inner, p1, red, green, blue, a);
        }
    }

    private static void ring(VertexConsumer vc, Matrix4f m, Vec3 o, float r, Vec3 dir, Vec3 side, Vec3 up, double angle,
                             double around, float red, float green, float blue, float a) {
        Vec3 p = dir.scale(Math.cos(angle)).add(side.scale(Math.cos(around) * Math.sin(angle)))
                .add(up.scale(Math.sin(around) * Math.sin(angle))).scale(r).add(o);
        vc.addVertex(m, (float) p.x, (float) p.y, (float) p.z).setColor(red, green, blue, a);
    }

    /** Número fijo en [0, 1) por generador y panel: el orden en que se abren los huecos. */
    private static float panelHash(long seed, int i, int j) {
        long h = seed * 0x9E3779B97F4A7C15L + i * 0xC2B2AE3D27D4EB4FL + j * 0x165667B19E3779F9L;
        h ^= (h >>> 31);
        h *= 0xBF58476D1CE4E5B9L;
        h ^= (h >>> 29);
        return (h >>> 40) / (float) (1L << 24);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Vec3 o, float r, double lat, double lon,
                          float red, float green, float blue, float a) {
        float x = (float) (o.x + r * Math.cos(lat) * Math.cos(lon));
        float y = (float) (o.y + r * Math.sin(lat));
        float z = (float) (o.z + r * Math.cos(lat) * Math.sin(lon));
        vc.addVertex(m, x, y, z).setColor(red, green, blue, a);
    }
}
