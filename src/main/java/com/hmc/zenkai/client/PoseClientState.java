package com.hmc.zenkai.client;

import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.pose.PosePacket;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Postura elegida en la rueda: la propia (que se deja sola al moverse o hacer otra cosa) y las de los demás. */
public final class PoseClientState {
    private PoseClientState() {}

    /** Desplazamiento (al cuadrado) que ya cuenta como haberse movido: deja pasar la inercia de quien acaba de pararse. */
    private static final double MOVED_SQR = 0.5 * 0.5;

    private static int local = -1;
    private static Vec3 anchor = Vec3.ZERO;
    private static final Map<Integer, Integer> REMOTES = new ConcurrentHashMap<>();

    /** Clic en la rueda: ponerse la postura, o dejarla si ya era la puesta. */
    public static void toggle(int pose) {
        LocalPlayer p = Minecraft.getInstance().player;
        if (p == null || p.isPassenger()) return;
        if (local != pose) anchor = p.position();
        set(local == pose ? -1 : pose);
    }

    public static int local() { return local; }

    public static int of(int entityId) { return REMOTES.getOrDefault(entityId, -1); }

    public static void onSync(int entityId, int pose) {
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && me.getId() == entityId) {   // la puso el servidor (lección de un maestro): no se le reenvía
            local = pose;
            anchor = me.position();
            return;
        }
        if (pose < 0) REMOTES.remove(entityId); else REMOTES.put(entityId, pose);
    }

    /** Una vez por tick para el jugador propio. */
    static void tickLocal(LocalPlayer p) {
        if (local >= 0 && interrupted(p)) set(-1);
    }

    static void reset() {
        local = -1;
        REMOTES.clear();
    }

    private static boolean interrupted(LocalPlayer p) {
        var in = p.input;
        PlayerStatsAttachment stats = PlayerStatsAttachment.get(p);
        return in.forwardImpulse != 0 || in.leftImpulse != 0 || in.jumping || in.shiftKeyDown
                || p.position().distanceToSqr(anchor) > MOVED_SQR
                || !p.onGround() || p.getAbilities().flying || p.isSwimming() || p.isPassenger()
                || p.swinging || p.isUsingItem() || p.hurtTime > 0 || !p.isAlive()
                || stats.flags().isDowned() || stats.isChargingKi()
                || p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).isTransformHeld()
                || CombatModeClientState.isBlockingLocal() || CombatModeClientState.isCharging() || CombatModeClientState.isStreaming()
                || ActionStateClient.local().type() != ActionType.NONE;
    }

    private static void set(int pose) {
        if (local == pose) return;
        local = pose;
        PacketDistributor.sendToServer(new PosePacket(pose));
    }
}
