package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.feature.technique.MajinCastPacket;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Carga y lanzamiento de las técnicas del Majin en el cliente: la pose de carga (capa {@code PHYS_CHARGE_LAYER}) y cuánto
 * se arquea el apéndice de la cabeza ({@link #curl}, lo aplica AppendagePose). El disparo lo anima la capa de físicas.
 * El jugador local predice su carga y su lanzamiento; los demás llegan con {@link MajinCastPacket}.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class MajinCastClient {
    private MajinCastClient() {}

    /** Ticks: el apéndice se asoma al cargar, da el latigazo al lanzar, aguanta y vuelve. */
    private static final float CHARGE_IN = 6F, WHIP = 3F, HOLD = 10F, BACK = 18F;
    private static final float CHARGE_CURL = 0.75F;
    /** La pose de carga sigue debajo del disparo mientras este funde. */
    private static final int STOP_DELAY = 4;

    private static final class State {
        PhysicalTechnique tech;
        long chargeStart;
        long releaseAt = -1;
        float releaseFrom;
        boolean posed;
    }

    private static final Map<Integer, State> STATES = new HashMap<>();

    public static void localStart(PhysicalTechnique t) {
        var p = Minecraft.getInstance().player;
        if (p != null) charge(p, t);
    }

    public static void localRelease(PhysicalTechnique t) {
        var p = Minecraft.getInstance().player;
        if (p != null) release(p.getId(), t);
    }

    public static void localCancel() {
        var p = Minecraft.getInstance().player;
        if (p != null) cancel(p.getId());
    }

    public static void onState(int entityId, PhysicalTechnique t, int state) {
        var mc = Minecraft.getInstance();
        if (mc.level == null) return;
        boolean own = mc.player != null && mc.player.getId() == entityId;
        if (state == MajinCastPacket.RELEASE) release(entityId, t);
        else if (state == MajinCastPacket.CANCEL) cancel(entityId);
        // El propio ya arrancó al pulsar: el aviso del servidor llega tarde y reiniciaría la carga.
        else if (!own && mc.level.getEntity(entityId) instanceof AbstractClientPlayer p) charge(p, t);
    }

    private static void charge(AbstractClientPlayer p, PhysicalTechnique t) {
        State s = new State();
        s.tech = t;
        s.chargeStart = p.level().getGameTime();
        s.posed = true;
        STATES.put(p.getId(), s);
        ZenkaiPalAnimations.playMajinCharge(p, t);
    }

    private static void release(int entityId, PhysicalTechnique t) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        State s = STATES.get(entityId);
        if (s != null && s.releaseAt >= 0 && level.getGameTime() - s.releaseAt < BACK) return;
        float from = s == null ? 0F : curl(entityId, 0F);
        if (s == null) {
            s = new State();
            s.chargeStart = level.getGameTime();
            STATES.put(entityId, s);
        }
        s.tech = t;
        s.releaseFrom = from;
        s.releaseAt = level.getGameTime();
    }

    private static void cancel(int entityId) {
        State s = STATES.get(entityId);
        if (s == null || s.releaseAt >= 0) return;
        var level = Minecraft.getInstance().level;
        if (level != null && level.getEntity(entityId) instanceof AbstractClientPlayer p) {
            ZenkaiPalAnimations.stopMajinCharge(p);
        }
        STATES.remove(entityId);
    }

    /** Fracción de carga de alcance (0..1) del jugador local, o -1 si no está cargando. */
    public static float localChargeRatio() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return -1F;
        State s = STATES.get(mc.player.getId());
        if (s == null || s.releaseAt >= 0) return -1F;
        return Math.min(1F, (mc.level.getGameTime() - s.chargeStart) / (float) PhysicalTechnique.RANGE_CHARGE_TICKS);
    }

    /** Cuánto se arquea el apéndice: 0 en reposo, 1 apuntando al frente. Solo el Rayo de caramelo sale de él. */
    public static float curl(int entityId, float partialTick) {
        State s = STATES.get(entityId);
        var level = Minecraft.getInstance().level;
        if (s == null || level == null || s.tech != PhysicalTechnique.CANDY_BEAM) return 0F;
        if (s.releaseAt < 0) {
            float t = level.getGameTime() - s.chargeStart + partialTick;
            float in = smooth(t / CHARGE_IN);
            // Tiembla mientras carga, cada vez más.
            float shake = Mth.sin(t * 1.9F) * 0.04F * Math.min(1F, t / PhysicalTechnique.RANGE_CHARGE_TICKS);
            return CHARGE_CURL * in + shake;
        }
        float t = level.getGameTime() - s.releaseAt + partialTick;
        if (t < WHIP) return Mth.lerp(smooth(t / WHIP), s.releaseFrom, 1.12F);
        if (t < HOLD) return Mth.lerp(smooth((t - WHIP) / (HOLD - WHIP)), 1.12F, 1F);
        return 1F - smooth((t - HOLD) / (BACK - HOLD));
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0F, 1F);
        return x * x * (3F - 2F * x);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        if (STATES.isEmpty()) return;
        var level = Minecraft.getInstance().level;
        if (level == null) { STATES.clear(); return; }
        for (Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator(); it.hasNext(); ) {
            var en = it.next();
            State s = en.getValue();
            var ent = level.getEntity(en.getKey());
            boolean gone = !(ent instanceof AbstractClientPlayer p) || !p.isAlive();
            long since = s.releaseAt < 0 ? -1 : level.getGameTime() - s.releaseAt;
            if (s.posed && since >= STOP_DELAY && ent instanceof AbstractClientPlayer p) {
                ZenkaiPalAnimations.stopMajinCharge(p);
                s.posed = false;
            }
            if (gone || since > BACK) it.remove();
        }
    }

    /** Limpieza al reaparecer o salir. */
    public static void forget(int entityId) {
        STATES.remove(entityId);
    }
}
