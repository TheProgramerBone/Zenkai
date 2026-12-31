package com.hmc.zenkai.event.tick;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.weights.WeightSystem;
import com.hmc.zenkai.Zenkai;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;

/** Vuelo: habilitación, velocidad, coste de ki y hitbox del boost. */
public final class FlightSystem {
    private FlightSystem() {}

    /** Empujón del turbo sobre la velocidad final. Mismo valor que en tierra a propósito:
     *  el turbo debe sentirse igual corriendo que volando. Candidato a StatsConfig. */
    private static final double TURBO_SPEED_MULT = 1.35;

    // ── Aterrizaje de emergencia ────────────────────────────────────────────
    /** Por debajo de esta altura sobre el suelo, perder la capacidad de volar corta en seco
     *  como antes: una caída de un par de bloques no necesita planeo. */
    private static final double EMERGENCY_LANDING_MIN_HEIGHT = 4.0;
    /** Tope de ticks del planeo forzado — red de seguridad (vacío bajo los pies, ground-check
     *  que falla) más que el camino normal: lo normal es cortar antes por tocar el suelo. */
    private static final int EMERGENCY_LANDING_MAX_TICKS = 200; // 10s
    /** Velocidad multiplicada casi a la mínima: el planeo debe sentirse frenado, no como vuelo
     *  normal con descuento. */
    private static final double EMERGENCY_LANDING_SPEED_MULT = 0.35;
    /** Descenso forzado (bloques/tick) mientras dura el planeo — `ab.flying` sigue en true
     *  durante el planeo (anula la gravedad de vanilla), así que sin esto el jugador se quedaría
     *  flotando en vez de bajar. */
    private static final double EMERGENCY_LANDING_DESCENT_SPEED = 0.12;
    private static final double EMERGENCY_LANDING_VERTICAL_LERP = 0.3;
    private static final double GROUND_CHECK_MAX_DIST = 64.0;
    private static final double TAKEOFF_MIN_KI_FRACTION = 0.05;

    /** Modificador transitorio sobre {@code NeoForgeMod.CREATIVE_FLIGHT}: es la CAPACIDAD de volar
     *  (el sustituto no deprecado de {@code Abilities.mayfly}; {@code Player.mayFly()} lee ambos). */
    private static final ResourceLocation FLIGHT_CAPABILITY_ID =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "flight_capability");

    /** ¿Está pagando el vuelo? Mientras tanto no hay regen pasivo de ki: la igualaba y volar salía gratis. */
    public static boolean payingCruise(Player p) {
        return p.getAbilities().flying && !p.isCreative() && !p.isSpectator() && ServerConfig.flyCruiseKiPercent() > 0.0;
    }

    /** Activa/desactiva la capacidad de volar. @return true si cambió. El atributo se sincroniza
     *  solo al cliente (es syncable), así que el doble salto nativo lo ve sin paquete propio. */
    public static boolean setFlightCapability(Player p, boolean can) {
        AttributeInstance attr = p.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (attr == null) return false;
        boolean has = attr.hasModifier(FLIGHT_CAPABILITY_ID);
        if (can == has) return false;
        if (can) {
            attr.addTransientModifier(new AttributeModifier(
                    FLIGHT_CAPABILITY_ID, 1.0, AttributeModifier.Operation.ADD_VALUE));
        } else {
            attr.removeModifier(FLIGHT_CAPABILITY_ID);
        }
        return true;
    }

    public static void tick(TickCtx c, boolean turboOn) {
        Player p = c.p();
        PlayerStatsAttachment att = c.att();
        PlayerStateFlags flags = att.flags();
        if (p.isCreative() || p.isSpectator()) return;

        var ab = p.getAbilities();
        // Mirador del tick ANTERIOR, leído ANTES de refrescarlo más abajo — hace falta para
        // detectar el flanco "empieza a volar" (despegue con impulso, ver más abajo).
        boolean wasFlying = att.isFlyEnabled();

        // mayfly = CAPACIDAD, sin toggle intermedio: igual que el vuelo creativo, en cuanto se
        // tiene la habilidad Fly (y no se está sobrecargado) el doble salto NATIVO de vanilla
        // despega y aterriza por su cuenta. Antes había un flag propio (isFlyEnabled) que un
        // keybind ponía en true ANTES de que mayfly se activara, y el propio doble salto que
        // el jugador usaba para pedir ese toggle competía con el doble salto que vanilla
        // necesita ver con mayfly YA en true para despegar de verdad — el toggle llegaba un
        // tick tarde (viaje de paquete de por medio) y esa ventana de doble salto ya se había
        // cerrado: el jugador se caía con el ícono de "modo" encendido, y cada intento
        // siguiente volvía a alternar el flag sin nunca despegar (Guía: jugador/jugador-razas-formas.md,
        // vuelo). Quitar el intermedio y dejar que mayfly refleje solo la capacidad arregla
        // la carrera de raíz.
        boolean overloaded = WeightSystem.isOverloaded(att.getWeightLoad());
        boolean canFlyNow = SkillEffects.canFly(p) && !overloaded;
        // El crucero cobra ki: a cero se baja planeando, y no se vuelve a despegar hasta recuperar un mínimo (sin ese margen,
        // el regen pasivo encendía y apagaba el vuelo cada segundo).
        double cruisePercent = ServerConfig.flyCruiseKiPercent();
        int takeoffKi = (int) Math.ceil(att.getEnergyMax() * TAKEOFF_MIN_KI_FRACTION);
        boolean outOfKi = cruisePercent > 0.0 && att.isRaceChosen()
                && (ab.flying && flags.getEmergencyLandingTicks() <= 0 ? att.getEnergy() <= 0 : att.getEnergy() < takeoffKi);
        canFlyNow &= !outOfKi;

        // Aterrizaje de emergencia: perder canFlyNow a media altura (sobrecarga, respec de la
        // skill Fly) ya NO corta mayfly/flying en el mismo tick — eso tiraba al jugador en
        // caída libre desde donde estuviera. Un planeo forzado de unos ticks (velocidad muy
        // recortada + descenso constante) lo baja al suelo antes de cortar de verdad.
        int grace = flags.getEmergencyLandingTicks();
        if (canFlyNow) {
            grace = 0; // recuperó la capacidad (p. ej. soltó peso): fin del planeo, vuelo normal
        } else if (ab.flying && (grace <= 0 || outOfKi)
                && heightAboveGround(p) > EMERGENCY_LANDING_MIN_HEIGHT) {
            grace = EMERGENCY_LANDING_MAX_TICKS; // se acaba de perder la capacidad en el aire
        }
        boolean emergencyLanding = grace > 0 && !p.onGround();
        flags.setEmergencyLandingTicks(emergencyLanding ? grace - 1 : 0);

        boolean effectiveCanFly = canFlyNow || emergencyLanding;
        if (setFlightCapability(p, effectiveCanFly)) {
            if (!effectiveCanFly) ab.flying = false;
            p.onUpdateAbilities();
        }

        // isFlyEnabled ahora es un ESPEJO de solo lectura de ab.flying, no algo que el
        // jugador active: abilities.flying es fiable para el jugador local pero NO viaja a
        // los clientes que trackean a este jugador (no es un dato sincronizado de entidad),
        // así que ZenkaiCommonAnimations/AuraTiltController/ClientZenkaiPalTick leen este
        // flag —que sí sincroniza PlayerStatsAttachment— para saber si un jugador REMOTO
        // está volando de verdad en este preciso tick.
        if (att.isFlyEnabled() != ab.flying) att.setFlyEnabled(ab.flying);

        // Despegue con impulso (ki jump): flanco !wasFlying -> ab.flying. Sale del doble salto
        // NATIVO de vanilla (mayfly ya en true), así que el único sitio server-side donde se
        // puede atrapar la transición es comparando contra el espejo del tick anterior.
        if (!wasFlying && ab.flying && canFlyNow
                && p instanceof net.minecraft.server.level.ServerPlayer sp
                && com.hmc.zenkai.feature.flight.ExplosiveTakeoff.tryOnTakeoff(sp)) {
            // Despegue EXPLOSIVO (doble salto cargando ki, P2.9): onda, escombros e impulso propio; cobra su ki aparte.
        } else if (!wasFlying && ab.flying && canFlyNow) {
            double impulse = ServerConfig.flyTakeoffImpulse();
            Vec3 dv = p.getDeltaMovement();
            if (dv.y < impulse) p.setDeltaMovement(dv.x, impulse, dv.z); // no restar un salto ya más rápido
            double cost = ServerConfig.flyTakeoffKiCost() * SkillEffects.flyKiDrainFactor(p);
            if (cost > 0.0) att.addKi(-cost);
        }

        // Acelerador del motor de vuelo (client/fly/FlightMotor, por FlyThrustPacket). La rampa vive en el cliente desde la
        // P2.1 (2026-11-26): el servidor solo lo lee para el turbo y la hitbox.
        if (!ab.flying || emergencyLanding) flags.setFlyThrottle(0.0);
        double throttle = flags.getFlyThrottle();
        boolean flyTurbo = ab.flying && throttle > 0.0 && turboOn && !emergencyLanding;

        float newSpeed;
        if (emergencyLanding) {
            // Planeo forzado: velocidad fija y baja, nada de escalones/turbo/pesas — el punto
            // es frenar, no seguir rindiendo como vuelo normal.
            newSpeed = (float) (ServerConfig.flyBaseSpeed() * EMERGENCY_LANDING_SPEED_MULT);
        } else {
            // Techo = habilidad Fly × estadísticas (P2.10, 2026-11-27: antes solo la habilidad y un jugador con stats altísimas
            // iba igual que uno recién creado). DEX sigue sin intervenir (alimentaba defensa, velocidad y vuelo a la vez); el
            // factor sale del PODER frente a un recién creado de la raza, y el tope de config es el límite real.
            double max = SkillEffects.flyCeiling(p);
            // Se interpola desde 1.0 (vuelo vanilla): con 0% de poder el multiplicador cae a 1.0.
            // flyingSpeed es el TECHO de velocidad (crucero con el acelerador a fondo): el motor del cliente lo
            // multiplica por su acelerador. El vuelo de combate usa la mitad del bono y el hover la base.
            double mult = 1.0 + (max - 1.0) * att.powerFraction();
            // El turbo multiplica FUERA del escalón: efecto constante y perceptible.
            if (flyTurbo) mult *= TURBO_SPEED_MULT;
            // Pesas al final, igual que en tierra.
            mult *= WeightSystem.moveFactor(att.getWeightLoad());
            newSpeed = (float) (ServerConfig.flyBaseSpeed() * mult);
        }

        // setFlyingSpeed en servidor NO llega al cliente sin onUpdateAbilities(), pero llamarlo
        // cada tick sería un paquete por tick: solo cuando la velocidad cambia de verdad.
        if (Math.abs(ab.getFlyingSpeed() - newSpeed) > 1.0e-4F) {
            if (com.hmc.zenkai.util.DevTelemetry.flight) {
                com.hmc.zenkai.util.DevTelemetry.log("ZFLY-S", "techo flyingSpeed {} -> {} (turbo={} emergencia={} poder={} pesas={})",
                        ab.getFlyingSpeed(), newSpeed, flyTurbo, emergencyLanding, att.powerFraction(), att.getWeightLoad());
            }
            ab.setFlyingSpeed(newSpeed);
            p.onUpdateAbilities();
        }

        if (emergencyLanding) {
            // `ab.flying` sigue true durante el planeo (anula la gravedad de vanilla): sin este
            // empuje explícito hacia abajo el jugador se quedaría flotando en el sitio en vez
            // de bajar.
            Vec3 dv = p.getDeltaMovement();
            double newY = Mth.lerp(EMERGENCY_LANDING_VERTICAL_LERP, dv.y, -EMERGENCY_LANDING_DESCENT_SPEED);
            p.setDeltaMovement(dv.x, newY, dv.z);
        }

        // Coste del crucero: una vez por segundo (el pool es entero y el gasto por tick se perdería al redondear).
        if (ab.flying && !emergencyLanding && cruisePercent > 0.0 && att.isRaceChosen() && p.tickCount % 20 == 0) {
            double cost = att.getEnergyMax() * cruisePercent / 100.0 * SkillEffects.flyKiDrainFactor(p);
            if (cost > 0.0) {
                att.addEnergy(-(int) Math.ceil(cost));
                com.hmc.zenkai.feature.player.PlayerLifeCycle.syncIfServer(p);
            }
        }

        // Coste del vuelo turbo: ki por tick reducido por Fly. El drenaje base del aura lo
        // cobra TurboServerState por su cuenta, y se auto-apaga si el ki llega a 0.
        if (flyTurbo) {
            double drain = ServerConfig.flyKiDrainPerTick() * SkillEffects.flyKiDrainFactor(p);
            if (drain > 0.0) att.addKi(-drain);
        }
    }

    /** Distancia en bloques hasta el primer bloque sólido por debajo del jugador, con tope
     *  GROUND_CHECK_MAX_DIST (para no rayar hasta el fondo del mundo sobre un vacío/HFIL). Usa
     *  el mismo patrón de ClipContext que InstantTransmissionSystem. */
    private static double heightAboveGround(Player p) {
        Vec3 from = p.position();
        Vec3 to = from.add(0, -GROUND_CHECK_MAX_DIST, 0);
        HitResult hit = p.level().clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() == HitResult.Type.MISS) return GROUND_CHECK_MAX_DIST;
        return from.y - hit.getLocation().y;
    }

    /** Hitbox según la inclinación (feature/flight/FlightHitbox), con el acelerador que mandó el cliente. Se llama justo
     *  después de tick(): aquí se lee getAbilities().flying directo porque esta instancia SÍ es la autoritativa. */
    public static void tickBoostHitbox(TickCtx c) {
        com.hmc.zenkai.feature.flight.FlightHitbox.tick(c.p(), c.att().flags().getFlyThrottle());
    }
}
