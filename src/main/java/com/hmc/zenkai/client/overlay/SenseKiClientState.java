package com.hmc.zenkai.client.overlay;

import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.hmc.zenkai.feature.sense.SenseKiScanPacket;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Estado CLIENTE del sentir el ki:
 *  - Encendido o apagado (un TOQUE de F4) y concentración (F4 MANTENIDA estando quieto). Sin concentrarse solo se
 *    perciben amenazas, grandes poderes y el fijado; concentrándose, cada presencia y más lejos, y el personaje cierra
 *    los ojos.
 *  - Presencias percibidas (SenseKiPresence), alimentadas por las respuestas del servidor, que es
 *    la ÚNICA fuente: el cliente no busca entidades por su cuenta para "descubrir" ocultas.
 *  - Selección visual: qué presencias se dibujan y con qué calidad (presupuesto por prioridad). Se
 *    recalcula con cada respuesta y cada {@link #SELECT_INTERVAL} ticks, nunca por frame.
 *  - Tick: cada SCAN_INTERVAL ticks encendido manda un SenseKiScanPacket. APAGADO pero con alguien fijado pide solo la
 *    lectura de ese objetivo: alimenta su panel (TargetReadingOverlay) y nada más; ni llamas, ni flechas, ni avisos.
 * Gate del F4: si el jugador lleva un scouter FUNCIONAL, F4 es del scouter.
 * NIVELES: SkillEffects.senseLevel(player) manda para poder encenderlo; lo que se VE lo decide el
 * nivel con el que el servidor filtró cada respuesta ({@link #level()}).
 */
public final class SenseKiClientState {
    private SenseKiClientState() {}

    private static final int SCAN_INTERVAL = 10; //Ticks
    private static final int SELECT_INTERVAL = 5; //Ticks

    // ── Presupuesto visual (dirección de arte «Resonancia», §4) ──────────────
    /** Con este total o menos, todas a plena calidad. */
    private static final int ALL_FULL_UP_TO = 6;
    /** Hasta este total: el objetivo pleno, el resto núcleo + una onda. */
    private static final int MEDIUM_UP_TO = 12;
    /** Con más de MEDIUM_UP_TO: cuántas (además del objetivo) siguen con una onda. */
    private static final int MEDIUM_BUDGET = 5;
    /** Por encima de esto se agrupan las de menor prioridad. */
    private static final int MAX_INDIVIDUAL = 20;
    /** Lado de la celda (bloques) con la que se agrupan presencias próximas. */
    private static final double CLUSTER_CELL = 12.0;
    /** Distancia (bloques) a la que una presencia hostil cuenta como "cercana" para la prioridad. */
    private static final double HOSTILE_NEAR = 24.0;
    /** Alineamiento a partir del cual (hacia abajo) se lee como hostil. */
    private static final int HOSTILE_ALIGNMENT = -20;

    /** Ticks con F4 pulsada a partir de los cuales ya no es un toque sino concentrarse. */
    private static final int HOLD_TICKS = 6;
    /** Segundos que tarda el mundo en apagarse al concentrarse. */
    private static final float FOCUS_FADE_SECONDS = 0.35f;

    private static boolean enabled = false;
    private static boolean focusing = false;
    @Nullable private static SimpleSoundInstance focusSound = null;
    private static boolean pressed = false, usedHold = false, toldStill = false;
    private static int heldTicks = 0;
    private static Vec3 lastPos = Vec3.ZERO;
    private static float focusAmount = 0f;
    private static long focusNanos = 0L;
    private static int tickCounter = 0;
    private static int selectCounter = 0;
    private static int level = 0;
    /** Objetivo fijado en el último tick, para notar el cambio. */
    private static int lastLocked = -1;

    /** entityId -> presencia (incluidas las que se están desvaneciendo). */
    private static final Map<Integer, SenseKiPresence> PRESENCES = new HashMap<>();
    /** Presencias que se dibujan por separado, de MAYOR a menor prioridad. */
    private static final List<SenseKiPresence> SELECTED = new ArrayList<>();
    /** Zonas agregadas por saturación. */
    private static final List<Cluster> CLUSTERS = new ArrayList<>();

    /** Varias presencias de baja prioridad dibujadas como un solo eco. */
    public record Cluster(double x, double y, double z, int count, int maxStrength) {}

    @Nullable private static SenseKiDataPacket.TargetReading reading = null;
    private static long readingTick = Long.MIN_VALUE;

    /** Instante (System.nanoTime) en que se encendió el sentido, para el fundido de entrada. */
    private static long enabledNanos = Long.MIN_VALUE;
    private static final float FADE_IN_SECONDS = 0.6f;

    /** 0..1: opacidad global durante el fundido de entrada. 1 pasado el fundido. */
    public static float fadeIn() {
        if (enabledNanos == Long.MIN_VALUE) return 1f;
        float t = (System.nanoTime() - enabledNanos) / 1.0e9f / FADE_IN_SECONDS;
        return t >= 1f ? 1f : Math.max(0f, t * t * (3f - 2f * t));
    }

    public static boolean isOn() { return enabled; }

    public static boolean focusing() { return focusing; }

    /** 0..1, suavizado: cuánto se ha apagado el mundo por la concentración. Llamar una vez por fotograma. */
    public static float focusAmount() {
        long now = System.nanoTime();
        float step = Math.min(0.1f, (now - focusNanos) / 1.0e9f) / FOCUS_FADE_SECONDS;
        focusNanos = now;
        focusAmount = focusing ? Math.min(1f, focusAmount + step) : Math.max(0f, focusAmount - step);
        return focusAmount;
    }

    /** Nivel desde el que hay algo que enseñar del fijado (la vida). */
    private static final int READING_LEVEL = 2;

    /** ¿Se lee solo al fijado? Sentido apagado y alguien fijado; con un scouter funcional, esa lectura es suya. */
    private static boolean readingOnly(Minecraft mc) {
        return !enabled && LockOnClientState.hasTarget() && mc.player != null
                && SkillEffects.senseLevel(mc.player) >= READING_LEVEL && !isScouterUsable(mc);
    }

    /** Nivel con el que el servidor filtró la última respuesta (0 si no hay ninguna). */
    public static int level() { return level; }

    /** Presencias seleccionadas para dibujar, de mayor a menor prioridad. No modificar. */
    public static List<SenseKiPresence> selected() { return SELECTED; }

    public static List<Cluster> clusters() { return CLUSTERS; }

    /** Datos del eco de una entidad, o null si no se percibe (o ya se está desvaneciendo). */
    @Nullable
    public static SenseKiDataPacket.Entry entry(int entityId) {
        SenseKiPresence p = PRESENCES.get(entityId);
        return p == null || p.lostNanos >= 0 ? null : p.entry;
    }

    /** Alto (px de GUI) de la llama que se dibuja ahora sobre esa entidad, 0 si no lleva. */
    static int flameHeightOver(int entityId) {
        if (!enabled) return 0;
        for (SenseKiPresence p : SELECTED) {
            if (p.id == entityId) return p.lostNanos < 0 ? SenseKiFlames.height(p.entry.strength()) : 0;
        }
        return 0;
    }

    public static boolean isSensed(int entityId) { return entry(entityId) != null; }

    /**
     * ¿Cuenta ahora el panel de lectura (nivel 5) los datos de esta entidad? Entonces el eco no los repite. Sin lectura
     * (nivel menor, o una firma divina ilegible) el eco sigue siendo quien enseña.
     */
    public static boolean readInPanel(int entityId) {
        return level >= 5 && reading != null && reading.entityId() == entityId;
    }

    /**
     * Viñeta de presencia (P4.2): id de la presencia viva más cercana a {@code (x, y, z)} cuya categoría llegue a
     * {@code minStrength} contra tu poder MÁXIMO ({@code Entry.threat}), o -1. {@code latchedId} es la que ya oscurecía: para ella basta con {@code latchedMin} (histéresis
     * en el corte x4, donde una presencia que oscila entre SUPERIOR y ABRUMADORA haría parpadear la viñeta).
     * {@code outDistSq[0]} recibe su distancia al cuadrado. Recorre el conjunto entero, no solo lo seleccionado: el
     * presupuesto visual no debe decidir si se siente la presión.
     */
    public static int nearestAtLeast(double x, double y, double z, int minStrength, int latchedId, int latchedMin,
                                     double[] outDistSq) {
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (SenseKiPresence p : PRESENCES.values()) {
            if (p.lostNanos >= 0) continue;
            int need = p.id == latchedId ? latchedMin : minStrength;
            if (p.entry.threat() < need) continue;
            double dx = p.feetX() - x, dy = p.feetY() + p.entry.height() * 0.5 - y, dz = p.feetZ() - z;
            double d = dx * dx + dy * dy + dz * dz;
            if (d < bestD) { bestD = d; best = p.id; }
        }
        outDistSq[0] = bestD;
        return best;
    }

    /** ¿Lleva un scouter en la cabeza? (delegado al estado del scouter). */
    public static boolean isScouterEquipped(Minecraft mc) {
        return ScouterClientState.isScouterEquipped(mc);
    }

    /** Apaga el sentir el ki desde fuera (el scouter lo fuerza al encenderse: excluyentes). */
    public static void forceOff() {
        setFocus(false);
        enabled = false;
        clear();
        tickCounter = SCAN_INTERVAL; // si hay alguien fijado, su panel vuelve sin esperar
    }

    private static void clear() {
        PRESENCES.clear();
        SELECTED.clear();
        CLUSTERS.clear();
        reading = null;
        level = 0;
    }

    /** Nivel de la habilidad Ki Sense (0 = sin habilidad: solo barras y PL). */
    public static int senseKiLevel() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == null ? 0 : SkillEffects.senseLevel(mc.player);
    }

    /**
     * La tecla del sentido, una vez por tick. Un toque enciende o apaga; mantenida y sin moverse, concentra. Con un scouter
     * funcional puesto es del scouter y actúa al pulsar, como siempre.
     *
     * @param clicks pulsaciones registradas desde el tick anterior (un toque muy corto puede no verse como «pulsada»)
     * @param down   si sigue pulsada ahora
     */
    public static void keyTick(Minecraft mc, int clicks, boolean down) {
        if (mc.player == null) return;
        Vec3 pos = mc.player.position();
        boolean still = isStill(mc, pos);
        lastPos = pos;

        if (isScouterUsable(mc)) {
            // Shift se lee de la ventana, no de un KeyMapping aparte: funciona con la tecla que el jugador reasigne.
            for (int i = 0; i < clicks; i++) ScouterClientState.cycle(mc, Screen.hasShiftDown());
            pressed = false;
            setFocus(false);
            return;
        }

        if ((clicks > 0 || down) && !pressed) {
            pressed = true;
            usedHold = false;
            toldStill = false;
            heldTicks = 0;
        }
        if (down) {
            if (++heldTicks >= HOLD_TICKS && SkillEffects.senseLevel(mc.player) > 0) {
                usedHold = true;
                if (still) {
                    if (!enabled) enable(mc); // sin su sonido: ya suena el de concentrarse
                    setFocus(true);
                } else {
                    setFocus(false);
                    if (!toldStill) {
                        toldStill = true;
                        mc.player.displayClientMessage(Component.translatable("messages.zenkai.sense_ki.stand_still")
                                .withStyle(ChatFormatting.AQUA), true);
                    }
                }
            }
            return;
        }
        if (pressed && !usedHold) toggle(mc);
        pressed = false;
        setFocus(false);
    }

    private static boolean isStill(Minecraft mc, Vec3 pos) {
        var input = mc.player.input;
        return input.forwardImpulse == 0f && input.leftImpulse == 0f && !input.jumping && pos.distanceToSqr(lastPos) < 0.01;
    }

    private static void toggle(Minecraft mc) {
        // Sin la habilidad no se siente nada. El scouter es la vía alternativa, y ya se desvió antes.
        if (SkillEffects.senseLevel(mc.player) <= 0) {
            forceOff();
            mc.player.displayClientMessage(
                    Component.translatable("messages.zenkai.sense_ki.locked")
                            .withStyle(ChatFormatting.RED), true);
            return;
        }
        if (enabled) {
            forceOff();
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.KI_SENSE_OFF.get(), 1f, 0.5f));
            mc.player.displayClientMessage(Component.translatable("messages.zenkai.sense_ki.off")
                    .withStyle(ChatFormatting.AQUA), true);
        } else {
            enable(mc);
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.KI_SENSE_ON.get(), 0.7f, 0.35f));
            mc.player.displayClientMessage(Component.translatable("messages.zenkai.sense_ki.on")
                    .withStyle(ChatFormatting.AQUA), true);
        }
    }

    private static void enable(Minecraft mc) {
        clear(); // la lectura de solo el fijado no es una foto del entorno
        enabled = true;
        enabledNanos = System.nanoTime();
        tickCounter = SCAN_INTERVAL; // el primer escaneo, ya
    }

    /** Cambia la concentración y se lo dice al servidor en el acto: los ojos no esperan al siguiente escaneo. */
    private static void setFocus(boolean value) {
        if (focusing == value) return;
        focusing = value;
        tickCounter = 0;
        focusSound(value);
        if (Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new SenseKiScanPacket(mode()));
        }
        select(Minecraft.getInstance());
    }

    /** Concentrarse y soltar: uno corta al otro, que un toque corto no los deje sonando a la vez. */
    private static void focusSound(boolean on) {
        var sounds = Minecraft.getInstance().getSoundManager();
        if (focusSound != null) sounds.stop(focusSound);
        focusSound = SimpleSoundInstance.forUI((on ? ModSounds.KI_SENSE_FOCUS : ModSounds.KI_SENSE_RELEASE).get(),
                on ? 0.8f : 1f, on ? 0.5f : 0.4f);
        sounds.play(focusSound);
    }

    private static SenseKiScanPacket.Mode mode() {
        return focusing ? SenseKiScanPacket.Mode.FOCUS : SenseKiScanPacket.Mode.NORMAL;
    }

    /** Llamar 1 vez por tick de cliente (desde KeyBindings.handleClientTick). */
    public static void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            clear();
            enabled = false;
            focusing = false;
            return;
        }
        int locked = LockOnClientState.targetId();
        boolean lockChanged = locked != lastLocked;
        lastLocked = locked;
        if (!enabled) {
            if (!readingOnly(mc)) {
                if (!PRESENCES.isEmpty()) clear();
                return;
            }
            // Objetivo nuevo: su lectura no espera al siguiente escaneo, y la del anterior ya no vale.
            if (lockChanged) {
                clear();
                tickCounter = SCAN_INTERVAL;
            }
            if (++tickCounter >= SCAN_INTERVAL) {
                tickCounter = 0;
                PacketDistributor.sendToServer(new SenseKiScanPacket(SenseKiScanPacket.Mode.LOCK_ONLY));
            }
            return;
        }

        // Perdió la habilidad (respec, /zenkai skill revoke): se apaga solo.
        if (SkillEffects.senseLevel(mc.player) <= 0) {
            SenseKiWarnings.forget();
            forceOff();
            return;
        }

        if (++tickCounter >= SCAN_INTERVAL) {
            tickCounter = 0;
            PacketDistributor.sendToServer(new SenseKiScanPacket(mode()));
        }
        if (++selectCounter >= SELECT_INTERVAL || lockChanged) {
            selectCounter = 0;
            select(mc);
        }
    }

    /** Respuesta del servidor: actualiza las presencias; lo que ya no viene empieza a desvanecerse. */
    public static void onData(SenseKiDataPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        List<SenseKiDataPacket.Entry> entries = pkt.entries();
        SenseKiDataPacket.TargetReading newReading = pkt.reading();
        // Respuesta rezagada: se encendió, se apagó o se soltó al fijado mientras venía de camino.
        if (pkt.lockOnly() ? !readingOnly(mc) : !enabled) return;
        // Los avisos van ANTES del filtro y del refresco: un peligro no se filtra. Con el sentido apagado no los hay.
        if (!pkt.lockOnly()) SenseKiWarnings.onScan(mc, entries);

        long now = System.nanoTime();
        level = pkt.level();
        for (SenseKiPresence p : PRESENCES.values()) p.lostNanos = p.lostNanos < 0 ? -2 : p.lostNanos;
        for (SenseKiDataPacket.Entry e : entries) {
            SenseKiPresence p = PRESENCES.get(e.entityId());
            if (p == null) PRESENCES.put(e.entityId(), new SenseKiPresence(e, now));
            else p.update(e, now); // deja lostNanos en -1
        }
        // Las que siguen marcadas (-2) no vinieron en esta foto: empiezan a caducar. Incluido el
        // objetivo fijado: si el servidor ya no lo manda, su lectura no puede quedarse congelada.
        for (SenseKiPresence p : PRESENCES.values()) if (p.lostNanos == -2) p.lostNanos = now;

        reading = newReading;
        readingTick = newReading == null ? Long.MIN_VALUE : now;
        select(mc);
    }

    /** Última lectura exacta del objetivo fijado (solo nivel 5), o null. */
    @Nullable
    public static SenseKiDataPacket.TargetReading reading() { return reading; }

    /** Instante (System.nanoTime) en que llegó la lectura, para interpolar la vida en el panel. */
    public static long readingNanos() { return readingTick; }

    /**
     * Qué se percibe sin concentrarse: el fijado, quien te fija, los grandes poderes y los hostiles de tu talla. Con
     * alguien FIJADO, del resto solo lo que es un peligro: quien te fija y lo abrumador. Concentrándose, cada presencia.
     * Es una preferencia de visualización, no un gate de datos.
     */
    private static boolean noticed(SenseKiDataPacket.Entry e) {
        int locked = LockOnClientState.targetId();
        if (focusing || e.entityId() == locked) return true;
        // El bit llega desde el nivel 4; antes, el aviso del lock-on ya dice qué jugador te tiene fijado.
        if (e.isDanger() || LockOnClientState.alerts().contains(e.entityId())) return true;
        if (locked >= 0) return false;
        if (e.strength() >= SenseKiDataPacket.STRENGTH_SUPERIOR) return true;
        return intentOf(e) == SenseKiFlames.HOSTILE && e.strength() >= SenseKiDataPacket.STRENGTH_COMPARABLE;
    }

    /** La intención de una presencia, que es lo que dice el color de su llama. */
    public static int intentOf(SenseKiDataPacket.Entry e) {
        if (e.has(SenseKiDataPacket.FLAG_DIVINE_UNKNOWN)) return SenseKiFlames.DIVINE;
        if (e.has(SenseKiDataPacket.FLAG_ALLY)) return SenseKiFlames.ALLY;
        if (e.has(SenseKiDataPacket.FLAG_TARGETING_YOU)) return SenseKiFlames.HOSTILE;
        if (e.hasAlignment()) {
            if (e.alignment() <= HOSTILE_ALIGNMENT) return SenseKiFlames.HOSTILE;
            if (e.alignment() >= -HOSTILE_ALIGNMENT) return SenseKiFlames.ALLY;
        }
        return SenseKiFlames.NEUTRAL;
    }

    // ── Selección ────────────────────────────────────────────────────────────

    // Pesos de prioridad (§4 «Criterios de prioridad»). Escalones grandes para que cada criterio
    // domine a los siguientes; la distancia solo desempata dentro de un mismo escalón.
    private static final double W_LOCKED = 1.0e7;
    private static final double W_TARGETING_YOU = 1.0e6;
    private static final double W_BOSS = 1.0e5;
    private static final double W_HOSTILE_NEAR = 1.0e4;
    private static final double W_KI_ACTIVE = 1.0e3;

    private static final List<SenseKiPresence> SCRATCH = new ArrayList<>();
    private static final Map<Long, double[]> CLUSTER_ACC = new HashMap<>();

    /**
     * Ordena por una PUNTUACIÓN explícita (un solo sort, sin cadenas de reversed()) y reparte el
     * presupuesto: objetivo fijado siempre pleno; el resto según el total percibido. Se llama con
     * cada respuesta y cada pocos ticks, nunca desde el render.
     */
    static void select(Minecraft mc) {
        SELECTED.clear();
        CLUSTERS.clear();
        if (mc.player == null) return;
        long now = System.nanoTime();

        Iterator<SenseKiPresence> it = PRESENCES.values().iterator();
        while (it.hasNext()) if (it.next().expired(now)) it.remove();

        SCRATCH.clear();
        for (SenseKiPresence p : PRESENCES.values()) {
            if (noticed(p.entry)) SCRATCH.add(p);
        }
        if (SCRATCH.isEmpty()) return;

        int lockedId = LockOnClientState.targetId();
        double ex = mc.player.getX(), ey = mc.player.getY(), ez = mc.player.getZ();
        SCRATCH.sort(Comparator.comparingDouble(p -> -score(p, lockedId, ex, ey, ez, now)));

        int total = SCRATCH.size();
        int mediumLeft = MEDIUM_BUDGET;
        for (int i = 0; i < total; i++) {
            SenseKiPresence p = SCRATCH.get(i);
            boolean locked = p.id == lockedId;
            SenseKiPresence.Tier tier;
            if (locked || total <= ALL_FULL_UP_TO) {
                tier = SenseKiPresence.Tier.FULL;
            } else if (total <= MEDIUM_UP_TO) {
                tier = SenseKiPresence.Tier.MEDIUM;
            } else if (mediumLeft > 0) {
                mediumLeft--;
                tier = SenseKiPresence.Tier.MEDIUM;
            } else if (SELECTED.size() < MAX_INDIVIDUAL) {
                tier = SenseKiPresence.Tier.SIMPLE;
            } else {
                tier = SenseKiPresence.Tier.CLUSTERED;
            }
            p.tier = tier;
            if (tier == SenseKiPresence.Tier.CLUSTERED) addToCluster(p);
            else {
                // Tras una pared o sin cargar en el cliente: se siente, pero tenue.
                var seen = mc.level == null ? null : mc.level.getEntity(p.id);
                p.hidden = seen == null || !mc.player.hasLineOfSight(seen);
                SELECTED.add(p);
            }
        }
        for (double[] acc : CLUSTER_ACC.values()) {
            int n = (int) acc[3];
            CLUSTERS.add(new Cluster(acc[0] / n, acc[1] / n, acc[2] / n, n, (int) acc[4]));
        }
        CLUSTER_ACC.clear();
        SCRATCH.clear();
    }

    private static double score(SenseKiPresence p, int lockedId, double ex, double ey, double ez, long now) {
        SenseKiDataPacket.Entry e = p.entry;
        double dx = p.feetX() - ex, dy = p.feetY() - ey, dz = p.feetZ() - ez;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double s = -dist;
        if (p.id == lockedId) s += W_LOCKED;
        if (e.has(SenseKiDataPacket.FLAG_TARGETING_YOU)) s += W_TARGETING_YOU;
        if (e.has(SenseKiDataPacket.FLAG_BOSS)) s += W_BOSS;
        boolean hostile = (e.hasAlignment() && e.alignment() <= HOSTILE_ALIGNMENT)
                || e.has(SenseKiDataPacket.FLAG_IN_COMBAT);
        if (hostile && dist <= HOSTILE_NEAR) s += W_HOSTILE_NEAR;
        if (e.has(SenseKiDataPacket.FLAG_CHARGING) || e.has(SenseKiDataPacket.FLAG_TRANSFORMED) || e.has(SenseKiDataPacket.FLAG_KAIOKEN)
                || e.has(SenseKiDataPacket.FLAG_PREPARING)
                || p.recentlyRose(now)) s += W_KI_ACTIVE;
        // Lo que se está desvaneciendo cede su sitio a lo que sigue presente.
        if (p.lostNanos >= 0) s -= W_KI_ACTIVE * 0.5;
        return s;
    }

    private static void addToCluster(SenseKiPresence p) {
        long kx = (long) Math.floor(p.feetX() / CLUSTER_CELL);
        long ky = (long) Math.floor(p.feetY() / CLUSTER_CELL);
        long kz = (long) Math.floor(p.feetZ() / CLUSTER_CELL);
        long key = (kx & 0x1FFFFF) | ((ky & 0x1FFFFF) << 21) | ((kz & 0x1FFFFF) << 42);
        double[] acc = CLUSTER_ACC.computeIfAbsent(key, k -> new double[5]);
        acc[0] += p.feetX();
        acc[1] += p.feetY() + p.entry.height() * 0.5;
        acc[2] += p.feetZ();
        acc[3] += 1;
        acc[4] = Math.max(acc[4], p.entry.strength());
    }

    /** ¿Lleva un scouter que FUNCIONA? Es lo que decide de quién es la tecla F4.
     *  Uno roto NO cuenta: un aparato muerto no debe bloquearte el sentido. */
    public static boolean isScouterUsable(Minecraft mc) {
        return ScouterClientState.isScouterUsable(mc);
    }
}
