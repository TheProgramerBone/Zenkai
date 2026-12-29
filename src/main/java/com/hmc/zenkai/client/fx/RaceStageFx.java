package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.AuraClientState;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Efectos sueltos de los grados que NO son un aura (2026-12-29): el vapor de la Saciedad del Majin y las chispas de la Disciplina II
 * del Humano al golpear. Solo cliente y solo datos ya sincronizados; las nubes son de {@link KiSmoke}.
 * <ul>
 *   <li>Saciedad I: vapor claro por antena, hombros y brazos, solo al pelear o cargar.</li>
 *   <li>Saciedad II: vapor oscuro que cae y alguna brasa, siempre; más al pelear.</li>
 *   <li>Saciedad III: vapor blanco a golpes, como una válvula; más seguidos al pelear.</li>
 * </ul>
 * Vapor discreto a propósito: el usuario lo eligió frente a uno marcado, que tapaba el cuerpo en el grado II (2026-12-29).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class RaceStageFx {
    private RaceStageFx() {}

    private static final double MAX_DIST_SQ = 40.0 * 40.0;
    /** Ticks que sigue contando como «peleando» tras el último golpe dado, recibido o carga. */
    private static final int ACTIVE_TICKS = 50;
    private static final RandomSource RNG = RandomSource.create();

    private static final class State { int activeUntil; float carry; boolean swinging; }
    private static final Map<Integer, State> STATES = new ConcurrentHashMap<>();

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.isPaused() || !KiSmoke.enabled()) return;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        for (AbstractClientPlayer p : mc.level.players()) {
            Race race = PlayerStatsAttachment.get(p).getRace();
            if (race != Race.MAJIN && race != Race.HUMAN) continue;
            if (p.isInvisible() || p.isSpectator() || !p.isAlive() || p.distanceToSqr(cam) > MAX_DIST_SQ) continue;
            // En primera persona nacería delante de los ojos.
            if (p == mc.player && mc.options.getCameraType().isFirstPerson()) continue;
            State s = STATES.computeIfAbsent(p.getId(), k -> new State());
            boolean hit = p.swinging && !s.swinging;
            s.swinging = p.swinging;
            if (p.swinging || p.hurtTime > 0 || AuraClientState.isAuraActive(p)) s.activeUntil = p.tickCount + ACTIVE_TICKS;
            PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
            if (race == Race.HUMAN) {
                if (hit && FormIds.HUMAN_DISCIPLINE_2.equals(form.getFormId())) sparks(p);
            } else {
                majin(p, form, s);
            }
        }
        if (STATES.size() > 128) STATES.clear();
    }

    private static void majin(AbstractClientPlayer p, PlayerFormAttachment form, State s) {
        ResourceLocation id = form.getFormId();
        int grade = form.getSatietyGrade();
        if (grade <= 0 || FormIds.isMajinDivine(id) || FormIds.isEndgame(id)) { s.carry = 0f; return; }
        boolean active = p.tickCount < s.activeUntil;
        if (grade >= 3) {
            // Resoplido: todas las bocas a la vez, en un par de ticks.
            int every = active ? 26 : 70;
            int phase = Math.floorMod(p.tickCount + p.getId() * 7, every);
            if (phase < 5) for (int i = 0; i < 8; i++) jet(p, RNG.nextInt(5));
            return;
        }
        s.carry += grade == 1 ? (active ? 0.7f : 0f) : active ? 1.0f : 0.4f;
        for (; s.carry >= 1f; s.carry -= 1f) {
            Vec3 at = spot(p, RNG.nextInt(5)), vel = p.getDeltaMovement().scale(12.0);
            float k = scale(p);
            if (grade == 1) {
                cloud(at, vel.add(jitter(0.12), 0.45 + RNG.nextFloat() * 0.3, jitter(0.12)), 0.065f * k, 2.4f, 0.9f, 0xF6E2EC, 0.42f, 0.5f, 0.15f);
            } else {
                cloud(at, vel.add(jitter(0.5), 0.15, jitter(0.5)), 0.085f * k, 2.2f, 1.3f, 0x35101F, 0.7f, 0.35f, -1.1f);
                if (RNG.nextFloat() < 0.22f) {
                    KiSmoke.spawn(KiSmoke.EMBER, at, vel.add(jitter(0.3), 0.5, jitter(0.3)), 0.03f * k, 0.5f, 0.9f, 0xFF6A4A, 1f, 0.6f, 0.4f);
                }
            }
        }
    }

    /** Chorro corto hacia fuera y arriba. */
    private static void jet(AbstractClientPlayer p, int spot) {
        Vec3 at = spot(p, spot), out = at.subtract(p.getX(), at.y, p.getZ());
        out = out.lengthSqr() < 1.0e-4 ? Vec3.ZERO : out.normalize();
        cloud(at, p.getDeltaMovement().scale(12.0).add(out.scale(0.8 + RNG.nextDouble() * 1.6)).add(jitter(0.3), (spot == 0 ? 2.4 : 1.3) * (0.5 + RNG.nextDouble()), jitter(0.3)),
                (0.03f + RNG.nextFloat() * 0.025f) * scale(p), 2.6f, 0.6f, 0xF4F0F6, 0.38f, 0.08f, 0.35f);
    }

    private static void cloud(Vec3 at, Vec3 vel, float size, float grow, float life, int rgb, float alpha, float drag, float buoy) {
        KiSmoke.spawn(KiSmoke.SMOKE, at, vel, size, grow, life * (0.8f + RNG.nextFloat() * 0.4f), rgb,
                alpha, drag, buoy);
    }

    /** 0 antena, 1-2 hombros, 3-4 antebrazos. */
    private static Vec3 spot(AbstractClientPlayer p, int i) {
        double k = scale(p), yaw = Math.toRadians(p.yBodyRot), rx = -Math.cos(yaw), rz = -Math.sin(yaw), side = (i & 1) == 0 ? 1 : -1;
        double out = i == 0 ? 0 : i < 3 ? 0.36 : 0.44, h = i == 0 ? 1.92 : i < 3 ? 1.42 : 0.95;
        // La antena cae hacia atrás desde la coronilla.
        double back = i == 0 ? 0.18 : 0.0, fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return new Vec3(p.getX() + (rx * out * side - fx * back) * k + jitter(0.08), p.getY() + h * k + jitter(0.08),
                p.getZ() + (rz * out * side - fz * back) * k + jitter(0.08));
    }

    private static void sparks(AbstractClientPlayer p) {
        Vec3 look = p.getViewVector(1f), at = p.position().add(0, p.getBbHeight() * 0.72, 0).add(look.scale(0.9));
        for (int i = 0; i < 7; i++) {
            Vec3 v = look.scale(1.5).add(jitter(3.0), jitter(3.0) + 0.6, jitter(3.0));
            KiSmoke.spawn(KiSmoke.EMBER, at, v, 0.03f + RNG.nextFloat() * 0.02f, 0.4f, 0.22f + RNG.nextFloat() * 0.15f,
                    i % 3 == 0 ? 0xFFFFFF : 0x6FB8FF, 1f, 0.05f, -1.5f);
        }
    }

    private static double jitter(double r) { return (RNG.nextDouble() - 0.5) * 2.0 * r; }

    private static float scale(AbstractClientPlayer p) { return Mth.clamp(p.getBbHeight() / 1.8f, 0.5f, 4f); }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { STATES.clear(); }
}
