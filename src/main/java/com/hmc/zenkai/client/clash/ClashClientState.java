package com.hmc.zenkai.client.clash;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.MinigameClientClock;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.feature.technique.clash.ClashComebackPacket;
import com.hmc.zenkai.feature.technique.clash.ClashRoundPacket;
import com.hmc.zenkai.feature.technique.clash.ClashPressPacket;
import com.hmc.zenkai.feature.technique.clash.ClashRosterPacket;
import com.hmc.zenkai.feature.technique.clash.ClashResultPacket;
import com.hmc.zenkai.feature.technique.clash.ClashRules;
import com.hmc.zenkai.feature.technique.clash.ClashStartPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Estado CLIENTE del choque de haces del jugador local: parámetros de la barra, su fase, si ya
 * pulsó y el resultado. Lo llenan ClashStartPacket / ClashResultPacket; nada de aquí decide el
 * resultado (lo hace el servidor), solo lo pinta y manda "pulsé".
 *
 * INMOVILIDAD: el bloqueo del input NO depende de este estado sino del ActionState sincronizado
 * (ActionType.CLASH): es la fuente de verdad del servidor y se apaga solo en cualquier salida,
 * incluso si se pierde un packet de resultado. Este estado solo gobierna la barra.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ClashClientState {
    private ClashClientState() {}

    /** Ticks que se sigue enseñando el resultado tras recibirlo. */
    private static final int RESULT_SHOW_TICKS = 40;

    private static boolean active;
    private static int clashId;
    private static ClashRules.Params params;
    private static float seed;
    /** Instante (MinigameClientClock) en que arranca la barra. */
    private static double startAt;

    private static String rivalName = "";
    private static int rivalEntityId = -1;
    private static boolean rivalIsPlayer;
    private static java.util.UUID rivalUuid = new java.util.UUID(0L, 0L);
    private static boolean pressed;
    private static double pressedValue;

    /** Cuándo llegó el choque y cuándo pulsé, para las animaciones del HUD. */
    private static double receivedAt, pressedAt;

    /** Quién está en cada lado (ClashRosterPacket), líder primero. Vacío hasta el primer roster:
     *  entonces el HUD cae a las fichas de siempre con los datos de ClashStartPacket. */
    private static java.util.List<ClashRosterPacket.Member> rosterMine = java.util.List.of();
    private static java.util.List<ClashRosterPacket.Member> rosterRival = java.util.List.of();
    private static float multMine = 1f, multRival = 1f;

    private static int result = -1;
    private static int mine, rival, mineBonus, rivalBonus;
    private static double resultAt;

    /** Ronda en curso (0 = la primera) y si se acaba de cerrar otra: hasta que arranque la barra se enseña el empujón. */
    private static int round;
    private static boolean revealed;
    /** Terreno desde mi lado (-1..1), el de antes del último cambio y cuándo cambió. */
    private static float ground, groundFrom;
    private static double groundAt;
    /** Mi lado aún no gastó la remontada. */
    private static boolean comeback;
    private static boolean chargeWasDown;
    private static final double GROUND_TICKS = 8.0;
    /** Última remontada: de quién y cuándo. Y cuándo pulsé la tecla sin poder usarla. */
    private static boolean surgeMine;
    private static double surgeAt = -1e9, deniedAt = -1e9;

    public static boolean comebackLeft() { return comeback; }
    public static boolean losing() { return ClashRules.canComeback(ground); }
    /** Ticks desde la última remontada del choque. */
    public static double sinceSurge() { return now() - surgeAt; }
    public static boolean surgeMine() { return surgeMine; }
    public static double sinceDenied() { return now() - deniedAt; }

    /** Alguien de mi choque remontó. */
    public static void surge(boolean mine) {
        surgeMine = mine;
        surgeAt = now();
    }

    /** ¿Me llega el ki para remontar? */
    public static boolean canPayComeback() {
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(p);
        return att.getKiCurrent() >= att.getKiPool() * ClashRules.COMEBACK_KI;
    }

    public static int round() { return round; }
    public static boolean revealing() { return active && revealed && result < 0 && elapsed() < 0; }
    public static boolean canComeback() { return comeback && result < 0 && ClashRules.canComeback(ground); }

    /** Terreno tal como se dibuja ahora: persigue al último valor. */
    public static float groundNow() {
        float k = (float) Math.max(0.0, Math.min(1.0, (now() - groundAt) / GROUND_TICKS));
        return groundFrom + (ground - groundFrom) * (1f - (1f - k) * (1f - k));
    }

    private static void moveGround(float to) {
        if (Math.abs(to - ground) < 1.0e-4f) return;
        groundFrom = groundNow();
        ground = to;
        groundAt = now();
    }

    /** Se cerró una ronda: se enseña y se prepara la barra siguiente. */
    public static void round(ClashRoundPacket p) {
        if (!active || p.clashId() != clashId) return;
        round = p.round();
        seed = p.seed();
        startAt = now() + p.startsIn();
        pressed = false;
        pressedValue = 0.0;
        revealed = true;
        mine = p.mine();
        rival = p.rival();
        mineBonus = p.mineBonus();
        rivalBonus = p.rivalBonus();
        moveGround(p.ground());
    }

    public static boolean active() { return active; }
    public static boolean pressed() { return pressed; }
    public static double pressedValue() { return pressedValue; }
    public static int result() { return result; }
    public static int mineValue() { return mine; }
    public static int rivalValue() { return rival; }
    public static ClashRules.Params params() { return params; }
    /** Parte del total que viene de la potencia. */
    public static int mineBonus() { return mineBonus; }
    public static int rivalBonus() { return rivalBonus; }

    public static String rivalName() { return rivalName; }
    /** Id de red de la entidad rival; con él la ficha saca la cara de un mob (ClashBarOverlay). */
    public static int rivalEntityId() { return rivalEntityId; }
    public static boolean rivalIsPlayer() { return rivalIsPlayer; }
    public static java.util.UUID rivalUuid() { return rivalUuid; }

    public static double receivedAt() { return receivedAt; }
    public static double pressedAt() { return pressedAt; }
    public static double resultAt() { return resultAt; }

    public static java.util.List<ClashRosterPacket.Member> rosterMine() { return rosterMine; }
    public static java.util.List<ClashRosterPacket.Member> rosterRival() { return rosterRival; }
    public static float multMine() { return multMine; }
    public static float multRival() { return multRival; }

    /** Roster nuevo (al empezar, al unirse o salir alguien, al pulsar y al resolver). */
    public static void roster(ClashRosterPacket p) {
        if (!active || p.clashId() != clashId) return;
        rosterMine = java.util.List.copyOf(p.mine());
        rosterRival = java.util.List.copyOf(p.rival());
        multMine = p.multMine();
        multRival = p.multRival();
        comeback = p.comeback();
        moveGround(p.ground());
    }

    private static double now() { return MinigameClientClock.now(); }

    public static void start(ClashStartPacket p) {
        active = true;
        clashId = p.clashId();
        rivalName = p.rivalName();
        rivalEntityId = p.rivalEntityId();
        rivalIsPlayer = p.rivalIsPlayer();
        rivalUuid = p.rivalUuid();
        rosterMine = java.util.List.of();
        rosterRival = java.util.List.of();
        multMine = multRival = 1f;
        round = p.round();
        revealed = false;
        comeback = false;
        surgeAt = deniedAt = -1e9;
        ground = groundFrom = p.ground();
        groundAt = 0.0;
        // Venir cargando ki no cuenta: hay que volver a apretar la tecla.
        chargeWasDown = true;
        params = p.params();
        seed = p.seed();
        startAt = now() + p.startsIn();
        pressed = false;
        pressedValue = 0.0;
        result = -1;
        receivedAt = now();
    }

    public static void result(ClashResultPacket p) {
        if (!active || p.clashId() != clashId) return;
        if (p.result() == ClashResultPacket.ABORT) { clear(); return; }
        result = p.result();
        mine = p.mine();
        rival = p.rival();
        mineBonus = p.mineBonus();
        rivalBonus = p.rivalBonus();
        moveGround(p.ground());
        if (p.readySlot() >= 0) com.hmc.zenkai.client.CombatModeClientState.refund(p.readySlot());
        resultAt = now();
        var me = Minecraft.getInstance().player;
        plantedAt = result == ClashResultPacket.LOSE && me != null ? me.position() : null;
        ui(result == ClashResultPacket.WIN ? com.hmc.zenkai.registry.ModSounds.CLASH_WIN.get()
                : result == ClashResultPacket.LOSE ? com.hmc.zenkai.registry.ModSounds.CLASH_LOSE.get()
                : com.hmc.zenkai.registry.ModSounds.CLASH_TIE.get());
        // Sin fotograma de impacto al acabar el choque (decisión del usuario, 2026-11-27: solo el HEAVY_BLOW cargado lo lanza);
        // la onda de choque del orbe resuelto se queda.
    }

    public static void clear() {
        active = false;
        rosterMine = java.util.List.of();
        rosterRival = java.util.List.of();
        result = -1;
        pressed = false;
    }

    /** Tiempo de barra (unidades de 50 ms) desde que arrancó; negativo mientras dura el contacto. */
    public static double elapsed() { return now() - startAt; }

    /** ¿Está la barra en marcha (ya empezó, no acabó el plazo y no hay resultado)? */
    public static boolean running() {
        return active && result < 0 && params != null && elapsed() >= 0 && elapsed() < params.duration();
    }

    /** Posición del cursor ahora mismo (o la fijada al pulsar). */
    public static double cursorNow() { return pressed ? pressedValue : cursorAt(elapsed()); }

    private static double cursorAt(double t) {
        return ClashRules.cursor(Math.max(0.0, Math.min(params.duration(), t)), seed, params);
    }

    public static boolean beforeStart() { return active && elapsed() < 0; }

    /** Mi barra ya terminó sin que pulsara (con incorporaciones el choque puede seguir: el plazo
     *  se alarga para el recién llegado). El HUD pasa a «esperando». */
    public static boolean myBarOver() {
        return active && params != null && result < 0 && elapsed() >= params.duration();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) { if (active) clear(); return; }
        double now = now();

        if (active) {
            if (result >= 0 && now - resultAt > RESULT_SHOW_TICKS) clear();
            // Red de seguridad: si el servidor ya no nos tiene en CLASH y el plazo pasó hace rato,
            // la barra no puede quedarse colgada en pantalla aunque se perdiera el packet final.
            else if (params != null && !ActionStateClient.local().inClash()
                    && now > startAt + params.duration() + RESULT_SHOW_TICKS) clear();
        }
        if (!active) return;

        // Pulsación: clic izquierdo o derecho. Se consumen SIEMPRE mientras dura el choque para
        // que ni el golpe vanilla ni la guardia se disparen por debajo.
        boolean click = false;
        // Con el resultado ya dado (YOU LOSE / WIN) no se consume nada: el perdedor necesita la guardia y el ataque para reaccionar.
        if (result < 0) {
            while (mc.options.keyAttack.consumeClick()) click = true;
            while (mc.options.keyUse.consumeClick()) click = true;
        }
        var chargeKey = com.hmc.zenkai.client.input.KeyBindings.CHARGE_KI;
        boolean charge = chargeKey != null && chargeKey.isDown() && mc.screen == null;
        if (charge && !chargeWasDown && result < 0) {
            if (canComeback() && canPayComeback()) PacketDistributor.sendToServer(new ClashComebackPacket(clashId));
            else deniedAt = now;   // que la tecla conteste aunque ahora no sirva
        }
        chargeWasDown = charge;

        if (click && !pressed && running() && mc.screen == null) {
            // El instante en que se apretó el botón, no el de este tick: es la posición que se estaba viendo.
            double t = Math.max(0.0, MinigameClientClock.pressInstant() - startAt);
            pressedValue = cursorAt(t);
            pressed = true;
            pressedAt = now;
            PacketDistributor.sendToServer(new ClashPressPacket(clashId, round, (float) t));
            // «Clac» seco y local: tiene que sonar a fijar una posición, no a botón de menú.
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance
                    .forUI(net.minecraft.sounds.SoundEvents.STONE_BUTTON_CLICK_ON, 0.6f, 0.9f));
            if (pressedValue >= ClashRules.PERFECT_FROM) ui(com.hmc.zenkai.registry.ModSounds.CLASH_PERFECT.get());
        }
    }

    /** Privado del que juega el choque: sin posición. */
    private static void ui(net.minecraft.sounds.SoundEvent s) {
        Minecraft.getInstance().getSoundManager().play(
                net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(s, 1.0f, 0.8f));
    }

    /** Dónde me pilló el «YOU LOSE»; null = no estoy clavado. */
    private static net.minecraft.world.phys.Vec3 plantedAt;

    /** El perdedor no anda hasta que le llega el haz, aunque ya pueda cubrirse (ClashManager.PLANTED). Un salto de más de tres bloques
     *  es un teletransporte: ahí ya se fue. */
    private static boolean planted() {
        var me = Minecraft.getInstance().player;
        if (plantedAt == null || me == null) return false;
        if (now() - resultAt < com.hmc.zenkai.feature.technique.clash.ClashManager.loserHoldTicks() && me.position().subtract(plantedAt).horizontalDistance() < 3.0) return true;
        plantedAt = null;
        return false;
    }

    /** Mientras el servidor nos tiene en CLASH no hay movimiento: ni andar, ni saltar, ni
     *  agacharse, ni subir o bajar volando. Anula el input, no la velocidad: el servidor ya la
     *  mantiene a cero y esto evita que el cliente la vuelva a predecir. */
    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!ActionStateClient.local().inClash() && !planted()) return;
        Input in = e.getInput();
        in.forwardImpulse = 0f;
        in.leftImpulse = 0f;
        in.up = false;
        in.down = false;
        in.left = false;
        in.right = false;
        in.jumping = false;
        in.shiftKeyDown = false;
    }
}
