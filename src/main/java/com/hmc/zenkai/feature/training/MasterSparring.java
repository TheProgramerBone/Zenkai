package com.hmc.zenkai.feature.training;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.content.entity.misc.SparringMasterEntity;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.master.MasterReply;
import com.hmc.zenkai.feature.mastery.MasteryTicker;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinSatiety;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skilltree.SkillTree;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sparring con Bills o Whis. El rival iguala la forma más alta que uses en la pelea, como los jefes: se puede entrenar una forma
 * floja sin que te barra, y transformarse a mitad no lo abarata porque sube contigo. A él no se le puede vencer (decisión del usuario, 2026-12-28): se repone.
 * La sesión dura tres minutos o hasta llenar el tope de maestría; y tú, en vez de caer derribado, pierdes.
 *
 * No empieza hasta que te transformas (decisión del usuario, 2026-12-28): en Base el maestro lo pide y espera quieto; salir de la zona
 * lo cancela. Destransformarse a mitad solo deja de sumar: lo ya ganado se conserva y se cuenta al final, forma por forma.
 *
 * PAGA MAESTRÍA, NO TP: la de la forma que lleves puesta, medida en minutos de llevarla. Participar ya paga un poco (usuario,
 * 2026-12-29); el intercambio (tú atacas Y él te ataca) paga encima, con tope por sesión y una sesión al día con cada maestro.
 * Bills premia pegar; la lección de Whis premia atacar, esquivar, hacer parry y bloquear.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MasterSparring {
    private MasterSparring() {}

    public static final double RADIUS = 32.0;
    static final int DURATION_TICKS = 3 * 60 * 20;
    /** Ticks sin pegar, o sin que te ataquen, tras los que deja de contar. */
    private static final int EXCHANGE_TICKS = 100;
    /** Minutos de maestría por minuto peleado, y por cada golpe que premia el maestro. */
    private static final double MINUTES_PER_MINUTE = 16.0, MINUTES_PER_FEAT = 0.1;
    /** Ganancia pasiva por minuto de sesión en marcha, haya o no intercambio. */
    private static final double PASSIVE_PER_MINUTE = 5.0;
    /** Tope por sesión, en minutos de llevar la forma puesta. */
    public static final double MAX_MINUTES = 60.0;
    /** Golpes que cuentan por segundo: un láser continuo no puede llenar el tope él solo. */
    private static final int MAX_FEATS_PER_SECOND = 3;
    private static final double KEEP_BODY = 0.25;

    public enum Outcome { MASTERED, KNOCKED_OUT, TIME_OUT, LEFT }

    private static final class Run {
        final ServerPlayer player;
        /** Dominio divino al empezar, para contar al final lo que subió. */
        double dominion;
        final ZenkaiMasterEntity master;
        final SparringMasterEntity rival;
        final Vec3 center;
        int clock = -TrainingSessions.COUNTDOWN_TICKS, outside, feats;
        int lastGiven = Integer.MIN_VALUE / 2, lastTaken = Integer.MIN_VALUE / 2;
        double minutes, mastery;
        /** Lo ganado en cada forma: el resumen no depende de la que se lleve al acabar. */
        final Map<ResourceLocation, Double> gained = new java.util.LinkedHashMap<>();
        long strength;

        Run(ServerPlayer player, ZenkaiMasterEntity master, SparringMasterEntity rival, Vec3 center) {
            this.player = player;
            this.master = master;
            this.rival = rival;
            this.center = center;
        }
    }

    private static final Map<UUID, Run> ACTIVE = new ConcurrentHashMap<>();

    public static boolean active(ServerPlayer sp) { return ACTIVE.containsKey(sp.getUUID()); }
    public static @Nullable SparringMasterEntity rival(ServerPlayer sp) {
        Run run = ACTIVE.get(sp.getUUID());
        return run == null ? null : run.rival;
    }
    /** Minutos de maestría ganados en la sesión en curso. */
    public static double minutes(ServerPlayer sp) {
        Run run = ACTIVE.get(sp.getUUID());
        return run == null ? 0.0 : run.minutes;
    }
    static void clear() { ACTIVE.clear(); }

    /** ¿Está el maestro esperando a que te transformes (o en la cuenta atrás)? */
    public static boolean waiting(ServerPlayer sp) {
        Run run = ACTIVE.get(sp.getUUID());
        return run != null && run.clock < 0;
    }

    private static boolean inBase(ServerPlayer sp) {
        return FormIds.BASE.equals(sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
    }

    /** ¿Nada que entrenar puesto? En Base, salvo el Majin que lleva su cuerpo (su progresión no es una forma). */
    private static boolean idle(ServerPlayer sp) {
        return inBase(sp) && !MajinSatiety.trainsBody(sp);
    }

    /** Por qué no se puede ahora, o null. */
    public static @Nullable Component whyNot(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.hasGodKiAudience() && !SkillTree.hasGodKi(sp)) return Component.translatable("master.zenkai.service.sparring.need_audience");
        if (sp.level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL) return Component.translatable("messages.zenkai.waves.peaceful");
        Component common = TrainingSessions.blocked(sp);
        if (common != null) return common;
        return att.getBody() < att.getBodyMax() / 2 ? Component.translatable("messages.zenkai.waves.hurt") : null;
    }

    public static boolean start(ServerPlayer sp, ZenkaiMasterEntity master) {
        if (whyNot(sp) != null) return false;
        var type = "whis".equals(master.masterId()) ? ModEntities.WHIS_SPARRING : ModEntities.BILLS_SPARRING;
        SparringMasterEntity rival = type.get().create(sp.serverLevel());
        if (rival == null) return false;
        Vec3 at = master.position();
        float yaw = (float) Math.toDegrees(Math.atan2(sp.getZ() - at.z, sp.getX() - at.x)) - 90f;
        rival.moveTo(at.x, at.y, at.z, yaw, 0f);
        rival.setOwner(sp);
        rival.setFlightAllowed(SkillEffects.canFly(sp));
        rival.setHolding(true);
        long strength = strength(sp);
        ShadowTrainingManager.setStrength(rival, strength, 1.0);
        sp.serverLevel().addFreshEntity(rival);
        master.setAway(true);
        Run run = new Run(sp, master, rival, at);
        run.strength = strength;
        run.dominion = com.hmc.zenkai.feature.forms.DivineDominion.of(PlayerStatsAttachment.get(sp));
        ACTIVE.put(sp.getUUID(), run);
        sp.connection.send(new ClientboundContainerClosePacket(0));
        if (idle(sp)) MasterReply.say(sp, master.masterId(), Component.translatable("messages.zenkai." + master.masterId() + ".sparring.transform"));
        return true;
    }

    /** Tu fuerza con lo que llevas puesto y al poder que sabes liberar: bajar el poder no lo abarata. */
    private static long strength(ServerPlayer sp) {
        return Math.max(1L, (long) BossFight.currentStrength(sp));
    }

    public static void tick(ServerPlayer sp) {
        Run run = ACTIVE.get(sp.getUUID());
        if (run == null) return;
        run.clock++;
        run.outside = TrainingSessions.outside(sp, run.center, RADIUS) ? run.outside + 1 : 0;
        if (run.outside > TrainingSessions.OUTSIDE_TICKS) {
            NoticePacket.send(sp, Component.translatable("messages.zenkai.training.left_zone"));
            finish(sp, Outcome.LEFT);
            return;
        }
        if (run.rival.isRemoved() || !run.rival.isAlive()) { finish(sp, Outcome.LEFT); return; }
        if (run.clock < 0) {
            if (idle(sp)) {   // sin transformarte la cuenta atrás no corre
                run.clock = -TrainingSessions.COUNTDOWN_TICKS - 1;
                if (sp.level().getGameTime() % 20 == 0) {
                    hud(sp, run, run.rival.getName(), Component.translatable("hud.zenkai.sparring.transform"));
                }
                return;
            }
            if (-run.clock % 20 == 0 || run.clock == 1 - TrainingSessions.COUNTDOWN_TICKS) {
                sp.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 1f, 1f);
                hud(sp, run, run.rival.getName(), TrainingSessions.countdown(-run.clock));
            }
            return;
        }
        if (run.clock == 0) {
            run.rival.setHolding(false);
            sp.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 24f, 1.4f);
        }
        if (run.clock >= DURATION_TICKS) { finish(sp, Outcome.TIME_OUT); return; }
        if (run.clock % 10 == 0 && run.rival.getTarget() != sp) run.rival.setTarget(sp);
        if (run.clock % 20 == 0) {
            long now = strength(sp);
            if (now > run.strength) {
                run.strength = now;
                ShadowTrainingManager.setStrength(run.rival, now, 1.0);   // conserva su % de vida
            }
            accrue(sp, run);
            if (run.minutes >= MAX_MINUTES - 1.0e-6) { finish(sp, Outcome.MASTERED); return; }
            hud(sp, run);
        }
    }

    private static void accrue(ServerPlayer sp, Run run) {
        int feats = Math.min(MAX_FEATS_PER_SECOND, run.feats);
        run.feats = 0;
        boolean exchange = run.clock - run.lastGiven <= EXCHANGE_TICKS && run.clock - run.lastTaken <= EXCHANGE_TICKS;
        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        ResourceLocation id = form.getFormId();
        boolean body = FormIds.BASE.equals(id);   // en Base solo paga el cuerpo del Majin
        if (body) {
            if (!MajinSatiety.trainsBody(sp)) return;
            id = MajinSatiety.bodyId(MajinSatiety.activeGrade(sp));
        }
        double earned = PASSIVE_PER_MINUTE / 60.0 + (exchange ? MINUTES_PER_MINUTE / 60.0 + feats * MINUTES_PER_FEAT : 0.0);
        double minutes = Math.min(MAX_MINUTES - run.minutes, earned)
                * MasteryTicker.releaseFactor(PlayerStatsAttachment.get(sp));
        if (minutes <= 0.0) return;
        run.minutes += minutes;
        float before = form.getFormMastery(id);
        double points = ServerConfig.formMasteryPerMinute() * minutes;
        if (body) MajinSatiety.addBodyMastery(sp, points);
        else form.addFormMastery(id, (float) points);
        double gain = form.getFormMastery(id) - before;
        run.mastery += gain;
        if (gain > 0) run.gained.merge(id, gain, Double::sum);
    }

    /** Cuenta el intercambio. Después de cualquiera que cancele: un golpe parado o esquivado también es pelear. */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onAttack(LivingIncomingDamageEvent e) {
        if (e.getEntity() instanceof SparringMasterEntity rival && e.getSource().getEntity() instanceof ServerPlayer sp) {
            Run run = ACTIVE.get(sp.getUUID());
            if (run == null || run.rival != rival) return;
            run.lastGiven = run.clock;
            if (rival.isWhis() || !e.isCanceled()) run.feats++;   // a Whis no le entra nada: cuenta el intento
        } else if (e.getEntity() instanceof ServerPlayer sp && e.getSource().getEntity() instanceof SparringMasterEntity rival) {
            Run run = ACTIVE.get(sp.getUUID());
            if (run == null || run.rival != rival) return;
            run.lastTaken = run.clock;
            if (rival.isWhis() && (e.isCanceled() || com.hmc.zenkai.feature.technique.KiCombatServer.isBlocking(sp))) run.feats += 2;
        }
    }

    /** El golpe que acabaría con él no lo tumba: se repone y la sesión sigue. Uno sin sesión (suelto) se retira. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onRivalDeath(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof SparringMasterEntity rival) || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        e.setCanceled(true);
        rival.setHealth(rival.getMaxHealth());
        Run run = rival.getOwnerId() == null ? null : ACTIVE.get(rival.getOwnerId());
        if (run == null || run.rival != rival) rival.discard();
    }

    /** El golpe que te derribaría: se acaba el sparring. true = ya está resuelto, quien llama no debe derribarte. */
    public static boolean knockedOut(ServerPlayer sp) {
        if (!active(sp)) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody((int) Math.max(1, att.getBodyMax() * KEEP_BODY));
        sp.setHealth(Math.max(1f, sp.getMaxHealth() * (float) KEEP_BODY));
        PlayerLifeCycle.sync(sp);
        finish(sp, Outcome.KNOCKED_OUT);
        return true;
    }

    public static void finish(ServerPlayer sp, Outcome outcome) {
        Run run = ACTIVE.remove(sp.getUUID());
        if (run == null) return;
        run.rival.discard();
        run.master.setAway(false);
        TrainingHudPacket.hide(sp);
        PlayerLifeCycle.syncForm(sp);
        if (outcome == Outcome.LEFT) return;
        String id = run.master.masterId();
        MasterReply.say(sp, id, Component.translatable("messages.zenkai." + id + ".sparring." + outcome.name().toLowerCase(Locale.ROOT)));
        double dominion = com.hmc.zenkai.feature.forms.DivineDominion.of(PlayerStatsAttachment.get(sp)) - run.dominion;
        if (dominion >= 0.01) sp.sendSystemMessage(Component.translatable("messages.zenkai.sparring.dominion", ZenkaiNumbers.fmt2(dominion)));
        if (run.gained.isEmpty()) sp.sendSystemMessage(Component.translatable("messages.zenkai.sparring.nothing"));
        run.gained.forEach((form, gain) -> sp.sendSystemMessage(Component.translatable("messages.zenkai.sparring.mastery",
                ZenkaiNumbers.fmt2(gain), Component.translatable(FormDef.nameKey(form)))));
    }

    private static void hud(ServerPlayer sp, Run run, Component... banner) {
        java.util.List<Component> texts = new java.util.ArrayList<>(java.util.List.of(run.rival.getName(),
                TrainingSessions.clock(DURATION_TICKS - Math.max(0, run.clock)),
                Component.translatable("hud.zenkai.sparring.tip." + run.rival.masterId()),
                Component.translatable("hud.zenkai.sparring.mastery", ZenkaiNumbers.fmt2(run.mastery))));
        texts.addAll(java.util.List.of(banner));
        TrainingHudPacket.bar(sp, TrainingHudPacket.Zone.of(run.center, RADIUS, run.outside), (float) (run.minutes / MAX_MINUTES),
                texts.toArray(Component[]::new));
    }
}
