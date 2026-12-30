package com.hmc.zenkai.client.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.ZenkaiTransitions;
import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.client.fx.CameraTremor;
import com.hmc.zenkai.event.ZenkaiPalAnimations;
import com.hmc.zenkai.event.ZenkaiPalLayers;
import com.hmc.zenkai.feature.combat.GrabPulsePacket;
import com.hmc.zenkai.feature.combat.GrabStyle;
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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Cómo se ven los cuerpos en un agarre: el sujeto forcejea, da un tirón en cada intento, y al salir lanzado vuela doblado hacia
 * atrás. Jugadores y NPC con su esqueleto, con clips; el resto, moviendo su propia animación de
 * andar y girando el cuerpo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class GrabBodyFx {
    private GrabBodyFx() {}

    public enum Pose { NONE, HELD, THROWN }

    /** Un agarre dura «para siempre» (StunState.hold): ningún aturdimiento normal se acerca a esto. */
    public static final int HOLD_TICKS = 600_000;
    /** Red de seguridad si se pierde el aviso de aterrizaje: HumanMeteor.MAX_TICKS y un margen. */
    private static final int THROWN_MAX = 90, THROWN_MIN = 8, TUG_TICKS = 8;

    /** Id del lanzado -> tick en que se da por terminado. */
    private static final Map<Integer, Long> THROWN = new HashMap<>();
    private static final Map<Integer, Long> TUG_UNTIL = new HashMap<>();
    private static final Set<Integer> STRUGGLING = new HashSet<>(), FLYING = new HashSet<>();
    /** Estilo con el que se está animando a cada jugador sujeto ({@link GrabStyle}). */
    private static final Map<Integer, GrabStyle> STYLES = new HashMap<>();

    public static void accept(GrabPulsePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        switch (p.kind()) {
            case GrabPulsePacket.THROWN -> THROWN.put(p.victimId(), now + THROWN_MAX);
            // Entre iguales el vuelo son 3 ticks: sin este mínimo la pose no llegaba a verse.
            case GrabPulsePacket.LANDED -> THROWN.computeIfPresent(p.victimId(), (id, end) -> Math.min(end, Math.max(now, end - THROWN_MAX + THROWN_MIN)));
            default -> {
                if (mc.level.getEntity(p.victimId()) instanceof AbstractClientPlayer v && STRUGGLING.contains(v.getId())) {
                    play(v, GrabStyle.of(v).tugClip(), 1);
                    TUG_UNTIL.put(v.getId(), now + TUG_TICKS);
                }
                else if (mc.level.getEntity(p.victimId()) instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob m) TUG_UNTIL.put(m.getId(), now + TUG_TICKS);
                // Solo la cámara de quien está sujeto: el que agarra apunta.
                if (mc.player != null && p.victimId() == mc.player.getId()) {
                    float side = mc.level.random.nextBoolean() ? 1f : -1f;
                    CameraTremor.tug(side * (p.kind() == GrabPulsePacket.HIT ? 1.5f : 0.7f));
                }
                // Un acierto le arranca el brazo a quien sujeta.
                if (p.kind() == GrabPulsePacket.HIT && mc.level.getEntity(p.grabberId()) instanceof AbstractClientPlayer g
                        && ZenkaiPalAnimations.isGrabbing(g) && !ZenkaiPalAnimations.isGrabCharging(g)) {
                    play(g, g.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? "phys_grab_strain_r" : "phys_grab_strain", 1);
                }
            }
        }
    }

    public static Pose poseOf(Entity e) {
        if (THROWN.containsKey(e.getId())) return Pose.THROWN;
        return StunClientState.remainingTicks(e.getId()) > HOLD_TICKS ? Pose.HELD : Pose.NONE;
    }

    /** Clip de reacción de un NPC humanoide (ZenkaiDefaultMob.clientReaction), o null. */
    public static @org.jetbrains.annotations.Nullable software.bernie.geckolib.animation.RawAnimation reactionOf(
            com.hmc.zenkai.content.entity.ZenkaiDefaultMob m) {
        Pose pose = poseOf(m);
        // Igual que el jugador: con el agarre ya suelto para rematar, sigue forcejeando hasta que llega el puño.
        if (pose == Pose.NONE && STRUGGLING.contains(m.getId()) && StunClientState.isStunned(m.getId())) pose = Pose.HELD;
        return switch (pose) {
            case THROWN -> com.hmc.zenkai.content.entity.ZenkaiCommonAnimations.PHYS_THROWN;
            case HELD -> TUG_UNTIL.containsKey(m.getId()) ? com.hmc.zenkai.content.entity.ZenkaiCommonAnimations.PHYS_GRABBED_TUG
                    : com.hmc.zenkai.content.entity.ZenkaiCommonAnimations.PHYS_GRABBED;
            case NONE -> com.hmc.zenkai.client.clash.ClashBodyFx.overpowered(m) && !m.isBlockingNow()
                    ? com.hmc.zenkai.content.entity.ZenkaiCommonAnimations.CLASH_OVERPOWERED : null;
        };
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            THROWN.clear(); TUG_UNTIL.clear(); STRUGGLING.clear(); FLYING.clear(); STYLES.clear();
            return;
        }
        if (mc.isPaused()) return;
        long now = mc.level.getGameTime();
        THROWN.entrySet().removeIf(t -> t.getValue() <= now || mc.level.getEntity(t.getKey()) == null);
        STRUGGLING.removeIf(id -> mc.level.getEntity(id) == null || !(mc.level.getEntity(id) instanceof AbstractClientPlayer)
                && (THROWN.containsKey(id) || !StunClientState.isStunned(id)));
        FLYING.removeIf(id -> mc.level.getEntity(id) == null);
        TUG_UNTIL.values().removeIf(t -> t < now);

        for (AbstractClientPlayer p : mc.level.players()) tickPlayer(mc, p, now);
        for (int id : THROWN.keySet()) {
            if (mc.level.getEntity(id) instanceof LivingEntity le) faceAway(le);
        }
        for (int id : StunClientState.heldIds(HOLD_TICKS)) {
            // Patalea: solo se fuerza la velocidad de su animación de andar, vale para cualquier modelo.
            if (mc.level.getEntity(id) instanceof LivingEntity le && !(le instanceof AbstractClientPlayer)) {
                le.walkAnimation.setSpeed(0.9f);
                le.setYBodyRot(le.getYRot());   // el servidor lo pone de cara a quien lo sujeta; su cuerpo tardaba en girar
                STRUGGLING.add(id);
            }
        }
    }

    private static void tickPlayer(Minecraft mc, AbstractClientPlayer p, long now) {
        int id = p.getId();
        boolean busy = (p == mc.player ? ActionStateClient.local() : ActionStateClient.of(id)).physBusy();
        Pose pose = busy ? Pose.NONE : poseOf(p);
        // Remate con golpe pesado: el agarre se suelta antes de que llegue el puño. Hasta entonces sigue forcejeando, no se pone de pie.
        if (pose == Pose.NONE && !busy && STRUGGLING.contains(id) && StunClientState.isStunned(id)) pose = Pose.HELD;
        boolean was = STRUGGLING.contains(id) || FLYING.contains(id);
        if (pose == Pose.THROWN) {
            STRUGGLING.remove(id);
            if (FLYING.add(id)) play(p, "phys_thrown", 2);
        } else if (pose == Pose.HELD) {
            FLYING.remove(id);
            boolean fresh = STRUGGLING.add(id);
            Long tug = TUG_UNTIL.get(id);
            // El aviso del agarre puede llegar antes que el dato del agarrador: el estilo se mira cada tick.
            GrabStyle style = GrabStyle.of(p);
            boolean restyled = STYLES.put(id, style) != style;
            if (fresh || tug != null && tug == now || restyled && tug == null) play(p, style.loopClip(), 2);
        } else if (was) {
            STYLES.remove(id);
            STRUGGLING.remove(id);
            FLYING.remove(id);
            // Con otra técnica ya en marcha (la Evasiva), el clip de la capa es el suyo: no se corta.
            if (!busy) ZenkaiPalAnimations.stopPhysical(p);
        }
    }

    /** Vuela de espaldas: el pecho mira a quien lo lanzó. */
    private static void faceAway(LivingEntity le) {
        Vec3 v = le.position().subtract(le.xo, le.yo, le.zo);
        if (v.horizontalDistanceSqr() < 0.04) return;
        float yaw = (float) (Mth.atan2(v.x, -v.z) * Mth.RAD_TO_DEG);
        le.setYBodyRot(yaw);
        if (le != Minecraft.getInstance().player) le.setYHeadRot(yaw);
    }

    private static void play(AbstractClientPlayer p, String clip, int fade) {
        ZenkaiTransitions.play((PlayerAnimationController) PlayerAnimationAccess.getPlayerAnimationLayer(p, ZenkaiPalLayers.PHYS_LAYER),
                ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "zenkai." + clip), fade);
    }
}
