package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Carga del HEAVY_BLOW en el cliente: pose de carga (capa {@code PHYS_CHARGE_LAYER}, con piernas que ceden a la caminata) y
 * nivel actual por jugador, para la pose de nivel máximo y las primitivas de carga (P4.1).
 * <p>
 * El propio jugador arranca la pose al PULSAR ({@link #localStart}, predicción: sin esperar al servidor); los demás, con
 * {@code HeavyChargeStatePacket}. Al terminar NO se corta en el acto: el golpe ({@code phys_heavy_blow}, capa de físicas,
 * prioridad mayor) arranca desde la misma pose y funde 2 ticks desde lo que hay DEBAJO; si la pose de carga ya no estuviera,
 * fundiría desde la pose de combate y el puño haría un viaje de ida y vuelta. Por eso el corte espera {@link #STOP_DELAY} ticks.
 * Solo presentación: el nivel que cuenta para el daño lo mide el servidor.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class HeavyChargeClient {
    private HeavyChargeClient() {}

    /** Ticks que la pose de carga sigue debajo del golpe tras soltar (fundido del golpe = 2). */
    private static final int STOP_DELAY = 4;

    /** Estado por id de entidad. {@code stopAt} >= 0 = ya terminó y se corta en ese tick de juego. */
    private static final class State {
        int level;
        int maxLevel;
        boolean maxPose;
        long stopAt = -1;
        /** Reloj de PostFx de la última subida de nivel (para la ráfaga de primitivas). */
        double levelUpAt;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();

    /** Nivel de carga visible de un jugador, o -1 si no carga. */
    public static int level(int entityId) {
        State s = STATES.get(entityId);
        return s == null || s.stopAt >= 0 ? -1 : s.level;
    }

    public static int maxLevel(int entityId) {
        State s = STATES.get(entityId);
        return s == null ? 0 : s.maxLevel;
    }

    /** Quienes cargan ahora mismo (id → nivel), para quien pinte efectos. */
    public static Map<Integer, Integer> charging() {
        Map<Integer, Integer> out = new HashMap<>();
        STATES.forEach((id, s) -> { if (s.stopAt < 0) out.put(id, s.level); });
        return out;
    }

    /** El jugador local empieza a cargar (al pulsar la tecla de la casilla). */
    public static void localStart() {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        start(p, 0, com.hmc.zenkai.config.ServerConfig.heavyMaxLevel());
    }

    /** El jugador local suelta (golpe) o abandona la carga. */
    public static void localEnd() {
        var p = Minecraft.getInstance().player;
        if (p != null) end(p.getId());
    }

    public static void onState(int entityId, int level, int maxLevel) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (level < 0) { end(entityId); return; }
        if (mc.level.getEntity(entityId) instanceof AbstractClientPlayer p) start(p, level, maxLevel);
    }

    private static void start(AbstractClientPlayer p, int level, int maxLevel) {
        State s = STATES.get(p.getId());
        boolean fresh = s == null || s.stopAt >= 0;
        if (s == null) { s = new State(); STATES.put(p.getId(), s); }
        if (fresh) {
            s.stopAt = -1;
            s.maxPose = false;
            s.level = -1;
            ZenkaiPalAnimations.playHeavyCharge(p, false);
        }
        s.maxLevel = maxLevel;
        if (level > s.level) {
            if (s.level >= 0 || level > 0) s.levelUpAt = com.hmc.zenkai.client.fx.PostFx.clock();
            s.level = level;
        }
        boolean max = maxLevel > 0 && level >= maxLevel;
        if (max && !s.maxPose) {
            s.maxPose = true;
            ZenkaiPalAnimations.playHeavyCharge(p, true);
        }
    }

    private static void end(int entityId) {
        State s = STATES.get(entityId);
        var mc = Minecraft.getInstance();
        if (s == null || s.stopAt >= 0 || mc.level == null) return;
        s.stopAt = mc.level.getGameTime() + STOP_DELAY;
    }

    /** Reloj de PostFx de la última subida de nivel, o NaN. */
    public static double levelUpAt(int entityId) {
        State s = STATES.get(entityId);
        return s == null ? Double.NaN : s.levelUpAt;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        var mc = Minecraft.getInstance();
        if (STATES.isEmpty()) return;
        if (mc.level == null) { STATES.clear(); return; }
        long now = mc.level.getGameTime();
        for (Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            State s = en.getValue();
            var ent = mc.level.getEntity(en.getKey());
            boolean gone = !(ent instanceof AbstractClientPlayer p) || !p.isAlive();
            if (gone || (s.stopAt >= 0 && now >= s.stopAt)) {
                if (ent instanceof AbstractClientPlayer p) ZenkaiPalAnimations.stopHeavyCharge(p);
                it.remove();
            }
        }
    }

    /** Limpieza al reaparecer o salir (mismo id de entidad: ver ClientVfxStateReset). */
    public static void forget(int entityId) {
        STATES.remove(entityId);
    }
}
