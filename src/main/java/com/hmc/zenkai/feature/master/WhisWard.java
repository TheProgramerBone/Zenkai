package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Salvavidas de Whis: durante un día de juego, el próximo golpe que te haría caer rebobina el tiempo y sigues de pie. Salta
 * AL IR A CAER, antes del derribo, y se gasta. No cubre el vacío ni {@code /kill} (no pasan por aquí) ni el Otro Mundo,
 * donde no hay muerte de la que salvarse.
 */
public final class WhisWard {
    private WhisWard() {}

    /** Un día de Minecraft. */
    public static final int DURATION_TICKS = 24000;
    /** Cuerpo con el que se queda quien se salva. */
    public static final double BODY_FRACTION = 0.5;
    /** Margen tras salvarse: un haz pega cada pocos ticks y sin él volvería a tumbarlo al instante. */
    private static final int GRACE_TICKS = 30;

    private static final Map<UUID, Long> GRACE = new ConcurrentHashMap<>();

    public static void grant(ServerPlayer sp) {
        PlayerStatsAttachment.get(sp).flags().setWhisWardUntil(sp.level().getGameTime() + DURATION_TICKS);
        PlayerLifeCycle.sync(sp);
    }

    /** Ticks que le quedan, 0 = sin salvavidas. Vale en los dos lados. */
    public static long ticksLeft(PlayerStatsAttachment att, long gameTime) {
        return Math.max(0L, att.flags().getWhisWardUntil() - gameTime);
    }

    /** Lo gasta si lo hay. true = NO cae: quien llama no debe derribarlo ni matarlo. */
    public static boolean trySave(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        long now = sp.level().getGameTime();
        if (att.isInOtherworld() || att.flags().isDowned() || ticksLeft(att, now) <= 0) return false;
        att.flags().setWhisWardUntil(0L);
        GRACE.put(sp.getUUID(), now + GRACE_TICKS);
        att.setBody(Math.max(1, (int) Math.round(att.getBodyMax() * BODY_FRACTION)));
        if (sp.getHealth() <= 0f) sp.setHealth(1f);   // el espejo de vida no toca a quien está a 0
        sp.serverLevel().playSound(null, sp.blockPosition(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 1.2f, 1.6f);
        sp.serverLevel().sendParticles(ParticleTypes.REVERSE_PORTAL, sp.getX(), sp.getY() + 1.0, sp.getZ(), 60, 0.4, 0.8, 0.4, 0.15);
        sp.displayClientMessage(Component.translatable("messages.zenkai.whis.ward_used"), true);
        PlayerLifeCycle.sync(sp);
        com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.WHIS_SAVED);
        return true;
    }

    /** Recién salvado: durante un momento no recibe daño. */
    public static boolean inGrace(Entity e) {
        Long until = e instanceof ServerPlayer ? GRACE.get(e.getUUID()) : null;
        if (until == null) return false;
        if (e.level().getGameTime() < until) return true;
        GRACE.remove(e.getUUID());
        return false;
    }

    public static void forget(UUID id) { GRACE.remove(id); }
}
