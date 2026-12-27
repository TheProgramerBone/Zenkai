package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.notice.TpGainPacket;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import com.hmc.zenkai.registry.ModDimensions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Oleadas de sombras (servicio de Mr. Popo en la Habitación del Tiempo): cinco oleadas de copias tuyas cada vez más fuertes y una
 * última en tu mejor forma. Se paga al superar cada oleada, no por golpe, y con el descanso que se traía al empezar; el premio
 * final es aparte y no cansa. Aquí no se muere: quien cae pierde la prueba y Popo lo levanta. Hasta cuatro jugadores a
 * la vez, cada uno en su lado de la casa ({@link #ARENAS}); los bordes quedan a unos sesenta bloques entre sí para que nadie
 * alcance a otro sin querer.
 */
public final class ShadowWaves {
    private ShadowWaves() {}

    /** Marca de las sombras de una oleada: ni pagan TP por golpe o muerte ni cuentan como «entrena con tu sombra». */
    public static final String TAG = "zenkai_shadow_wave";

    public enum Level {
        SOFT(0.5, 3), NORMAL(0.75, 5), HARD(1.0, 10);

        /** Parte de tu poder a la que se miden las oleadas, y Mente permanente la primera vez que se completa. */
        public final double scale;
        public final int mind;

        Level(double scale, int mind) {
            this.scale = scale;
            this.mind = mind;
        }

        public String id() { return name().toLowerCase(Locale.ROOT); }
    }

    /** Hito con el que se recuerda que la Mente de ese nivel ya se cobró. */
    public static String mindKey(Level level) { return "waves_" + level.id(); }

    public enum Outcome { WON, KNOCKED_OUT, TIME_OUT, LEFT }

    private record Wave(int count, double fraction) {}

    private static final Wave[] WAVES = {new Wave(2, 0.25), new Wave(3, 0.40), new Wave(4, 0.50), new Wave(3, 0.75),
            new Wave(2, 0.90), new Wave(1, 1.0)};
    public static final int WAVE_COUNT = WAVES.length;

    private static final int REST_TICKS = 120, WAVE_TICKS = 3600;
    private static final int MAX_ATTACKERS = 2;
    /** Vida de estas sombras frente a la de un jugador igual: son muchas y contrarreloj, y con la entera cada oleada duraría seis veces más. */
    private static final double BODY = 0.15;
    /** Premio por completarla, en veces tu fuerza × el nivel. */
    private static final double FINAL_PRIZE = 0.5;
    /** Con cuánto cuerpo te deja Popo al levantarte. */
    private static final double REVIVE_BODY = 0.5;
    /** Las cuatro explanadas, una por lado de la casa: centro x, z y hacia dónde se mira al llegar (de espaldas a ella). */
    private static final double[][] ARENAS = {{39.5, 134.5, 0}, {149.5, 24.5, -90}, {-70.5, 24.5, 90}, {39.5, -85.5, 180}};
    public static final int ARENA_COUNT = ARENAS.length;
    private static final double RING = 9.0;
    public static final double RADIUS = 48.0;

    private static final class Run {
        final Level level;
        final Vec3 back;
        final float backYaw;
        final double efficiency;
        final Vec3 center;
        final int arena;
        int wave = -1;
        /** Negativo: descanso antes de la oleada {@code wave + 1}. */
        int clock = -REST_TICKS;
        int outside, earned;
        /** Tu fuerza al 100 % (de la que sale el pago) y la que puedes liberar (lo que miden las sombras). Solo suben. */
        double strength, fight;
        /** La fuerza por la que se pagó la última oleada superada, y la que tenían las sombras al ajustarlas. */
        double paid, spawned;
        final List<ShadowCloneEntity> alive = new ArrayList<>();

        Run(ServerPlayer sp, Level level, Vec3 center, int arena) {
            this.level = level;
            this.back = sp.position();
            this.backYaw = sp.getYRot();
            this.center = center;
            this.arena = arena;
            this.efficiency = TrainingHooks.currentEfficiency(sp, TrainingCategory.WAVES);
        }
    }

    private static final Map<UUID, Run> ACTIVE = new ConcurrentHashMap<>();

    static void clear() { ACTIVE.clear(); }
    public static boolean active(ServerPlayer sp) { return ACTIVE.containsKey(sp.getUUID()); }

    /** La primera explanada sin nadie, o -1 si están las cuatro ocupadas. */
    public static int freeArena() {
        for (int i = 0; i < ARENA_COUNT; i++) {
            int arena = i;
            if (ACTIVE.values().stream().noneMatch(r -> r.arena == arena)) return i;
        }
        return -1;
    }

    /** Centro de una explanada, sin altura. */
    public static Vec3 arenaCenter(int arena) { return new Vec3(ARENAS[arena][0], 0, ARENAS[arena][1]); }

    // ── Empezar ──────────────────────────────────────────────────────────────

    /** Por qué no se puede ahora, o null. */
    public static @Nullable Component whyNot(ServerPlayer sp) {
        if (sp.level().dimension() != ModDimensions.HTC_LEVEL) return Component.translatable("messages.zenkai.waves.only_htc");
        if (sp.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) return Component.translatable("messages.zenkai.waves.peaceful");
        Component common = TrainingSessions.blocked(sp);
        if (common != null) return common;
        if (freeArena() < 0) return Component.translatable("messages.zenkai.waves.full");
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        return att.getBody() < att.getBodyMax() / 2 ? Component.translatable("messages.zenkai.waves.hurt") : null;
    }

    public static boolean start(ServerPlayer sp, Level level) {
        Component why = whyNot(sp);
        if (why != null) {
            NoticePacket.send(sp, why);
            return false;
        }
        ServerLevel world = sp.serverLevel();
        int arena = freeArena();
        Vec3 flat = arenaCenter(arena);
        begin(sp, level, new Vec3(flat.x, ground(world, flat.x, flat.z, sp.getY()), flat.z), arena);
        return true;
    }

    /** La prueba en sí, con la explanada {@code arena} centrada en {@code center} (-1 = ninguna de las cuatro): aparte del sitio para poder probarla en cualquier mundo. */
    public static void begin(ServerPlayer sp, Level level, Vec3 center, int arena) {
        ACTIVE.put(sp.getUUID(), new Run(sp, level, center, arena));
        sp.stopRiding();
        sp.teleportTo(sp.serverLevel(), center.x, center.y, center.z, arena < 0 ? 0f : (float) ARENAS[arena][2], 0f);
    }

    private static double ground(ServerLevel level, double x, double z, double fallback) {
        BlockPos at = BlockPos.containing(x, 0, z);
        level.getChunk(at);   // la explanada puede no estar cargada todavía
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        return y <= level.getMinBuildHeight() ? fallback : y;
    }

    // ── Partida ──────────────────────────────────────────────────────────────

    public static void tick(ServerPlayer sp) {
        Run run = ACTIVE.get(sp.getUUID());
        if (run == null) return;
        run.clock++;
        boolean wasOutside = run.outside > 0;
        run.outside = TrainingSessions.outside(sp, run.center, RADIUS) ? run.outside + 1 : 0;
        if (run.outside > TrainingSessions.OUTSIDE_TICKS) {
            NoticePacket.send(sp, Component.translatable("messages.zenkai.training.left_zone"));
            finish(sp, Outcome.LEFT);
            return;
        }
        if (wasOutside != run.outside > 0) hud(sp, run);
        if (run.clock < 0) {
            int left = -run.clock;
            if (left == TrainingSessions.COUNTDOWN_TICKS || left == 40 || left == 20) {
                sp.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 1f, 1f);
                hud(sp, run, title(run.wave + 1), TrainingSessions.countdown(left));
            } else if (run.clock == 1 - REST_TICKS) {
                if (run.wave < 0) hud(sp, run);
                else hud(sp, run, Component.translatable("hud.zenkai.waves.cleared"), Component.translatable("hud.zenkai.waves.rest"));
            }
            return;
        }
        if (run.clock == 0) { spawnWave(sp, run); return; }

        // Una sombra que desaparece sin morir (un /kill, un trozo descargado) no puede dejar la oleada colgada.
        run.alive.removeIf(s -> s.isRemoved() || !s.isAlive());
        if (run.alive.isEmpty()) { waveCleared(sp, run); return; }
        if (run.clock > WAVE_TICKS) { finish(sp, Outcome.TIME_OUT); return; }

        if (run.clock % 10 == 0) {
            keepUp(sp, run);
            // Pelean de dos en dos, las más cercanas primero; las demás esperan su turno.
            run.alive.sort(Comparator.comparingDouble(s -> s.distanceToSqr(sp)));
            int fighting = 0;
            for (ShadowCloneEntity s : run.alive) {
                boolean go = fighting < MAX_ATTACKERS;
                if (go) fighting++;
                s.setHolding(!go);
                if (s.getTarget() != sp) s.setTarget(sp);
            }
        }
        if (run.clock % 20 == 0) hud(sp, run);
    }

    /** Tu fuerza de referencia: la mayor que has mostrado en la prueba, sin contar el Kaioken (igual que un jefe). */
    private static void measure(ServerPlayer sp, Run run) {
        run.strength = Math.max(run.strength, BossFight.fullStrength(sp));
        run.fight = Math.max(run.fight, BossFight.currentStrength(sp));
    }

    /** La de tu forma más fuerte, la lleves puesta o no: a esa se mide la última sombra. */
    private static double bestStrength(ServerPlayer sp) {
        return PlayerStatsAttachment.get(sp).getPowerLevelWithStatMultiplier(FormAccess.bestStatMultiplier(sp));
    }

    /**
     * La fuerza que se paga, como en los jefes: tu fuerza en base con un plus moderado por la forma. Pagando la forma entera,
     * empezar transformado daba varias veces más TP que hacerlo en base.
     */
    private static double payable(ServerPlayer sp, double strength) {
        double base = Math.max(1.0, PlayerStatsAttachment.get(sp).getPowerLevelWithStatMultiplier(1.0));
        return base * BossFight.formPay(strength / base);
    }

    private static long shadowPower(Run run) {
        return Math.max(1, Math.round(run.fight * WAVES[run.wave].fraction * run.level.scale));
    }

    /** Transformarse (o soltar más poder) a media oleada sube también a las sombras que ya están fuera, como a un jefe. */
    private static void keepUp(ServerPlayer sp, Run run) {
        measure(sp, run);
        if (run.fight <= run.spawned * 1.01) return;
        run.spawned = run.fight;
        long power = shadowPower(run);
        for (ShadowCloneEntity s : run.alive) ShadowTrainingManager.setStrength(s, power, BODY);
    }

    private static void spawnWave(ServerPlayer sp, Run run) {
        run.wave++;
        measure(sp, run);
        if (run.wave == WAVE_COUNT - 1) {
            run.strength = Math.max(run.strength, bestStrength(sp));
            run.fight = Math.max(run.fight,
                    PlayerStatsAttachment.get(sp).getPowerLevelWithStatMultiplier(FormAccess.bestStatMultiplier(sp) * BossFight.releaseShare(sp)));
        }
        run.spawned = run.fight;
        Wave wave = WAVES[run.wave];
        ServerLevel level = sp.serverLevel();
        long power = shadowPower(run);
        double turn = sp.getRandom().nextDouble() * Math.PI * 2;
        for (int i = 0; i < wave.count; i++) {
            double a = turn + Math.PI * 2 * i / wave.count;
            double x = run.center.x + Math.cos(a) * RING, z = run.center.z + Math.sin(a) * RING;
            Vec3 at = new Vec3(x, ground(level, x, z, run.center.y), z);
            float yaw = (float) Math.toDegrees(Math.atan2(sp.getZ() - z, sp.getX() - x)) - 90f;
            ShadowCloneEntity shadow = ShadowTrainingManager.create(sp, at, yaw, power, BODY);
            if (shadow == null) continue;
            shadow.addTag(TAG);
            shadow.setHolding(i >= MAX_ATTACKERS);
            level.addFreshEntity(shadow);
            shadow.setTarget(sp);
            run.alive.add(shadow);
        }
        sp.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 24f, 1.2f);
        hud(sp, run, title(run.wave), shadows(wave.count));
    }

    /** Parte de TP que vale una oleada, en veces tu fuerza (antes de fatiga y multiplicadores). */
    private static double worth(Wave w, Level level) {
        return w.count * w.fraction * level.scale * ServerConfig.tpPerPl();
    }

    /** Lo que se ganaría ahora completándola entera, para el submenú de Popo. */
    public static int potential(ServerPlayer sp, Level level) {
        double strength = payable(sp, Math.max(BossFight.fullStrength(sp), bestStrength(sp))), raw = 0;
        for (Wave w : WAVES) raw += worth(w, level) * strength;
        return TrainingHooks.estimatePotential(sp, raw, TrainingCategory.WAVES)
                + TrainingHooks.estimateRested(sp, strength * FINAL_PRIZE * level.scale, TrainingCategory.WAVES);
    }

    private static void waveCleared(ServerPlayer sp, Run run) {
        // Se paga con la forma en la que se termina la oleada (decisión del usuario, 2026-12-26); la última, con la mejor, se use o no.
        double earnedWith = BossFight.fullStrength(sp);
        if (run.wave == WAVE_COUNT - 1) earnedWith = Math.max(run.strength, Math.max(earnedWith, bestStrength(sp)));
        run.paid = payable(sp, earnedWith);
        run.earned += TrainingHooks.grantFromWave(sp, run.paid * worth(WAVES[run.wave], run.level), run.efficiency);
        sp.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.3f);
        if (run.wave == WAVE_COUNT - 1) {
            finish(sp, Outcome.WON);
            return;
        }
        run.clock = -REST_TICKS;
    }

    static void onShadowDeath(ShadowCloneEntity shadow) {
        if (!shadow.getTags().contains(TAG) || shadow.getOwnerId() == null) return;
        Run run = ACTIVE.get(shadow.getOwnerId());
        if (run == null || !run.alive.remove(shadow)) return;
        if (!run.alive.isEmpty() && shadow.level().getPlayerByUUID(shadow.getOwnerId()) instanceof ServerPlayer sp) hud(sp, run);
    }

    /**
     * El golpe que lo dejaría derribado o muerto. En la prueba no se cae: se pierde. {@code true} = ya está resuelto y quien
     * llama no debe derribarlo.
     */
    public static boolean knockedOut(ServerPlayer sp) {
        if (!active(sp)) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody((int) Math.max(1, att.getBodyMax() * REVIVE_BODY));
        sp.setHealth(Math.max(1f, sp.getMaxHealth() * (float) REVIVE_BODY));
        PlayerLifeCycle.sync(sp);
        finish(sp, Outcome.KNOCKED_OUT);
        return true;
    }

    public static void finish(ServerPlayer sp, Outcome outcome) {
        Run run = ACTIVE.remove(sp.getUUID());
        if (run == null) return;
        for (LivingEntity s : run.alive) s.discard();
        TrainingHudPacket.hide(sp);

        int mind = 0;
        if (outcome == Outcome.WON) {
            run.earned += TrainingHooks.grantRested(sp, run.paid * FINAL_PRIZE * run.level.scale, TrainingCategory.WAVES);
            mind = MinigameRewards.once(sp, mindKey(run.level), run.level.mind);
        }
        int cleared = outcome == Outcome.WON ? WAVE_COUNT : Math.max(0, run.clock < 0 ? run.wave + 1 : run.wave);
        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        boolean record = run.earned > td.getBestWavesTp();
        if (record) td.setBestWavesTp(run.earned);
        if (cleared > 0) {
            TpGainPacket.session(sp, Component.translatable("messages.zenkai.tp_source.waves",
                    ZenkaiNumbers.screen((long) cleared), ZenkaiNumbers.screen((long) WAVE_COUNT)), run.earned, mind, record);
        }
        if (outcome == Outcome.LEFT) return;
        // De vuelta con Popo, que dice lo suyo.
        if (sp.isAlive()) sp.teleportTo(sp.serverLevel(), run.back.x, run.back.y, run.back.z, run.backYaw, 0f);
        sp.fallDistance = 0f;
        MasterReply.say(sp, "popo", Component.translatable("messages.zenkai.popo.waves." + outcome.name().toLowerCase(Locale.ROOT)));
    }

    // ── Panel ────────────────────────────────────────────────────────────────

    private static Component title(int wave) {
        return wave == WAVE_COUNT - 1 ? Component.translatable("hud.zenkai.waves.last")
                : Component.translatable("hud.zenkai.waves.wave", ZenkaiNumbers.screen((long) wave + 1));
    }

    private static Component shadows(int n) {
        return n == 1 ? Component.translatable("hud.zenkai.waves.shadow_one")
                : Component.translatable("hud.zenkai.waves.shadows", ZenkaiNumbers.screen((long) n));
    }

    private static void hud(ServerPlayer sp, Run run, Component... banner) {
        int shown = run.clock < 0 ? run.wave + 1 : run.wave;
        List<Component> texts = new ArrayList<>(List.of(
                Component.translatable("hud.zenkai.waves.of", ZenkaiNumbers.screen((long) shown + 1), ZenkaiNumbers.screen((long) WAVE_COUNT)),
                run.clock < 0 ? Component.translatable("hud.zenkai.waves.get_ready") : shadows(run.alive.size()),
                Component.translatable("hud.zenkai.waves.power", ZenkaiNumbers.percent(WAVES[shown].fraction * run.level.scale)),
                Component.translatable("messages.zenkai.tp_gain", ZenkaiNumbers.screen((long) run.earned))));
        texts.addAll(List.of(banner));
        TrainingHudPacket.steps(sp, TrainingHudPacket.Zone.of(run.center, RADIUS, run.outside), WAVE_COUNT, shown, texts.toArray(Component[]::new));
    }
}
