package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.technique.CandyBeamEntity;
import com.hmc.zenkai.content.item.MajinCandyItem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.body.BodyCatalog;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.registry.ModDamageTypes;
import com.hmc.zenkai.registry.ModDataComponents;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModParticles;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rayo de caramelo del Majin ({@code PhysicalTechnique.CANDY_BEAM}, nodo del árbol tras la Absorción). Es un rayo
 * instantáneo. A quien cumple la regla de la Absorción ({@link MajinAbsorption#refusal}, mismos vetos; jefes nunca) lo
 * paraliza {@link #TURN_TICKS} ticks mientras se vuelve dulce y después muere dejando de 1 a 4 dulces ({@link #sweetsFrom}):
 * chocolate si su especie es fuerte ({@link #isChocolate}) o caramelo. Depende de la ESPECIE y no del poder del Majin: antes, al
 * hacerse fuerte, casi cualquier presa daba solo un caramelo. A los demás solo les hace daño de ki, sin parálisis.
 *
 * La conversión se corta si al Majin lo golpean, lo aturden o lo derriban, o si la presa se zafa (Evasiva).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MajinCandyBeam {
    private MajinCandyBeam() {}

    private static final double KI_COST_PCT = 10.0;
    private static final int PINK = 0xFF6EBE;
    private static final int CHOCOLATE = 0x8A5028;
    /** Cuánto dura la conversión (el cliente encoge y tiñe en el mismo plazo, CandyTurnPacket). */
    public static final int TURN_TICKS = 20;
    /** Puntos de catálogo desde los que una especie da chocolate (husk, enderman, gólem; no un zombi ni una vaca). */
    private static final int CHOCOLATE_POINTS = 3;

    /** ¿Esta especie se vuelve chocolate (la mejor comida)? */
    public static boolean isChocolate(EntityType<?> type) {
        return MajinCatalog.pointsOf(type) >= CHOCOLATE_POINTS;
    }

    /** Dulces que deja una especie según su vida base: gallina 1, vaca o zombi 2, enderman 3, devastador 4. */
    public static int sweetsFrom(EntityType<?> type) {
        double health = MajinCatalog.baseHealth(type);
        return health >= 100 ? 4 : health >= 30 ? 3 : health >= 10 ? 2 : 1;
    }
    /** Fracción del Body que, perdida de un tick a otro, cuenta como «golpearon al Majin». */
    private static final double BREAK_HIT = 0.01;

    private static final class Turn {
        final ServerPlayer caster;
        final LivingEntity victim;
        /** Un jugador con stun.affect_players apagado no queda sujeto: ahí no se puede leer «se zafó» del aturdimiento. */
        final boolean held;
        int left = TURN_TICKS;
        int lastBody;

        Turn(ServerPlayer caster, LivingEntity victim, boolean held) {
            this.caster = caster;
            this.victim = victim;
            this.held = held;
            this.lastBody = PlayerStatsAttachment.get(caster).getBody();
        }
    }

    private static final Map<UUID, Turn> TURNS = new ConcurrentHashMap<>();

    public static boolean isTurning(LivingEntity e) {
        return TURNS.containsKey(e.getUUID());
    }

    static int kiCost(PlayerStatsAttachment att) {
        return (int) Math.round(att.getEnergyMax() * KI_COST_PCT / 100.0);
    }

    /** Comprobación previa (PhysicalCombatServer.checkStart): ser Majin y tener el ki, antes de gastar nada. */
    public static boolean canCast(ServerPlayer sp) {
        if (!ServerConfig.majinAbsorbEnabled()) return false;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        if (!att.isRaceChosen()) return false;
        if (att.getRace() != Race.MAJIN) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.absorb.not_majin"), true);
            return false;
        }
        if (att.getEnergy() < kiCost(att)) {
            sp.displayClientMessage(Component.translatable("messages.zenkai.absorb.no_ki"), true);
            return false;
        }
        return true;
    }

    /** {@code damage}: lo que recibe quien no se puede convertir (lo calcula PhysicalCombatServer con el poder de ki). */
    public static void cast(ServerPlayer sp, double damage, double reach) {
        if (!canCast(sp)) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.consumeEnergy(kiCost(att));
        ServerLevel level = sp.serverLevel();

        Vec3 eye = sp.getEyePosition();
        Vec3 far = eye.add(sp.getLookAngle().scale(PhysicalTechnique.CANDY_BEAM.range() * reach));
        Vec3 end = level.clip(new ClipContext(eye, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, sp)).getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, sp, eye, end, new AABB(eye, end).inflate(1.0),
                e -> e instanceof LivingEntity l && l.isAlive() && !l.isSpectator(), 0.35f);
        Vec3 stop = hit == null ? end : hit.getEntity().getBoundingBox().getCenter();

        // Se ve salir del apéndice, aunque la puntería sea la de los ojos.
        CandyBeamEntity.spawn(level, beamOrigin(sp), stop, PINK);
        level.sendParticles(ModParticles.spark(PINK, 0.6f), stop.x, stop.y, stop.z, 24, 0.3, 0.4, 0.3, 0.02);
        level.playSound(null, sp.blockPosition(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 1.0f, 1.6f);
        if (hit != null) strike(sp, (LivingEntity) hit.getEntity(), damage);
        PlayerLifeCycle.sync(sp);
    }

    /**
     * Punta del apéndice arqueado con la cabeza agachada de la pose de disparo (o la coronilla si la cabeza elegida no
     * tiene apéndice). Aproximado: el servidor no tiene los huesos.
     */
    private static Vec3 beamOrigin(ServerPlayer sp) {
        String head = BodyCatalog.resolve(Race.MAJIN, BodyCatalog.HEAD,
                PlayerVisualAttachment.get(sp).getBodyOptions().get(BodyCatalog.HEAD));
        boolean appendage = "antenna".equals(head) || "tail".equals(head);
        // Medido de perfil con capturas (arnés majincast).
        double forward = !appendage ? 0.6 : "tail".equals(head) ? 1.2 : 1.05;
        double up = appendage ? 1.55 : 1.6;
        if (sp.isCrouching()) up -= 0.3;
        Vec3 front = Vec3.directionFromRotation(0, sp.getYRot());
        return sp.position().add(0, up, 0).add(front.scale(forward));
    }

    /** El rayo tocó a {@code target}. @return true si empezó a convertirlo; si no, le hace daño. */
    public static boolean strike(ServerPlayer sp, LivingEntity target, double damage) {
        if (isTurning(target)) return false;
        boolean boss = MajinCatalog.isBoss(target.getType());
        if (boss || !MajinAbsorption.tryCatch(sp, target)) {
            PhysicalCombatServer.techniqueHit(sp, target, damage, PhysicalTechnique.CANDY_BEAM, ModDamageTypes.CANDY_BEAM);
            return false;
        }
        StunState.hold(target, TURN_TICKS + 2);
        TURNS.put(target.getUUID(), new Turn(sp, target, StunState.isStunned(target)));
        show(target, TURN_TICKS);
        sp.serverLevel().playSound(null, target.blockPosition(), SoundEvents.HONEY_BLOCK_PLACE, SoundSource.PLAYERS, 1.0f, 0.8f);
        return true;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        for (Turn t : TURNS.values()) tick(t);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent e) {
        TURNS.clear();
    }

    private static void tick(Turn t) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(t.caster);
        int body = att.getBody();
        boolean lost = t.caster.isRemoved() || !t.caster.isAlive() || t.victim.isRemoved() || !t.victim.isAlive()
                || t.victim.level() != t.caster.level() || (t.held && !StunState.isStunned(t.victim))
                || att.flags().isDowned() || StunState.isStunned(t.caster)
                || t.lastBody - body >= Math.max(1.0, att.getBodyMax() * BREAK_HIT);
        t.lastBody = body;
        if (lost) {
            TURNS.remove(t.victim.getUUID());
            StunState.release(t.victim, false);
            show(t.victim, 0);
            t.caster.displayClientMessage(Component.translatable("messages.zenkai.candy.broken"), true);
            return;
        }
        if (--t.left > 0) {
            if (t.left % 3 == 0) puff(t.victim, 4);
            return;
        }
        finish(t);
    }

    /** La presa termina de volverse dulce: muere y cae el chocolate o el caramelo donde estaba. */
    private static void finish(Turn t) {
        // Fuera de la lista ANTES de matar: mientras está en ella no le entra ningún daño (MajinAbsorption).
        TURNS.remove(t.victim.getUUID());
        StunState.release(t.victim, false);
        ServerLevel level = t.caster.serverLevel();
        Vec3 at = t.victim.position().add(0, t.victim.getBbHeight() * 0.5, 0);
        puff(t.victim, 24);
        MajinAbsorption.Prey prey = MajinAbsorption.consume(t.caster, t.victim);
        show(t.victim, 0);
        if (prey == null) return;
        // Sin cadáver que se desplome: lo que queda de una criatura es el dulce.
        if (!(t.victim instanceof Player)) t.victim.discard();

        ItemStack sweet = new ItemStack(isChocolate(prey.type()) ? ModItems.MAJIN_CHOCOLATE.get() : ModItems.MAJIN_CANDY.get(),
                sweetsFrom(prey.type()));
        PreySweet data = new PreySweet(prey.type(), prey.powerLevel(), t.caster.getUUID(), prey.race());
        if (MajinCandyItem.worthKeeping(t.caster, data)) sweet.set(ModDataComponents.PREY_SWEET.get(), data);
        ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, sweet);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 1.0f, 0.6f);
    }

    private static void puff(LivingEntity e, int count) {
        if (!(e.level() instanceof ServerLevel level)) return;
        level.sendParticles(ModParticles.spark(CHOCOLATE, 0.6f), e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(),
                count, e.getBbWidth() * 0.4, e.getBbHeight() * 0.3, e.getBbWidth() * 0.4, 0.01);
    }

    private static void show(LivingEntity target, int ticks) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(target, new CandyTurnPacket(target.getId(), ticks));
    }
}
