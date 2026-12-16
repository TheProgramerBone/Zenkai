package com.hmc.zenkai.client.fly;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.CombatModeClientState;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.client.combat.GrabClientState;
import com.hmc.zenkai.client.combat.StunClientState;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.config.ServerConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/**
 * Motor del vuelo (P2.1 y P2.2 del plan de auditorías, 2026-11-26): VELOCIDAD IMPUESTA con dos regímenes. Sustituye a
 * FlightMovement (empuje hacia la mirada encima del vuelo de vanilla) y a FlightCruise (el ciclo OFF/rápido/crucero).
 *
 * VUELO DE VIAJE (fuera de modo combate), estilo ViltrumiteFlight: un acelerador {@link #throttle} de 0 a 1.
 *  - W mantenida lo sube (rampa {@code fly.ramp_up_ticks}); soltarla lo baja al doble de ritmo; S frena al cuádruple.
 *  - Control FIJA/SUELTA el acelerador actual: crucero sin mantener W (sustituye al ciclo de Control).
 *  - Estado: 0 = HOVER, &gt; 0 = CRUCERO, ≥ {@link #SONIC_AT} = SÓNICO. Velocidad = mirada × (hover + T × (máx − hover)).
 *  - En HOVER se flota en 6 ejes (WASD + Espacio/Shift) a la velocidad de vuelo base; en crucero la dirección es la
 *    mirada y Espacio/Shift no cuentan.
 *  - Chocar con una pared, el suelo o el techo en crucero baja a HOVER.
 * VUELO DE COMBATE (modo combate): sin acelerador. 6 ejes relativos a la cámara a una velocidad propia (la mitad del
 * bono, como el antiguo «vuelo suelto») con aceleración y frenado rápidos. Con LOCK-ON: A/D ORBITAN al fijado a radio
 * constante, W acerca hasta {@link #MELEE_RADIUS} y frena ahí (nunca se pasa de largo), S aleja. Así el PvP aéreo no
 * tiene el problema de Viltrumite (la dirección ES la cámara: para golpear hay que mirar al rival, y mirarlo te lanza
 * contra él; ver la auditoría en `referencias/mods/viltrumiteflight…/AUDITORIA-zenkai.md`).
 *
 * GOLPE RECIBIDO = HOVER (decisión del usuario): cualquier impulso que el SERVIDOR imponga al jugador (knockback, agarre,
 * remate, onda, dash propio) llega como ClientboundSetEntityMotionPacket (solo se manda al propio con hurtMarked) y
 * {@link #onServerImpulse} baja a HOVER y suelta el control {@link #STAGGER_TICKS}: la física de vanilla se lleva el
 * empuje y después el motor retoma desde la velocidad que haya. Aturdido o agarrado, tampoco hay control.
 *
 * CÓMO IMPONE LA VELOCIDAD: el motor guarda SU velocidad ({@link #vel}), la acerca cada tick a la deseada y la escribe en
 * deltaMovement. Nunca la relee de deltaMovement mientras manda (la física de vanilla la amortigua después del
 * movimiento y releerla encogía la velocidad tick a tick: la trampa de `refSpeed` de la guía). Para que el desplazamiento
 * del tick siguiente sea EXACTAMENTE {@link #vel}: el empuje de WASD de vanilla se anula en
 * {@link #onMovementInput} (se guardan antes las teclas) y el empuje vertical que vanilla suma con Espacio/Shift
 * ({@code ±flyingSpeed × 3}, LocalPlayer.aiStep) se descuenta en ese mismo evento, con las teclas del tick que lo aplica. Espacio NO se anula: el doble toque para
 * aterrizar lo lee vanilla de ahí.
 *
 * SOLO jugador local: la posición es predicción de cliente y el servidor la acepta con abilities.flying. El servidor
 * recibe el acelerador por FlyThrustPacket (pose, hitbox, turbo) y fija el techo de velocidad en flyingSpeed (skill Fly,
 * poder, turbo, pesas): {@code velocidad máxima = flyingSpeed × }{@link #TERMINAL_FACTOR}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class FlightMotor {
    private FlightMotor() {}

    public enum State { HOVER, CRUISE, SONIC }

    /** Desde este acelerador el vuelo es SÓNICO. */
    public static final double SONIC_AT = 0.8;
    /** flyingSpeed → bloques/tick: velocidad terminal del vuelo de vanilla (a × 0,91 / 0,09 ≈ 10,1 a), así los escalones
     *  de poder del servidor valen lo mismo que antes. */
    public static final double TERMINAL_FACTOR = 10.1;
    /** Fracción del bono de velocidad que tiene el vuelo de combate (el antiguo «vuelo suelto» rendía la mitad). */
    private static final double COMBAT_BONUS_FRACTION = 0.5;
    /** Radio de cuerpo a cuerpo al que el acercamiento con lock-on frena y se queda. */
    public static final double MELEE_RADIUS = 2.6;
    /** Tramo (bloques) antes del radio en el que el acercamiento va frenando. */
    private static final double APPROACH_EASE = 1.5;
    /** Ticks sin control tras un impulso del servidor. */
    public static final int STAGGER_TICKS = 8;

    /** Acercamiento por tick de la velocidad a la deseada. Viaje: con peso; hover y combate: casi inmediato
     *  (0,45 → 90 % en ~4 ticks, lo que pedía el plan para el combate). */
    private static final double TRAVEL_LERP = 0.3;
    private static final double HOVER_LERP = 0.45;
    private static final double COMBAT_LERP = 0.45;
    /** Estilo creativo: planeo horizontal parecido al de vanilla (que amortigua ×0,91 por tick y tarda ~10 ticks en pararse). */
    private static final double CREATIVE_LERP = 0.2;

    private static double throttle;
    private static boolean locked;
    private static int stagger;
    private static Vec3 vel = Vec3.ZERO;
    private static boolean imposing;
    /** Radio de la órbita en curso con lock-on (-1 = sin órbita). */
    private static double orbitRadius = -1;
    /** Entidad alrededor de la que se mide {@link #orbitRadius}. Medido con la telemetría (2026-11-27): si el lock-on salta a
     *  otro objetivo a mitad de la órbita (el anterior muere o se pierde), el radio viejo (10) contra la distancia nueva (40)
     *  daba la corrección radial al máximo y el jugador salía disparado hacia el nuevo objetivo. */
    private static int orbitTargetId = -1;
    /** Lanzamiento en curso (despegue explosivo): ticks que quedan, total y velocidad vertical inicial. */
    private static int launchTicks, launchTotal;
    private static double launchVy;
    /** Teclas de movimiento leídas ANTES de anular los impulsos de vanilla. */
    private static boolean keyF, keyB, keyL, keyR;
    /** S se usó para FRENAR un crucero: mientras siga pulsada no cuenta como «atrás» en HOVER. Medido con la telemetría
     *  (2026-11-27): sin esto, al llegar el acelerador a 0 con S aún pulsada el hover lanzaba al jugador hacia atrás a su
     *  velocidad base (0,45 b/t) en el mismo tick: frenar acababa en rebote. Se suelta al soltar S. */
    private static boolean brakeLatch;

    public static double throttle() { return throttle; }

    public static boolean locked() { return locked; }

    public static State state() {
        return throttle >= SONIC_AT ? State.SONIC : throttle > 0 ? State.CRUISE : State.HOVER;
    }

    /** ¿Manda el motor este tick? (Si no, la física de vanilla.) */
    public static boolean imposing() { return imposing; }

    /**
     * Lanzamiento hacia arriba sostenido (despegue explosivo, FlightLaunchPacket): durante {@code ticks} la vertical va de {@code vy} a
     * un cuarto, frenando en lineal, y la horizontal se conserva amortiguada. Un golpe recibido lo corta (onServerImpulse).
     */
    public static void launch(double vy, int ticks) {
        launchVy = vy;
        launchTotal = ticks;
        launchTicks = ticks;
        throttle = 0;
        locked = false;
        stagger = 0;
    }

    public static void reset() {
        brakeLatch = false;
        launchTicks = 0;
        throttle = 0;
        locked = false;
        stagger = 0;
        vel = Vec3.ZERO;
        imposing = false;
        orbitRadius = -1;
    }

    /** Impulso impuesto por el servidor al jugador local (golpe, agarre, onda, dash): HOVER y control suelto un rato. */
    public static void onServerImpulse(LocalPlayer p) {
        if (!p.getAbilities().flying) return;
        throttle = 0;
        locked = false;
        launchTicks = 0;
        stagger = STAGGER_TICKS;
        imposing = false;
        vel = p.getDeltaMovement();
    }

    /** Control: fija o suelta el crucero (solo vuelo de viaje con el acelerador abierto). */
    public static void toggleLock(LocalPlayer p) {
        // En estilo creativo Control es el esprint (se mantiene), no un crucero fijo.
        if (CombatModeClientState.isActive() || throttle <= 0 || ClientConfig.flightCreativeStyle()) return;
        locked = !locked;
        p.displayClientMessage(Component.translatable(locked ? "messages.zenkai.fly_cruise.on" : "messages.zenkai.fly_cruise.off")
                .withStyle(locked ? ChatFormatting.AQUA : ChatFormatting.GRAY), true);
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!(e.getEntity() instanceof LocalPlayer p)) return;
        var in = e.getInput();
        keyF = in.up;
        keyB = in.down;
        keyL = in.left;
        keyR = in.right;
        // Mientras manda el motor, vanilla no empuja en horizontal: su empuje iría en la dirección del yaw y torcería
        // el rumbo impuesto. Espacio/Shift se dejan (el doble toque de Espacio aterriza) y se descuentan al escribir.
        if (imposing && p.getAbilities().flying) {
            in.forwardImpulse = 0f;
            in.leftImpulse = 0f;
            // Empuje vertical de vanilla (LocalPlayer.aiStep suma ±flyingSpeed × 3 con Espacio/Shift JUSTO DESPUÉS de este
            // evento): se descuenta aquí, con las teclas de ESTE tick. Antes se descontaba al escribir la velocidad (fin del
            // tick anterior) con las teclas de entonces, y cada pulsación o suelta de Espacio/Shift dejaba un tirón de
            // 3 × flyingSpeed (grande con un techo de velocidad alto): el vuelo «se movía raro» al subir y bajar.
            int vin = (in.jumping ? 1 : 0) - (in.shiftKeyDown ? 1 : 0);
            if (vin != 0) {
                Vec3 dm = p.getDeltaMovement();
                p.setDeltaMovement(dm.x, dm.y - vin * p.getAbilities().getFlyingSpeed() * 3.0, dm.z);
            }
        }
    }

    /** Velocidad que el motor impone (bloques/tick); para la telemetría y el puente de desarrollo. */
    public static Vec3 vel() { return vel; }

    public static int stagger() { return stagger; }

    public static int launchTicks() { return launchTicks; }

    public static double orbitRadius() { return orbitRadius; }

    /** Teclas de movimiento vistas este tick, como «FBLR» (guion si no). */
    public static String keys() {
        return (keyF ? "F" : "-") + (keyB ? "B" : "-") + (keyL ? "L" : "-") + (keyR ? "R" : "-");
    }

    private static Vec3 lastPos;

    public static void tick(LocalPlayer p, boolean flying) {
        tickMotor(p, flying);
        if (com.hmc.zenkai.util.DevTelemetry.flight && flying) logTick(p);
        lastPos = flying ? p.position() : null;
    }

    /** Una línea [ZFLY] por tick volando (canal flight de DevTelemetry). «moved» es el desplazamiento REAL del tick anterior
     *  (posición contra posición), lo que de verdad recorrió el jugador; «vel» es lo que el motor pide. */
    private static void logTick(LocalPlayer p) {
        double moved = lastPos == null ? 0.0 : p.position().distanceTo(lastPos);
        LivingEntity target = LockOnClientState.hasTarget() ? LockOnClientState.target(Minecraft.getInstance()) : null;
        com.hmc.zenkai.util.DevTelemetry.log("ZFLY",
                "t={} st={} thr={} lock={} imp={} stg={} launch={} combat={} keys={}{}{} vel={} moved={} vMax={} pos={},{},{} yaw={} pitch={} bbH={} hc={} vc={} ground={} tgt={} orbitR={}",
                p.level().getGameTime(), state(), fmt(throttle), locked, imposing, stagger, launchTicks,
                CombatModeClientState.isActive(), keys(), p.input.jumping ? "J" : "-", p.input.shiftKeyDown ? "S" : "-",
                fmt(vel.length()), fmt(moved), fmt(p.getAbilities().getFlyingSpeed() * TERMINAL_FACTOR),
                fmt(p.getX()), fmt(p.getY()), fmt(p.getZ()), fmt(p.getYRot()), fmt(p.getXRot()), fmt(p.getBbHeight()),
                p.horizontalCollision, p.verticalCollision, p.onGround(),
                target == null ? "-" : fmt(p.distanceTo(target)), fmt(orbitRadius));
    }

    private static String fmt(double d) {
        return String.format(java.util.Locale.ROOT, "%.3f", d);
    }

    private static void tickMotor(LocalPlayer p, boolean flying) {
        if (!flying) { reset(); return; }

        // Técnicas que fijan la velocidad desde el servidor cada tick (picado, evasiva): no se pelea con ellas.
        var action = com.hmc.zenkai.client.action.ActionStateClient.local();
        boolean serverDriven = action.physBusy()
                && (action.payload() == com.hmc.zenkai.feature.technique.PhysicalTechnique.DIVE.ordinal()
                || action.payload() == com.hmc.zenkai.feature.technique.PhysicalTechnique.EVADE.ordinal());
        if (serverDriven || StunClientState.localStunned() || GrabClientState.isHeld()) {
            throttle = 0;
            locked = false;
            release(p);
            return;
        }
        if (stagger > 0) {
            stagger--;
            release(p);
            return;
        }

        if (launchTicks > 0) {
            // Lanzamiento: sube sostenido y frena poco a poco (soltando el control, la vertical de vanilla lo mataría en 3-4 ticks).
            double t = 1.0 - (double) launchTicks / launchTotal;
            launchTicks--;
            vel = new Vec3(vel.x * 0.85, launchVy * (1.0 - 0.75 * t), vel.z * 0.85);
            imposing = true;
            p.setDeltaMovement(vel);
            return;
        }

        double fs = p.getAbilities().getFlyingSpeed();
        double vMax = fs * TERMINAL_FACTOR;
        double hover = Math.min(vMax, ServerConfig.flyBaseSpeed() * TERMINAL_FACTOR);
        boolean combat = CombatModeClientState.isActive();

        Vec3 desired;
        double lerp;
        if (combat) {
            throttle = 0;
            locked = false;
            desired = combatDesired(p, hover + (vMax - hover) * COMBAT_BONUS_FRACTION);
            lerp = COMBAT_LERP;
        } else if (ClientConfig.flightCreativeStyle()) {
            orbitRadius = -1;
            locked = false;
            updateCreativeThrottle();
            double speed = hover + throttle * (vMax - hover);
            // Vertical: como el esprint de creativo, que dobla la velocidad; con el techo entero subir y bajar era incontrolable.
            desired = creativeDesired(p, speed, Math.min(speed, hover * 2.0));
            lerp = CREATIVE_LERP;
        } else {
            orbitRadius = -1;
            updateThrottle(p);
            desired = travelDesired(p, hover, vMax);
            lerp = throttle > 0 ? TRAVEL_LERP : HOVER_LERP;
        }

        // En el estilo creativo la vertical responde rápido (como vanilla, que la amortigua ×0,6) aunque la horizontal planee.
        double lerpY = combat || !ClientConfig.flightCreativeStyle() ? lerp : HOVER_LERP;
        vel = new Vec3(Mth.lerp(lerp, vel.x, desired.x), Mth.lerp(lerpY, vel.y, desired.y), Mth.lerp(lerp, vel.z, desired.z));
        if (desired.lengthSqr() == 0.0 && vel.lengthSqr() < 1.0e-5) vel = Vec3.ZERO;
        imposing = true;

        // El empuje vertical de Espacio/Shift de vanilla se descuenta en onMovementInput, con las teclas del tick que lo aplica.
        p.setDeltaMovement(vel.add(com.hmc.zenkai.client.world.namek.NamekWind.gust(p)));
    }

    /** Suelta el control: la física de vanilla manda y el motor se sincroniza con ella para retomar sin tirón. */
    private static void release(LocalPlayer p) {
        imposing = false;
        vel = p.getDeltaMovement();
        orbitRadius = -1;
    }

    private static void updateThrottle(LocalPlayer p) {
        int up = Math.max(1, ServerConfig.flyRampUpTicks());
        if (!keyB) brakeLatch = false;
        else if (throttle > 0) brakeLatch = true;
        if (keyB) {
            throttle -= 4.0 / up;
            locked = false;
        } else if (keyF) {
            throttle += 1.0 / up;
        } else if (!locked) {
            throttle -= 2.0 / up;
        }
        // Chocar en crucero (pared, suelo o techo) baja a HOVER.
        if (throttle > 0 && (p.horizontalCollision || p.verticalCollision)) {
            throttle = 0;
            vel = Vec3.ZERO;
        }
        throttle = Mth.clamp(throttle, 0.0, 1.0);
        if (throttle <= 0) locked = false;
    }

    /**
     * Estilo creativo (opción de cliente {@code flight_fx.creative_style}): el acelerador solo se abre manteniendo la tecla de
     * esprintar con W, y se cierra rápido al soltarla (como el esprint del vuelo creativo, que dobla la velocidad mientras dura).
     * Se sigue usando el acelerador y no un booleano para que el servidor (turbo, hitbox), la pose tumbada, el viento y los
     * efectos sónicos funcionen igual que en el crucero.
     */
    private static void updateCreativeThrottle() {
        int up = Math.max(1, ServerConfig.flyRampUpTicks());
        brakeLatch = false;
        boolean sprint = Minecraft.getInstance().options.keySprint.isDown();
        if (sprint && keyF) throttle += 1.0 / up;
        else throttle -= 4.0 / up;
        throttle = Mth.clamp(throttle, 0.0, 1.0);
    }

    /** Estilo creativo: WASD en horizontal según el yaw (mirar arriba o abajo NO cambia la altura), Espacio/Shift en vertical. */
    private static Vec3 creativeDesired(LocalPlayer p, double speed, double vSpeed) {
        double yaw = Math.toRadians(p.getYRot());
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        int f = (keyF ? 1 : 0) - (keyB ? 1 : 0);
        int s = (keyR ? 1 : 0) - (keyL ? 1 : 0);
        int v = (p.input.jumping ? 1 : 0) - (p.input.shiftKeyDown ? 1 : 0);
        Vec3 h = fwd.scale(f).add(right.scale(s));
        if (h.lengthSqr() > 1.0e-6) h = h.normalize().scale(speed);
        return new Vec3(h.x, v * vSpeed, h.z);
    }

    private static Vec3 travelDesired(LocalPlayer p, double hover, double vMax) {
        if (throttle > 0) return p.getLookAngle().scale(hover + throttle * (vMax - hover));
        // HOVER: 6 ejes a la velocidad base (W no llega aquí: abre el acelerador en el mismo tick).
        double yaw = Math.toRadians(p.getYRot());
        Vec3 fwd = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-fwd.z, 0, fwd.x);
        int f = (keyF ? 1 : 0) - (keyB && !brakeLatch ? 1 : 0);
        int s = (keyR ? 1 : 0) - (keyL ? 1 : 0);
        int v = (p.input.jumping ? 1 : 0) - (p.input.shiftKeyDown ? 1 : 0);
        Vec3 dir = fwd.scale(f).add(right.scale(s)).add(0, v, 0);
        return dir.lengthSqr() < 1.0e-6 ? Vec3.ZERO : dir.normalize().scale(hover);
    }

    private static Vec3 combatDesired(LocalPlayer p, double speed) {
        int f = (keyF ? 1 : 0) - (keyB ? 1 : 0);
        int s = (keyR ? 1 : 0) - (keyL ? 1 : 0);
        int v = (p.input.jumping ? 1 : 0) - (p.input.shiftKeyDown ? 1 : 0);
        LivingEntity target = LockOnClientState.hasTarget() ? LockOnClientState.target(Minecraft.getInstance()) : null;

        if (target == null) {
            orbitRadius = -1;
            double yaw = Math.toRadians(p.getYRot());
            Vec3 right = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw));
            Vec3 dir = p.getLookAngle().scale(f).add(right.scale(s)).add(0, v, 0);
            return dir.lengthSqr() < 1.0e-6 ? Vec3.ZERO : dir.normalize().scale(speed);
        }

        Vec3 me = p.position().add(0, p.getBbHeight() * 0.5, 0);
        Vec3 to = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(me);
        double dist = to.length();
        Vec3 r = dist > 1.0e-3 ? to.scale(1.0 / dist) : p.getLookAngle();
        Vec3 rh = new Vec3(r.x, 0, r.z);
        if (rh.lengthSqr() < 1.0e-6) {
            double yaw = Math.toRadians(p.getYRot());
            rh = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        rh = rh.normalize();
        Vec3 right = new Vec3(-rh.z, 0, rh.x);

        Vec3 out = Vec3.ZERO;
        if (f > 0) {
            // Acercarse frena al llegar al radio de golpe: nunca se pasa de largo.
            out = out.add(r.scale(Mth.clamp((dist - MELEE_RADIUS) / APPROACH_EASE, 0.0, 1.0)));
        } else if (f < 0) {
            out = out.subtract(r);
        }
        if (s != 0) {
            if (orbitRadius < 0 || f != 0 || orbitTargetId != target.getId()) orbitRadius = dist;
            orbitTargetId = target.getId();
            out = out.add(right.scale(s));
            // Corrección radial: la tangente sola abre la órbita en espiral (cada paso recto sale del círculo).
            out = out.add(r.scale(Mth.clamp((dist - orbitRadius) * 0.5, -1.0, 1.0)));
        } else {
            orbitRadius = -1;
        }
        if (v != 0) out = out.add(0, v, 0);
        double len = out.length();
        if (len < 1.0e-6) return Vec3.ZERO;
        // Sin normalizar por debajo de 1: el acercamiento frenado conserva su fracción de velocidad.
        return out.scale(speed / Math.max(1.0, len));
    }
}
