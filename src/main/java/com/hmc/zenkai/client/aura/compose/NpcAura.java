package com.hmc.zenkai.client.aura.compose;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.aura.AuraClock;
import com.hmc.zenkai.client.aura.flame.AuraFlameColors;
import com.hmc.zenkai.client.aura.flame.AuraFlameParams;
import com.hmc.zenkai.client.aura.flame.AuraSystemDispatcher;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.aura.AuraFormula;
import com.hmc.zenkai.feature.aura.AuraModifier;
import com.hmc.zenkai.feature.aura.AuraProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Aura de los enemigos que se transforman: el mismo cuerpo del aura compuesta de los jugadores (sin motas, rayos ni estela,
 * que leen datos de jugador). Se enciende hinchada mientras dura la transformación y se queda, más tenue, en la forma
 * transformada. Se apaga con la opción {@code aura.npc_auras}; con el motor de aura clásico no se dibuja.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class NpcAura {
    private NpcAura() {}

    private static final double MAX_DIST = 64.0;
    /** Perfil de poder FIJO: el PL real de un enemigo no viaja al cliente. */
    private static final AuraProfile PROFILE = AuraFormula.profile(
            AuraFormula.state(100_000L, 231L, 4_534_321L, 100, 100, 8, 1f, 0f, 0f), AuraModifier.NONE);

    private static final class Runtime {
        final AuraFrame frame = new AuraFrame();
        float ramp;
        long lastNanos;
    }

    private static final Map<Integer, Runtime> RUNTIMES = new HashMap<>();

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !ClientConfig.npcAuras() || !AuraSystemDispatcher.useComposed()) {
            RUNTIMES.clear();
            return;
        }
        Vec3 cam = e.getCamera().getPosition();
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(true);
        float seconds = (float) ((AuraClock.ticks() + pt) / 20.0);
        AuraClock.bindShaderTime(pt);
        long now = System.nanoTime();

        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ZenkaiDefaultMob mob) || mob.transformAuraRgb() < 0) continue;
            boolean active = mob.isAlive() && (mob.isTransforming() || mob.isTransformedForm());
            Runtime rt = RUNTIMES.get(mob.getId());
            if (rt == null) {
                if (!active) continue;
                rt = new Runtime();
                RUNTIMES.put(mob.getId(), rt);
            }
            float dt = rt.lastNanos == 0L ? 0f : Math.min(0.1f, (now - rt.lastNanos) / 1.0e9f);
            rt.lastNanos = now;
            rt.ramp = Mth.clamp(rt.ramp + (active ? dt / 0.4f : -dt / 0.6f), 0f, 1f);
            if (rt.ramp <= 0f && !active) {
                RUNTIMES.remove(mob.getId());
                continue;
            }
            draw(rt, mob, e, cam, pt, seconds);
        }
        RUNTIMES.keySet().removeIf(id -> mc.level.getEntity(id) == null);
    }

    private static void draw(Runtime rt, ZenkaiDefaultMob mob, RenderLevelStageEvent e, Vec3 cam, float pt, float seconds) {
        AuraFrame f = rt.frame;
        Vec3 at = mob.getPosition(pt);
        f.x = at.x;
        f.y = at.y;
        f.z = at.z;
        f.camX = cam.x;
        f.camY = cam.y;
        f.camZ = cam.z;
        f.distSq = cam.distanceToSqr(at);
        if (f.distSq > MAX_DIST * MAX_DIST) return;
        f.lod = AuraBodyMesh.lodFor(f.distSq);
        f.growth = rt.ramp * rt.ramp * (3f - 2f * rt.ramp);
        f.fpOpacity = 1f;
        f.bloomAllowed = ClientConfig.auraBloomEnabled() && f.lod != AuraBodyMesh.LOD_FAR;
        f.bodyYaw = Mth.rotLerp(pt, mob.yBodyRotO, mob.yBodyRot);
        f.bodyScale = mob.getScale();
        boolean burst = mob.isTransforming();
        f.burstScale = burst ? 1.3f + 0.08f * Mth.sin(seconds * 14f) : 1f;
        f.burstAlpha = burst ? 1f : 0.75f;

        AuraStyle style = AuraStyleManager.get("default");
        AuraBodyParams body = AuraBodyParams.from(AuraFlameParams.from(PROFILE, seconds),
                AuraFlameParams.sizeScale(AuraFlameParams.powerFactor(PROFILE, seconds)));
        style.shape(body);
        body.put(AuraBodyParams.Key.FIRE_TIME, seconds * body.get(AuraBodyParams.Key.SPEED));
        if (burst) {
            for (AuraBodyParams.Key k : AuraBodyParams.Key.values()) if (k.dimensional) body.mul(k, f.burstScale);
        }
        f.body = body;
        f.bodyKind = style.family().body();
        float[] tint = AuraFlameColors.saturated(mob.transformAuraRgb());
        float white = body.get(AuraBodyParams.Key.CORE_WHITE);
        set(f.outer, tint);
        set(f.inner, tint);
        set(f.outerCenter, AuraFlameColors.heatedCenter(tint, white));
        set(f.innerEdge, f.outerCenter);
        set(f.innerCenter, AuraFlameColors.heatedCenter(f.innerEdge, white));
        AuraComposer.submitBody(f, style, e.getPoseStack());
    }

    private static void set(float[] dst, float[] src) {
        System.arraycopy(src, 0, dst, 0, 3);
    }
}
