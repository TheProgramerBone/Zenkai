package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.content.entity.misc.PracticeTargetEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.notice.TpGainPacket;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.registry.ModParticles;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tiro al blanco en el mundo (rework del 2026-12-26; antes era un juego de clics en pantalla): dianas voladoras alrededor del
 * jugador, que revienta con SUS técnicas de ki. Acertar devuelve el ki del disparo; fallar no. Cada disparo revienta una sola
 * diana, no rompe bloques ni daña a nadie ({@code KiProjectileEntity} pregunta aquí). El servidor lo decide entero.
 */
public final class TargetPractice {
    private TargetPractice() {}

    public static final int MIN_SECONDS = 15, MAX_SECONDS = 120;
    private static final int BASE_INTERVAL = 40, BASE_LIFE = 110, MIN_LIFE = 45, MAX_ALIVE = 6;
    private static final double BASE_ALLY_CHANCE = 0.2, MAX_ALLY_CHANCE = 0.4;
    private static final double ZONE = 32.0;
    private static final double MIN_DIST = 7.0, MAX_DIST = 18.0;
    /** Medio arco horizontal delante del jugador: que ninguna salga a su espalda. */
    private static final float HALF_ARC = 60f;
    /** De estos puntos sondeados al empezar, cuántos tienen que ser aire a la vista. */
    private static final int PROBES = 40, PROBES_NEEDED = 12;

    private static final class Session {
        final Vec3 center;
        final int duration, interval, life;
        final double difficulty, allyChance;
        int time = -TrainingSessions.COUNTDOWN_TICKS, outside;
        int popped, allies, lost, streak, planned;
        boolean flawless = true;
        final List<PracticeTargetEntity> targets = new ArrayList<>();
        /** Cada disparo en vuelo y lo que costó: una ráfaga comparte el mismo gasto y solo se devuelve una vez. */
        final Map<UUID, int[]> shots = new HashMap<>();
        int[] volley = {0};

        Session(Vec3 center, int duration, double difficulty) {
            this.center = center;
            this.duration = duration;
            this.difficulty = difficulty;
            this.interval = Math.max(12, (int) Math.round(BASE_INTERVAL / difficulty));
            this.life = Math.max(MIN_LIFE, (int) Math.round(BASE_LIFE / difficulty));
            this.allyChance = Math.min(MAX_ALLY_CHANCE, BASE_ALLY_CHANCE * difficulty);
        }

        /** Dianas que cuentan: las reventadas, las perdidas y las que siguen en el aire. */
        int total() {
            int alive = 0;
            for (PracticeTargetEntity t : targets) if (!t.isAlly()) alive++;
            return popped + lost + alive;
        }

        double score() {
            int total = popped + lost;
            return total == 0 ? 0.0 : Mth.clamp((popped - allies) / (double) total, 0.0, 1.0);
        }
    }

    private static final Map<UUID, Session> ACTIVE = new ConcurrentHashMap<>();

    static void clear() { ACTIVE.clear(); }
    public static boolean active(@Nullable Entity e) { return e != null && ACTIVE.containsKey(e.getUUID()); }

    public static boolean owns(ServerPlayer sp, PracticeTargetEntity t) {
        Session s = ACTIVE.get(sp.getUUID());
        return s != null && s.targets.contains(t);
    }

    // ── Empezar ──────────────────────────────────────────────────────────────

    /** Empieza, o dice en un aviso por qué no. Con una ya en marcha, la termina. */
    public static boolean start(ServerPlayer sp, int seconds, double difficulty) {
        if (active(sp)) {
            finish(sp, null);
            return false;
        }
        Component why = whyNot(sp);
        if (why != null) {
            NoticePacket.send(sp, why);
            return false;
        }
        ACTIVE.put(sp.getUUID(), new Session(sp.position(), Mth.clamp(seconds, MIN_SECONDS, MAX_SECONDS) * 20,
                Mth.clamp(difficulty, 0.5, 2.0)));
        return true;
    }

    /** Por qué no se puede ahora, o null. */
    public static @Nullable Component whyNot(ServerPlayer sp) {
        Component common = TrainingSessions.blocked(sp);
        if (common != null) return common;
        if (!ModGameRules.enableKiDamage(sp.server)) return Component.translatable("messages.zenkai.target.no_ki_damage");
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        boolean armed = false;
        for (var tech : att.techniques().slots()) {
            if (tech != null && tech.type() != null && tech.type().travels() && !tech.type().defensive()
                    && att.techniques().isUnlocked(tech.type())) armed = true;
        }
        if (!armed) return Component.translatable("messages.zenkai.target.no_technique");
        if (att.getEnergy() < att.getEnergyMax() / 10) return Component.translatable("messages.zenkai.target.no_ki");
        int free = 0;
        for (int i = 0; i < PROBES; i++) if (spot(sp, List.of()) != null) free++;
        return free < PROBES_NEEDED ? Component.translatable("messages.zenkai.target.no_room") : null;
    }

    /** Un punto de aire a la vista, delante del jugador y lejos de las demás dianas; null si no salió. */
    private static @Nullable Vec3 spot(ServerPlayer sp, List<PracticeTargetEntity> others) {
        RandomSource rng = sp.getRandom();
        Vec3 eye = sp.getEyePosition();
        float yaw = sp.getYRot() + (rng.nextFloat() * 2f - 1f) * HALF_ARC;
        Vec3 dir = Vec3.directionFromRotation(-(rng.nextFloat() * 38f - 3f), yaw);
        Vec3 at = eye.add(dir.scale(MIN_DIST + rng.nextDouble() * (MAX_DIST - MIN_DIST)));
        AABB box = ModEntities.PRACTICE_TARGET.get().getDimensions().makeBoundingBox(at).inflate(0.5);
        if (!sp.level().noCollision(box) || !sp.level().getFluidState(net.minecraft.core.BlockPos.containing(at)).isEmpty()) return null;
        for (PracticeTargetEntity t : others) if (t.distanceToSqr(at) < 9.0) return null;
        return sp.level().clip(new ClipContext(eye, box.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp))
                .getType() == HitResult.Type.MISS ? at : null;
    }

    // ── Partida ──────────────────────────────────────────────────────────────

    public static void tick(ServerPlayer sp) {
        Session s = ACTIVE.get(sp.getUUID());
        if (s == null) return;
        if (PlayerStatsAttachment.get(sp).flags().isDowned()) { finish(sp, null); return; }
        s.time++;
        if (s.time < 0) {
            if (s.time % 20 == 0 || s.time == 1 - TrainingSessions.COUNTDOWN_TICKS) {
                sendHud(sp, s, Component.translatable("hud.zenkai.target.title"), TrainingSessions.countdown(-s.time));
                sound(sp, 1.0f);
            }
            return;
        }
        if (s.time == 0) {
            sendHud(sp, s, Component.translatable("hud.zenkai.training.go"), Component.translatable("hud.zenkai.target.goal"));
            sound(sp, 2.0f);
        }
        if (s.time >= s.duration) { finish(sp, null); return; }

        boolean wasOutside = s.outside > 0;
        s.outside = TrainingSessions.outside(sp, s.center, ZONE) ? s.outside + 1 : 0;
        if (s.outside > TrainingSessions.OUTSIDE_TICKS) {
            finish(sp, Component.translatable("messages.zenkai.training.left_zone"));
            return;
        }

        boolean changed = s.time % 20 == 0 || wasOutside != s.outside > 0;
        for (var it = s.targets.iterator(); it.hasNext(); ) {
            PracticeTargetEntity t = it.next();
            if (!t.expired() && !t.isRemoved()) continue;
            it.remove();
            if (!t.isAlly()) {
                s.lost++;
                s.streak = 0;
                s.flawless = false;
            }
            sp.serverLevel().sendParticles(ParticleTypes.POOF, t.getX(), t.getY() + 0.5, t.getZ(), 6, 0.2, 0.2, 0.2, 0.02);
            t.discard();
            changed = true;
        }
        // La última diana tiene que poder vivir entera: si no, el final siempre costaría un fallo.
        if (s.time % s.interval == 0 && s.targets.size() < MAX_ALIVE && s.time + s.life <= s.duration) {
            spawn(sp, s);
            changed = true;
        }
        if (changed) sendHud(sp, s);
    }

    private static void spawn(ServerPlayer sp, Session s) {
        Vec3 at = null;
        for (int i = 0; i < 24 && at == null; i++) at = spot(sp, s.targets);
        if (at == null) return;   // sin sitio ahora mismo: no cuenta como fallo
        PracticeTargetEntity t = ModEntities.PRACTICE_TARGET.get().create(sp.level());
        if (t == null) return;
        // El vaivén va de lado respecto al jugador y solo si cabe.
        Vec3 side = at.subtract(sp.getEyePosition()).cross(new Vec3(0, 1, 0)).normalize();
        double amp = Math.min(2.0, 0.9 * s.difficulty);
        boolean fits = sp.level().noCollision(ModEntities.PRACTICE_TARGET.get().getDimensions().makeBoundingBox(at).expandTowards(side.scale(amp)).expandTowards(side.scale(-amp)));
        t.setup(sp, sp.getRandom().nextDouble() < s.allyChance, at, fits ? side.scale(amp) : Vec3.ZERO, s.life);
        s.targets.add(t);
        sp.level().addFreshEntity(t);
    }

    private static void sendHud(ServerPlayer sp, Session s, Component... banner) {
        int left = s.duration - Math.max(0, s.time);
        List<Component> texts = new ArrayList<>(List.of(Component.translatable("hud.zenkai.target.title"), TrainingSessions.clock(left),
                Component.translatable("hud.zenkai.target.count", ZenkaiNumbers.screen((long) s.popped), ZenkaiNumbers.screen((long) s.total())),
                Component.translatable("hud.zenkai.target.streak", ZenkaiNumbers.screen((long) s.streak))));
        texts.addAll(List.of(banner));
        TrainingHudPacket.bar(sp, TrainingHudPacket.Zone.of(s.center, ZONE, s.outside), left / (float) s.duration, texts.toArray(Component[]::new));
    }

    private static void sound(ServerPlayer sp, float pitch) {
        sp.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 1f, pitch);
    }

    /** Fin por lo que sea: paga lo hecho. {@code why} = aviso extra (se salió, le pegaron), o null. */
    public static void finish(ServerPlayer sp, @Nullable Component why) {
        Session s = ACTIVE.remove(sp.getUUID());
        if (s == null) return;
        for (PracticeTargetEntity t : s.targets) t.discard();
        TrainingHudPacket.hide(sp);
        if (why != null) NoticePacket.send(sp, why);
        if (s.time <= 0 || s.popped + s.lost == 0) return;

        int ticks = Math.min(s.time, s.duration);
        double score = s.score();
        int granted = TrainingHooks.grantFromTargetPractice(sp,
                MinigameRewards.rawTp(sp, ticks, s.difficulty, score, s.flawless && s.allies == 0));
        int mind = MinigameRewards.milestones(sp, "target", ticks, s.difficulty, score);
        TrainingData td = sp.getData(ZenkaiDataAttachments.TRAINING.get());
        boolean record = granted > td.getBestTargetPracticeTp();
        if (record) td.setBestTargetPracticeTp(granted);
        TpGainPacket.session(sp, Component.translatable("messages.zenkai.tp_source.target",
                ZenkaiNumbers.screen((long) s.popped) + "/" + ZenkaiNumbers.screen((long) (s.popped + s.lost))), granted, mind, record);
    }

    // ── Disparos (los llaman KiFirePacket y KiProjectileEntity) ──────────────

    /** Se acaba de cobrar un disparo: lo que salga a partir de ahora comparte este gasto. */
    public static void onKiPaid(ServerPlayer sp, int cost) {
        Session s = ACTIVE.get(sp.getUUID());
        if (s != null) s.volley = new int[]{cost};
    }

    /** ¿Es un disparo de una sesión en marcha? Entonces no daña, no rompe y solo ve las dianas de su dueño. */
    public static boolean isPracticeShot(KiProjectileEntity shot) {
        if (ACTIVE.isEmpty() || shot.level().isClientSide || !(shot.getOwner() instanceof ServerPlayer sp)) return false;
        Session s = ACTIVE.get(sp.getUUID());
        if (s == null) return false;
        s.shots.computeIfAbsent(shot.getUUID(), id -> s.volley);
        return true;
    }

    /** Un disparo tocó una diana de su dueño. */
    public static void onHit(KiProjectileEntity shot, PracticeTargetEntity target) {
        if (!(shot.getOwner() instanceof ServerPlayer sp)) return;
        Session s = ACTIVE.get(sp.getUUID());
        if (s == null || !s.targets.remove(target)) return;
        ServerLevel level = sp.serverLevel();
        Vec3 c = target.getBoundingBox().getCenter();
        level.sendParticles(ModParticles.impact(target.isAlly() ? 0x2CA09E : 0xFFD65C, 1.4f), c.x, c.y, c.z, 1, 0, 0, 0, 0);
        level.sendParticles(ModParticles.spark(target.isAlly() ? 0x2CA09E : 0xCE3A32, 1.0f), c.x, c.y, c.z, 14, 0.3, 0.3, 0.3, 0.25);
        if (target.isAlly()) {
            s.allies++;
            s.streak = 0;
            sp.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.PLAYERS, 1f, 0.5f);
        } else {
            s.popped++;
            s.streak++;
            sp.playNotifySound(SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 0.8f, 1f + Math.min(s.streak, 20) * 0.05f);
            int[] paid = s.shots.getOrDefault(shot.getUUID(), new int[1]);
            if (paid[0] > 0) {
                PlayerStatsAttachment.get(sp).addEnergy(paid[0]);
                paid[0] = 0;
                PlayerLifeCycle.syncIfServer(sp);
            }
        }
        target.discard();
        sendHud(sp, s);
    }

    /** Un enemigo de verdad le pegó: se acabó el entrenamiento. */
    public static void onHurtByEnemy(ServerPlayer sp) {
        if (active(sp)) finish(sp, Component.translatable("messages.zenkai.target.attacked"));
    }
}
