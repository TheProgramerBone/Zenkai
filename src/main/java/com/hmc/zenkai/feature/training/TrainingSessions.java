package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;

/** Lo común de las pruebas que pasan en el mundo: una sola a la vez por jugador, y todas acaban si se va, muere o sale. */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class TrainingSessions {
    private TrainingSessions() {}

    static final int COUNTDOWN_TICKS = 60;
    /** Ticks fuera de la zona antes de darla por abandonada. */
    static final int OUTSIDE_TICKS = 160;

    /** Fuera de la zona en horizontal: la altura no cuenta, que se pelea volando. */
    static boolean outside(ServerPlayer sp, net.minecraft.world.phys.Vec3 center, double radius) {
        double dx = sp.getX() - center.x, dz = sp.getZ() - center.z;
        return dx * dx + dz * dz > radius * radius;
    }

    /** Por qué no puede empezar ninguna prueba ahora, o null. */
    public static @Nullable Component blocked(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return Component.translatable("messages.zenkai.training.need_race");
        if (!sp.isAlive() || sp.isSpectator() || att.flags().isDowned()) return Component.translatable("messages.zenkai.training.not_now");
        if (ShadowTrainingManager.hasActive(sp) || TargetPractice.active(sp) || ShadowWaves.active(sp) || MasterSparring.active(sp)) {
            return Component.translatable("messages.zenkai.training.busy");
        }
        return null;
    }

    @SubscribeEvent
    public static void onTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        TargetPractice.tick(sp);
        ShadowWaves.tick(sp);
        MasterSparring.tick(sp);
    }

    /** Cambio de dimensión, muerte o desconexión: se paga lo hecho y se recoge. */
    private static void abort(ServerPlayer sp) {
        TargetPractice.finish(sp, null);
        ShadowWaves.finish(sp, ShadowWaves.Outcome.LEFT);
        MasterSparring.finish(sp, MasterSparring.Outcome.LEFT);
    }

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp && !e.isCanceled()) abort(sp);
        if (e.getEntity() instanceof ShadowCloneEntity shadow) ShadowWaves.onShadowDeath(shadow);
    }

    /** Al nacer, no al tocar algo: así cada disparo queda ligado a su propio gasto aunque ya haya salido el siguiente. */
    @SubscribeEvent
    public static void onShotFired(net.neoforged.neoforge.event.entity.EntityJoinLevelEvent e) {
        if (e.getEntity() instanceof com.hmc.zenkai.content.entity.technique.KiProjectileEntity shot) TargetPractice.isPracticeShot(shot);
    }

    @SubscribeEvent
    public static void onChangeDimension(PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) abort(sp);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) abort(sp);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        TargetPractice.clear();
        ShadowWaves.clear();
        MasterSparring.clear();
    }

    /** En las oleadas de Popo y en un sparring no se cae derribado: se pierde. true = ya está resuelto. */
    public static boolean knockedOut(ServerPlayer sp) {
        return ShadowWaves.knockedOut(sp) || MasterSparring.knockedOut(sp);
    }

    static Component countdown(int ticksLeft) {
        return Component.translatable("hud.zenkai.training.starts_in", com.hmc.zenkai.util.ZenkaiNumbers.screen((ticksLeft + 19) / 20));
    }

    static Component clock(int ticksLeft) {
        int s = Math.max(0, (ticksLeft + 19) / 20);
        return Component.literal(s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60);
    }
}
