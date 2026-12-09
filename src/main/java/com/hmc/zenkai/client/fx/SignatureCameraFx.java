package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.KiChargeClientState;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.combat.InCombatState;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;

/**
 * Cámara cinemática de las técnicas firma caras (P4.3, 2026-11-29; decisiones del usuario): Genki Dama y Final Flash. Usa
 * {@link CinematicCamera}.
 * <ul>
 *   <li>Tras ~0,5 s de carga, plano lento DURANTE la carga: Genki Dama = contrapicado que rodea despacio al lanzador y se
 *       aleja a medida que crece la bola; Final Flash = lateral ¾ por delante, casi quieto.</li>
 *   <li>Al soltar, CORTE a un plano corto (~1,5 s) por encima del hombro que sigue al ki; después vuelve sola a la vista de
 *       antes (en 1.ª persona se ve el cuerpo durante el plano y se vuelve a 1.ª al acabar).</li>
 *   <li>Solo el lanzador local (ve su propia carga en {@link KiChargeClientState}); los demás jugadores no ven nada distinto.
 *       El control nunca se quita.</li>
 *   <li>Apuntar (decisión del usuario, 2026-11-29: costaba mucho apuntar con el plano puesto): con objetivo FIJADO, el lock-on
 *       sigue girando al jugador por debajo y el ki sale hacia el fijado; la cámara no se mueve. SIN fijado, el ratón mueve la
 *       puntería Y EMPUJA el plano (órbita con tope que se relaja sola, {@link CinematicCamera#nudge}) y {@code SignatureReticle}
 *       dibuja una mira en el punto al que irá el ki. Solo un tirón grande del ratón ({@link #FLICK_DEG} en una ventana de
 *       {@link #FLICK_WINDOW} s, medido sobre el movimiento REAL del ratón, nunca sobre el giro del jugador, que el lock-on
 *       cambia cada fotograma) SUELTA el plano con fundido y no vuelve a entrar en esa carga.</li>
 *   <li>Otros cortes: abrir una pantalla, cancelar la carga (sin proyectil al soltar), morir o cambiar de dimensión.</li>
 *   <li>Opción {@code fx.signature_camera} ({@link SignatureCamera}). «Automática» = solo si el jugador NO está EN COMBATE
 *       ({@code InCombatState}: el estado automático que se enciende al dar o recibir daño y se apaga solo tras su cuenta atrás,
 *       el icono «en combate» de la HUD). NO es el modo combate de la tecla X ({@code CombatModeClientState}): ese es una postura
 *       y además lo pone el fijado, así que con él la cámara no salía nunca fijando (reporte del usuario, 2026-11-29). Decisión
 *       del usuario: sirve para el rol, rematar con una supertécnica o sorprender a un rival.</li>
 * </ul>
 * {@code /zkvfx sigcam <spirit_bomb|final_flash> [segundos]} reproduce los dos planos sin cargar nada (la bola no existe: el
 * foco es un punto ficticio).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SignatureCameraFx {
    private SignatureCameraFx() {}

    /** Ticks de carga antes de entrar en el plano: las cargas cortas o canceladas al instante no mueven la cámara. */
    private static final int DELAY_TICKS = 10;
    /**
     * Tirón de ratón que SUELTA el plano: grados (yaw + pitch, con la sensibilidad del jugador) acumulados en una ventana
     * deslizante de {@link #FLICK_WINDOW} s, o sea ~400°/s sostenidos. Antes cortaba el ACUMULADO desde el inicio del plano (25°
     * sin decaer): unos retoques mínimos de puntería repartidos en 8 s lo cortaban en seco, y como la carga seguía en curso el
     * plano volvía a entrar y se cortaba otra vez (57 cortes en el log del 2026-12-09). Constantes fijas: contra el mareo.
     */
    private static final double FLICK_DEG = 120.0;
    private static final double FLICK_WINDOW = 0.3;
    private static final double RELEASE_SECONDS = 1.5;
    /** Fundido de salida al soltar el plano por un tirón. */
    private static final double FLICK_FADE = 0.4;

    private enum Phase { NONE, CHARGE, AWAIT, RELEASE }

    private static Phase phase = Phase.NONE;
    private static @Nullable KiTechniqueType charging;
    private static boolean decided;
    /** Movimiento real del ratón en la ventana deslizante (grados, con fuga) y último fotograma que lo actualizó. */
    private static double flickDeg;
    private static double flickClock = Double.NaN;
    private static int awaitTicks;
    /** Planos de prueba de {@code /zkvfx sigcam}: no se cortan por fin de carga. */
    private static boolean debug;

    public static boolean isSignature(KiTechniqueType t) {
        return t == KiTechniqueType.SPIRIT_BOMB || t == KiTechniqueType.FINAL_FLASH;
    }

    // ------------------------------------------------------------------ ciclo por tick

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer pl = mc.player;
        if (pl == null || mc.level == null) { reset(); return; }
        long now = mc.level.getGameTime();

        if (phase != Phase.NONE) {
            if (!CinematicCamera.isOwnedBy(CinematicCamera.Source.SIGNATURE)) { reset(); }
            else if (flickDeg > FLICK_DEG) {
                // Tirón fuerte: se SUELTA con fundido y NO se vuelve a entrar en esta carga (`decided` y `charging` se quedan
                // como están, así que el bucle de reentrada del log del 2026-12-09 no puede repetirse).
                CinematicCamera.release(CinematicCamera.Source.SIGNATURE, FLICK_FADE);
                phase = Phase.NONE;
                flickDeg = 0;
            }
        }
        if (debug) return;

        KiChargeClientState.Charge c = KiChargeClientState.of(pl);
        KiTechniqueType t = c == null ? null : c.type();
        if (t != null && isSignature(t)) {
            if (t != charging) { charging = t; decided = false; }
            if (!decided && now - c.startTick() >= DELAY_TICKS) {
                decided = true;
                if (allowed(mc, t)) startCharge(pl, t);
            }
        } else if (charging != null) {
            // Fin de la carga: si había plano, se espera unos ticks al proyectil para saber si se lanzó o se canceló.
            if (phase == Phase.CHARGE) { phase = Phase.AWAIT; awaitTicks = 5; }
            charging = phase == Phase.AWAIT ? charging : null;
        }

        if (phase == Phase.AWAIT && charging != null) {
            KiProjectileEntity p = findProjectile(mc, pl, charging);
            if (p != null) {
                markSeen(charging);
                startRelease(pl, () -> p.isRemoved() ? null : p.getPosition(1f), p::getPosition);
                charging = null;
            } else if (--awaitTicks < 0) {
                CinematicCamera.release(CinematicCamera.Source.SIGNATURE, 0.4);   // carga cancelada: vuelve sin plano de salida
                phase = Phase.NONE;
                charging = null;
            }
        }
    }

    /** Lo llama {@code MouseHandlerMixin} cada fotograma con el movimiento del ratón sin aplicar (antes del lock-on). */
    public static void onMouse(Minecraft mc, double accX, double accY) {
        double clock = PostFx.clock();
        double dt = Double.isNaN(flickClock) ? 0.0 : Math.min(clock - flickClock, 1.0);
        flickClock = clock;
        // La ventana se vacía sola (fuga exponencial) aunque el ratón esté quieto: solo cuenta un tirón de verdad.
        flickDeg *= Math.exp(-dt / FLICK_WINDOW);
        if (phase == Phase.NONE || (accX == 0.0 && accY == 0.0)) return;
        // Misma curva que MouseHandler.turnPlayer y el 0,15 de Entity.turn: grados que giraría la vista.
        double s = mc.options.sensitivity().get() * 0.6 + 0.2;
        double degPerUnit = s * s * s * 8.0 * 0.15;
        flickDeg += (Math.abs(accX) + Math.abs(accY)) * degPerUnit;
        // El ratón EMPUJA el plano (órbita con tope, se relaja sola). Con objetivo fijado el lock-on gira al jugador y el plano
        // no se mueve (decisión del usuario, 2026-11-29): ahí el ratón solo cuenta para el tirón.
        if (!LockOnClientState.hasTarget()) CinematicCamera.nudge(accX * degPerUnit, accY * degPerUnit);
    }

    /** ¿Hay plano de técnica firma en curso (para la mira proyectada)? */
    public static boolean active() { return phase != Phase.NONE && CinematicCamera.isOwnedBy(CinematicCamera.Source.SIGNATURE); }

    private static void reset() {
        phase = Phase.NONE;
        charging = null;
        decided = false;
        debug = false;
        flickDeg = 0;
    }

    // ------------------------------------------------------------------ cuándo se permite

    private static boolean allowed(Minecraft mc, KiTechniqueType t) {
        if (mc.screen != null) return false;
        return switch (ClientConfig.fxSignatureCamera()) {
            case OFF -> false;
            case ALWAYS -> true;
            case FIRST_TIME -> !seen().contains(t);
            // En combate (InCombatState, tras dar o recibir daño), NO el modo combate de la X: ver el javadoc de la clase.
            case AUTOMATIC -> mc.player != null && !InCombatState.isInCombat(mc.player);
        };
    }

    // ------------------------------------------------------------------ planos

    private static void startCharge(Player pl, KiTechniqueType t) {
        flickDeg = 0;
        // El encuadre sigue al CUERPO (lo que anima la pose), no a la cabeza: el cuerpo se queda hasta 50° atrás al girar la vista.
        float bodyYaw = pl.yBodyRot;
        if (CinematicCamera.play(CinematicCamera.Source.SIGNATURE,
                t == KiTechniqueType.SPIRIT_BOMB ? spiritBombShot(pl, bodyYaw) : finalFlashShot(pl, bodyYaw), 0.8)) {
            phase = Phase.CHARGE;
        }
    }

    private static void startRelease(Player pl, java.util.function.Supplier<@Nullable Vec3> target,
                                     java.util.function.Function<Float, Vec3> targetLerp) {
        flickDeg = 0;
        float yaw0 = pl.yBodyRot;
        final Vec3[] last = {null};
        boolean took = CinematicCamera.cut(CinematicCamera.Source.SIGNATURE, (t, partial) -> {
            if (t > RELEASE_SECONDS) return null;
            Vec3 tgt = target.get() == null ? last[0] : targetLerp.apply(partial);
            if (tgt == null) return null;
            last[0] = tgt;
            Vec3 eye = pl.getEyePosition(partial);
            Vec3 fwd = Vec3.directionFromRotation(0f, yaw0);
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            // Por encima del hombro derecho, retrocediendo un poco a medida que el ki se aleja.
            Vec3 cam = shoulderCam(eye, fwd, right, t);
            return new CinematicCamera.Frame(cam, tgt);
        });
        phase = took ? Phase.RELEASE : Phase.NONE;
    }

    /** Cámara del plano de salida: detrás y a la derecha, lo bastante a un lado para que la cabeza no tape el ki. */
    private static Vec3 shoulderCam(Vec3 eye, Vec3 fwd, Vec3 right, double t) {
        double back = 2.6 + 0.8 * Math.min(1.0, t / RELEASE_SECONDS);
        return eye.add(fwd.scale(-back)).add(right.scale(1.6)).add(0, 0.35, 0);
    }

    /** Genki Dama: contrapicado bajo que rodea al lanzador por delante, mirando entre su cabeza y la bola. */
    private static CinematicCamera.Shot spiritBombShot(Player pl, float yaw0) {
        return (t, partial) -> {
            Vec3 feet = pl.getPosition(partial);
            Vec3 head = feet.add(0, pl.getBbHeight() * 0.9, 0);
            Vec3 bomb = KiChargeClientState.releaseOrigin(pl);
            float rad = KiChargeClientState.drawnRadius(pl);
            if (bomb == null) bomb = head.add(0, 2.5, 0);
            // Empieza delante y a un lado (se ven la cara y la bola) y gira ~10° por segundo.
            double a = Math.toRadians(yaw0 + 15.0) + 0.12 * t;
            double r = 4.2 + rad * 1.3 + 0.15 * Math.min(t, 6.0);
            Vec3 cam = feet.add(-Math.sin(a) * r, 0.35, Math.cos(a) * r);
            Vec3 focus = head.lerp(bomb, 0.55);
            return new CinematicCamera.Frame(cam, focus);
        };
    }

    /** Final Flash: lateral ¾ por delante a la altura del pecho, casi quieto, con las manos y el brillo en cuadro. */
    private static CinematicCamera.Shot finalFlashShot(Player pl, float yaw0) {
        return (t, partial) -> {
            Vec3 feet = pl.getPosition(partial);
            Vec3 fwd = Vec3.directionFromRotation(0f, yaw0);
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            double drift = Math.min(t, 8.0) * 0.05;   // se abre muy despacio hacia el frente
            Vec3 cam = feet.add(right.scale(2.0 - drift)).add(fwd.scale(2.6 + drift)).add(0, 1.35, 0);
            Vec3 focus = feet.add(0, pl.getBbHeight() * 0.62, 0).add(fwd.scale(0.6));
            return new CinematicCamera.Frame(cam, focus);
        };
    }

    // ------------------------------------------------------------------ proyectil propio

    private static @Nullable KiProjectileEntity findProjectile(Minecraft mc, Player pl, KiTechniqueType t) {
        KiProjectileEntity best = null;
        double bestD = 64.0 * 64.0;
        for (Entity ent : mc.level.entitiesForRendering()) {
            if (!(ent instanceof KiProjectileEntity p) || p.techniqueType() != t) continue;
            if (p.getOwner() != pl || p.tickCount > 20) continue;
            double d = p.distanceToSqr(pl);
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    // ------------------------------------------------------------------ depuración

    /** {@code /zkvfx sigcam}: plano de carga durante {@code seconds} y luego el de salida siguiendo un punto que avanza. */
    public static void debugPlay(KiTechniqueType t, double seconds) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer pl = mc.player;
        if (pl == null) return;
        debug = true;
        float yaw0 = pl.yBodyRot;
        CinematicCamera.Shot charge = t == KiTechniqueType.SPIRIT_BOMB ? spiritBombShot(pl, yaw0) : finalFlashShot(pl, yaw0);
        Vec3 dir = pl.getLookAngle();
        Vec3 from = pl.getEyePosition().add(dir.scale(1.5)).add(0, t == KiTechniqueType.SPIRIT_BOMB ? 2.5 : 0, 0);
        flickDeg = 0;
        if (!CinematicCamera.play(CinematicCamera.Source.SIGNATURE, (time, partial) -> {
            if (time < seconds) return charge.sample(time, partial);
            double rt = time - seconds;
            if (rt > RELEASE_SECONDS) return null;
            Vec3 tgt = from.add(dir.scale(rt * 25.0));
            Vec3 fwd = Vec3.directionFromRotation(0f, yaw0);
            Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
            return new CinematicCamera.Frame(shoulderCam(pl.getEyePosition(partial), fwd, right, rt), tgt);
        }, 0.8)) { debug = false; return; }
        phase = Phase.CHARGE;
    }

    // ------------------------------------------------------------------ «1.ª vez por técnica»

    private static @Nullable Set<KiTechniqueType> seen;

    private static Path seenFile() { return FMLPaths.CONFIGDIR.get().resolve("zenkai-signature-camera-seen.txt"); }

    private static Set<KiTechniqueType> seen() {
        if (seen != null) return seen;
        seen = EnumSet.noneOf(KiTechniqueType.class);
        try {
            Path f = seenFile();
            if (Files.exists(f)) {
                for (String line : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    try { seen.add(KiTechniqueType.valueOf(line.trim().toUpperCase(Locale.ROOT))); }
                    catch (IllegalArgumentException ignored) { /* técnica renombrada o borrada: se ignora */ }
                }
            }
        } catch (Exception ex) {
            Zenkai.LOGGER.warn("[Zenkai] No se pudo leer {}: {}", seenFile(), ex.toString());
        }
        return seen;
    }

    private static void markSeen(KiTechniqueType t) {
        if (!seen().add(t)) return;
        try {
            Files.write(seenFile(), seen.stream().map(Enum::name).toList(), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            Zenkai.LOGGER.warn("[Zenkai] No se pudo guardar {}: {}", seenFile(), ex.toString());
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) { reset(); }
}
