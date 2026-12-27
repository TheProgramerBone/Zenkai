package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.LockOnClientState;
import com.hmc.zenkai.feature.technique.SolarFlare;
import com.hmc.zenkai.registry.ModParticles;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Pantalla velada por el Destello Solar. Sube en un cuarto de segundo hasta un crema apagado y se disipa poco a poco: nunca un
 * fogonazo blanco de un fotograma (decisión del usuario, 2026-12-27; sin marear y sin riesgo para quien es fotosensible).
 * Es mecánica y no adorno, así que {@code fx.quality} no la apaga. Va debajo de la HUD: las barras se siguen leyendo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class SolarFlareVeil {
    private SolarFlareVeil() {}

    private static final int RGB = 0xEFE3C2;
    private static final float MAX_ALPHA = 0.94f;
    private static final double RISE = 0.25;
    /** Parte del tiempo (tras subir) que se queda plena antes de empezar a irse. */
    private static final double HOLD = 0.4;

    private static final float BURST_SECONDS = 0.8f;

    private static double startedAt = -1, duration;

    private static final int BURST_RGB = 0xFFE9A8;
    /** Ciegos a la vista: id -> tick de juego en que recuperan la vista (lo leen sus estrellas). */
    private static final java.util.Map<Integer, Long> BLIND = new java.util.HashMap<>();

    public static boolean isBlind(int entityId) {
        Minecraft mc = Minecraft.getInstance();
        Long until = BLIND.get(entityId);
        return until != null && mc.level != null && until > mc.level.getGameTime();
    }

    public static void accept(int casterId, java.util.List<Integer> blinded) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (mc.level.getEntity(casterId) instanceof LivingEntity caster) burst(caster);
        BLIND.values().removeIf(until -> until <= mc.level.getGameTime());
        for (int id : blinded) {
            if (!(mc.level.getEntity(id) instanceof LivingEntity e)) continue;
            int ticks = SolarFlare.ticksFor(e);
            if (e == mc.player) {
                LockOnClientState.dropFromServer();
                start(ticks);
            }
            BLIND.put(id, mc.level.getGameTime() + ticks);
            for (int i = 0; i < 3; i++) {
                mc.level.addParticle(ModParticles.stunStar(BURST_RGB, 1.2f), true, 0, 0, 0, id, i * (Math.PI * 2.0 / 3), ticks);
            }
        }
    }

    /** Sol en la cara de quien lo lanza: rayos y un aro que se abre. Lo ve cualquiera, también él (delante de sus ojos). */
    private static void burst(LivingEntity caster) {
        Minecraft mc = Minecraft.getInstance();
        boolean own = caster == mc.player && mc.options.getCameraType().isFirstPerson();
        Vec3 look = caster.getLookAngle();
        Vec3 at = caster.getEyePosition().add(look.scale(own ? 3.0 : 0.35));
        Vec3[] uv = SoftFx.basis(look);
        float[] c = SoftFx.rgb(BURST_RGB);
        int seed = caster.getId();
        SoftFx.add(at, own ? 0.5f : 1.5f, 0, BURST_SECONDS, (b, age) -> {
            float t = age / BURST_SECONDS, up = Math.min(1f, age / 0.12f), a = up * (1f - t);
            for (int i = 0; i < 14; i++) {
                float h = SoftFx.hash(seed, i);
                double ang = (i + h * 0.6) / 14 * Math.PI * 2;
                Vec3 d = uv[0].scale(Math.cos(ang)).add(uv[1].scale(Math.sin(ang))).add(look.scale(0.5 * h)).normalize();
                b.tongue(at, d, (1.6f + 1.8f * h) * up * (1f - 0.3f * t), 0.26f, c, a);
            }
            b.ring(at, uv[0], uv[1], 0.4f + 3.2f * smooth(t), 0.7f * (1f - 0.5f * t), SoftFx.pale(c, 0.5f), a * 0.8f);
        });
    }

    private static void start(int ticks) {
        startedAt = PostFx.clock();
        duration = ticks / 20.0;
    }

    /** Opacidad 0..1 a los {@code t} segundos de un velo que dura {@code total}. */
    static float level(double t, double total) {
        if (t < 0 || t >= total) return 0f;
        if (t < RISE) return smooth(t / RISE);
        double fadeFrom = RISE + (total - RISE) * HOLD;
        return t <= fadeFrom ? 1f : 1f - smooth((t - fadeFrom) / (total - fadeFrom));
    }

    private static float smooth(double x) {
        float k = Mth.clamp((float) x, 0f, 1f);
        return k * k * (3f - 2f * k);
    }

    @SubscribeEvent
    public static void onRegisterLayers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.CAMERA_OVERLAYS,
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "solar_flare"), SolarFlareVeil::render);
    }

    private static void render(GuiGraphics g, DeltaTracker delta) {
        if (startedAt < 0) return;
        double t = PostFx.clock() - startedAt;
        if (t >= duration) { startedAt = -1; return; }
        int a = Math.round(level(t, duration) * MAX_ALPHA * 255f);
        if (a < 4) return;
        // Sin escribir profundidad, por lo mismo que PresenceVignette: si no, la HUD propia desaparece debajo.
        g.flush();
        RenderSystem.depthMask(false);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), (a << 24) | RGB);
        g.flush();
        RenderSystem.depthMask(true);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut e) {
        startedAt = -1;
        BLIND.clear();
    }
}
