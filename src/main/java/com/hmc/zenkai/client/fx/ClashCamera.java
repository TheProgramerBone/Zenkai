package com.hmc.zenkai.client.fx;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.clash.ClashClientState;
import com.hmc.zenkai.config.ClientConfig;
import com.hmc.zenkai.content.entity.technique.ClashOrbEntity;
import com.hmc.zenkai.feature.technique.clash.ClashResultPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Cámara del choque de haces: los dos luchadores de perfil con la esfera entre ellos, solo para quien está en el choque. Ahí no se
 * apunta ni se camina, así que el plano no quita nada; al resolverse, quien pierde se ve un instante echado hacia atrás y recupera su
 * cámara (tiene que defenderse), al momento si pulsa algo, y quien gana ve un instante su haz por encima del hombro, que se corta en cuanto se mueve.
 *
 * El lado del perfil se elige al entrar, el más despejado. Si ninguno deja ver a los dos, no hay plano: mejor la cámara de siempre
 * que una pared.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class ClashCamera {
    private ClashCamera() {}

    private static final double DIST_MIN = 5.0, DIST_MAX = 26.0, MARGIN = 2.2, HEIGHT = 0.14;
    /** Acercamiento lento: esta parte de la distancia en estos segundos. */
    private static final double PUSH_IN = 0.1, PUSH_SECONDS = 10.0;
    /** Parte de la distancia que tiene que quedar libre de bloques para entrar. */
    private static final double CLEAR = 0.7;
    private static final double WIN_SECONDS = 0.9;
    /** Tope de ticks que quien pierde sigue de perfil; lo normal es que acabe antes, al irse la esfera. En primera persona no vería
     *  su propia pose, y la esfera encima de los ojos le dejaba la pantalla en blanco justo cuando tiene que reaccionar. */
    private static final int LOSER_TICKS = 24;

    private static @Nullable ClashOrbEntity orb;
    /** Lado del perfil, 1 o -1; 0 = en este choque no hay plano. */
    private static int side;
    private static boolean winner;
    private static int loserFor;

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        boolean mine = CinematicCamera.isOwnedBy(CinematicCamera.Source.CLASH);
        if (mc.player == null || mc.level == null) { orb = null; winner = false; return; }
        if (winner) {
            var in = mc.player.input;
            if (!mine || CinematicCamera.shotTime() > WIN_SECONDS || in.forwardImpulse != 0 || in.leftImpulse != 0 || in.jumping) {
                CinematicCamera.release(CinematicCamera.Source.CLASH, 0.35);
                winner = false;
            }
            return;
        }
        int result = ClashClientState.active() ? ClashClientState.result() : ClashResultPacket.ABORT;
        if (ClashClientState.active() && result < 0) {
            if (!ClientConfig.clashCamera() || mc.screen != null) return;
            if (orb == null || orb.isRemoved()) {
                orb = find(mc);
                if (orb == null) return;
                side = pickSide(mc);
            }
            if (!mine && side != 0) CinematicCamera.play(CinematicCamera.Source.CLASH, ClashCamera::profile, 0.45);
            return;
        }
        if (orb != null && mine && result == ClashResultPacket.LOSE && loserFor < LOSER_TICKS && !wantsOut(mc)) {
            loserFor++;
            return;
        }
        loserFor = 0;
        if (orb != null && mine) {
            if (result == ClashResultPacket.WIN && fighter(mc, 1 - mySide(mc)) != null) {
                rivalId = orb.sideIds(1 - mySide(mc))[0];
                winner = CinematicCamera.cut(CinematicCamera.Source.CLASH, ClashCamera::shoulder);
            } else CinematicCamera.release(CinematicCamera.Source.CLASH, result == ClashResultPacket.LOSE ? 0.15 : 0.3);
        }
        orb = null;
    }

    private static boolean wantsOut(Minecraft mc) {
        var in = mc.player.input;
        return in.forwardImpulse != 0 || in.leftImpulse != 0 || in.jumping || mc.options.keyUse.isDown() || mc.options.keyAttack.isDown()
                || com.hmc.zenkai.client.input.KeyBindings.BLOCK.isDown()
                || orb.isRemoved();
    }

    private static int rivalId;

    /** El ratón empuja el plano (MouseHandlerMixin); con los mismos grados que giraría la vista. */
    public static void onMouse(Minecraft mc, double accX, double accY) {
        if (winner || (accX == 0.0 && accY == 0.0) || !CinematicCamera.isOwnedBy(CinematicCamera.Source.CLASH)) return;
        double s = mc.options.sensitivity().get() * 0.6 + 0.2, deg = s * s * s * 8.0 * 0.15;
        CinematicCamera.nudge(accX * deg, accY * deg);
    }

    private static @Nullable ClashOrbEntity find(Minecraft mc) {
        for (ClashOrbEntity o : mc.level.getEntitiesOfClass(ClashOrbEntity.class, mc.player.getBoundingBox().inflate(80.0))) {
            if (o.sideOf(mc.player.getId()) >= 0 && fighter(mc, o, 0) != null && fighter(mc, o, 1) != null) return o;
        }
        return null;
    }

    private static int mySide(Minecraft mc) { return Math.max(0, orb.sideOf(mc.player.getId())); }

    private static @Nullable Entity fighter(Minecraft mc, int s) { return fighter(mc, orb, s); }

    /** El líder de un lado. */
    private static @Nullable Entity fighter(Minecraft mc, ClashOrbEntity o, int s) {
        int[] ids = o.sideIds(s);
        return ids.length == 0 ? null : mc.level.getEntity(ids[0]);
    }

    /** El lado despejado (con los dos luchadores a la vista), o 0. Empezando por el derecho del jugador. */
    private static int pickSide(Minecraft mc) {
        int best = 0;
        double most = CLEAR;
        for (int s : new int[]{1, -1}) {
            CinematicCamera.Frame f = frame(mc, s, 0.0, 1f);
            if (f == null) continue;
            double free = CinematicCamera.collide(mc, f.focus(), f.pos()).distanceTo(f.focus()) / f.pos().distanceTo(f.focus());
            if (free <= most || !sees(mc, f, 0) || !sees(mc, f, 1)) continue;
            best = s;
            most = free;
        }
        return best;
    }

    private static boolean sees(Minecraft mc, CinematicCamera.Frame f, int s) {
        Entity who = fighter(mc, s);
        return who != null && mc.level.clip(new ClipContext(f.pos(), who.getEyePosition(), ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
    }

    private static @Nullable CinematicCamera.Frame profile(double t, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        return orb == null || mc.player == null || mc.level == null ? null : frame(mc, side, t, partialTick);
    }

    private static @Nullable CinematicCamera.Frame frame(Minecraft mc, int s, double t, float partialTick) {
        int me = mySide(mc);
        Entity a = fighter(mc, me), b = fighter(mc, 1 - me);
        if (a == null || b == null) return null;
        Vec3 pa = a.getPosition(partialTick).add(0, a.getBbHeight() * 0.6, 0), pb = b.getPosition(partialTick).add(0, b.getBbHeight() * 0.6, 0);
        Vec3 along = pb.subtract(pa);
        Vec3 flat = new Vec3(along.x, 0, along.z);
        // Uno casi encima del otro: el perfil se toma de hacia dónde mira el jugador.
        if (flat.lengthSqr() < 1.0) flat = Vec3.directionFromRotation(0f, mc.player.getYRot());
        flat = flat.normalize();
        Vec3 right = new Vec3(-flat.z, 0, flat.x);
        // La esfera se va hacia quien pierde: tirar un poco de ella ya sesga el plano hacia él.
        Vec3 focus = pa.add(pb).scale(0.5).lerp(orb.getPosition(partialTick), 0.3);

        double halfV = Math.tan(Math.toRadians(mc.options.fov().get()) * 0.5);
        double halfH = halfV * mc.getWindow().getWidth() / Math.max(1.0, mc.getWindow().getHeight());
        double dist = Math.max(along.horizontalDistance() * 0.5 + MARGIN, 0.0) / halfH;
        dist = Math.max(dist, (Math.abs(along.y) * 0.5 + MARGIN) / halfV);
        dist = Mth.clamp(dist * 1.1, DIST_MIN, DIST_MAX) * (1.0 - PUSH_IN * Math.min(1.0, t / PUSH_SECONDS));
        return new CinematicCamera.Frame(focus.add(right.scale(s * dist)).add(0, HEIGHT * dist, 0), focus);
    }

    /** Quien gana: por encima de su hombro, mirando cómo llega el haz. */
    private static @Nullable CinematicCamera.Frame shoulder(double t, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;
        Entity rival = mc.level.getEntity(rivalId);
        if (rival == null) return null;
        Vec3 eye = mc.player.getEyePosition(partialTick), to = rival.getPosition(partialTick).add(0, rival.getBbHeight() * 0.5, 0);
        Vec3 dir = to.subtract(eye);
        if (dir.lengthSqr() < 1.0e-3) return null;
        dir = dir.normalize();
        Vec3 right = new Vec3(-dir.z, 0, dir.x);
        right = right.lengthSqr() < 1.0e-3 ? new Vec3(1, 0, 0) : right.normalize();
        // El foco es el hombro y no el rival: los rayos contra las paredes salen de él.
        Vec3 pos = eye.subtract(dir.scale(3.0)).add(right.scale(1.2)).add(0, 0.6, 0);
        return new CinematicCamera.Frame(pos, eye.add(dir.scale(2.5)));
    }
}
