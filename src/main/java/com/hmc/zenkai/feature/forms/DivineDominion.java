package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.OverlayMetersSystem;
import com.hmc.zenkai.feature.action.ActionStateServer;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.mastery.MasteryTicker;
import com.hmc.zenkai.feature.notice.NoticePacket;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.SkillTree;
import com.hmc.zenkai.feature.training.MasterSparring;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dominio divino (0..100, {@code PlayerStateFlags.divineDominion}): cuánto controla el jugador su ki divino. Solo sube, y solo
 * intercambiando golpes con el ki divino encendido; el sparring con Whis o Bills lo acelera. Se consulta en el nodo God Ki del árbol.
 * <ul>
 *   <li>{@link #QUICK}: cambiar entre formas divinas tarda la mitad ({@code PlayerFormAttachment.holdTicksFor}).</li>
 *   <li>{@link #CALM}: Calma. Sin pelear ni cargar ki, su firma desaparece para quien no tenga God Ki ({@link #hiddenFrom}).</li>
 *   <li>{@link #MASTERED}: sus formas divinas gastan menos ki ({@code FormDef.kiDrainPerSecond}).</li>
 * </ul>
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class DivineDominion {
    private DivineDominion() {}

    public static final double QUICK = 25.0, CALM = 50.0, MASTERED = 100.0;
    /** Parte del tiempo de carga y del gasto de ki que queda con cada ventaja. */
    public static final double QUICK_HOLD_FACTOR = 0.5, MASTERED_DRAIN_FACTOR = 0.75;
    /** Atacar o cargar ki delata durante este tiempo. */
    public static final int EXPOSED_TICKS = 100;

    /** Dominio por minuto de intercambio de golpes: unas cinco horas de pelea para el 100. En el sparring divino, multiplicado. */
    private static final double PER_MINUTE = 0.35, SPARRING_FACTOR = 6.0;
    /** Pelear es haber atacado Y haber sido atacado hace menos de esto. */
    private static final int EXCHANGE_TICKS = 100;
    /** Un rival con menos de esta parte de tu fuerza no enseña nada. */
    private static final double MIN_RIVAL = 0.15;
    /** Partidas anteriores: parte de la mejor maestría divina con la que empiezan, y su tope. */
    private static final double SEED_FACTOR = 0.5, SEED_CAP = 50.0;

    private static final class Trace {
        long given = Long.MIN_VALUE / 2, taken = Long.MIN_VALUE / 2, exposedUntil = Long.MIN_VALUE / 2;
    }
    /** Transitorio: qué ha hecho cada uno hace poco. */
    private static final Map<UUID, Trace> TRACES = new ConcurrentHashMap<>();

    private static Trace trace(ServerPlayer sp) { return TRACES.computeIfAbsent(sp.getUUID(), k -> new Trace()); }

    public static double of(PlayerStatsAttachment att) { return att.flags().getDivineDominion(); }

    /** ¿Enciende esta forma el ki divino? Golden y Black solo si se aprendió God Ki, y sin él el Dominio es 0, así que aquí no hace falta mirarlo. */
    public static boolean isDivine(ResourceLocation form) {
        return FormIds.isArcosianPeak(form) || KiEnergyType.of(form) == KiEnergyType.DIVINE;
    }

    /** ¿Es {@code from} → {@code to} un cambio rápido entre formas divinas? */
    public static boolean quickSwitch(PlayerStatsAttachment att, ResourceLocation from, ResourceLocation to) {
        return of(att) >= QUICK && isDivine(from) && isDivine(to);
    }

    /** ¿Lleva puesta una forma que lo enciende? Una divinidad con cargo en Base irradia, pero no lo está dominando. */
    private static boolean wearing(Player p) {
        return SkillTree.hasGodKi(p) && isDivine(p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId());
    }

    // ── Calma ────────────────────────────────────────────────────────────────

    public static boolean calm(ServerPlayer sp) {
        return of(PlayerStatsAttachment.get(sp)) >= CALM && wearing(sp) && sp.level().getGameTime() >= trace(sp).exposedUntil;
    }

    /** ¿No le llega NADA de {@code target} a quien mira? Única pregunta de Ki Sense, escáner y rastreo. */
    public static boolean hiddenFrom(Entity target, ServerPlayer viewer) {
        return target instanceof ServerPlayer sp && calm(sp) && !SkillTree.hasGodKi(viewer);
    }

    private static void expose(ServerPlayer sp) { trace(sp).exposedUntil = sp.level().getGameTime() + EXPOSED_TICKS; }

    /** Cargar ki, transformarse o ejecutar una técnica se siente aunque no acierte a nadie. Bloquear no. */
    private static boolean loud(ServerPlayer sp) {
        ActionType now = ActionStateServer.get(sp).type();
        return PlayerStatsAttachment.get(sp).isChargingKi() || now != ActionType.NONE && now != ActionType.BLOCK;
    }

    // ── Progreso ─────────────────────────────────────────────────────────────

    /** Después de cualquiera que cancele: un golpe parado o esquivado también es pelear (y también delata). */
    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void onAttack(LivingIncomingDamageEvent e) {
        Entity attacker = e.getSource().getEntity();
        LivingEntity victim = e.getEntity();
        if (attacker == null || attacker == victim || victim.level().isClientSide()) return;
        long now = victim.level().getGameTime();
        if (attacker instanceof ServerPlayer sp) {
            expose(sp);
            if (teaches(sp, victim)) trace(sp).given = now;
        }
        if (victim instanceof ServerPlayer sp && teaches(sp, attacker)) trace(sp).taken = now;
    }

    private static boolean teaches(ServerPlayer sp, Entity rival) {
        if (!wearing(sp) || !(rival instanceof LivingEntity le) || !(OverlayMetersSystem.teaches(rival) || BossFight.isBoss(le))) return false;
        var stats = ZenkaiStats.of(le);
        return stats != null && stats.getPowerLevel() >= BossFight.currentStrength(sp) * MIN_RIVAL;
    }

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        if (of(PlayerStatsAttachment.get(sp)) >= CALM && loud(sp)) expose(sp);
        if (sp.level().getGameTime() % 20 == 0) second(sp);
    }

    /** Un segundo de progreso. Público para los gametests. */
    public static void second(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return;
        if (!att.flags().hasDivineDominion()) seed(sp, att);
        long now = sp.level().getGameTime();
        Trace t = trace(sp);
        if (!wearing(sp) || now - t.given > EXCHANGE_TICKS || now - t.taken > EXCHANGE_TICKS) return;
        gain(sp, PER_MINUTE / 60.0 * MasteryTicker.releaseFactor(att) * (MasterSparring.active(sp) ? SPARRING_FACTOR : 1.0));
    }

    private static void gain(ServerPlayer sp, double amount) {
        PlayerStateFlags f = PlayerStatsAttachment.get(sp).flags();
        double before = f.getDivineDominion();
        if (amount <= 0.0 || before >= MASTERED) return;
        f.setDivineDominion(before + amount);
        double after = f.getDivineDominion();
        for (double step : new double[]{QUICK, CALM, MASTERED}) {
            if (before < step && after >= step) NoticePacket.sendGood(sp, Component.translatable("messages.zenkai.divine_dominion." + (int) step));
        }
        // Es dato de menú: basta con mandarlo cuando cambia la décima que se enseña.
        if ((int) (before * 10) != (int) (after * 10)) PlayerLifeCycle.sync(sp);
    }

    /** Partida de antes de que existiera el Dominio: se le reconoce parte de lo que ya dominaba sus formas divinas. */
    private static void seed(ServerPlayer sp, PlayerStatsAttachment att) {
        double best = 0.0;
        if (SkillTree.hasGodKi(sp)) {
            PlayerFormAttachment forms = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
            for (FormDef d : FormDef.all()) if (isDivine(d.id())) best = Math.max(best, forms.getFormMastery(d.id()));
        }
        att.flags().setDivineDominion(Math.min(SEED_CAP, best * SEED_FACTOR));
        PlayerLifeCycle.sync(sp);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) { TRACES.remove(e.getEntity().getUUID()); }
}
