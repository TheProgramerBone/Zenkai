package com.hmc.zenkai.client.clash;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.client.fx.CinematicCamera;
import com.hmc.zenkai.client.fx.KiSmoke;
import com.hmc.zenkai.client.fx.PostFx;
import com.hmc.zenkai.content.entity.technique.ClashOrbEntity;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.event.ZenkaiPalLayers;
import com.hmc.zenkai.client.ZenkaiTransitions;
import com.hmc.zenkai.feature.technique.clash.ClashManager;
import com.mojang.blaze3d.vertex.PoseStack;
import com.zigythebird.playeranim.animation.PlayerAnimationController;
import com.zigythebird.playeranim.api.PlayerAnimationAccess;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;

/**
 * Los cuerpos de un choque de haces: cada participante da la cara a la esfera, se inclina según el terreno (el que empuja hacia
 * delante, el que cede hacia atrás) y, al perder, se le abren los brazos y se vence hasta que le llega el haz.
 *
 * La inclinación gira el cuerpo ENTERO sobre los pies en el despachador de render (ClashLeanMixin): vale igual para jugadores y
 * criaturas, y no toca ningún clip.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ClashBodyFx {
    private ClashBodyFx() {}

    /** Grados: empujando, cediendo y ya vencido. */
    private static final float PUSH = 7f, YIELD = 13f, BEATEN = 20f;
    private static final float TURN_PER_TICK = 40f;

    private static final class Body {
        /** Hacia la esfera, horizontal. */
        Vec3 toOrb = Vec3.ZERO;
        float lean, leanO, target;
        boolean live, playing;
        long beatenUntil = Long.MIN_VALUE;
    }

    private static final Map<Integer, Body> BODIES = new HashMap<>();
    /** Miembros de cada lado la última vez que se miró: si suben, alguien acaba de entrar. */
    private static final Map<Integer, int[]> TEAMS = new HashMap<>();

    public static boolean overpowered(Entity e) {
        Body b = BODIES.get(e.getId());
        return b != null && e.level().getGameTime() < b.beatenUntil;
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) { BODIES.clear(); TEAMS.clear(); return; }
        if (mc.isPaused()) return;
        long now = mc.level.getGameTime();
        for (Body b : BODIES.values()) { b.live = false; b.target = 0f; }
        TEAMS.keySet().removeIf(id -> mc.level.getEntity(id) == null);
        for (Entity ent : mc.level.entitiesForRendering()) {
            if (ent instanceof ClashOrbEntity orb) tickOrb(mc, orb, now);
        }
        BODIES.entrySet().removeIf(en -> {
            Body b = en.getValue();
            if (!(mc.level.getEntity(en.getKey()) instanceof LivingEntity le)) return true;
            boolean beaten = now < b.beatenUntil;
            if (beaten) b.target = -BEATEN;
            b.leanO = b.lean;
            b.lean += (b.target - b.lean) * (beaten ? 0.45f : 0.2f);
            if (le instanceof AbstractClientPlayer p) pose(mc, p, b, beaten);
            return !b.live && !beaten && !b.playing && Math.abs(b.lean) < 0.2f;
        });
    }

    private static void tickOrb(Minecraft mc, ClashOrbEntity orb, long now) {
        int[] was = TEAMS.computeIfAbsent(orb.getId(), k -> new int[]{orb.sideSize(0), orb.sideSize(1)});
        int won = orb.outcome() == ClashOrbEntity.OUTCOME_A ? 0 : orb.outcome() == ClashOrbEntity.OUTCOME_B ? 1 : -1;
        for (int side = 0; side < 2; side++) {
            int size = orb.sideSize(side);
            if (size > was[side] && orb.resolvedAt() < 0) {
                orb.surge(side, 0.35f);
                PostFx.shockwave(orb.position(), 2.5f);
            }
            was[side] = size;
            float ground = side == 0 ? orb.ground() : -orb.ground();
            for (int id : orb.sideIds(side)) {
                if (!(mc.level.getEntity(id) instanceof LivingEntity le)) continue;
                Vec3 to = orb.position().subtract(le.position()).multiply(1, 0, 1);
                if (to.lengthSqr() < 1.0e-4) continue;
                Body b = BODIES.computeIfAbsent(id, k -> new Body());
                b.live = true;
                b.toOrb = to.normalize();
                if (won >= 0 && won != side) {
                    int left = ClashManager.loserHoldTicks() - (orb.tickCount - orb.resolvedAt());
                    b.beatenUntil = Math.max(b.beatenUntil, now + Math.max(0, left));
                }
                b.target = won == side ? PUSH : ground >= 0f ? PUSH * ground : YIELD * ground;
                face(mc, le, orb, to);
                if (b.target < -YIELD * 0.3f && le.onGround() && now % 2 == 0) skid(mc, le, b);
            }
        }
    }

    /** Pecho y cabeza hacia la esfera. La vista del jugador local no se toca, solo su modelo. */
    private static void face(Minecraft mc, LivingEntity le, ClashOrbEntity orb, Vec3 to) {
        boolean me = le == mc.player;
        if (me && mc.options.getCameraType().isFirstPerson() && !CinematicCamera.isActive()) return;
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90f;
        le.setYBodyRot(Mth.approachDegrees(le.yBodyRotO, yaw, TURN_PER_TICK));
        le.setYHeadRot(Mth.approachDegrees(le.yHeadRotO, yaw, TURN_PER_TICK));
        if (!me) le.setXRot((float) -(Mth.atan2(orb.getY() - le.getEyeY(), to.horizontalDistance()) * Mth.RAD_TO_DEG));
    }

    /** Los pies ceden terreno: polvo hacia atrás. */
    private static void skid(Minecraft mc, LivingEntity le, Body b) {
        var ground = le.getBlockStateOn();
        if (ground.isAir()) return;
        int rgb = ground.getMapColor(mc.level, le.getOnPos()).col;
        var rnd = mc.level.random;
        KiSmoke.spawn(KiSmoke.DUST, le.position().add((rnd.nextDouble() - 0.5) * 0.7, 0.08, (rnd.nextDouble() - 0.5) * 0.7),
                b.toOrb.scale(-2.2 - rnd.nextDouble() * 1.5).add(0, 0.4 + rnd.nextDouble() * 0.5, 0),
                0.18f + rnd.nextFloat() * 0.12f, 2.2f, 0.7f + rnd.nextFloat() * 0.4f, rgb, 0.8f, 0.15f, 0.3f);
    }

    /** El clip del vencido cede a la guardia y a cualquier técnica: tiene derecho a defenderse. */
    private static void pose(Minecraft mc, AbstractClientPlayer p, Body b, boolean beaten) {
        var action = p == mc.player ? ActionStateClient.local() : ActionStateClient.of(p.getId());
        boolean busy = action.physBusy();
        boolean want = beaten && action.isNone() && !p.isBlocking();
        if (want == b.playing) return;
        b.playing = want;
        if (want) {
            ZenkaiTransitions.play((PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(p, ZenkaiPalLayers.PHYS_LAYER),
                    ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai.clash_overpowered"), 3);
        } else if (!busy) ZenkaiPalAnimations.stopPhysical(p);
    }

    /** Gira {@code pose} sobre los pies de la entidad, ya situada en {@code x, y, z} respecto a la cámara. */
    public static boolean push(Entity e, PoseStack pose, double x, double y, double z, float partialTick) {
        if (BODIES.isEmpty()) return false;
        Body b = BODIES.get(e.getId());
        if (b == null || b.lean == 0f && b.leanO == 0f) return false;
        float deg = Mth.lerp(partialTick, b.leanO, b.lean);
        // Eje horizontal perpendicular a la esfera: con ángulo positivo la cabeza va hacia ella.
        pose.pushPose();
        pose.translate(x, y, z);
        pose.mulPose(new Quaternionf().rotationAxis(deg * Mth.DEG_TO_RAD, (float) b.toOrb.z, 0f, (float) -b.toOrb.x));
        pose.translate(-x, -y, -z);
        return true;
    }
}
