package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.action.ActionContext;
import com.hmc.zenkai.feature.action.ActionPhase;
import com.hmc.zenkai.feature.action.ActionReject;
import com.hmc.zenkai.feature.action.ActionRejectPacket;
import com.hmc.zenkai.feature.action.ActionRules;
import com.hmc.zenkai.feature.action.ActionState;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.action.ServerActionContext;
import com.hmc.zenkai.feature.combat.GuardHands;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Chorro de ki sostenido (Ráfaga): mientras dure el estado KI_TECHNIQUE/HOLDING sale una bola cada {@link KiFireMode#STREAM_TICKS},
 * alternando las manos. El servidor pone el ritmo y cobra cada bola; el cliente solo avisa de cuándo empieza y cuándo suelta.
 *
 * El estado puede acabar por muchos sitios (soltar, sin ki, guardia, aturdido, derribado, muerte, un choque), así que lo que hay
 * que deshacer —la lentitud y empezar el enfriamiento— cuelga de ActionStateServer ({@link #ended}) y no de cada uno.
 */
public final class KiStreamServer {
    private KiStreamServer() {}

    /** {@code visual} del estado: qué manos disparan. */
    public static final int BOTH = 0, RIGHT = 1, LEFT = 2;

    private static final double SLOW = 0.35;
    private static final ResourceLocation SLOW_ID = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "ki_stream_slow");
    /** La maestría de un uso se repite cada tantas bolas: lo que tardaba una ráfaga en volver cuando era de cinco. */
    private static final int MASTERY_SHOTS = 28;

    public static boolean isStream(ActionState st) {
        return st != null && st.type() == ActionType.KI_TECHNIQUE && st.phase() == ActionPhase.HOLDING;
    }

    /** Manos libres para el chorro, o -1 si las dos llevan algo. */
    public static int handsOf(net.minecraft.world.entity.LivingEntity e) {
        boolean right = GuardHands.kiHands(e, TechniquePosition.RIGHT_HAND) == GuardHands.KiHands.FREE;
        boolean left = GuardHands.kiHands(e, TechniquePosition.LEFT_HAND) == GuardHands.KiHands.FREE;
        return right && left ? BOTH : right ? RIGHT : left ? LEFT : -1;
    }

    /** Ki de una bola. Compartido con el cliente, que lo usa para avisar. */
    public static int shotCost(net.minecraft.world.entity.player.Player p, PlayerStatsAttachment att, KiTechnique tech) {
        return (int) Math.max(1, Math.ceil(KiCombatServer.computeCost(att, tech.type(), tech.size(), tech.effect())
                * att.powerFraction() * KiCombatServer.ueImbueCostMult(p)));
    }

    public static void begun(ServerPlayer sp) {
        var speed = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        speed.removeModifier(SLOW_ID);
        speed.addTransientModifier(new AttributeModifier(SLOW_ID, -SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /** El estado de chorro dejó de estar, por lo que sea. */
    public static void ended(ServerPlayer sp, ActionState was) {
        var speed = sp.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(SLOW_ID);
        KiTechnique tech = PlayerStatsAttachment.get(sp).techniques().slot(was.payload());
        // Soltar antes de la primera bola no gasta nada.
        if (tech != null && was.elapsed(sp.level().getGameTime()) >= startTicks(tech)) {
            KiCombatServer.startCooldown(sp, was.payload(), tech.type(), tech.size());
        }
    }

    public static int startTicks(KiTechnique tech) { return KiCombatServer.chargeTicksFor(tech.type(), tech.size()); }

    /** Soltar la tecla: el brazo se recoge con el final del clip de disparo, si llegó a salir alguna bola. */
    public static void stop(ServerPlayer sp, ActionState cur) {
        KiTechnique tech = PlayerStatsAttachment.get(sp).techniques().slot(cur.payload());
        long now = sp.level().getGameTime();
        if (tech == null || cur.elapsed(now) < startTicks(tech)) { ActionStateServer.clear(sp); return; }
        ActionStateServer.set(sp, new ActionState(ActionType.KI_TECHNIQUE, ActionPhase.RELEASING, now, cur.payload(),
                cur.visual() == LEFT ? LEFT : RIGHT));
    }

    public static void tick(ServerPlayer sp, PlayerStatsAttachment att, ActionState cur, long now) {
        KiTechnique tech = att.techniques().slot(cur.payload());
        if (tech == null || tech.type().fireMode() != KiFireMode.STREAM) { ActionStateServer.clear(sp); return; }
        ActionContext ctx = ServerActionContext.of(sp);
        // Coger algo con una mano que dispara corta el chorro.
        boolean handsOk = handsOf(sp) == cur.visual();
        if (!ActionRules.canStartKiCharge(ctx, handsOk, tech.type().enabled(), att.techniques().isUnlocked(tech.type()), true).ok()) {
            stop(sp, cur);
            return;
        }
        long since = cur.elapsed(now) - startTicks(tech);
        if (since < 0 || since % KiFireMode.STREAM_TICKS != 0) return;
        int index = (int) (since / KiFireMode.STREAM_TICKS);
        int cost = shotCost(sp, att, tech);
        if (att.getEnergy() < cost) {
            PacketDistributor.sendToPlayer(sp, ActionRejectPacket.of(ActionType.KI_TECHNIQUE, ActionReject.NO_RESOURCE, cur.payload()));
            stop(sp, cur);
            return;
        }
        int hand = cur.visual() == BOTH ? (index % 2 == 0 ? RIGHT : LEFT) : cur.visual();
        if (!KiFirePacket.streamShot(sp, att, tech, cur.payload(), cost, hand, index, index % MASTERY_SHOTS == 0)) stop(sp, cur);
    }
}
