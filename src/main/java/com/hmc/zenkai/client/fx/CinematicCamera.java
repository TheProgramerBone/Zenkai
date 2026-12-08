package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Núcleo reutilizable de cámara cinemática (P4.3 de {@code .claude/archivo/2026-12-07-plan-auditorias-mods.md}, 2026-11-29). Lo usan
 * las técnicas firma ({@code SignatureCameraFx}) y lo usarán las futuras escenas de anime de los despertares de Rage.
 *
 * <p>Modelo:
 * <ul>
 *   <li>Un PLANO ({@link Shot}) es una función del tiempo: dado el segundo desde que empezó, devuelve dónde está la cámara y a
 *       qué mira. Sin estado propio: se puede rebobinar, frenar con {@code PostFx.slowMotion} o fotografiar a un instante.</li>
 *   <li>Se entra con fundido desde la cámara de vainilla ({@link #play}), se CORTA a otro plano sin fundido ({@link #cut}) y se
 *       sale con fundido de vuelta ({@link #release}) o de golpe ({@link #stop}). La mezcla se hace con la pose real de vainilla
 *       de cada fotograma: si el jugador se mueve durante la salida, la cámara vuelve a donde está ahora, no a donde estaba.</li>
 *   <li>Colisión: el punto de cámara se busca con un rayo de bloques desde el FOCO hacia la posición deseada (más cuatro rayos
 *       desplazados, como el tercera persona de vainilla), así que nunca atraviesa una pared ni ve el interior de un bloque.</li>
 *   <li>Reloj: el de {@link PostFx} (tiempo real sin pausa): el plano se congela con el menú de pausa.</li>
 *   <li>En 1.ª persona la cámara se marca como {@code detached} (se ve el cuerpo sin tocar F5) y la mano se oculta; al terminar
 *       vuelve sola a la vista de antes. El CONTROL nunca se quita: el jugador sigue moviéndose y apuntando, y quien use esto
 *       decide qué entrada lo corta.</li>
 *   <li>Abrir una pantalla, morir, salir del mundo o cambiar de dimensión cortan el plano en seco.</li>
 * </ul>
 * El mixin {@code CinematicCameraMixin} (final de {@code Camera.setup}) llama a {@link #apply} cada fotograma.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CinematicCamera {
    private CinematicCamera() {}

    /** Dónde está la cámara y a qué mira. {@code roll} queda para escenas futuras: hoy vainilla 1.21.1 no lo admite aquí. */
    public record Frame(Vec3 pos, Vec3 focus) {}

    /** Pose final que el mixin aplica a la cámara. */
    public record Pose(Vec3 pos, float yaw, float pitch, boolean detach) {}

    /** Un plano: función del tiempo en segundos desde que empezó ese plano. {@code null} = el plano terminó. */
    @FunctionalInterface
    public interface Shot {
        @Nullable Frame sample(double t, float partialTick);
    }

    private static @Nullable Shot shot;
    private static double shotStart;
    /** Peso del plano frente a vainilla: sube con {@link #blendIn} segundos y baja con {@link #blendOut}. */
    private static double weightStart, blendIn = 0.5;
    private static double releaseAt = -1, blendOut = 0.5;
    private static @Nullable Frame lastFrame;
    private static float lastWeight;

    // ------------------------------------------------------------------ API

    /** Empieza {@code s} con un fundido de entrada de {@code inSeconds}. Sustituye a cualquier plano anterior. */
    public static void play(Shot s, double inSeconds) {
        double now = PostFx.clock();
        double w = currentWeight(now);
        shot = s;
        shotStart = now;
        blendIn = Math.max(0.0, inSeconds);
        // Si ya había un plano visible, la entrada continúa desde su peso actual (sin salto).
        weightStart = now - w * blendIn;
        releaseAt = -1;
    }

    /** Corte seco a otro plano (sin fundido): el montaje de una escena. */
    public static void cut(Shot s) {
        double now = PostFx.clock();
        boolean visible = isActive();
        shot = s;
        shotStart = now;
        releaseAt = -1;
        if (!visible) { weightStart = now; blendIn = 0.0; }
    }

    /** Sale del plano con un fundido de {@code outSeconds} hacia la cámara de vainilla. */
    public static void release(double outSeconds) {
        if (shot == null || releaseAt >= 0) return;
        releaseAt = PostFx.clock();
        blendOut = Math.max(0.01, outSeconds);
    }

    /** Corta en seco: la cámara vuelve al jugador este mismo fotograma. */
    public static void stop() {
        shot = null;
        lastFrame = null;
        releaseAt = -1;
        lastWeight = 0f;
    }

    /** ¿Hay plano en curso (incluido su fundido de salida)? */
    public static boolean isActive() { return shot != null; }

    /** Segundos desde que empezó el plano actual (−1 sin plano). */
    public static double shotTime() { return shot == null ? -1 : PostFx.clock() - shotStart; }

    // ------------------------------------------------------------------ fotograma

    private static double currentWeight(double now) {
        if (shot == null) return 0.0;
        double in = blendIn <= 0 ? 1.0 : Mth.clamp((now - weightStart) / blendIn, 0.0, 1.0);
        double out = releaseAt < 0 ? 1.0 : 1.0 - Mth.clamp((now - releaseAt) / blendOut, 0.0, 1.0);
        return smooth(Math.min(in, out));
    }

    private static double smooth(double x) { return x * x * (3 - 2 * x); }

    /**
     * Lo llama {@code CinematicCameraMixin} con la pose que vainilla acaba de calcular. Devuelve la pose a aplicar, o
     * {@code null} si no hay plano (la cámara queda como la dejó vainilla).
     */
    public static @Nullable Pose apply(Vec3 vanillaPos, float vanillaYaw, float vanillaPitch, float partialTick) {
        if (shot == null) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { stop(); return null; }
        double now = PostFx.clock();
        if (releaseAt >= 0 && now - releaseAt >= blendOut) { stop(); return null; }

        Frame f = shot.sample(now - shotStart, partialTick);
        if (f == null) {
            // El plano terminó por sí solo: se queda en su último cuadro mientras se funde hacia vainilla.
            if (lastFrame == null) { stop(); return null; }
            if (releaseAt < 0) release(0.35);
            f = lastFrame;
        } else {
            f = new Frame(collide(mc, f.focus(), f.pos()), f.focus());
            lastFrame = f;
        }

        float w = (float) currentWeight(now);
        lastWeight = w;
        Vec3 pos = vanillaPos.lerp(f.pos(), w);
        Vec3 d = f.focus().subtract(f.pos());
        double horiz = Math.sqrt(d.x * d.x + d.z * d.z);
        float shotYaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float shotPitch = (float) (-(Mth.atan2(d.y, horiz) * Mth.RAD_TO_DEG));
        float yaw = vanillaYaw + Mth.wrapDegrees(shotYaw - vanillaYaw) * w;
        float pitch = Mth.lerp(w, vanillaPitch, shotPitch);
        // Cerca de los ojos (al entrar o al volver a 1.ª persona) el cuerpo NO se dibuja: la cámara pasaría por dentro de la
        // cabeza y la llenaría la pantalla (capturas del 2026-11-29). Más allá de ~1 bloque ya se ve el cuerpo entero.
        return new Pose(pos, yaw, pitch, w > 0.05f && pos.distanceToSqr(vanillaPos) > DETACH_DIST * DETACH_DIST);
    }

    /** Distancia a la cámara de vainilla desde la que se dibuja el cuerpo propio. */
    private static final double DETACH_DIST = 1.1;

    /** Separación mínima con la pared al recortar, en bloques. */
    private static final double WALL_MARGIN = 0.2;

    /** Recorta {@code want} contra los bloques con rayos desde {@code focus}, como la tercera persona de vainilla. */
    private static Vec3 collide(Minecraft mc, Vec3 focus, Vec3 want) {
        Vec3 dir = want.subtract(focus);
        double len = dir.length();
        if (len < 1.0e-3) return want;
        Vec3 n = dir.scale(1.0 / len);
        double best = len;
        Entity cam = mc.getCameraEntity() != null ? mc.getCameraEntity() : mc.player;
        for (int i = 0; i < 5; i++) {
            double ox = i == 0 ? 0 : ((i & 1) * 2 - 1) * 0.1;
            double oy = i == 0 ? 0 : ((i >> 1 & 1) * 2 - 1) * 0.1;
            Vec3 a = focus.add(ox, oy, ox * 0.5);
            Vec3 b = a.add(dir);
            BlockHitResult hit = mc.level.clip(new ClipContext(a, b, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, cam));
            if (hit.getType() != HitResult.Type.MISS) {
                double dd = hit.getLocation().distanceTo(a) - WALL_MARGIN;
                if (dd < best) best = dd;
            }
        }
        return focus.add(n.scale(Math.max(0.3, best)));
    }

    // ------------------------------------------------------------------ cortes automáticos

    @SubscribeEvent
    public static void onHand(RenderHandEvent e) {
        // Con la cámara fuera del cuerpo la mano de 1.ª persona flotaría delante del plano.
        if (shot != null && lastWeight > 0.05f) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        if (shot == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || !mc.player.isAlive()) stop();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) { stop(); }

    /** Reaparecer o cambiar de dimensión. */
    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone e) { stop(); }
}
