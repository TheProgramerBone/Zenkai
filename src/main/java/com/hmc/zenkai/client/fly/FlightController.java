package com.hmc.zenkai.client.fly;

import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Orientación dinámica del vuelo. La animación aporta la POSTURA (cuatro clips); esto aporta
 * el MOVIMIENTO: cabeceo, alabeo y su suavizado.
 * Sustituye a las 19 animaciones direccionales. La diferencia de fondo es que antes cada
 * combinación de teclas necesitaba su clip y el salto entre clips era visible; ahora hay un
 * único objetivo continuo al que el cuerpo se acerca de forma exponencial, así que acelerar,
 * frenar y girar salen gratis y sin escalones.
 * Estilo elytra: el cuerpo sigue la mirada. Erguido (hover, combate) apenas se inclina; con el acelerador abierto se
 * tumba y apunta a donde miras.
 * SOLO CLIENTE y por jugador: funciona igual para el local y para los remotos, porque solo
 * necesita mirada y giro del cuerpo, que ambos tienen sincronizados.
 */
public final class FlightController {

    private FlightController() {}

    // ── Calibración. Lo ajustable del vuelo vive aquí. ──────────────────

    /** Cabeceo del cuerpo erguido (hover, combate), como fracción de la mirada: solo se insinúa hacia dónde miras. */
    private static final float UPRIGHT_PITCH_FOLLOW = 0.25f;

    /** Grados de inclinación base tumbado. 90 = completamente horizontal (superman). */
    private static final float PRONE_BASE_PITCH_DEG = 90f;

    /** Cuánto sigue el cuerpo tumbado a la mirada. 1.0 = la sigue entera. */
    private static final float PRONE_PITCH_FOLLOW = 0.9f;

    /** Acelerador desde el que el cuerpo empieza a tumbarse y tramo hasta ir tumbado del todo (mismo que FlightHitbox). */
    private static final double LEAN_FROM = 0.1, LEAN_SPAN = 0.3;

    /** Alabeo por giro: grados de banqueo por grado de rotación del cuerpo y tick. */
    private static final float BANK_PER_DEG = 2.0f;
    private static final float MAX_BANK_DEG = 25f;

    /**
     * MUELLE AMORTIGUADO por tick (P2.4 del plan de auditorías, 2026-11-26): {@code v += (objetivo - x) × K - v × D; x += v}.
     * Antes era un lerp: el cuerpo llegaba al objetivo sin inercia. Con el muelle se inclina, se pasa un poco y se asienta
     * (amortiguamiento ≈ D / (2·√K): cabeceo ~0,65, alabeo ~0,7, por debajo de 1 a propósito). Va por TICK y no por
     * fotograma, así que a pocos FPS no tiembla ni cambia de carácter. El cabeceo es más blando que el alabeo: cambiar de
     * rumbo pesa y el banqueo acompaña el giro casi al instante.
     */
    private static final float PITCH_K = 0.12f, PITCH_D = 0.45f;
    private static final float BANK_K = 0.25f, BANK_D = 0.70f;

    /** La cabeza contrarresta parte del cabeceo del cuerpo para no acabar mirando al suelo
     *  con el cuerpo horizontal. 0 = la cabeza va pegada al cuerpo; 1 = queda nivelada. */
    static final float HEAD_COUNTER = 0.55f;

    // ── Estado ───────────────────────────────────────────────────────────────

    /** Cabeceo y alabeo actuales, en RADIANES, y sus velocidades (rad/tick) del muelle. */
    public record Orientation(float pitch, float roll, float pitchVel, float rollVel) {
        static final Orientation ZERO = new Orientation(0f, 0f, 0f, 0f);
        boolean isZero() {
            return Math.abs(pitch) < 1.0e-4f && Math.abs(roll) < 1.0e-4f
                    && Math.abs(pitchVel) < 1.0e-4f && Math.abs(rollVel) < 1.0e-4f;
        }
    }

    private static final Map<UUID, Orientation> STATE = new ConcurrentHashMap<>();

    public static Orientation of(UUID id) {
        return STATE.getOrDefault(id, Orientation.ZERO);
    }

    /**
     * Un paso de simulación. Llamar UNA vez por tick y por jugador, esté volando o no: cuando
     * deja de volar el objetivo pasa a cero y el cuerpo se endereza solo, sin necesidad de
     * un estado de "aterrizando" aparte. {@code throttle}: acelerador del motor de vuelo (0..1; el de los remotos llega
     * sincronizado en tramos de 0,1).
     */
    public static void tick(AbstractClientPlayer p, boolean flying, double throttle) {
        Orientation cur = of(p.getUUID());

        float targetPitch = 0f;
        float targetRoll  = 0f;

        if (flying) {
            float lookDeg = p.getXRot(); // positivo = mirando abajo
            float lean = (float) Mth.clamp((throttle - LEAN_FROM) / LEAN_SPAN, 0.0, 1.0);
            float pitchDeg = Mth.lerp(lean, lookDeg * UPRIGHT_PITCH_FOLLOW,
                    PRONE_BASE_PITCH_DEG + lookDeg * PRONE_PITCH_FOLLOW);
            targetPitch = (float) Math.toRadians(pitchDeg);

            float turn = Mth.wrapDegrees(p.yBodyRot - p.yBodyRotO);
            float bankDeg = Mth.clamp(turn * BANK_PER_DEG, -MAX_BANK_DEG, MAX_BANK_DEG);
            targetRoll = (float) Math.toRadians(bankDeg);
        }

        float pv = cur.pitchVel() + (targetPitch - cur.pitch()) * PITCH_K - cur.pitchVel() * PITCH_D;
        float rv = cur.rollVel() + (targetRoll - cur.roll()) * BANK_K - cur.rollVel() * BANK_D;
        Orientation next = new Orientation(cur.pitch() + pv, cur.roll() + rv, pv, rv);
        if (!flying && next.isZero()) STATE.remove(p.getUUID());
        else STATE.put(p.getUUID(), next);
    }

    public static void prune(Level level) {
        STATE.keySet().removeIf(id -> level.getPlayerByUUID(id) == null);
    }

    public static void clear() { STATE.clear(); }
}