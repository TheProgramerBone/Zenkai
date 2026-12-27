package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.event.tick.TickCtx;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.RacePassives;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModStructureSegments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Habitación del Tiempo: la estancia y el clima (decisión del usuario, 2026-12-27).
 * <p>
 * ESTANCIA. El TP extra es el «tiempo acelerado» y dura un día de juego por estancia, contado SOLO mientras estás dentro. Vuelve
 * a llenarse dos días después de la última vez que lo gastaste, dentro o fuera. Al agotarse no te echa: entrenas a ritmo normal.
 * <p>
 * CLIMA. Lejos de la casa se turnan calor y frío extremos. Cansan (estamina), nunca hieren, y cerca de la casa no llegan.
 */
public final class HtcStay {
    private HtcStay() {}

    private static final int DAY = 24000, WARN_LEFT = 6000, SYNC_EVERY = 200;

    // ── Estancia ─────────────────────────────────────────────────────────────

    public static boolean inside(Player p) { return p.level().dimension() == ModDimensions.HTC_LEVEL; }

    private static long stayTicks() { return (long) ServerConfig.htcStayDays() * DAY; }

    private static long restTicks() { return (long) ServerConfig.htcRestDays() * DAY; }

    /** Ticks de tiempo acelerado que le quedan (contando que ya se haya rellenado). Vale en los dos lados. */
    public static long left(Player p) {
        PlayerStateFlags f = PlayerStatsAttachment.get(p).flags();
        return refreshIn(p) <= 0L ? stayTicks() : Math.max(0L, stayTicks() - f.getHtcUsed());
    }

    /** Ticks que faltan para que se rellene; 0 = ya está llena. */
    public static long refreshIn(Player p) {
        PlayerStateFlags f = PlayerStatsAttachment.get(p).flags();
        return f.getHtcUsed() <= 0L ? 0L : Math.max(0L, Math.min(restTicks(), f.getHtcRefreshAt() - p.level().getGameTime()));
    }

    /** Lo que multiplica el TP ganado aquí y ahora: 1 fuera, o con la estancia agotada. */
    public static double tpMult(Player p) {
        return inside(p) && left(p) > 0L ? ServerConfig.trainingHtcMultiplier() : 1.0;
    }

    public static void tick(TickCtx c) {
        if (!(c.p() instanceof ServerPlayer sp) || !inside(sp) || sp.isSpectator()) return;
        spend(sp, c.att());
        weather(sp, c.att());
    }

    private static void spend(ServerPlayer sp, PlayerStatsAttachment att) {
        PlayerStateFlags f = att.flags();
        if (refreshIn(sp) <= 0L) f.setHtcStay(0L, 0L);
        long left = left(sp);
        if (left <= 0L) return;
        boolean first = f.getHtcUsed() == 0L;
        f.setHtcStay(f.getHtcUsed() + 1L, sp.level().getGameTime() + restTicks());
        if (first) tell(sp, "messages.zenkai.htc.stay.start");
        else if (left == WARN_LEFT) tell(sp, "messages.zenkai.htc.stay.soon");
        else if (left == 1L) tell(sp, "messages.zenkai.htc.stay.over");
        if (first || left == 1L || sp.tickCount % SYNC_EVERY == 0) PlayerLifeCycle.sync(sp);
    }

    private static void tell(ServerPlayer sp, String key) { sp.sendSystemMessage(Component.translatable(key)); }

    // ── Clima ────────────────────────────────────────────────────────────────

    public enum Weather { CALM, HEAT, COLD }

    private static final int CYCLE = 4800, CALM_TICKS = 1500, WAVE_TICKS = 900;
    /** Por segundo, parte de la estamina máxima; nunca baja de {@link #TIRED_FLOOR}. */
    private static final double TIRE_PER_SECOND = 0.03, TIRED_FLOOR = 0.10;
    /** Por debajo del umbral en que la congelación de vainilla empieza a herir (140). */
    private static final int MAX_FROST = 110;

    /** Clima de la Habitación en ese instante: calma, calor, calma, frío. */
    public static Weather weatherAt(long gameTime) {
        long t = Math.floorMod(gameTime, (long) CYCLE), half = CALM_TICKS + WAVE_TICKS;
        if (t % half < CALM_TICKS) return Weather.CALM;
        return t < half ? Weather.HEAT : Weather.COLD;
    }

    /** La casa y sus alrededores, la misma zona donde no aparecen monstruos. */
    public static boolean nearHouse(BlockPos pos) {
        BlockPos min = ModStructureSegments.HTC_NO_SPAWN_MIN;
        return pos.getX() >= min.getX() && pos.getX() < min.getX() + ModStructureSegments.HTC_NO_SPAWN_SX
                && pos.getZ() >= min.getZ() && pos.getZ() < min.getZ() + ModStructureSegments.HTC_NO_SPAWN_SZ;
    }

    /** El Arcosiano aguanta los dos extremos (vive hasta en el vacío); el Namekiano, el calor: Namek tiene tres soles. */
    public static boolean resists(Player p, Weather w) {
        return switch (w) {
            case CALM -> true;
            case HEAT -> RacePassives.is(p, Race.ARCOSIAN) || RacePassives.is(p, Race.NAMEKIAN);
            case COLD -> RacePassives.immuneToCold(p);
        };
    }

    private static void weather(ServerPlayer sp, PlayerStatsAttachment att) {
        Weather w = weatherAt(sp.level().getGameTime());
        if (w == Weather.CALM || nearHouse(sp.blockPosition())) return;
        boolean cold = w == Weather.COLD;
        if (sp.tickCount % 4 == 0) {
            ParticleOptions dust = cold ? ParticleTypes.SNOWFLAKE : ParticleTypes.SMALL_FLAME;
            sp.serverLevel().sendParticles(sp, dust, false, sp.getX(), sp.getY() + 1.5, sp.getZ(), cold ? 24 : 10, 6, 2.5, 6, cold ? 0.08 : 0.02);
        }
        if (sp.tickCount % 60 == 0) {
            sp.playNotifySound(cold ? SoundEvents.POWDER_SNOW_STEP : SoundEvents.FIRE_AMBIENT, SoundSource.WEATHER, 0.7f, cold ? 0.6f : 0.8f);
        }
        if (sp.isCreative() || resists(sp, w)) return;
        if (cold) sp.setTicksFrozen(Math.max(sp.getTicksFrozen(), Math.min(MAX_FROST, sp.getTicksFrozen() + 5)));
        if (sp.tickCount % 20 != 0) return;
        int floor = (int) (att.getStaminaMax() * TIRED_FLOOR);
        int cost = Math.min((int) Math.ceil(att.getStaminaMax() * TIRE_PER_SECOND), att.getStamina() - floor);
        if (cost > 0) {
            att.consumeStamina(cost);
            PlayerLifeCycle.sync(sp);
        }
        if (sp.tickCount % 100 == 0) {
            sp.displayClientMessage(Component.translatable(cold ? "messages.zenkai.htc.cold" : "messages.zenkai.htc.heat"), true);
        }
    }
}
