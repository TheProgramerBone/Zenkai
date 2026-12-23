package com.hmc.zenkai.client;

import com.hmc.zenkai.content.entity.misc.AbstractKintounEntity;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.client.input.KeyBindings;
import com.hmc.zenkai.feature.action.ActionPhase;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.pose.CombatPose;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.technique.TechniqueAnimOverride;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Pose;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class ClientZenkaiPalTick {

    /** Estado de animación por jugador (antes era global -> por eso solo animaba al local). */
    private static final class AnimState {
        boolean lastHeld = false;
        int chainTicks = 0;
        // Vuelo: cuatro animaciones, un estado y un temporizador. Ya no hay dirección.
        int flyState = FLY_OFF;
        int flyTimer = 0;          // cuenta atrás de start/stop hacia su siguiente estado
        boolean blockPlaying = false;
        // Transmisión Instantánea: pose de carga (TAB sostenido). Soltar TAB sin haber
        // confirmado con clic derecho corta en seco al instante (no hubo blink, nada que
        // animar). El blink SÍ predice su salida de inmediato al hacer clic derecho — ver
        // onInstantTransmissionConfirmClicked — sin esperar confirmación del servidor: pedido
        // explícito del usuario (el retraso del viaje de ida y vuelta se notaba), aceptando que
        // la animación de éxito se reproduzca igual si el blink termina fallando en silencio.
        boolean itPlaying = false;
        int pose = -1;             // ordinal de CombatPose puesta, -1 = ninguna
        int poseStartTicks = 0;    // cuenta atrás del start antes del loop
        AbstractKintounEntity.RidePose ride = AbstractKintounEntity.RidePose.NONE; // postura sobre la nube
        // Ki: se reacciona a CAMBIOS DE INSTANCIA (fase + set + startTick), no cada tick.
        ActionPhase kiPhase = null;
        int kiSet = -1;
        int kiVisual = -1;
        long kiStart = -1L;
        // Último clip de disparo de ki que se reprodujo, y si está congelado por un choque de
        // haces. Se recuerda el CLIP y no la fase: cuando el haz choca, el RELEASING del
        // ActionState puede haber terminado ya (un haz largo tarda en encontrar al otro).
        ResourceLocation lastKiRelease = null;
        boolean kiClashHold = false;
        // Subir ki: start -> loop, y solo quieto.
        boolean chargeKiPlaying = false;
        int chargeKiStartTicks = 0;
        /** La pose de carga puesta es la de sobrecarga. */
        boolean chargeKiOverdrive = false;
        // Físicas: solo remotos. El jugador local anima por predicción, no por sync.
        long physSeenStart = -1L;
        /** El clip del picado dura más que cualquier picado: se apaga al terminar la acción. */
        boolean diving;
        boolean diveLanded;
    }

    private static final Map<UUID, AnimState> STATES = new HashMap<>();

    /** Último valor del bit de boost enviado al servidor (edge-trigger, solo jugador local). */
    private static boolean lastFlyBoostSent = false;
    /** Último acelerador (0..100) enviado al servidor (ver FlyThrustPacket). */
    private static int lastThrottleSent = 0;
    /** Acelerador desde el que el cuerpo va tumbado (pose de boost). */
    private static final double BOOST_THROTTLE = 0.15;

    /**
     * Modo rápido de vuelo: Control lo enciende (y luego pasa a crucero y a OFF, ver el ciclo en
     * tickPlayer) mientras se está volando, no hace falta mantenerlo pulsado (antes había que sostener Ctrl+adelante sin soltar, y combinado con
     * mirar arriba/abajo se sentía mal). Solo jugador local: es un campo simple, no un mapa por
     * UUID.
     * Se apaga solo en cuanto se deja de volar (ver tickPlayer) — bug real reportado por el
     * usuario: al quedar encendido tras aterrizar (comportamiento de una ronda anterior, pedido
     * explícito en su momento), el badge ICON_FLY de ClientZenkaiHooks se quedaba pegado en el
     * HUD con el jugador en el suelo, porque ese badge solo mira este flag + canFly(), nunca si
     * se está volando de verdad ahora mismo.
     */
    public static boolean fastFlightMode = false;

    /** ¿La carga en curso terminará en una secuencia larga (primera vez de la forma, o «siempre larga»)? Solo formas con destino de hold. */
    public static boolean longWillReplaceHold(PlayerFormAttachment form, PlayerStatsAttachment stats) {
        if (com.hmc.zenkai.config.ClientConfig.longTransformMode() == com.hmc.zenkai.client.aura.compose.LongTransformMode.OFF) return false;
        net.minecraft.resources.ResourceLocation target = form.getHoldTargetForm();
        if (target == null) return false;
        if (!stats.flags().hasSeenLongCinematic(target.toString())) return true;
        // Misma regla que FirstTransformations.announceAtHoldStart: «siempre la larga» solo arranca al pulsar si la carga normal no es
        // más larga que la escena; si no, se ve la pose normal y la escena sale al completarse.
        return com.hmc.zenkai.config.ClientConfig.alwaysLongTransform()
                && form.holdTicksFor(com.hmc.zenkai.feature.forms.FormRegistry.get(target))
                        <= com.hmc.zenkai.feature.longtransform.FirstTransformations.LONG_SCENE_TICKS;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        KeyBindings.handleClientTick();

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        ZenkaiPalAnimations.applyFirstPersonPolicy(mc.player);
        for (AbstractClientPlayer p : mc.level.players()) {
            tickPlayer(mc, p);
        }

        STATES.keySet().removeIf(uuid -> mc.level.getPlayerByUUID(uuid) == null);
        com.hmc.zenkai.client.fly.FlightController.prune(mc.level);
        ActionStateClient.prune(mc.level);
        ClientFlyAnimState.prune(mc.level);
    }

    private static void tickPlayer(Minecraft mc, AbstractClientPlayer p) {
        var form  = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        PlayerStatsAttachment stats = p.getData(ZenkaiDataAttachments.PLAYER_STATS.get());

        AnimState st = STATES.computeIfAbsent(p.getUUID(), k -> new AnimState());

        AbstractKintounEntity.RidePose ride = p.getVehicle() instanceof AbstractKintounEntity cloud
                ? cloud.ridePoseOf(p) : AbstractKintounEntity.RidePose.NONE;
        if (ride != st.ride) {
            st.ride = ride;
            ZenkaiPalAnimations.playRide(p, ride);
        }

        // Derribado: forzamos la pose acostada del jugador local (los demás la reciben por DATA_POSE).
        if (stats.flags().isDowned()) {
            tickPose(p, st, -1);             // corta la postura si estaba puesta
            tickChargeKi(p, st, false, false); // y la de subir ki
            com.hmc.zenkai.client.fly.FlightController.tick(p, false, 0.0);
            driveFly(p, st, false, false);   // y aterriza la animación de vuelo
            if (p == mc.player) {
                com.hmc.zenkai.client.fly.FlightMotor.reset();
                com.hmc.zenkai.feature.flight.FlightHitbox.tick(p, 0.0); // derribado: la caja vuelve a la de vanilla
                p.setPose(p.isPassenger() ? Pose.STANDING : Pose.SWIMMING);
                p.setSwimming(!p.isPassenger());
                mc.player.input.forwardImpulse = 0;
                mc.player.input.leftImpulse = 0;
                mc.player.input.jumping = false;
                mc.player.input.shiftKeyDown = false;
                mc.player.setSprinting(false);
            }
            return;
        }

        // ── Animación de vuelo ──
        // Ya no se resuelve dirección: la postura es una sola y la orientación la pondrá el
        // FlightController. Boost = Ctrl + adelante, que es lo único que sigue siendo binario.
        if (p == mc.player) {
            boolean flying = !p.isCreative() && !p.isSpectator()
                    && stats.isFlyEnabled()
                    && p.getAbilities().flying;

            // Motor de vuelo (P2.1/P2.2, ver FlightMotor): Control fija o suelta el crucero; se drena la cola de clics
            // SIEMPRE para no arrastrar pulsaciones hechas en tierra hasta el próximo despegue.
            net.minecraft.client.player.LocalPlayer lp = (net.minecraft.client.player.LocalPlayer) p;
            while (mc.options.keySprint.consumeClick()) {
                if (flying) com.hmc.zenkai.client.fly.FlightMotor.toggleLock(lp);
            }
            com.hmc.zenkai.client.fly.FlightMotor.tick(lp, flying);
            double throttle = flying ? com.hmc.zenkai.client.fly.FlightMotor.throttle() : 0.0;
            // «Boost» = el cuerpo se tumba (pose, 1ª persona sin pasada corporal, turbo): crucero con algo de acelerador.
            boolean boosting = flying && throttle > BOOST_THROTTLE;
            fastFlightMode = boosting;
            com.hmc.zenkai.feature.flight.FlightHitbox.tick(p, throttle);
            int pct = (int) Math.round(throttle * 100.0);
            if (Math.abs(pct - lastThrottleSent) >= 5 || (pct == 0) != (lastThrottleSent == 0)
                    || (pct >= 80) != (lastThrottleSent >= 80)) {
                lastThrottleSent = pct;
                PacketDistributor.sendToServer(new com.hmc.zenkai.feature.ki.FlyThrustPacket(pct));
            }

            ClientFlyAnimState.sendIfChanged(flying, boosting);
            com.hmc.zenkai.client.fly.FlightController.tick(p, flying, throttle);
            driveFly(p, st, flying, boosting);
        } else {
            ClientFlyAnimState.Remote rs = ClientFlyAnimState.get(p.getId());
            boolean rFlying = rs != null && rs.flying();
            boolean rBoosting = rs != null && rs.boosting();
            com.hmc.zenkai.client.fly.FlightController.tick(p, rFlying, rs != null ? rs.throttle() : 0.0);
            driveFly(p, st, rFlying, rBoosting);
        }

        boolean heldNow = form.isTransformHeld();
        boolean canTransform = PlayerFormAttachment.canTransformFrom(p, stats.getRace(), form.getFormId());

        if (!canTransform) {
            // Sin transformación disponible (p. ej. humano/namekiano en base): solo limpiar
            // la anim de transformación. NO retornar: antes este return se tragaba las
            // animaciones de pose de combate y defensa de esas razas.
            if (st.lastHeld) {
                st.lastHeld = false;
                st.chainTicks = 0;
                ZenkaiPalAnimations.stopTransform(p);
            }
        } else {
            if (heldNow && p == mc.player) {
                mc.player.input.forwardImpulse = 0;
                mc.player.input.leftImpulse = 0;
                mc.player.input.jumping = false;
                mc.player.input.shiftKeyDown = false;
                mc.player.setSprinting(false);
            }

            // Si esta transformación va a ser la secuencia LARGA, la pose normal de mantener la tecla no se reproduce: la larga es
            // lo primero que se ve (la escena arranca al pulsar la tecla). Solo para el jugador propio, que es quien tiene
            // la preferencia y el estado de «forma ya vista».
            boolean animHeld = heldNow && !(p == mc.player && longWillReplaceHold(form, stats));

            if (animHeld && !st.lastHeld) {
                st.lastHeld = true;
                ZenkaiPalAnimations.playTransformStart(p);
                st.chainTicks = 10; // 0.5s
            }

            if (!animHeld && st.lastHeld) {
                st.lastHeld = false;
                st.chainTicks = 0;
                ZenkaiPalAnimations.stopTransform(p);
            }

            if (animHeld && st.chainTicks > 0) {
                st.chainTicks--;
                if (st.chainTicks == 0) {
                    ZenkaiPalAnimations.playTransformLoop(p);
                }
            }
        }

        // ── Quieto en tierra: condición para la pose de subir ki ──
        boolean still = p.onGround() && p.walkAnimation.speed() < 0.05f && !p.isSwimming();

        // ── Subir ki (tecla C) ──
        // Cargar en movimiento SÍ está permitido; lo que no se reproduce es la pose, porque
        // una pose sostenida sobre un jugador andando da resultados raros.
        // Va ANTES de la postura y tiene prioridad: comparten COMBAT_LAYER.
        boolean chargeKi = com.hmc.zenkai.client.aura.AuraClientState.isChargingKiHeld(p) && still;
        boolean overdrive = chargeKi && stats.isOverdriveCharging() && stats.getPowerPercent() >= 100;
        tickChargeKi(p, st, chargeKi, overdrive);

        // ── Postura de la rueda (la propia se deja sola al moverse, ver PoseClientState) ──
        if (p == mc.player) PoseClientState.tickLocal(mc.player);
        int pose = p == mc.player ? PoseClientState.local() : PoseClientState.of(p.getId());
        tickPose(p, st, chargeKi ? -1 : pose);

        // ── Técnicas de ki: local y remotos por igual, desde el estado sincronizado ──
        tickKiAnim(p, st);
        if (p != mc.player) tickPhysAnim(p, st);
        tickDiveEnd(p, st, mc);

        // ── Animación de defensa (local: estado propio instantáneo; remotos: sync) ──
        boolean blockingNow = (p == mc.player)
                ? CombatModeClientState.isBlockingLocal()
                : CombatModeClientState.isBlockingRemote(p.getId());
        if (blockingNow && !st.blockPlaying) {
            st.blockPlaying = true;
            ZenkaiPalAnimations.playBlock(p);
        } else if (!blockingNow && st.blockPlaying) {
            st.blockPlaying = false;
            ZenkaiPalAnimations.stopBlock(p);
        }

        // ── Transmisión Instantánea (TAB): predicción local pura, tanto para EMPEZAR a cargar
        // como para la SALIDA — mismo criterio que las técnicas físicas ("el jugador local anima
        // por predicción, no por sync"). Soltar SIN haber confirmado con clic derecho corta en
        // seco al instante: no hubo blink, nada que animar. El cierre "de éxito" (el brazo baja
        // solo) NO se dispara aquí — lo dispara onInstantTransmissionConfirmClicked, llamado
        // directamente desde KeyBindings.handleMouseButton en el mismo instante del clic derecho,
        // sin esperar ninguna confirmación del servidor (pedido explícito del usuario: el
        // pequeño retraso del viaje de ida y vuelta se notaba — se acepta que la animación de
        // éxito se reproduzca igual si el blink termina fallando en silencio, sin ki/en
        // cooldown). ──
        if (p == mc.player) {
            // Bug real reportado por el usuario: sin la skill, TAB seguía disparando la pose de
            // carga LOCAL (nada le pedía el nivel aquí) — el servidor sí bloquea el blink/menú
            // de verdad (InstantTransmissionSystem.tick ya resetea el gesto sin la skill), pero
            // eso nunca frenaba esta predicción puramente visual, así que un jugador sin
            // comprarla podía "actuar" el gesto igual.
            boolean itHeld = KeyBindings.INSTANT_TRANSMISSION != null
                    && KeyBindings.INSTANT_TRANSMISSION.isDown()
                    && SkillEffects.instantTransmissionLevel(p) > 0;
            if (itHeld && !st.itPlaying) {
                st.itPlaying = true;
                ZenkaiPalAnimations.playInstantTransmissionCharge(p);
            } else if (!itHeld && st.itPlaying) {
                st.itPlaying = false;
                ZenkaiPalAnimations.stopInstantTransmissionCharge(p);
            }
        } else {
            tickInstantTransmissionRemoteAnim(p, st);
        }
    }

    /**
     * Transmisión Instantánea de un jugador REMOTO, desde el estado sincronizado
     * (InstantTransmissionAnimPacket/InstantTransmissionReleaseAnimPacket) — mismo hueco que
     * tickPhysAnim ya cubre para técnicas físicas. Antes de esto, ningún observador veía nunca
     * la pose de carga ni el swing de salida de otro jugador usando esta técnica: solo se
     * animaba la predicción LOCAL de la propia tecla (ver el bloque de arriba).
     * El pulso de "acaba de blinkear" tiene prioridad sobre el estado de carga: un blink real
     * SIEMPRE cierra con el swing de salida, aunque el paquete de "dejó de cargar" (que también
     * viaja en el mismo tick, ver InstantTransmissionSystem.tick) llegue a la vez.
     */
    private static void tickInstantTransmissionRemoteAnim(AbstractClientPlayer p, AnimState st) {
        if (InstantTransmissionClientState.consumeRemoteReleased(p.getId())) {
            closeChargeWithRelease(p, st);
            return;
        }
        boolean charging = InstantTransmissionClientState.isRemoteCharging(p.getId());
        if (charging && !st.itPlaying) {
            st.itPlaying = true;
            ZenkaiPalAnimations.playInstantTransmissionCharge(p);
        } else if (!charging && st.itPlaying) {
            st.itPlaying = false;
            ZenkaiPalAnimations.stopInstantTransmissionCharge(p);
        }
    }

    /** Cierre común de la pose de carga con el swing de salida (el brazo baja solo) — clip corto
     *  de un solo disparo si existe, corte en seco si el usuario aún no lo modela en Blockbench.
     *  Compartido por los dos disparadores de abajo. */
    private static void closeChargeWithRelease(AbstractClientPlayer p, AnimState st) {
        st.itPlaying = false;
        if (!ZenkaiPalAnimations.playInstantTransmissionRelease(p)) {
            ZenkaiPalAnimations.stopInstantTransmissionCharge(p);
        }
    }

    /** Disparador PRINCIPAL del swing de salida: predicción local inmediata en el mismo instante
     *  del clic derecho (KeyBindings.handleMouseButton), sin esperar la confirmación real del
     *  servidor — ver el javadoc del bloque de arriba para el porqué. Solo actúa si de verdad
     *  había una pose de carga en curso (evita reaccionar a un clic derecho suelto sin TAB
     *  pulsado, aunque KeyBindings ya filtra ese caso por su cuenta). */
    public static void onInstantTransmissionConfirmClicked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        AnimState st = STATES.get(mc.player.getUUID());
        if (st == null || !st.itPlaying) return;
        closeChargeWithRelease(mc.player, st);
    }

    /** Ya NO es el disparador principal (ver onInstantTransmissionConfirmClicked, que predice al
     *  instante del clic) — el hold ya se corta en seco al soltar TAB por su cuenta, así que para
     *  cuando llega esta confirmación del servidor `itPlaying` normalmente ya está en `false`.
     *  Se deja como red de seguridad idempotente, no como el camino real. */
    public static void onInstantTransmissionTeleported() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        AnimState st = STATES.get(mc.player.getUUID());
        if (st == null || !st.itPlaying) return;
        closeChargeWithRelease(mc.player, st);
    }

    /** Lo llama ClientPayloadHandlers al abrir el menú de planetas. El hold ya se corta en seco
     *  al soltar TAB (ver el bloque de arriba), así que para cuando el menú llega a abrirse
     *  `itPlaying` ya debería estar en `false` — se deja como red de seguridad idempotente. */
    public static void onInstantTransmissionMenuOpened() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        AnimState st = STATES.get(mc.player.getUUID());
        if (st == null || !st.itPlaying) return;
        st.itPlaying = false;
        ZenkaiPalAnimations.stopInstantTransmissionCharge(mc.player);
    }

    // ── Vuelo ────────────────────────────────────────────────────────────────
    /**
     * CUATRO animaciones, no 19. La animación aporta la POSTURA; la orientación (pitch, yaw,
     * roll, inclinación por aceleración) la calcula el código.
     * El enum FlyDir con sus 11 direcciones × 4 variantes se retiró a propósito: cada
     * combinación nueva de WASD+Ctrl+Espacio pedía otra animación, y los saltos entre ellas
     * eran el problema que este rediseño existe para resolver.
     */
    private static final ResourceLocation FLY_START =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.fly_start");
    private static final ResourceLocation FLY_CRUISE =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.fly");
    private static final ResourceLocation FLY_BOOST =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.fly_boost");
    private static final ResourceLocation FLY_STOP =
            ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.fly_stop");

    private static final int FLY_OFF = 0, FLY_STARTING = 1, FLY_CRUISING = 2,
            FLY_BOOSTING = 3, FLY_STOPPING = 4;

    /** Longitud de los one-shot. Ajústalas a la duración real de fly_start / fly_stop.
     *  Con el fundido de ZenkaiTransitions.FLY (6 ticks) incluido dentro de esta cuenta,
     *  si el start se corta a sí mismo, sube estos números. */
    private static final int FLY_START_TICKS = 8;
    private static final int FLY_STOP_TICKS  = 8;

    /**
     * Máquina de estados del vuelo, COMÚN a local y remotos:
     *   OFF → fly_start → fly ⇄ fly_boost → fly_stop → OFF
     */
    private static void driveFly(AbstractClientPlayer p, AnimState st,
                                 boolean flying, boolean boosting) {
        if (!flying) {
            if (st.flyState == FLY_OFF) return;
            if (st.flyState != FLY_STOPPING) {
                ZenkaiPalAnimations.playFly(p, FLY_STOP);
                st.flyState = FLY_STOPPING;
                st.flyTimer = FLY_STOP_TICKS;
                return;
            }
            if (--st.flyTimer <= 0) {
                ZenkaiPalAnimations.stopFly(p);
                st.flyState = FLY_OFF;
            }
            return;
        }

        switch (st.flyState) {
            case FLY_OFF, FLY_STOPPING -> {
                // Volver a despegar durante el aterrizaje corta el fly_stop: es lo correcto,
                // el jugador ya está en el aire otra vez.
                ZenkaiPalAnimations.playFly(p, FLY_START);
                st.flyState = FLY_STARTING;
                st.flyTimer = FLY_START_TICKS;
            }
            case FLY_STARTING -> {
                if (--st.flyTimer <= 0) enterCruiseOrBoost(p, st, boosting);
            }
            case FLY_CRUISING -> {
                if (boosting) enterCruiseOrBoost(p, st, true);
            }
            case FLY_BOOSTING -> {
                if (!boosting) enterCruiseOrBoost(p, st, false);
            }
            default -> { }
        }
    }

    private static void enterCruiseOrBoost(AbstractClientPlayer p, AnimState st, boolean boosting) {
        ZenkaiPalAnimations.playFly(p, boosting ? FLY_BOOST : FLY_CRUISE);
        st.flyState = boosting ? FLY_BOOSTING : FLY_CRUISING;
        st.flyTimer = 0;
    }

    /** Estado de vuelo para otros sistemas (la inclinación del aura). Ya no hay dirección:
     *  la orientación se deriva de la mirada y del movimiento real. */
    public record FlyPose(boolean flying, boolean boosting) {}

    public static FlyPose flyPoseOf(java.util.UUID playerId) {
        AnimState st = STATES.get(playerId);
        if (st == null || st.flyState == FLY_OFF) return new FlyPose(false, false);
        return new FlyPose(true, st.flyState == FLY_BOOSTING);
    }

    // ── Posturas ─────────────────────────────────────────────────────────────
    /** Duración (ticks) del start antes del loop, en las posturas que lo tienen y en la carga de ki. */
    private static final int COMBAT_START_TICKS = 6; // ~0.3 s

    /** ordinal < 0 = sin postura. */
    private static void tickPose(AbstractClientPlayer p, AnimState st, int ordinal) {
        CombatPose pose = CombatPose.byOrdinal(ordinal);
        if (pose == null) {
            if (st.pose >= 0) {
                st.pose = -1;
                st.poseStartTicks = 0;
                // Comparte capa con la carga de ki: si esta ya tomó el relevo, cortar aquí se la llevaría.
                if (!st.chargeKiPlaying) ZenkaiPalAnimations.stopCombatIdle(p);
            }
            return;
        }
        if (st.pose != ordinal) {
            st.pose = ordinal;
            st.poseStartTicks = pose.hasStart() ? COMBAT_START_TICKS : 0;
            if (pose.hasStart()) ZenkaiPalAnimations.playPoseStart(p, pose);
            else ZenkaiPalAnimations.playPoseLoop(p, pose);
            return;
        }
        if (st.poseStartTicks > 0 && --st.poseStartTicks == 0) ZenkaiPalAnimations.playPoseLoop(p, pose);
    }

    /**
     * Animación de técnica de ki. Funciona igual para el jugador local y los remotos porque
     * ambos leen de ActionStateClient: no hay que inferir nada ni mandar paquetes aparte.
     * El animSet viaja en el canal `visual` del estado, que es la única forma que tiene un
     * observador de saber qué set eligió el otro jugador en su editor.
     */
    private static void tickKiAnim(AbstractClientPlayer p, AnimState st) {
        var action = ActionStateClient.of(p.getId());

        // CHOQUE DE HACES: el brazo se queda en la pose final del disparo (pedido del usuario,
        // "más realismo") en vez de cortarse — antes, al pasar la acción a CLASH, la fase de ki
        // quedaba en null y se ejecutaba stopKi. Al acabar el choque se suelta de golpe.
        if (action.type() == ActionType.CLASH) {
            if (!st.kiClashHold) {
                st.kiClashHold = true;
                // Quien se une sin haber disparado trae el set de su técnica en `visual`
                // (ActionResolver.beginClash); quien disparó usa su último disparo.
                ResourceLocation clip = st.lastKiRelease;
                int v = action.visual();
                if (v != 0) { // 0 = no viene técnica (ver ActionResolver.beginClash)
                    TechniqueAnimOverride ov = TechniqueAnimOverride.decode(v);
                    clip = ov != null ? TechniqueAnimSets.overrideRelease(ov)
                            : TechniqueAnimSets.release(TechniqueAnimSets.clamp(v));
                }
                if (clip != null) ZenkaiPalAnimations.holdKiRelease(p, clip);
            }
            st.kiPhase = null;
            st.kiStart = -1L;
            st.kiVisual = -1;
            return;
        }
        if (st.kiClashHold) {
            st.kiClashHold = false;
            ZenkaiPalAnimations.stopKi(p);
            st.kiSet = -1;
        }
        boolean ki = action.type() == ActionType.KI_TECHNIQUE;

        ActionPhase phase = ki ? action.phase() : null;
        long start = ki ? action.startTick() : -1L;
        int visual = ki ? action.visual() : -1;

        // La identidad de una animación es (fase, set, instancia). Comparar solo la fase
        // dejaba sin re-disparar el cambio de técnica a media carga: CHARGING -> CHARGING con
        // otro startTick y otro animSet se colaba como "sin cambio" y seguía la pose anterior.
        if (phase == st.kiPhase && start == st.kiStart && visual == st.kiVisual) return;

        long prevStart = st.kiStart;
        st.kiPhase  = phase;
        st.kiStart  = start;
        st.kiVisual = visual;

        if (phase == null) {
            ZenkaiPalAnimations.stopKi(p);
            st.kiSet = -1;
            return;
        }

        // Chorro sostenido: un bucle propio según qué manos disparan, no los clips del set.
        if (phase == ActionPhase.HOLDING) {
            st.kiSet = 1;
            ZenkaiPalAnimations.playKiStream(p, visual);
            return;
        }

        // visual == 0 → técnica defensiva: animación ÚNICA, sin par charge/release. Se lanza
        // al entrar a la INSTANCIA, no al cambiar de fase, o el paso CHARGING → RELEASING la
        // reiniciaría a media reproducción.
        // Tipos que imponen animación. La barrera es un clip único que se lanza al entrar a la
        // instancia y se deja; la explosión sí tiene las tres fases.
        TechniqueAnimOverride ov = TechniqueAnimOverride.decode(visual);
        if (ov != null) {
            st.kiSet = 0;
            if (ov == TechniqueAnimOverride.BARRIER) {
                if (start != prevStart) ZenkaiPalAnimations.playKiBarrier(p);
            } else {
                switch (phase) {
                    case CHARGING     -> ZenkaiPalAnimations.playOverrideCharge(p, ov);
                    case OVERCHARGING -> ZenkaiPalAnimations.playOverrideOvercharge(p, ov);
                    case RELEASING    -> {
                        ZenkaiPalAnimations.playOverrideRelease(p, ov);
                        st.lastKiRelease = TechniqueAnimSets.overrideRelease(ov);
                    }
                    default           -> ZenkaiPalAnimations.stopKi(p);
                }
            }
            return;
        }

        st.kiSet = TechniqueAnimSets.clamp(visual);
        switch (phase) {
            case CHARGING     -> ZenkaiPalAnimations.playKiCharge(p, st.kiSet);
            case OVERCHARGING -> ZenkaiPalAnimations.playKiOvercharge(p, st.kiSet);
            case RELEASING    -> {
                ZenkaiPalAnimations.playKiRelease(p, st.kiSet);
                st.lastKiRelease = TechniqueAnimSets.release(st.kiSet);
            }
            default           -> ZenkaiPalAnimations.stopKi(p);
        }
    }

    /** Duración (ticks) de la entrada de la sobrecarga; es la de ki_overdrive_start (0,45 s). */
    private static final int OVERDRIVE_START_TICKS = 9;

    /**
     * Subir ki (tecla C). El llamante decide si toca (flag + quieto); aquí solo se encadena
     * start -> loop y se corta. Comparte COMBAT_LAYER con las posturas, que se suprimen
     * mientras esto esté activo. Con {@code overdrive} (Shift al 100 % o más) entra la pose de
     * sobrecarga; al soltar Shift sin soltar la carga vuelve directa al bucle normal.
     */
    private static void tickChargeKi(AbstractClientPlayer p, AnimState st, boolean want, boolean overdrive) {
        if (!want) {
            if (st.chargeKiPlaying) {
                st.chargeKiPlaying = false;
                st.chargeKiOverdrive = false;
                st.chargeKiStartTicks = 0;
                ZenkaiPalAnimations.stopCombatIdle(p);
            }
            return;
        }
        if (!st.chargeKiPlaying || st.chargeKiOverdrive != overdrive) {
            boolean wasCharging = st.chargeKiPlaying;
            st.chargeKiPlaying = true;
            st.chargeKiOverdrive = overdrive;
            if (overdrive) {
                st.chargeKiStartTicks = OVERDRIVE_START_TICKS;
                ZenkaiPalAnimations.playOverdriveStart(p);
            } else if (wasCharging) {
                st.chargeKiStartTicks = 0;
                ZenkaiPalAnimations.playChargeKiLoop(p);
            } else {
                st.chargeKiStartTicks = COMBAT_START_TICKS;
                ZenkaiPalAnimations.playChargeKiStart(p);
            }
        } else if (st.chargeKiStartTicks > 0 && --st.chargeKiStartTicks == 0) {
            if (overdrive) ZenkaiPalAnimations.playOverdriveLoop(p);
            else ZenkaiPalAnimations.playChargeKiLoop(p);
        }
    }

    /** Mantiene el clip del picado y del agarre (poses sostenidas) mientras dure la acción y lo apaga al acabar
     *  (local y remotos). */
    private static void tickDiveEnd(AbstractClientPlayer p, AnimState st, Minecraft mc) {
        var action = p == mc.player ? ActionStateClient.local() : ActionStateClient.of(p.getId());
        boolean diveNow = action.physBusy()
                && (action.payload() == com.hmc.zenkai.feature.technique.PhysicalTechnique.DIVE.ordinal()
                || action.payload() == com.hmc.zenkai.feature.technique.PhysicalTechnique.GRAB.ordinal());
        // El picado acaba en PHYSICAL/INSTANT (aterrizaje): ahí entra su pose en vez de cortar sin más.
        boolean landed = action.type() == ActionType.PHYSICAL
                && action.phase() == com.hmc.zenkai.feature.action.ActionPhase.INSTANT
                && action.payload() == com.hmc.zenkai.feature.technique.PhysicalTechnique.DIVE.ordinal();
        if (landed && !st.diveLanded) ZenkaiPalAnimations.playDiveLand(p);
        st.diveLanded = landed;
        // Rematar el agarre con un golpe pesado cambia de acción sin pasar por el reposo: no cortar el golpe.
        boolean finisher = action.physBusy()
                && action.payload() == com.hmc.zenkai.feature.technique.PhysicalTechnique.HEAVY_BLOW.ordinal();
        if (st.diving && !diveNow && !finisher && !landed) ZenkaiPalAnimations.stopPhysical(p);
        st.diving = diveNow;
    }

    /**
     * Animación de técnica física de un jugador REMOTO, desde el estado sincronizado.
     * El jugador LOCAL no pasa por aquí a propósito: anima por predicción en el instante del
     * input (CombatModeClientState), sin esperar el round-trip. Si entrara, el ActionState de
     * vuelta relanzaría la animación a mitad y se vería un tirón. Un rechazo del servidor lo
     * atiende onRejected, que corta la predicción.
     * Se dispara por CAMBIO de startTick, no por fase: dos barrages seguidos son dos estados
     * PHYSICAL/ACTIVE distintos y ambos deben animarse.
     */
    private static void tickPhysAnim(AbstractClientPlayer p, AnimState st) {
        var action = ActionStateClient.of(p.getId());

        if (action.type() != ActionType.PHYSICAL) {
            st.physSeenStart = -1L;
            return;
        }
        if (action.startTick() == st.physSeenStart) return; // ya animado

        st.physSeenStart = action.startTick();
        var t = com.hmc.zenkai.feature.technique.PhysicalTechnique.byOrdinal(action.payload());
        if (t == com.hmc.zenkai.feature.technique.PhysicalTechnique.DIVE) {
            // El aterrizaje lo anima tickDiveEnd; con un rival sujeto va el clip de acarreo.
            if (action.phase() == com.hmc.zenkai.feature.action.ActionPhase.INSTANT) return;
            if (action.visual() == com.hmc.zenkai.feature.action.ActionState.VISUAL_DIVE_CARRY) {
                ZenkaiPalAnimations.playDiveCarry(p, lateTicks(p, action.startTick()));
                return;
            }
        }
        if (t != null) ZenkaiPalAnimations.playPhysical(p, t, lateTicks(p, action.startTick()));
    }

    /** Por debajo de esto el retraso es el ruido normal de la sincronización de hora (el paquete se procesa en el tick
     *  siguiente a su llegada): saltarse 1 tick del armado se notaría más que el desfase que corrige. */
    private static final int LATE_MIN_TICKS = 2;

    /**
     * Ticks que lleva YA en marcha una acción remota cuando su estado llega a este cliente (P0.4).
     * Se mide con el reloj del mundo: el servidor sella {@code startTick} con su gameTime y el cliente lleva el mismo
     * contador (ClientboundSetTimePacket lo corrige cada segundo). Casos que arregla: empezar a rastrear a alguien a
     * mitad de un golpe y los estados que llegan en ráfaga tras un tirón de red, que antes arrancaban desde 0 y se
     * veían tarde y enteros.
     * POR QUÉ NO SE SUMA EL PING: el reloj del cliente ya va atrasado lo mismo que tarda el paquete, así que con
     * latencia estable esto da ~0 y el clip arranca desde el principio. Es lo correcto: la posición del rival y el daño
     * que te hace llegan con ese mismo retraso; adelantar el clip por el ping haría que el puño tocara antes de que
     * llegue tu golpe recibido.
     */
    public static int lateTicks(AbstractClientPlayer p, long startTick) {
        long late = p.level().getGameTime() - startTick;
        return late >= LATE_MIN_TICKS ? (int) Math.min(late, 200) : 0;
    }
}