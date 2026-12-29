package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.api.event.TPGainedEvent;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.content.entity.namek.NamekianWarriorEntity;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.FormGlimpse;
import com.hmc.zenkai.util.ZenkaiNumbers;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.bus.api.SubscribeEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Fusión namekiana (Parte 1 de razas, fase 3): un Namekiano se funde con OTRO namekiano y se lleva su fuerza, como un Zenkai grande.
 * Sin tope de fusiones (como la absorción permanente del Majin), pero UNA sola por donante y con enfriamiento.
 * Se aprende en el nodo «Fusión namekiana» del árbol (skill {@code namek_fusion}); cada grado acorta el enfriamiento.
 *  - Gesto: Mayús + clic derecho con la mano vacía MANTENIDO sobre el donante ({@link #CHANNEL_TICKS}); el juego repite el clic cada
 *    pocos ticks y cada repetición avanza la carga, así que no hace falta nada del cliente. Soltar (o apartarse) la reinicia.
 *  - Donante: un namekiano NPC (aldeano o guerrero), o un jugador Namekiano que CONSIENTE haciendo el mismo gesto sobre quien se
 *    funde mientras este carga. Como en el canon, el NPC sin oficio DESAPARECE; los que tienen oficio (para no vaciar las aldeas)
 *    y los jugadores no pierden nada.
 *  - Recompensa: TP (en puntos de atributo, como el Zenkai del Saiyan) que crecen con el PL del donante frente al propio, y la
 *    PRIMERA fusión abre un vistazo del Súper Namekiano (FormGlimpse, vía «fusion») con el descuento del descubrimiento. Solo una vez:
 *    las siguientes fusiones dan TP pero no vuelven a prestar la forma.
 * Naranja no sale de aquí: sigue por maestría o por el deseo.
 */
public final class NamekFusion {
    private NamekFusion() {}

    /** Ticks de carga (3 s) y hueco máximo entre dos repeticiones del clic mantenido antes de contar la carga como soltada. */
    public static final int CHANNEL_TICKS = 60;
    public static final String SKILL = "namek_fusion";
    /** Enfriamiento en minutos por grado (I, II, III). */
    public static final int[] COOLDOWN_MINUTES = {60, 40, 20};
    static final int GAP_TICKS = 8;
    /** Los puntos de un Zenkai normal se multiplican por esto, y por cuánto más fuerte es el donante (acotado). */
    static final double POINTS_FACTOR = 3.0;
    static final double RATIO_MIN = 0.25, RATIO_MAX = 4.0;
    /** Fusión FORZADA (jugador malvado con un NPC herido): vida máxima de la que se puede forzar, más TP, y alineamiento que se mueve. */
    public static final double FORCE_BELOW_HEALTH = 0.25;
    static final double FORCED_MULT = 1.5;
    static final int ALIGN_FORCED = -15, ALIGN_WILLING = 2;

    private record Channel(UUID target, long start, long last) {}
    /** Quién tiene puesto un gesto: la clave es quien se funde. */
    private record Gesture(UUID player, LivingEntity donor) {}
    private static final Map<UUID, Gesture> GESTURES = new HashMap<>();
    private static final Map<UUID, Channel> CHANNELS = new HashMap<>();

    public static void forget(UUID player) {
        CHANNELS.remove(player);
        GESTURES.remove(player);
    }

    public static int grade(net.minecraft.world.entity.player.Player p) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(p);
        return att.getRace() == Race.NAMEKIAN ? Math.min(COOLDOWN_MINUTES.length, att.skills().level(SKILL)) : 0;
    }

    /** Ticks que faltan para poder fundirse otra vez (0 = ya). El cliente pasa su propio tick de juego. */
    public static long cooldownLeft(net.minecraft.world.entity.player.Player p, long now) {
        long at = PlayerStatsAttachment.get(p).flags().getFusedAt();
        int grade = grade(p);
        if (at <= 0 || grade <= 0) return 0;
        long wait = COOLDOWN_MINUTES[grade - 1] * 60L * 20L;   // del grado de AHORA: mejorar la skill acorta la espera en curso
        return Math.max(0L, Math.min(wait, at + wait - now));
    }

    private static long clock(ServerPlayer p) { return p.server.overworld().getGameTime(); }

    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        forget(e.getEntity().getUUID());
    }

    /** Puntos de atributo que da fundirse con un donante de este PL a un jugador de este PL (el Zenkai del Saiyan es la base). */
    public static int pointsFor(int zenkaiPoints, long donorPl, long ownPl) {
        double ratio = Math.max(RATIO_MIN, Math.min(RATIO_MAX, donorPl / (double) Math.max(1L, ownPl)));
        return Math.max(1, (int) Math.round(zenkaiPoints * POINTS_FACTOR * ratio));
    }

    private static boolean isNamekian(ServerPlayer p) {
        PlayerStatsAttachment a = PlayerStatsAttachment.get(p);
        return a.isRaceChosen() && a.getRace() == Race.NAMEKIAN;
    }

    private static boolean isDonor(net.minecraft.world.entity.Entity e) {
        return e instanceof NamekianEntity || e instanceof NamekianWarriorEntity
                || (e instanceof ServerPlayer sp && isNamekian(sp));
    }

    @SubscribeEvent
    public static void onInteract(PlayerInteractEvent.EntityInteract e) {
        if (e.getLevel().isClientSide() || e.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(e.getEntity() instanceof ServerPlayer sp) || !sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty()) return;
        if (!(e.getTarget() instanceof LivingEntity target) || target == sp || !target.isAlive() || !isDonor(target)) return;
        if (!isNamekian(sp)) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (att.flags().isDowned()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        String donorKey = target.getUUID().toString();
        if (att.flags().hasFusedWith(donorKey)) {
            sp.displayClientMessage(Component.translatable("message.zenkai.fusion.already", target.getDisplayName())
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }

        if (grade(sp) <= 0) {
            sp.displayClientMessage(Component.translatable("message.zenkai.fusion.unlearned").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long left = cooldownLeft(sp, clock(sp));
        if (left > 0) {
            sp.displayClientMessage(Component.translatable("message.zenkai.fusion.cooldown", clockText(left))
                    .withStyle(ChatFormatting.GRAY), true);
            return;
        }

        // Un jugador malvado solo puede fundirse con un NPC por la fuerza, y solo si está herido de gravedad.
        boolean forced = !(target instanceof ServerPlayer) && com.hmc.zenkai.feature.alignment.AlignmentFearGoals.isEvilPlayer(sp);
        if (forced && target.getHealth() > target.getMaxHealth() * FORCE_BELOW_HEALTH) {
            sp.displayClientMessage(Component.translatable("message.zenkai.fusion.resists", target.getDisplayName())
                    .withStyle(ChatFormatting.DARK_RED), true);
            return;
        }

        long now = sp.level().getGameTime();
        Channel ch = CHANNELS.get(sp.getUUID());
        if (ch == null || !ch.target().equals(target.getUUID()) || now - ch.last() > GAP_TICKS) ch = new Channel(target.getUUID(), now, now);
        else ch = new Channel(ch.target(), ch.start(), now);
        CHANNELS.put(sp.getUUID(), ch);
        startGesture(sp, target, forced);

        long done = now - ch.start();
        if (done < CHANNEL_TICKS) {
            int pct = (int) Math.min(99, done * 100 / CHANNEL_TICKS);
            Component msg = Component.translatable("message.zenkai.fusion.progress", target.getDisplayName(), pct)
                    .withStyle(ChatFormatting.GREEN);
            sp.displayClientMessage(msg, true);
            if (done % 10 == 0 && sp.level() instanceof ServerLevel lv) {
                lv.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getY() + target.getBbHeight() * 0.6, target.getZ(), 6, 0.4, 0.5, 0.4, 0.02);
            }
            return;
        }
        // Un jugador donante tiene que estar haciendo AHORA el mismo gesto sobre quien se funde.
        if (target instanceof ServerPlayer other && !consents(other, sp, now)) {
            sp.displayClientMessage(Component.translatable("message.zenkai.fusion.waiting", other.getDisplayName())
                    .withStyle(ChatFormatting.YELLOW), true);
            other.displayClientMessage(Component.translatable("message.zenkai.fusion.waiting", sp.getDisplayName())
                    .withStyle(ChatFormatting.YELLOW), true);
            CHANNELS.put(sp.getUUID(), new Channel(target.getUUID(), now - CHANNEL_TICKS, now));   // se queda lista, esperando
            return;
        }
        CHANNELS.remove(sp.getUUID());
        stopGesture(sp);
        fuse(sp, target, forced);
    }

    /** Recibir daño corta la carga: no se puede fundir a medio golpe (ni con un guerrero que te ataca). */
    @SubscribeEvent
    public static void onHurt(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || e.getNewDamage() <= 0f) return;
        if (CHANNELS.remove(sp.getUUID()) != null) {
            stopGesture(sp);
            sp.displayClientMessage(Component.translatable("message.zenkai.fusion.cancelled").withStyle(ChatFormatting.RED), true);
        }
    }

    /** Soltar el clic no avisa: si dejan de llegar repeticiones, el gesto se quita. Mientras dura, la luz del donante pasa a quien se funde. */
    @SubscribeEvent
    public static void onTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        Gesture g = GESTURES.get(sp.getUUID());
        if (g == null) return;
        Channel ch = CHANNELS.get(sp.getUUID());
        if (ch == null || sp.level().getGameTime() - ch.last() > GAP_TICKS || !g.donor().isAlive()) {
            CHANNELS.remove(sp.getUUID());
            stopGesture(sp);
            return;
        }
        if (g.donor() instanceof net.minecraft.world.entity.Mob mob) {
            mob.getNavigation().stop();
            mob.getLookControl().setLookAt(sp, 30f, 30f);
        }
        if (sp.tickCount % 3 == 0 && sp.level() instanceof ServerLevel lv) {
            var from = g.donor().position().add(0, g.donor().getBbHeight() * 0.65, 0);
            var to = sp.position().add(0, sp.getBbHeight() * 0.65, 0);
            for (double t = 0.15; t < 1.0; t += 0.2) {
                var at = from.lerp(to, t);
                lv.sendParticles(ParticleTypes.END_ROD, at.x, at.y, at.z, 1, 0.08, 0.08, 0.08, 0.01);
            }
        }
    }

    private static void startGesture(ServerPlayer sp, LivingEntity donor, boolean forced) {
        Gesture old = GESTURES.get(sp.getUUID());
        if (old != null && old.donor() == donor) return;
        stopGesture(sp);
        GESTURES.put(sp.getUUID(), new Gesture(sp.getUUID(), donor));
        send(sp, forced ? NamekFusionAnimPacket.FORCED : NamekFusionAnimPacket.GIVE);
        if (forced) return;   // a la fuerza nadie pone la mano
        if (donor instanceof ServerPlayer other) send(other, NamekFusionAnimPacket.RECEIVE);
        else if (donor instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob mob) mob.triggerAnim(com.hmc.zenkai.content.entity.ZenkaiDefaultMob.PHYS_CONTROLLER, "fusion_receive");
        else if (donor instanceof NamekianEntity villager) villager.triggerAnim("Fusion", "fusion_receive");
    }

    private static void stopGesture(ServerPlayer sp) {
        Gesture g = GESTURES.remove(sp.getUUID());
        if (g == null) return;
        send(sp, NamekFusionAnimPacket.STOP);
        LivingEntity donor = g.donor();
        if (donor instanceof ServerPlayer other) send(other, NamekFusionAnimPacket.STOP);
        else if (donor instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob mob) mob.stopTriggeredAnim(com.hmc.zenkai.content.entity.ZenkaiDefaultMob.PHYS_CONTROLLER, "fusion_receive");
        else if (donor instanceof NamekianEntity villager) villager.stopTriggeredAnim("Fusion", "fusion_receive");
    }

    private static void send(ServerPlayer p, int gesture) {
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayersTrackingEntityAndSelf(p, new NamekFusionAnimPacket(p.getId(), gesture));
    }

    /** Guerreros y aldeanos sin oficio se van con la fusión; quien tiene oficio se queda. */
    private static boolean vanishes(LivingEntity donor) {
        return donor instanceof NamekianWarriorEntity
                || (donor instanceof NamekianEntity n && n.getSyncedJob() == com.hmc.zenkai.content.entity.namek.NamekianJob.NONE);
    }

    private static void vanish(LivingEntity donor) {
        if (donor.level() instanceof ServerLevel lv) {
            lv.sendParticles(ParticleTypes.END_ROD, donor.getX(), donor.getY() + donor.getBbHeight() * 0.5, donor.getZ(), 60, 0.3, 0.8, 0.3, 0.05);
        }
        donor.discard();
    }

    /** mm:ss de un resto en ticks, redondeando el segundo hacia arriba. */
    public static String clockText(long ticks) {
        long s = (ticks + 19) / 20;
        return String.format(java.util.Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static boolean consents(ServerPlayer donor, ServerPlayer fuser, long now) {
        Channel c = CHANNELS.get(donor.getUUID());
        return c != null && c.target().equals(fuser.getUUID()) && now - c.last() <= GAP_TICKS + 2;
    }

    /**
     * La fusión en sí (sin gesto: lo llaman el evento y las pruebas). Devuelve los puntos de atributo ganados, o 0 si no se pudo
     * (no es namekiano o ya se fundió con ese donante).
     */
    public static int fuse(ServerPlayer sp, LivingEntity donor) { return fuse(sp, donor, false); }

    /**
     * Con {@code forced} el donante MUERE (su vida va al jugador: ×{@value #FORCED_MULT} de puntos) y el alineamiento baja; la fusión de buena
     * voluntad no le cuesta nada al donante y sube un poco el alineamiento (solo con NPC: entre jugadores no se toca).
     */
    public static int fuse(ServerPlayer sp, LivingEntity donor, boolean forced) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        PlayerStateFlags flags = att.flags();
        String key = donor.getUUID().toString();
        int grade = grade(sp);
        if (grade <= 0 || flags.hasFusedWith(key) || cooldownLeft(sp, clock(sp)) > 0) return 0;

        int points = pointsFor(RacePassives.zenkaiPoints(sp), MajinAbsorption.powerLevelOf(donor), Math.max(1L, att.getPowerLevel()));
        if (forced) points = (int) Math.round(points * FORCED_MULT);
        boolean first = flags.fusionCount() == 0;
        flags.addFusionDonor(key);
        flags.setFusedAt(Math.max(1L, clock(sp)));

        var event = new TPGainedEvent(sp, "namek_fusion", att.tpForPoints(points));
        NeoForge.EVENT_BUS.post(event);
        int tp = event.isCanceled() ? 0 : Math.max(0, event.amount());
        if (tp > 0) att.addTP(tp);
        sp.displayClientMessage(Component.translatable("message.zenkai.fusion.done", donor.getDisplayName(),
                ZenkaiNumbers.screen((long) tp), ZenkaiNumbers.screen((long) points)), false);

        if (sp.level() instanceof ServerLevel lv) {
            lv.sendParticles(ParticleTypes.END_ROD, sp.getX(), sp.getY() + 1.0, sp.getZ(), 40, 0.5, 0.8, 0.5, 0.1);
            lv.playSound(null, sp.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0f, 1.2f);
        }
        // El vistazo del Súper Namekiano se abre UNA sola vez en la vida (descubrirlo es único): una fusión posterior no lo repite,
        // lo haya comprado o no. Si lo descubrió por otra vía (mantener transformar, furia), la fusión tampoco lo abre.
        if (first && !flags.isDiscovered(SUPER.toString())) FormGlimpse.grant(sp, SUPER, false);
        if (!(donor instanceof ServerPlayer)) {
            com.hmc.zenkai.feature.alignment.AlignmentManager.change(sp, forced ? ALIGN_FORCED : ALIGN_WILLING, "namek_fusion");
        }
        if (forced && !(donor instanceof ServerPlayer)) donor.hurt(sp.damageSources().playerAttack(sp), Float.MAX_VALUE);
        if (!forced && vanishes(donor)) vanish(donor);
        PlayerLifeCycle.sync(sp);
        return points;
    }

    public static final ResourceLocation SUPER = ResourceLocation.fromNamespaceAndPath("zenkai", "namek_super");
}
