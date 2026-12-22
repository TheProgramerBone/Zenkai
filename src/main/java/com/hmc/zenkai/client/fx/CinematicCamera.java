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

    /**
     * Quién manda el plano en curso. El orden del enum ES la prioridad (el último gana): una fuente de menor prioridad no
     * pisa el plano de una mayor, y una fuente solo puede soltar o cortar SU plano (antes cualquiera hacía {@code release} y
     * podía apagar el plano de otro: el combo soltaba el de una técnica firma, y al revés).
     */
    public enum Source { COMBO, CLASH, SIGNATURE }

    private static @Nullable Shot shot;
    private static @Nullable Source owner;
    private static double shotStart;
    /** Peso del plano frente a vainilla: sube con {@link #blendIn} segundos y baja con {@link #blendOut}. */
    private static double weightStart, blendIn = 0.5;
    private static double releaseAt = -1, blendOut = 0.5;
    private static @Nullable Frame lastFrame;
    private static float lastWeight;

    /** Empuje del ratón: giro orbital del plano alrededor de su foco (grados) y cuándo fue el último empujón. */
    private static double orbitYaw, orbitPitch;
    private static double lastNudge = -1e9, lastApply = Double.NaN;
    /** Topes FIJOS del empuje (contra el mareo: no son opciones) y rapidez con que se relaja al soltar el ratón (1/s). */
    private static final double ORBIT_YAW_MAX = 30.0, ORBIT_PITCH_MAX = 15.0, ORBIT_RELAX = 2.5, ORBIT_HOLD = 0.25;

    // ------------------------------------------------------------------ API

    /** ¿Puede {@code src} tomar el mando ahora? (libre, suyo o de una fuente de menor prioridad). */
    private static boolean mayTake(Source src) {
        return shot == null || owner == null || owner.ordinal() <= src.ordinal();
    }

    /** ¿El plano en curso es de {@code src}? */
    public static boolean isOwnedBy(Source src) { return shot != null && owner == src; }

    /**
     * Empieza {@code s} con un fundido de entrada de {@code inSeconds}. Sustituye al plano de una fuente de menor o igual
     * prioridad; devuelve {@code false} (sin tocar nada) si manda una mayor.
     */
    public static boolean play(Source src, Shot s, double inSeconds) {
        if (!mayTake(src)) return false;
        double now = PostFx.clock();
        double w = currentWeight(now);
        if (shot == null || owner != src) { orbitYaw = 0; orbitPitch = 0; }
        shot = s;
        owner = src;
        shotStart = now;
        blendIn = Math.max(0.0, inSeconds);
        // Si ya había un plano visible, la entrada continúa desde su peso actual (sin salto).
        weightStart = now - w * blendIn;
        releaseAt = -1;
        return true;
    }

    /** Corte seco a otro plano (sin fundido): el montaje de una escena. Mismas reglas de prioridad que {@link #play}. */
    public static boolean cut(Source src, Shot s) {
        if (!mayTake(src)) return false;
        double now = PostFx.clock();
        boolean visible = isActive();
        orbitYaw = 0;   // un corte de montaje es un encuadre nuevo: el empuje del plano anterior no se arrastra
        orbitPitch = 0;
        shot = s;
        owner = src;
        shotStart = now;
        releaseAt = -1;
        if (!visible) { weightStart = now; blendIn = 0.0; }
        return true;
    }

    /** Sale de SU plano con un fundido de {@code outSeconds} hacia la cámara de vainilla (no hace nada si no es suyo). */
    public static void release(Source src, double outSeconds) {
        if (shot == null || owner != src || releaseAt >= 0) return;
        releaseAt = PostFx.clock();
        blendOut = Math.max(0.01, outSeconds);
    }

    /**
     * Corta en seco CUALQUIER plano: la cámara vuelve al jugador este mismo fotograma. Solo para muerte, pantallas, salir del
     * mundo y cambio de dimensión; una fuente que quiere irse usa {@link #release(Source, double)}.
     */
    public static void stop() {
        shot = null;
        owner = null;
        lastFrame = null;
        releaseAt = -1;
        lastWeight = 0f;
        orbitYaw = 0;
        orbitPitch = 0;
    }

    /**
     * El ratón empuja el plano: suma {@code dYawDeg}/{@code dPitchDeg} (los grados que giraría la vista) al giro orbital, con
     * tope fijo. Al dejar de empujar se relaja solo hacia el encuadre original. No cancela nada.
     */
    public static void nudge(double dYawDeg, double dPitchDeg) {
        if (shot == null || releaseAt >= 0) return;
        orbitYaw = Mth.clamp(orbitYaw + dYawDeg, -ORBIT_YAW_MAX, ORBIT_YAW_MAX);
        orbitPitch = Mth.clamp(orbitPitch + dPitchDeg, -ORBIT_PITCH_MAX, ORBIT_PITCH_MAX);
        lastNudge = PostFx.clock();
    }

    /** Gira {@code pos} alrededor de {@code focus} con el empuje actual: yaw con el mismo sentido que el de la vista del jugador. */
    private static Vec3 orbit(Vec3 focus, Vec3 pos) {
        if (orbitYaw == 0.0 && orbitPitch == 0.0) return pos;
        Vec3 d = pos.subtract(focus);
        double ya = Math.toRadians(orbitYaw);
        double c = Math.cos(ya), s = Math.sin(ya);
        double x = d.x * c - d.z * s;
        double z = d.x * s + d.z * c;
        double h = Math.sqrt(x * x + z * z);
        double r = Math.sqrt(h * h + d.y * d.y);
        if (r < 1.0e-4 || h < 1.0e-6) return pos;
        double elev = Mth.clamp(Math.atan2(d.y, h) + Math.toRadians(orbitPitch), -1.35, 1.35);
        double sc = r * Math.cos(elev) / h;
        return focus.add(x * sc, r * Math.sin(elev), z * sc);
    }

    /** Peso del plano en el último fotograma (0 = cámara de vainilla, 1 = plano completo). */
    public static float weight() { return shot == null ? 0f : lastWeight; }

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

        // El empuje del ratón se relaja solo (por segundo, no por fotograma) cuando lleva un rato sin empujar.
        double dt = Double.isNaN(lastApply) ? 0.0 : Mth.clamp(now - lastApply, 0.0, 0.1);
        lastApply = now;
        if (now - lastNudge > ORBIT_HOLD) {
            double k = Math.exp(-dt * ORBIT_RELAX);
            orbitYaw *= k;
            orbitPitch *= k;
            if (Math.abs(orbitYaw) < 0.01) orbitYaw = 0;
            if (Math.abs(orbitPitch) < 0.01) orbitPitch = 0;
        }

        Frame f = shot.sample(now - shotStart, partialTick);
        if (f == null) {
            // El plano terminó por sí solo: se queda en su último cuadro mientras se funde hacia vainilla.
            if (lastFrame == null) { stop(); return null; }
            if (releaseAt < 0) { releaseAt = now; blendOut = 0.35; }
            f = lastFrame;
        } else {
            f = new Frame(collide(mc, f.focus(), orbit(f.focus(), f.pos())), f.focus());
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
    public static Vec3 collide(Minecraft mc, Vec3 focus, Vec3 want) {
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
