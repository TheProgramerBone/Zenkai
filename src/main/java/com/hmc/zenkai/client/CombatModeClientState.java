package com.hmc.zenkai.client;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.client.input.KeyBindings;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.feature.combat.BlockingPacket;
import com.hmc.zenkai.feature.combat.GuardHands;
import com.hmc.zenkai.feature.combat.CombatModePacket;
import com.hmc.zenkai.feature.mastery.MasteryEffects;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerTechniques;
import com.hmc.zenkai.feature.technique.KiChargeStartPacket;
import com.hmc.zenkai.feature.technique.KiFirePacket;
import com.hmc.zenkai.feature.technique.PhysicalFirePacket;
import com.hmc.zenkai.feature.technique.KiCombatServer;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Estado CLIENTE del modo combate.
 *  - X: entra/sale. 1-9: mueven SOLO la selección del overlay (clicks consumidos en
 *    ClientTickEvent.Pre, antes de handleKeybinds). Rueda: solo hotbar vanilla.
 *  - EJECUCIÓN/CARGA: se pulsa la tecla de número del slot elegido. Física = se ejecuta
 *    A LA PRIMERA pulsación. Ki = la PRIMERA pulsación solo selecciona; con esa casilla ya
 *    seleccionada, VOLVER a pulsarla arranca la carga (cast time por tipo) y hay que
 *    SOSTENER esa misma tecla de número para seguir cargando; soltarla dispara si la carga
 *    llegó al mínimo (25%), o cancela si no. La barra central la dibuja
 *    TechniqueHotbarOverlay con chargeRatio(). R no interviene aquí — es la tecla de Turbo
 *    de movimiento (AuraClientState), sin relación con disparar o cargar técnicas.
 *  - DEFENSA: click derecho sin estar cargando + manos vacías = bloquear (edge-triggered
 *    al server).
 *  - COOLDOWNS espejo: al disparar se anota localmente ready-at por slot (el servidor
 *    es autoritativo; esto es solo para pintar el overlay y no cargar en vano).
 *  - REMOTES / REMOTE_BLOCKING: estados de otros jugadores para las poses PAL.
 *
 * PREDICCIÓN: las guardas de aquí deben ESPEJAR las de PhysicalCombatServer.tryExecute, y
 * el coste sale de PhysicalCombatServer.staminaCost() en vez de recalcularse. Tener la
 * fórmula duplicada dejó las físicas muertas cuando cambió en un solo lado, y olvidar la
 * guarda de bloqueo hacía que el cooldown local se gastara en un ataque que el servidor
 * rechazaba en silencio.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CombatModeClientState {
    private CombatModeClientState() {}

    /** Estado remoto: estilo con el que posar (ordinal de Style). */
    public record Remote(byte styleOrdinal) {}

    private static boolean active = false;
    private static int selected = 0; // posición del overlay (0..8)

    // Carga en curso
    private static int chargingSlot = -1;   // slot de técnica latcheado al iniciar
    /** Posición (0..8) cuya tecla sostiene la carga actual, o -1. */
    private static int chargingKey = -1;
    /** Negativo mientras se guarda lo que se lleva (GuardHands.STOW_TICKS), igual que lo descuenta el servidor. */
    private static int chargeTicks = 0;
    private static GuardHands.KiHands chargingHands = GuardHands.KiHands.FREE;

    // Técnica de toque (Blast): con la tecla mantenida salen seguidas las cargas que queden.
    private static int tapSlot = -1, tapKey = -1;
    /** Pulsación aún sin su tiro: aunque se suelte enseguida, sale. */
    private static boolean tapPending;
    private static long lastTap;

    // Chorro (Ráfaga): el ritmo lo lleva el servidor; aquí se sabe si sigue por el ActionState.
    private static int streamSlot = -1, streamKey = -1;
    private static int streamWait, streamTicks;

    // Cooldowns espejo (slot -> gameTime en que vuelve a estar listo)
    private static final Map<Integer, KiCombatServer.Recharge> READY_AT = new ConcurrentHashMap<>();

    // Bloqueo local (edge-trigger). Es lo ÚLTIMO enviado al servidor, así que es
    // exactamente el estado con el que él va a validar.
    private static boolean lastBlockingSent = false;
    /** Ticks seguidos con el bloqueo del cliente distinto del que el servidor confirma por ActionState. */
    private static int blockMismatchTicks = 0;

    /** Cooldowns cliente de físicas (gameTime listo), por ordinal. */
    private static final Map<Integer, Long> PHYS_READY_AT = new HashMap<>();

    // Estados remotos
    private static final Map<Integer, Remote> REMOTES = new ConcurrentHashMap<>();
    private static final Set<Integer> REMOTE_BLOCKING = ConcurrentHashMap.newKeySet();

    public static boolean isActive()  { return active; }
    public static int selected()      { return selected; }
    public static boolean isBlockingLocal() { return lastBlockingSent; }

    public static boolean isCharging() { return chargingSlot >= 0; }
    public static boolean isStreaming() { return streamSlot >= 0; }
    public static int chargingSlot()   { return chargingSlot; }

    /** 0..MAX_CHARGE respecto al casttime del tipo cargándose (0 si no hay carga).
     *  Puede pasar de 1.0: a partir de ahí el jugador está SOBRECARGANDO.
     *  CONGELADO POR KI: por encima de lo que el ki actual alcanza a pagar
     *  (KiCombatServer.maxAffordableRatio), el ratio deja de subir con el tiempo sostenido —
     *  sin esto la barra subía libremente hasta 200% y soltar rechazaba el disparo entero en
     *  vez de salir al máximo que sí se podía pagar. BARRIER queda fuera: su coste no lleva el
     *  factor de carga (ver el disparo en el bucle de tick), así que nunca se queda sin ki por
     *  sobrecargar. */
    public static double chargeRatio(Minecraft mc) {
        if (chargingSlot < 0 || mc.player == null) return 0;
        var att = PlayerStatsAttachment.get(mc.player);
        KiTechnique t = att.techniques().slot(chargingSlot);
        if (t == null) return 0;
        double timeRatio = KiCombatServer.chargeRatio(chargeTicks, reqChargeFor(mc, t));
        if (t.type().defensive()) return timeRatio;
        double baseCostWithFraction = KiCombatServer.computeCost(att, t.type(), t.size(), t.effect())
                * att.powerFraction() * KiCombatServer.ueImbueCostMult(mc.player);
        double maxAffordable = KiCombatServer.maxAffordableRatio(baseCostWithFraction, att.getEnergy());
        return Math.min(timeRatio, maxAffordable);
    }

    /** Tu PL visible de ahora mismo, con lo que sube el ataque de ki que estás cargando. */
    public static long shownPowerLevel(Minecraft mc, PlayerStatsAttachment att) {
        KiTechnique t = chargingSlot < 0 ? null : att.techniques().slot(chargingSlot);
        long pl = att.getShownApparentPowerLevel();
        return t == null ? pl : Math.round(pl * com.hmc.zenkai.feature.combat.PowerLevel.chargeSurge(t.type().damageMult(), chargeRatio(mc)));
    }

    /** Fracción de cooldown RESTANTE del slot (0 = listo), para pintar el overlay. */
    public static double cooldownFraction(Minecraft mc, int slot) {
        if (mc.level == null) return 0;
        KiCombatServer.Recharge r = READY_AT.get(slot);
        long now = mc.level.getGameTime();
        return r == null || now >= r.readyAt() ? 0 : Math.min(1.0, (r.readyAt() - now) / (double) r.period());
    }

    /** Cargas listas de un slot (solo dice algo en una técnica con varias, como el Blast). */
    public static int chargesLeft(Minecraft mc, int slot, KiTechnique t) {
        KiCombatServer.Recharge r = READY_AT.get(slot);
        return r == null || mc.level == null ? t.type().charges() : Math.min(t.type().charges(), r.left(mc.level.getGameTime()));
    }

    /** El servidor devolvió la carga gastada (disparo rechazado, o premio de ganar un choque). */
    public static void refund(int slot) { READY_AT.computeIfPresent(slot, (k, r) -> r.refund()); }

    public static Remote remote(int entityId) { return REMOTES.get(entityId); }
    public static boolean isBlockingRemote(int entityId) { return REMOTE_BLOCKING.contains(entityId); }

    /** Tecla X. */
    public static void toggle(Minecraft mc) {
        if (mc.player == null) return;
        if (!active && !PlayerStatsAttachment.get(mc.player).isRaceChosen()) return;
        active = !active;
        if (!active) cancelCharge();
        PacketDistributor.sendToServer(new CombatModePacket(active));
    }

    // ── Dash por doble toque (W, S, A, D = dirección 0..3 de DashPacket) ──
    /** Ventana entre los dos toques, en ticks (≈ 0.3 s). */
    private static final int DASH_TAP_WINDOW = 6;
    private static final boolean[] DASH_KEY_WAS_DOWN = new boolean[4];
    private static final long[] DASH_LAST_TAP = {Long.MIN_VALUE, Long.MIN_VALUE,
            Long.MIN_VALUE, Long.MIN_VALUE};
    /** Espejo optimista del cooldown: solo evita mandar packets que el servidor rechazaría. */
    private static long dashReadyAt = 0L;

    /**
     * Detecta el doble toque de una tecla de movimiento en modo combate y pide el dash al
     * servidor, que es quien decide (guardas y cooldown autoritativos, ver DashServer). Se
     * detecta el flanco de bajada→subida de CADA tecla por separado: pulsar W y luego A no
     * cuenta. Los toques se descartan si el modo combate está apagado o hay una pantalla.
     */
    private static void tickDash(Minecraft mc) {
        var o = mc.options;
        net.minecraft.client.KeyMapping[] keys = {o.keyUp, o.keyDown, o.keyLeft, o.keyRight};
        long now = mc.level != null ? mc.level.getGameTime() : 0L;
        // Volando también (P2.2, 2026-11-26): el dash aéreo usa la vertical de la cámara (DashServer).
        boolean canDash = active && mc.screen == null && mc.player != null && !mc.player.isSpectator()
                && !lastBlockingSent && chargingSlot < 0;
        for (int i = 0; i < 4; i++) {
            boolean down = keys[i].isDown();
            boolean pressedNow = down && !DASH_KEY_WAS_DOWN[i];
            DASH_KEY_WAS_DOWN[i] = down;
            if (!pressedNow) continue;
            if (!canDash) {
                DASH_LAST_TAP[i] = Long.MIN_VALUE;
                continue;
            }
            // Long.MIN_VALUE = "sin toque previo". Restarlo desbordaba (now - MIN_VALUE da un
            // negativo enorme, siempre <= la ventana), así que tras cada dash o toque descartado
            // UNA sola pulsación ya contaba como doble toque.
            boolean hadPrevTap = DASH_LAST_TAP[i] != Long.MIN_VALUE;
            if (hadPrevTap && now - DASH_LAST_TAP[i] <= DASH_TAP_WINDOW && now >= dashReadyAt) {
                PacketDistributor.sendToServer(
                        new com.hmc.zenkai.feature.combat.DashPacket(i));
                dashReadyAt = now + com.hmc.zenkai.config.ServerConfig.dashCooldownTicks();
                DASH_LAST_TAP[i] = Long.MIN_VALUE; // un triple toque no encadena otro dash
            } else {
                DASH_LAST_TAP[i] = now;
            }
        }
    }

    @SubscribeEvent
    public static void onClientTickPre(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        tickDash(mc);

        // Fuera del modo combate su contexto está inactivo y NeoForge no le avisa de que se SOLTÓ el botón: se quedaba pulsado y,
        // al volver al modo combate, el jugador bloqueaba solo. Igual con las casillas y el parry.
        if (!active) releaseCombatKeys();

        boolean blockDown = KeyBindings.BLOCK != null && KeyBindings.BLOCK.isDown();
        boolean handsFree = GuardHands.handsFree(mc.player);
        boolean inGame = mc.screen == null && mc.getConnection() != null;
        // Manos válidas para DEFENDERSE: vacías, un arma en la mano principal o un escudo en la
        // secundaria (ver GuardHands). Distinto de handsFree, que sigue mandando en las técnicas.
        boolean guardHands = GuardHands.canGuard(mc.player);

        // PARRY: el servidor decide; el cliente solo avisa. Se vacía siempre el clic para que no se
        // acumulen pulsaciones, y se manda solo si el jugador quiere activarlo con la tecla.
        if (KeyBindings.PARRY != null) {
            while (KeyBindings.PARRY.consumeClick()) {
                if (active && inGame && com.hmc.zenkai.config.ClientConfig.parryTrigger().allowsKey()) {
                    PacketDistributor.sendToServer(new com.hmc.zenkai.feature.combat.ParryPacket());
                }
            }
        }

        // ── Teclas 1-9 (consumidas ANTES de handleKeybinds; la hotbar vanilla no se mueve):
        //    primera pulsación = seleccionar; SEGUNDA pulsación sobre la seleccionada = actuar
        //    (física: ejecutar; ki: empezar carga sosteniendo la tecla). ──
        boolean pressedSelected = false;
        if (active && mc.screen == null) {
            var binds = PlayerStatsAttachment.get(mc.player).techniques();
            // La hotbar vanilla sigue bloqueada en modo combate: se vacían sus clics para que 1-9 no
            // cambien el ítem de la mano (con teclas de slot reasignadas, también).
            for (var hotbarKey : mc.options.keyHotbarSlots) {
                while (hotbarKey.consumeClick()) { /* descartar */ }
            }
            for (int i = 0; i < Math.min(KeyBindings.COMBAT_SLOTS.length,
                    PlayerTechniques.BIND_POSITIONS); i++) {
                // Las teclas de slot son propias del mod (reasignables en Controles), no las de la
                // hotbar vanilla.
                while (KeyBindings.COMBAT_SLOTS[i].consumeClick()) {
                    PhysicalTechnique slotPhys = binds.physicalBinding(i);
                    if (slotPhys != null && !slotPhys.chargesRange()) {
                        // FÍSICA: se ejecuta A LA PRIMERA pulsación (las del Majin van como las de ki, abajo)
                        selected = i;
                        cancelCharge();
                        pressedSelected = true;
                    } else if (i != selected) {
                        selected = i;
                        cancelCharge(); // cambiar de casilla cancela la carga en curso
                    } else {
                        pressedSelected = true;
                    }
                }
            }
        }

        // ── Actuar sobre la casilla seleccionada ──
        // handsFree NO se exige aquí: una física con weapon_requirement distinto de manos vacías (espada)
        // se juzga en ActionRules.canFirePhysical; la rama de ki sí exige las manos vacías.
        if (pressedSelected && active && inGame && mc.level != null) {
            var att = PlayerStatsAttachment.get(mc.player);
            var techniques = att.techniques();
            PhysicalTechnique phys = techniques.physicalBinding(selected);
            if (phys != null) {
                if (phys.chargesRange() && PHYS_READY_AT.getOrDefault(phys.ordinal(), 0L) <= mc.level.getGameTime()) {
                    // Sale al SOLTAR la tecla; sostenerla alarga el alcance.
                    if (heavyChargeKey < 0) {
                        heavyChargeKey = selected;
                        chargedPhys = phys;
                        PacketDistributor.sendToServer(
                                new com.hmc.zenkai.feature.technique.PhysicalChargePacket(true, phys.ordinal()));
                        com.hmc.zenkai.client.combat.MajinCastClient.localStart(phys);
                    }
                } else if (phys == PhysicalTechnique.HEAVY_BLOW
                        && com.hmc.zenkai.config.ServerConfig.heavyMaxLevel() > 0) {
                    // HEAVY_BLOW se CARGA: el golpe sale al SOLTAR la tecla (un toque corto sale igual de
                    // rápido, sin cargar). El servidor mide el tiempo; aquí solo se avisa del inicio.
                    if (heavyChargeKey < 0) {
                        heavyChargeKey = selected;
                        chargedPhys = phys;
                        PacketDistributor.sendToServer(
                                new com.hmc.zenkai.feature.technique.PhysicalChargePacket(true, phys.ordinal()));
                        com.hmc.zenkai.client.combat.HeavyChargeClient.localStart();
                    }
                } else if (phys == PhysicalTechnique.GRAB) {
                    // Una pulsación agarra y la siguiente lanza. Mientras siga pulsada, la repetición del teclado no cuenta (si no,
                    // mantenerla tras agarrar lo lanzaba).
                    if (grabKey < 0) {
                        grabKey = selected;
                        firePhysicalNow(mc, phys);
                    }
                } else {
                    firePhysicalNow(mc, phys);
                }
            } else if (chargingSlot < 0) {
                int bound = techniques.binding(selected);
                KiTechnique kt = bound >= 0 ? techniques.slot(bound) : null;
                GuardHands.KiHands hands = kt == null ? GuardHands.KiHands.BUSY : GuardHands.kiHands(mc.player, kt.position());
                // El cooldown bloquea la carga, no solo el disparo: así la tecla no responde
                // en vez de dejar cargar para rechazar al soltar.
                if (hands == GuardHands.KiHands.BUSY) {
                    // El motivo ya lo escribe la barra de técnicas (TechniqueHotbarOverlay.handsNeed).
                } else if (cooldownFraction(mc, bound) <= 0 && kt.type().fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.TAP) {
                    tapSlot = bound;
                    tapKey = selected;
                    tapPending = true;
                } else if (cooldownFraction(mc, bound) <= 0 && kt.type().fireMode() == com.hmc.zenkai.feature.technique.KiFireMode.STREAM) {
                    if (streamSlot < 0) {
                        streamSlot = bound;
                        streamKey = selected;
                        streamWait = streamTicks = 0;
                        mc.player.stopUsingItem();
                        PacketDistributor.sendToServer(new KiChargeStartPacket(bound, true));
                    }
                } else if (cooldownFraction(mc, bound) <= 0) {
                    chargingSlot = bound;
                    chargingKey = selected;
                    chargingHands = hands;
                    chargeTicks = -com.hmc.zenkai.feature.technique.KiChargeServer.delayOf(hands);
                    mc.player.stopUsingItem();
                    PacketDistributor.sendToServer(new KiChargeStartPacket(bound, true));
                } else {
                    KiTechnique cd = techniques.slot(bound);
                    if (cd != null) noticeReject(com.hmc.zenkai.feature.action.ActionReject.ON_COOLDOWN, cd.displayName(),
                            READY_AT.get(bound).readyAt() - mc.level.getGameTime(), true);
                }
            }
        }

        // ── Carga de HEAVY_BLOW y de las técnicas del Majin: soltar la tecla de la casilla = golpear (con el nivel que mida el servidor). ──
        if (heavyChargeKey >= 0) {
            boolean held = KeyBindings.slotHeld(heavyChargeKey);
            if (!active || !inGame || mc.level == null) {
                PacketDistributor.sendToServer(
                        new com.hmc.zenkai.feature.technique.PhysicalChargePacket(false, chargedPhys.ordinal()));
                heavyChargeKey = -1;
                com.hmc.zenkai.client.combat.HeavyChargeClient.localEnd();
                com.hmc.zenkai.client.combat.MajinCastClient.localCancel();
            } else if (!held) {
                heavyChargeKey = -1;
                firePhysicalNow(mc, chargedPhys);
                com.hmc.zenkai.client.combat.HeavyChargeClient.localEnd();
            }
        }

        if (grabKey >= 0 && !KeyBindings.slotHeld(grabKey)) grabKey = -1;
        if (tapSlot >= 0) tickTap(mc, inGame);
        if (streamSlot >= 0) tickStream(mc, inGame);

        // ── Máquina de CARGA: se sostiene con la TECLA DE NÚMERO; soltar = disparar (≥25%). ──
        if (chargingSlot >= 0) {
            KiTechnique t = PlayerStatsAttachment.get(mc.player).techniques().slot(chargingSlot);
            boolean held = KeyBindings.slotHeld(chargingKey);
            if (!active || !inGame || t == null || !GuardHands.kiHandsHold(chargingHands, mc.player, t.position())) {
                cancelCharge();
            } else if (!held) {
                // Soltar el número: DISPARA si llegó al mínimo y hay ki; si no, cancela.
                // chargeRatio(mc) ya viene congelado al máximo que el ki actual permite pagar
                // (salvo BARRIER), así que este chequeo de energía es casi siempre una
                // formalidad — sigue aquí como red de seguridad, no como la fuente del freeze.
                double ratio = chargeRatio(mc);
                var fAtt = PlayerStatsAttachment.get(mc.player);
                boolean defensive = t.type().defensive();
                int fCost = (int) Math.max(1, Math.ceil(
                        KiCombatServer.computeCost(
                                fAtt, t.type(), t.size(), t.effect())
                                * (defensive ? 1.0 : KiCombatServer.chargeCostFactor(ratio))
                                * fAtt.powerFraction()
                                * (defensive ? 1.0 : KiCombatServer.ueImbueCostMult(mc.player))));
                // chargeRatio congela la carga en lo que el ki permite pagar, así que con poco ki el ratio se queda por
                // debajo del mínimo y la comparación de fCost nunca falla: el aviso se decide con el coste del MÍNIMO.
                // Si la carga corta es solo por soltar pronto (hay ki para el mínimo), no se avisa de ki.
                if (!defensive && (ratio < KiTechniqueType.MIN_CHARGE || fAtt.getEnergy() < fCost)) {
                    int minCost = (int) Math.max(1, Math.ceil(
                            KiCombatServer.computeCost(fAtt, t.type(), t.size(), t.effect())
                                    * KiCombatServer.chargeCostFactor(KiTechniqueType.MIN_CHARGE)
                                    * fAtt.powerFraction() * KiCombatServer.ueImbueCostMult(mc.player)));
                    if (fAtt.getEnergy() < minCost) {
                        noticeReject(com.hmc.zenkai.feature.action.ActionReject.NO_RESOURCE, t.displayName(), 0, true);
                    }
                }
                if (ratio >= KiTechniqueType.MIN_CHARGE && fAtt.getEnergy() >= fCost) {
                    PacketDistributor.sendToServer(new KiFirePacket(chargingSlot, Math.max(0, chargeTicks),
                            KiChargeClientState.releaseOrigin(mc.player)));
                    if (mc.level != null) {
                        long fired = mc.level.getGameTime();
                        READY_AT.compute(chargingSlot, (k, r) -> KiCombatServer.Recharge.spend(r, fired, t.type().charges(),
                                KiCombatServer.cooldownTicksFor(t.type(), t.size())));
                    }
                }
                cancelCharge();
            } else {
                chargeTicks = Math.min(chargeTicks + 1,
                        KiCombatServer.maxChargeTicks(reqChargeFor(mc, t)));
            }
        }

        // ── DEFENSA: la tecla de bloqueo (clic derecho por defecto) con manos válidas (edge-trigger
        //    al server) ──
        boolean blocking = active && inGame && blockDown
                && chargingSlot < 0 && guardHands
                // Guardia rota o aturdido: no se bloquea aunque siga pulsada la tecla.
                && !com.hmc.zenkai.client.combat.GuardClientState.broken()
                && !com.hmc.zenkai.client.combat.StunClientState.localStunned();
        // Reconciliación: el bloqueo viaja solo por flanco, así que un cambio perdido o rechazado (cambiar de
        // objeto con la tecla pulsada, un rechazo del servidor) dejaba cliente y servidor discrepando para
        // siempre. Si llevan 20 ticks seguidos sin coincidir se reenvía lo que el cliente quiere. El margen
        // cubre la espera del parry por bloqueo, que aplaza la guardia real unos ticks.
        boolean serverBlocking = ActionStateClient.local().type()
                == com.hmc.zenkai.feature.action.ActionType.BLOCK;
        if (blocking == lastBlockingSent && blocking != serverBlocking) {
            if (++blockMismatchTicks >= 20) {
                blockMismatchTicks = 0;
                if (mc.getConnection() != null) PacketDistributor.sendToServer(new BlockingPacket(blocking));
            }
        } else if (blocking == lastBlockingSent) {
            blockMismatchTicks = 0;
        }
        if (blocking != lastBlockingSent) {
            blockMismatchTicks = 0;
            lastBlockingSent = blocking;
            if (mc.getConnection() != null) {
                PacketDistributor.sendToServer(new BlockingPacket(blocking));
            }
        }

        // Aturdido tampoco golpea. El AGARRADO se queda con sus clics: son el botón del skill check de escape
        // (GrabClientState los consume y los manda al servidor).
        if (com.hmc.zenkai.client.combat.StunClientState.localStunned()
                && !com.hmc.zenkai.client.combat.GrabClientState.isHeld() && mc.screen == null) {
            while (mc.options.keyAttack.consumeClick()) { /* descartado */ }
            mc.options.keyAttack.setDown(false);
        }
        // Bloquear = no atacar: consume los clicks de ataque para que ni haga el swing
        // (el server además cancela AttackEntityEvent — guard en ambos lados).
        if (blocking) {
            while (mc.options.keyAttack.consumeClick()) { /* descartado */ }
        }
        // Cargar una técnica de ki tampoco permite pegar ni picar: mismo descarte de clics, y
        // setDown(false) corta el "mantener para romper bloque", que no pasa por la cola.
        if ((chargingSlot >= 0 || streamSlot >= 0) && mc.screen == null) {
            while (mc.options.keyAttack.consumeClick()) { /* descartado */ }
            mc.options.keyAttack.setDown(false);
        }
    }

    private static void releaseCombatKeys() {
        if (KeyBindings.BLOCK != null) KeyBindings.BLOCK.setDown(false);
        if (KeyBindings.PARRY != null) KeyBindings.PARRY.setDown(false);
        for (var slot : KeyBindings.COMBAT_SLOTS) if (slot != null) slot.setDown(false);
    }

    /** Casilla del Agarre que sigue pulsada (-1 = ninguna). */
    private static int grabKey = -1;
    /** Casilla de la que se mantiene la carga de HEAVY_BLOW (-1 = ninguna). */
    private static int heavyChargeKey = -1;
    /** La técnica de esa carga. */
    private static PhysicalTechnique chargedPhys = PhysicalTechnique.HEAVY_BLOW;

    /** Dispara una física: cooldown optimista, animación local y packet. Mismas guardas que el servidor
     *  (ActionRules); si fallan, no se manda nada y se cancela la carga que hubiera armada en el servidor. */
    private static void firePhysicalNow(Minecraft mc, PhysicalTechnique phys) {
        var att = PlayerStatsAttachment.get(mc.player);
        long now = mc.level.getGameTime();
        int cost = PhysicalCombatServer.staminaCost(att, phys);

        // MISMAS reglas que el servidor: lo único propio del cliente es de dónde
        // salen los booleanos; la decisión la toma ActionRules. Antes esta rama
        // reimplementaba las guardas a mano y se desincronizaba.
        var ctx = com.hmc.zenkai.client.action.ActionStateClient.contextOf(
                mc.player, active, lastBlockingSent);
        // Aturdido (combo o agarre): la evasiva es la salida (misma excepción que ActionResolver.firePhysical; la
        // sujeción invisible de la escena de despertar no cuenta).
        if (phys == PhysicalTechnique.EVADE && (com.hmc.zenkai.client.combat.GrabClientState.isHeld()
                || com.hmc.zenkai.client.combat.StunClientState.showsStun(mc.player.getId()))) {
            ctx = ctx.withStunned(false);
        }

        var verdict = com.hmc.zenkai.feature.action.ActionRules.canFirePhysical(
                ctx,
                phys.weaponRequirement(),
                phys.enabled(),
                att.techniques().isUnlocked(phys),
                PHYS_READY_AT.getOrDefault(phys.ordinal(), 0L) <= now,
                cost,
                att.getStamina());

        // Volver a activar Agarre mientras se sostiene a alguien = lanzarlo: ActionRules diría BUSY, pero el servidor
        // (ActionResolver.firePhysical) lo trata aparte y no cobra nada.
        var curAction = com.hmc.zenkai.client.action.ActionStateClient.local();
        if (phys == PhysicalTechnique.GRAB && curAction.type() == com.hmc.zenkai.feature.action.ActionType.PHYSICAL
                && curAction.payload() == PhysicalTechnique.GRAB.ordinal()) {
            PacketDistributor.sendToServer(new PhysicalFirePacket(phys.ordinal()));
            return;
        }
        // Golpe pesado sin soltar el agarre: lo remata (misma excepción que ActionResolver.firePhysical).
        if (phys == PhysicalTechnique.HEAVY_BLOW && ZenkaiPalAnimations.isGrabbing(mc.player)
                && PHYS_READY_AT.getOrDefault(phys.ordinal(), 0L) <= now && att.getStamina() >= cost) {
            PacketDistributor.sendToServer(new PhysicalFirePacket(phys.ordinal()));
            PHYS_READY_AT.put(phys.ordinal(), now + phys.cooldownTicks());
            ZenkaiPalAnimations.playPhysical(mc.player, phys);
            return;
        }

        // Agarre + picado: ActionRules diría BUSY por el agarre en curso (misma excepción que el servidor).
        if (phys == PhysicalTechnique.DIVE && ZenkaiPalAnimations.isGrabbing(mc.player)
                && PHYS_READY_AT.getOrDefault(phys.ordinal(), 0L) <= now && att.getStamina() >= cost) {
            PacketDistributor.sendToServer(new PhysicalFirePacket(phys.ordinal()));
            PHYS_READY_AT.put(phys.ordinal(), now + phys.cooldownTicks());
            ZenkaiPalAnimations.playDiveCarry(mc.player, 0);   // sube y baja con él: sin vuelo ni altura
            return;
        }

        if (verdict.ok()) {
            PacketDistributor.sendToServer(new PhysicalFirePacket(phys.ordinal()));
            PHYS_READY_AT.put(phys.ordinal(), now + phys.cooldownTicks()); // optimista
            ZenkaiPalAnimations.playPhysical(mc.player, phys); // anim local (sync remoto: fase 6)
            if (phys.chargesRange()) com.hmc.zenkai.client.combat.MajinCastClient.localRelease(phys);
        } else if (phys == PhysicalTechnique.HEAVY_BLOW) {
            PacketDistributor.sendToServer(
                    new com.hmc.zenkai.feature.technique.PhysicalChargePacket(false, phys.ordinal()));
        } else {
            if (phys.chargesRange()) {
                PacketDistributor.sendToServer(
                        new com.hmc.zenkai.feature.technique.PhysicalChargePacket(false, phys.ordinal()));
                com.hmc.zenkai.client.combat.MajinCastClient.localCancel();
            }
            // P6.1: el jugador tiene que saber por qué no salió y cuánto falta (antes solo la evasiva, P1.4, por la action bar).
            noticeReject(verdict, net.minecraft.network.chat.Component.translatable(phys.nameKey()),
                    PHYS_READY_AT.getOrDefault(phys.ordinal(), 0L) - now, false);
        }
    }

    /**
     * Aviso de error (ZenkaiNotice, P6.1) de un rechazo predicho en el cliente. Solo los motivos que el jugador puede
     * arreglar o esperar (recarga, recurso, bloqueada); los de estado (ocupado, aturdido, sin modo combate) callan, o cada
     * pulsación a mitad de un combo sacaría un aviso. La clave lleva el nombre: dos técnicas en recarga son dos avisos.
     */
    private static void noticeReject(com.hmc.zenkai.feature.action.ActionReject r, net.minecraft.network.chat.Component name,
                                     long ticksLeft, boolean ki) {
        net.minecraft.network.chat.Component msg;
        switch (r) {
            case ON_COOLDOWN -> msg = net.minecraft.network.chat.Component.translatable("hud.zenkai.cooldown", name,
                    com.hmc.zenkai.util.ZenkaiNumbers.screen((long) Math.ceil(Math.max(1L, ticksLeft) / 20.0)));
            case NO_RESOURCE -> msg = net.minecraft.network.chat.Component.translatable(
                    ki ? "hud.zenkai.no_ki" : "hud.zenkai.no_stamina", name);
            case LOCKED -> msg = net.minecraft.network.chat.Component.translatable("hud.zenkai.technique_locked", name);
            default -> { return; }
        }
        com.hmc.zenkai.client.overlay.ZenkaiNotice.show(r.name() + ":" + name.getString(), msg);
    }

    private static void tickTap(Minecraft mc, boolean inGame) {
        KiTechnique t = PlayerStatsAttachment.get(mc.player).techniques().slot(tapSlot);
        if (!active || !inGame || mc.level == null || t == null || lastBlockingSent || ActionStateClient.local().inClash()
                || t.type().fireMode() != com.hmc.zenkai.feature.technique.KiFireMode.TAP
                || !tapPending && !KeyBindings.slotHeld(tapKey)
                || GuardHands.kiHands(mc.player, t.position()) == GuardHands.KiHands.BUSY) {
            tapSlot = -1;
            return;
        }
        long now = mc.level.getGameTime();
        if (now >= lastTap && now - lastTap < com.hmc.zenkai.feature.technique.KiFireMode.TAP_TICKS) return;
        if (cooldownFraction(mc, tapSlot) > 0) {
            if (tapPending) { tapSlot = -1; return; }
            return;   // mantenida: sale en cuanto vuelva una carga
        }
        var att = PlayerStatsAttachment.get(mc.player);
        if (att.getEnergy() < com.hmc.zenkai.feature.technique.KiStreamServer.shotCost(mc.player, att, t)) {
            noticeReject(com.hmc.zenkai.feature.action.ActionReject.NO_RESOURCE, t.displayName(), 0, true);
            tapSlot = -1;
            return;
        }
        tapPending = false;
        lastTap = now;
        PacketDistributor.sendToServer(new KiFirePacket(tapSlot, 0, null));
        READY_AT.compute(tapSlot, (k, r) -> KiCombatServer.Recharge.spend(r, now, t.type().charges(),
                KiCombatServer.cooldownTicksFor(t.type(), t.size())));
    }

    private static void tickStream(Minecraft mc, boolean inGame) {
        KiTechnique t = PlayerStatsAttachment.get(mc.player).techniques().slot(streamSlot);
        var local = ActionStateClient.local();
        boolean on = com.hmc.zenkai.feature.technique.KiStreamServer.isStream(local) && local.payload() == streamSlot;
        if (on) streamTicks++;
        else streamWait++;
        if (!active || !inGame || t == null || !KeyBindings.slotHeld(streamKey)) {
            if (mc.getConnection() != null) PacketDistributor.sendToServer(new KiChargeStartPacket(streamSlot, false));
            endStream(mc);
        } else if (!on && (streamTicks > 0 || streamWait > STREAM_CONFIRM_TICKS)) {
            endStream(mc);   // lo cortó el servidor (sin ki, golpe, guardia) o nunca llegó a empezar
        }
    }

    /** Lo que se espera a que el servidor confirme el chorro antes de darlo por perdido. */
    private static final int STREAM_CONFIRM_TICKS = 40;

    private static void endStream(Minecraft mc) {
        int slot = streamSlot;
        streamSlot = -1;
        if (mc.player == null || mc.level == null) return;
        KiTechnique t = PlayerStatsAttachment.get(mc.player).techniques().slot(slot);
        if (t == null || streamTicks < com.hmc.zenkai.feature.technique.KiStreamServer.startTicks(t)) return;
        long now = mc.level.getGameTime();
        READY_AT.compute(slot, (k, r) -> KiCombatServer.Recharge.spend(r, now, t.type().charges(),
                KiCombatServer.cooldownTicksFor(t.type(), t.size())));
    }

    /** ÚNICO sitio que apaga la carga en cliente, así que también el único que avisa al
     *  servidor. Repartirlo por los cuatro sitios que lo llaman era garantía de olvidarse
     *  de uno y dejar la bola encendida para los demás. */
    private static void cancelCharge() {
        if (chargingSlot >= 0 && Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new KiChargeStartPacket(chargingSlot, false));
        }
        chargingSlot = -1;
        chargingKey = -1;
        chargeTicks = 0;
        tapSlot = -1;
        if (streamSlot >= 0) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.getConnection() != null) PacketDistributor.sendToServer(new KiChargeStartPacket(streamSlot, false));
            endStream(mc);
        }
    }

    /**
     * Al REAPARECER tras morir, el modo combate se apaga también en el cliente. El servidor ya lo
     * apaga en LivingDeathEvent, pero ese aviso solo llegaba a quienes rastrean al jugador, no a él
     * mismo, así que su cliente seguía con `active` en true y la barra de técnicas dibujada. Se
     * distingue la muerte de un cambio de dimensión (que también reemplaza al jugador pero NO apaga
     * el modo en el servidor) mirando si el jugador anterior estaba muerto.
     */
    @SubscribeEvent
    public static void onPlayerClone(net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent.Clone e) {
        if (e.getOldPlayer().isDeadOrDying()) reset();
    }

    /**
     * En modo combate, si el botón de bloqueo o de parry es el MISMO que «Usar objeto» y las manos
     * son válidas para defenderse (vacías, arma o escudo), el clic NO hace la interacción de
     * vanilla: no se abren cofres ni puertas ni se comercia mientras te defiendes. Con un ítem
     * usable en la mano (comida, bloques, arco) gana vanilla. Para abrir un cofre se apaga el modo
     * combate con X, que ya bloquea la hotbar por el mismo motivo.
     */
    @SubscribeEvent
    public static void onInteraction(net.neoforged.neoforge.client.event.InputEvent.InteractionKeyMappingTriggered e) {
        if (!e.isUseItem() || !active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        // Cargando ki no se usa lo que se lleva (ahora se puede cargar con cosas en las manos).
        if (chargingSlot >= 0 || streamSlot >= 0) {
            e.setCanceled(true);
            e.setSwingHand(false);
            return;
        }
        var use = mc.options.keyUse.getKey();
        boolean shared = (KeyBindings.BLOCK != null && KeyBindings.BLOCK.getKey().equals(use))
                || (KeyBindings.PARRY != null && KeyBindings.PARRY.getKey().equals(use));
        if (!shared || !GuardHands.canGuard(mc.player)) return;
        e.setCanceled(true);
        e.setSwingHand(false);
    }

    /** Desde CombatModeSyncPacket. */
    public static void onSync(int entityId, boolean modeActive, byte styleOrdinal) {
        if (modeActive) {
            REMOTES.put(entityId, new Remote(styleOrdinal));
        } else {
            REMOTES.remove(entityId);
        }
    }

    /** Desde BlockingSyncPacket. */
    public static void onBlockingSync(int entityId, boolean blocking) {
        if (blocking) REMOTE_BLOCKING.add(entityId); else REMOTE_BLOCKING.remove(entityId);
    }

    /** Llamar 1 vez por tick de cliente (junto a los demás ticks de estado). */
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            reset();
            return;
        }
        REMOTES.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        REMOTE_BLOCKING.removeIf(id -> mc.level.getEntity(id) == null);
    }

    public static void reset() {
        active = false;
        selected = 0;
        cancelCharge();
        READY_AT.clear();
        PHYS_READY_AT.clear();
        lastBlockingSent = false;
        REMOTES.clear();
        REMOTE_BLOCKING.clear();
        ActionStateClient.clear();
        KiChargeClientState.clear();
    }

    /** Fracción de cooldown restante de una física (0 = lista), para el overlay. */
    public static double physCooldownFraction(Minecraft mc, PhysicalTechnique t) {
        if (mc.level == null || t == null) return 0;
        long left = PHYS_READY_AT.getOrDefault(t.ordinal(), 0L) - mc.level.getGameTime();
        return left <= 0 ? 0 : Math.min(1.0, left / (double) Math.max(1, t.cooldownTicks()));
    }

    /** Ticks de carga requeridos, ya reducidos por la maestría de la técnica. */
    private static int reqChargeFor(Minecraft mc, KiTechnique t) {
        int base = Math.max(1, KiCombatServer.chargeTicksFor(t.type(), t.size()));
        if (mc.player == null) return base;
        var att = PlayerStatsAttachment.get(mc.player);
        double castF = MasteryEffects.techCastFactor(att, t.type().name());
        return Math.max(1, (int) Math.round(base * castF));
    }

    /** El servidor rechazó una acción que ya habíamos predicho: deshacer el cooldown
     *  optimista. La animación se corta con blend en la fase 5; hoy se deja terminar. */
    public static void onRejected(com.hmc.zenkai.feature.action.ActionType type,
                                  com.hmc.zenkai.feature.action.ActionReject reason,
                                  int payload) {
        switch (type) {
            case PHYSICAL -> {
                if (payload >= 0) PHYS_READY_AT.remove(payload);
                // Picado y agarre sostienen su pose hasta que la acción acaba: si el servidor los rechaza (sin objetivo,
                // sin altura) no habrá acción que la apague, así que se corta aquí la que se predijo.
                var mc = Minecraft.getInstance();
                if (mc.player != null && (payload == PhysicalTechnique.DIVE.ordinal()
                        || payload == PhysicalTechnique.GRAB.ordinal())) {
                    ZenkaiPalAnimations.stopPhysical(mc.player);
                    // Un picado rechazado mientras se sujeta a alguien no suelta el agarre: vuelve su pose.
                    if (ZenkaiPalAnimations.isGrabbing(mc.player)) {
                        ZenkaiPalAnimations.playPhysical(mc.player, PhysicalTechnique.GRAB);
                    }
                }
            }
            case KI_TECHNIQUE -> {
                if (payload >= 0 && payload == streamSlot) {
                    // Aún no se había gastado nada: el enfriamiento del chorro empieza al acabar.
                    var mc = Minecraft.getInstance();
                    KiTechnique t = mc.player == null ? null : PlayerStatsAttachment.get(mc.player).techniques().slot(payload);
                    if (t != null) noticeReject(reason, t.displayName(), 0, true);
                    endStream(mc);
                    return;
                }
                if (payload >= 0) refund(payload);
                cancelCharge();
            }
            default -> { }
        }
    }
}