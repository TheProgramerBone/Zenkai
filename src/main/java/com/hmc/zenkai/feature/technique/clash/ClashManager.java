package com.hmc.zenkai.feature.technique.clash;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.technique.ClashOrbEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.feature.action.ActionResolver;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModParticles;
import com.hmc.zenkai.util.MinigameClock;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Choque de haces. Detecta el cruce de dos proyectiles de ki de dueños distintos, los retiene en
 * el punto medio, deja inmóviles a los participantes (ActionType.CLASH) y lleva el minijuego de
 * temporización: una barra 0-1000 cuyo cursor sube y baja (ClashRules) y que cada uno detiene
 * UNA vez. Gana el valor más alto; el haz ganador absorbe al perdedor y SALE DE NUEVO hacia él,
 * con el daño de los dos sumado, más lento y telegrafiado. El perdedor queda libre en ese
 * momento: puede bloquear, parar o esquivarlo (p. ej. con Transmisión Instantánea) — no recibe el
 * golpe de una sola vez.
 *
 * EQUIPOS (choque por equipos, ver .claude/docs/combate/combate-y-muerte.md): el choque son
 * dos {@link Side}, cada uno con 1..N {@link Participant}. El primero de cada lado es el LÍDER —
 * quien disparó el haz original: su proyectil es el que se retiene, se relanza o se disipa, y es
 * el blanco del golpe de vuelta si su lado pierde. La puntuación de un lado es la suma de sus
 * miembros con el multiplicador del equipo pequeño, contando solo a los ayudantes que le convienen
 * (ClashRules.teamScores: un ayudante nunca resta). Un 1 contra 1 es el cursor de cada uno.
 *
 * UNIRSE ({@link #join}): un jugador que apunta a un luchador y hace clic derecho entra en su lado, paga el ki de la técnica de
 * su posición seleccionada y aporta su daño. Si llega con una ronda en marcha, juega desde la siguiente.
 *
 * A EMPUJONES (2026-12-22): {@link ClashRules#ROUNDS} rondas; al cerrar cada una el punto de choque ({@link Clash#ground}) avanza
 * hacia quien sacó menos y todos lo ven. Lo mueven además la remontada ({@link #comeback}) y los golpes de quien está fuera
 * ({@link #outsideHit}). Durante una ronda nadie sabe qué ha marcado el otro.
 *
 * Es autoritativo del servidor. El cliente solo recibe qué pintar (ClashStartPacket, ClashRoundPacket, ClashRosterPacket,
 * ClashResultPacket) y manda "pulsé" (ClashPressPacket); el valor lo calcula este lado.
 *
 * RELOJ: la barra corre en tiempo real (MinigameClock), no en ticks de juego, para que con el servidor lento la aguja no
 * salte. Lo que no es la barra (chispas, enseñar cifras) sigue en ticks.
 *
 * Fases: CONTACT (haces quietos, esfera creciendo; también la pausa entre rondas, en la que se ve el empujón) -> MINIGAME ->
 * otra ronda o RESOLVE (se enseñan las cifras) -> fin (se sueltan los participantes y sale el haz reforzado).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class ClashManager {
    private ClashManager() {}

    // Ticks entre el cruce y el inicio de la barra (esfera creciendo, haces quietos): clash.contact_ticks.
    // Ticks que se enseñan las cifras antes de soltar el golpe de vuelta: clash.resolve_ticks.
    /** Cuánto se separan los dos haces del punto medio para que se vean tocándose. */
    private static final double TOUCH_GAP = 0.35;

    private enum Phase { CONTACT, MINIGAME, RESOLVE }

    /** Un jugador o mob dentro del choque. */
    private static final class Participant {
        final UUID uuid;
        /** Su haz: el retenido para el líder; el ALIMENTADOR (KiProjectileEntity.markClashFeeder)
         *  para quien se une — vuela de sus manos a la esfera y ahí se retiene. */
        UUID proj;
        /** Fase de su barra en la ronda actual. */
        float seed;
        final double damage;
        final boolean wasNoAi;
        /** Color de su ki, para el HUD. */
        final int rgb;
        /** Primera ronda que juega (quien entra con una en marcha espera a la siguiente). */
        int joinRound;
        /** Slot de la técnica con la que entró, para devolver su recarga si gana; -1 = un mob. */
        int techSlot = -1;
        double mobPress = -1;
        boolean pressed;
        /** Ya perdió (ver resolve): tiene las manos libres para la guardia, el parry o el teletransporte, pero sigue PLANTED. */
        boolean freed;
        double cursor;
        /** ¿Entró en la suma de su equipo? (un ayudante flojo se deja fuera en vez de restar). */
        boolean counted = true;
        /** Dónde quedó plantado: el servidor lo devuelve ahí si su cliente intenta andar. */
        Vec3 anchor;
        /** Posición del tick anterior, para no reenviar la velocidad a quien no se ha movido. */
        Vec3 lastPos;
        /** Hueco del ayudante junto a su líder (1 derecha, 2 izquierda); 0 = líder o quien entró desde donde estaba. */
        int slot;

        Participant(LivingEntity e, KiProjectileEntity proj, double damage, int rgb, int joinRound) {
            this.rgb = rgb;
            this.uuid = e.getUUID();
            this.proj = proj != null ? proj.getUUID() : null;
            this.damage = damage;
            this.wasNoAi = e instanceof Mob m && m.isNoAi();
            this.anchor = e.position();
            this.joinRound = joinRound;
            this.techSlot = proj != null ? proj.techSlot() : -1;
        }
    }

    /** Un lado del choque. members.get(0) es el líder. */
    private static final class Side {
        final List<Participant> members = new ArrayList<>();

        /** Ya gastó su remontada (una por lado, no por miembro: si no, tres amigos remontaban tres veces). */
        boolean comebackUsed;
        /** Terreno que le han quitado ya los golpes de fuera. */
        double hitLost;

        Participant lead() { return members.get(0); }

        /** Lo que este lado pone en el haz de vuelta: el líder entero y cada ayudante a la mitad. */
        double returnDamage() {
            return ClashRules.teamDamage(members.stream().mapToDouble(p -> p.damage).toArray());
        }
    }

    private static final class Clash {
        final int id;
        final ResourceKey<Level> dim;
        final Side a = new Side(), b = new Side();
        /** Donde se cruzaron los haces, y donde está el punto de choque AHORA (lo empuja {@link #slide}). */
        final Vec3 mid;
        Vec3 at;
        /** Pecho de cada líder al empezar: los extremos del recorrido. */
        Vec3 endA = Vec3.ZERO, endB = Vec3.ZERO;
        /** Terreno, de -1 (gana B) a 1 (gana A), y el que se está dibujando, que lo persigue. */
        double ground, shown;
        int round;
        /** Puntos de la última ronda, por cabeza y con la potencia incluida. */
        double scoreA, scoreB;
        final java.util.Random rng;
        /** Dónde estaba el LÍDER perdedor cuando salió «YOU LOSE»: hacia ahí sale el haz si se fue (teletransporte, desconexión). */
        Vec3 loserAim;
        final long created;
        final ClashRules.Params params;

        Phase phase = Phase.CONTACT;
        /** Inicio (MinigameClock) de la barra de la ronda actual. */
        double roundStart;
        /** Si la última lista enviada decía que aún se puede entrar. */
        boolean joinShown = true;
        /** Multiplicadores y bonus de la última ronda cerrada. */
        double multA = 1.0, multB = 1.0, bonusA, bonusB;
        long resolveStart;
        ClashRules.Outcome outcome = ClashRules.Outcome.TIE;
        /** Lado cuyo líder abandonó (se desconectó o se fue): pierde sin contar puntos. */
        Side forfeit;
        /** Esfera de choque en el mundo (ClashOrbEntity); null si no se pudo crear. */
        UUID orb;
        /** Del punto medio hacia el haz A (unitario) y diámetro base de cada mitad de la esfera
         *  (el de la cabeza del haz de cada líder); crece con los miembros (rosterChanged). */
        Vec3 axisToA = new Vec3(0, 0, 1);
        float lobeA = 1.5f, lobeB = 1.5f;

        Clash(int id, ResourceKey<Level> dim, Vec3 mid, long now, ClashRules.Params params, long seed) {
            this.rng = new java.util.Random(seed);
            this.at = mid;
            this.id = id;
            this.dim = dim;
            this.mid = mid;
            this.created = now;
            this.params = params;
            this.roundStart = MinigameClock.now() + ServerConfig.clashContactTicks();
        }

        Side sideOf(UUID u) {
            for (Participant p : a.members) if (p.uuid.equals(u)) return a;
            for (Participant p : b.members) if (p.uuid.equals(u)) return b;
            return null;
        }

        Participant find(UUID u) {
            for (Participant p : a.members) if (p.uuid.equals(u)) return p;
            for (Participant p : b.members) if (p.uuid.equals(u)) return p;
            return null;
        }

        Side other(Side s) { return s == a ? b : a; }

        List<Participant> all() {
            List<Participant> l = new ArrayList<>(a.members);
            l.addAll(b.members);
            return l;
        }

        /** ¿Acabó la barra de cada uno? A un jugador que no ha pulsado se le espera además su margen de ping: su último
         *  instante de barra llega aquí con retraso, y antes esa pulsación se perdía. */
        boolean over(ServerLevel lvl, double clock) {
            for (Participant p : all()) {
                if (p.pressed || p.joinRound > round) continue;
                double end = roundStart + params.duration();
                if (lvl.getEntity(p.uuid) instanceof ServerPlayer sp) end += pingGrace(sp);
                if (clock < end) return false;
            }
            return true;
        }

        boolean joinOpen() {
            return phase != Phase.RESOLVE && nextRound() < ClashRules.ROUNDS;
        }

        /** Ronda en la que entraría alguien que llegue ahora. */
        int nextRound() { return phase == Phase.CONTACT ? round : round + 1; }

        /** El terreno visto desde un lado: positivo = va ganando. */
        double groundOf(Side s) { return s == a ? ground : -ground; }
    }

    private static double pingGrace(ServerPlayer sp) {
        return MinigameClock.grace(sp, ServerConfig.clashPingGraceTicks());
    }

    private static final List<Clash> ACTIVE = new ArrayList<>();
    private static final Map<UUID, Clash> BY_OWNER = new HashMap<>();

    /**
     * Perdedores clavados en el sitio desde «YOU LOSE» hasta que les llega el haz. Van aparte del choque porque este ya no existe
     * mientras el haz vuela. Antes se les soltaba del todo y bastaba con andar: el haz salía hacia donde estaban.
     */
    private static final Map<UUID, Planted> PLANTED = new HashMap<>();

    private record Planted(ResourceKey<Level> dim, Participant who, long until) {}

    /** Ticks que el perdedor no puede moverse: enseñar el resultado más el vuelo del haz. */
    public static int loserHoldTicks() { return ServerConfig.clashResolveTicks() + RETURN_ARRIVAL_TICKS; }

    public static boolean isPlanted(UUID id) { return PLANTED.containsKey(id); }

    /** Deja de estar clavado. A un mob se le devuelve la IA que tuviera. */
    private static void unplant(MinecraftServer server, UUID id) {
        Planted p = PLANTED.remove(id);
        ServerLevel lvl = p == null ? null : server.getLevel(p.dim);
        if (lvl != null && lvl.getEntity(id) instanceof Mob m) m.setNoAi(p.who.wasNoAi);
    }

    private static void tickPlanted(MinecraftServer server) {
        for (Map.Entry<UUID, Planted> en : List.copyOf(PLANTED.entrySet())) {
            Planted p = en.getValue();
            ServerLevel lvl = server.getLevel(p.dim);
            LivingEntity e = lvl == null ? null : living(lvl, en.getKey());
            // keep() falla si se teletransportó: esa salida sigue valiendo.
            if (e == null || lvl.getGameTime() >= p.until || !keep(p.who, e)) unplant(server, en.getKey());
        }
    }

    /** Al cerrar el servidor nadie puede guardarse sin IA. */
    @SubscribeEvent
    public static void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent e) {
        MinecraftServer server = e.getServer();
        for (UUID id : List.copyOf(PLANTED.keySet())) unplant(server, id);
        for (Clash c : ACTIVE) abort(server, c, null);
        ACTIVE.clear();
        BY_OWNER.clear();
    }
    private static int nextId = 1;

    public static boolean inClash(UUID owner) { return BY_OWNER.containsKey(owner); }

    /** Id del choque en que está, o -1 (gametests). */
    public static int clashIdOf(UUID owner) {
        Clash c = BY_OWNER.get(owner);
        return c == null ? -1 : c.id;
    }

    /** ¿Está RETENIDO ahora mismo? Como {@link #inClash}, salvo el perdedor ya suelto, que vuelve a ser agarrable y aturdible. */
    public static boolean isLocked(UUID owner) {
        Clash c = BY_OWNER.get(owner);
        Participant p = c == null ? null : c.find(owner);
        return p != null && !p.freed;
    }

    /** ¿Pertenece esta esfera a un choque vivo? La esfera se borra sola si no (ClashOrbEntity.tick). */
    public static boolean ownsOrb(ClashOrbEntity orb) {
        for (Clash c : ACTIVE) if (orb.getUUID().equals(c.orb)) return true;
        return false;
    }

    // ── Detección ────────────────────────────────────────────────────────────

    /**
     * Llamado por cada proyectil en su tick (servidor), ANTES de avanzar. Si se cruza con el haz
     * de otro dueño, arranca el choque y devuelve true: el llamante no debe moverse más este tick.
     * Cuesta un getEntitiesOfClass acotado a su caja de barrido por proyectil y tick, y solo si el
     * proyectil puede chocar; los disparos que no se acercan a ningún otro salen enseguida.
     */
    public static boolean tryStart(KiProjectileEntity a) {
        if (!ServerConfig.clashEnabled() || !a.canClash()) return false;
        if (a.damage() < ServerConfig.clashMinDamage()) return false;
        if (!(a.level() instanceof ServerLevel lvl)) return false;
        if (!(a.getOwner() instanceof LivingEntity ownerA) || !ownerA.isAlive()) return false;
        if (a.techniqueType().clashMode() == ClashMode.CANCEL) return cancelBall(lvl, a, ownerA);
        if (BY_OWNER.containsKey(ownerA.getUUID())) return false;

        // Quien está agarrando o agarrado no puede quedar además retenido en un choque.
        if (grabbing(ownerA)) return false;
        if (ownerA instanceof ServerPlayer sp && joinByShot(lvl, sp, a)) return true;

        AABB sweep = a.getBoundingBox().expandTowards(a.getDeltaMovement()).inflate(3.5);
        for (KiProjectileEntity b : lvl.getEntitiesOfClass(KiProjectileEntity.class, sweep,
                p -> p != a && p.canClash())) {
            if (!(b.getOwner() instanceof LivingEntity ownerB) || !ownerB.isAlive()) continue;
            if (b.techniqueType().clashMode() == ClashMode.CANCEL) {   // el haz la atraviesa y sigue
                if (ownerB != ownerA && !protectedByParty(ownerA, ownerB) && ClashDetection.grazes(a, b)) pop(lvl, b);
                continue;
            }
            if (ownerB == ownerA || BY_OWNER.containsKey(ownerB.getUUID()) || grabbing(ownerB)) continue;
            if (b.damage() < ServerConfig.clashMinDamage()) continue;
            if (protectedByParty(ownerA, ownerB)) continue;
            if (!ClashDetection.touch(a, ownerA, b, ownerB)) continue;

            if (!mergeInto(lvl, ownerA, a, ownerB, b)) begin(lvl, ownerA, ownerB, a, b);
            return true;
        }
        return false;
    }

    /** Bola pequeña: contra otra, se anulan las dos; contra un haz, solo ella. @return true si {@code a} se deshizo */
    private static boolean cancelBall(ServerLevel lvl, KiProjectileEntity a, LivingEntity ownerA) {
        AABB sweep = a.getBoundingBox().expandTowards(a.getDeltaMovement()).inflate(3.5);
        for (KiProjectileEntity b : lvl.getEntitiesOfClass(KiProjectileEntity.class, sweep, p -> p != a && p.canClash())) {
            if (!(b.getOwner() instanceof LivingEntity ownerB) || ownerB == ownerA || protectedByParty(ownerA, ownerB)) continue;
            if (!ClashDetection.grazes(a, b)) continue;
            if (b.techniqueType().clashMode() == ClashMode.CANCEL) pop(lvl, b);
            pop(lvl, a);
            return true;
        }
        return false;
    }

    private static void pop(ServerLevel lvl, KiProjectileEntity k) {
        Vec3 c = ClashDetection.center(k);
        lvl.sendParticles(ModParticles.impact(k.rgb(), 1.0f), c.x, c.y, c.z, 1, 0.0, 0.0, 0.0, 0.0);
        lvl.playSound(null, c.x, c.y, c.z, com.hmc.zenkai.registry.ModSounds.KI_IMPACT_SMALL.get(), SoundSource.PLAYERS, 0.8f, 1.3f);
        k.clashDissipate();
    }

    private static boolean grabbing(LivingEntity e) {
        return com.hmc.zenkai.feature.technique.PhysicalCombatServer.isHeld(e)
                || e instanceof ServerPlayer sp && com.hmc.zenkai.feature.technique.PhysicalCombatServer.isHolding(sp);
    }

    // ── Entrar disparando ────────────────────────────────────────────────────

    /** A cuánto de un choque vivo se funde con él otro par de haces de los mismos dos bandos. */
    private static final double MERGE_RANGE = 8.0;

    /**
     * Disparar a la esfera cuenta como entrar (además del clic derecho): el haz ya está pagado, así que se queda como
     * alimentador de su lado. Lado: el de su party si la hay; si no, el lado desde el que dispara. Si no puede entrar
     * (lleno, tarde, contra su party) el haz sigue su camino.
     */
    private static boolean joinByShot(ServerLevel lvl, ServerPlayer sp, KiProjectileEntity k) {
        for (Clash c : ACTIVE) {
            if (!c.dim.equals(lvl.dimension()) || !c.joinOpen()) continue;
            if (!ClashDetection.reachesOrb(k, c.at, Math.max(c.lobeA, c.lobeB) * 0.5)) continue;
            Side side = bandOf(lvl, c, sp);
            if (side == null) {
                side = sp.getBoundingBox().getCenter().subtract(c.at).dot(c.axisToA) >= 0.0 ? c.a : c.b;
            }
            if (!canEnter(lvl, c, side, sp)) continue;
            enterWithShot(lvl, c, side, sp, k);
            return true;
        }
        return false;
    }

    /** Dos haces que se cruzan pegados a un choque de los mismos dos bandos se suman a él en vez de abrir otro al lado. */
    private static boolean mergeInto(ServerLevel lvl, LivingEntity ownerA, KiProjectileEntity a,
                                     LivingEntity ownerB, KiProjectileEntity b) {
        Vec3 at = ClashDetection.center(a).add(ClashDetection.center(b)).scale(0.5);
        for (Clash c : ACTIVE) {
            if (!c.dim.equals(lvl.dimension()) || !c.joinOpen() || c.at.distanceTo(at) > MERGE_RANGE) continue;
            Side sa = bandOf(lvl, c, ownerA), sb = bandOf(lvl, c, ownerB);
            if (sa == null || sb == null || sa == sb) continue;
            if (!canEnter(lvl, c, sa, ownerA) || !canEnter(lvl, c, sb, ownerB)) continue;
            enterWithShot(lvl, c, sa, ownerA, a);
            enterWithShot(lvl, c, sb, ownerB, b);
            return true;
        }
        return false;
    }

    /** El lado donde están los suyos: su party, o los mobs para un mob. Null si no tiene a nadie o tiene en los dos. */
    private static Side bandOf(ServerLevel lvl, Clash c, LivingEntity e) {
        boolean inA = hasMate(lvl, c.a, e), inB = hasMate(lvl, c.b, e);
        return inA == inB ? null : inA ? c.a : c.b;
    }

    private static boolean hasMate(ServerLevel lvl, Side s, LivingEntity e) {
        for (Participant p : s.members) {
            Entity m = lvl.getEntity(p.uuid);
            if (e instanceof ServerPlayer sp ? m instanceof ServerPlayer o && com.hmc.zenkai.feature.party.PartyService.sameParty(sp, o)
                    : m instanceof Mob) return true;
        }
        return false;
    }

    private static boolean canEnter(ServerLevel lvl, Clash c, Side side, LivingEntity e) {
        if (side.members.size() >= ServerConfig.clashTeamMaxSize()) return false;
        for (Participant p : c.other(side).members) {
            if (lvl.getEntity(p.uuid) instanceof LivingEntity foe && protectedByParty(e, foe)) return false;
        }
        return true;
    }

    /** Entra con el haz que ya disparó, desde donde está: no se le recoloca ni se le cobra otra vez. */
    private static void enterWithShot(ServerLevel lvl, Clash c, Side side, LivingEntity e, KiProjectileEntity k) {
        Participant p = addParticipant(c, side, e, k, k.damage(), k.rgb(), 0);
        k.markClashFeeder();
        Vec3 at = feederTarget(c, side);
        k.setPos(at.x, at.y - k.getBbHeight() * 0.5, at.z);
        k.setClashHeld(true);
        if (e instanceof ServerPlayer sp) {
            sendStart(sp, c, p);
            welcome(sp);
        }
        rosterChanged(lvl, c, false);
    }

    /** Aviso, logro y sonido de quien acaba de entrar en un choque ajeno. */
    private static void welcome(ServerPlayer sp) {
        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("zenkai.clash.join.ok"), true);
        com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.CLASH_STARTED);
        sp.serverLevel().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BEACON_POWER_SELECT,
                SoundSource.PLAYERS, 0.7f, 1.6f);
    }

    /** Solo se saltan los haces de la misma party SI el fuego amigo está apagado: con él encendido sí chocan. */
    private static boolean protectedByParty(LivingEntity x, LivingEntity y) {
        return x instanceof ServerPlayer sx && y instanceof ServerPlayer sy
                && (com.hmc.zenkai.feature.party.PartyService.friendlyFireBlocked(sx, sy));
    }

    private static void begin(ServerLevel lvl, LivingEntity ownerA, LivingEntity ownerB,
                              KiProjectileEntity pa, KiProjectileEntity pb) {
        long now = lvl.getGameTime();
        Vec3 ca = pa.position().add(0, pa.getBbHeight() * 0.5, 0);
        Vec3 cb = pb.position().add(0, pb.getBbHeight() * 0.5, 0);
        Vec3 mid = ca.add(cb).scale(0.5);

        // UNA velocidad por choque, la misma para los dos y hasta el final (como en DB Legends):
        // clash.fixed_speed la fija; con -1 se sortea entre las tres.
        int fixed = ServerConfig.clashFixedSpeed();
        int speed = fixed >= 0 ? fixed : lvl.random.nextInt(3);
        int period = switch (speed) {
            case ClashRules.SPEED_SLOW -> ServerConfig.clashPeriodSlow();
            case ClashRules.SPEED_MEDIUM -> ServerConfig.clashPeriodMedium();
            default -> ServerConfig.clashPeriodFast();
        };
        ClashRules.Params params = new ClashRules.Params(ClashRules.ROUND_TICKS, period, speed);
        Clash c = new Clash(nextId++, lvl.dimension(), mid, now, params, lvl.random.nextLong());
        c.endA = com.hmc.zenkai.feature.technique.KiAim.chest(ownerA);
        c.endB = com.hmc.zenkai.feature.technique.KiAim.chest(ownerB);

        // Los dos haces quedan quietos, tocándose en el punto medio.
        Vec3 axis = ca.subtract(cb);
        axis = axis.lengthSqr() < 1.0e-6 ? pa.getDeltaMovement().scale(-1.0) : axis;
        axis = axis.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : axis.normalize();
        Vec3 posA = mid.add(axis.scale(TOUCH_GAP));
        Vec3 posB = mid.subtract(axis.scale(TOUCH_GAP));
        pa.setPos(posA.x, posA.y - pa.getBbHeight() * 0.5, posA.z);
        pb.setPos(posB.x, posB.y - pb.getBbHeight() * 0.5, posB.z);
        pa.setClashHeld(true);
        pb.setClashHeld(true);

        // El Participant guarda wasNoAi ANTES de holdOwner (que pone noAi a los mobs).
        c.axisToA = axis;
        addParticipant(c, c.a, ownerA, pa, pa.damage(), pa.rgb(), 0);
        addParticipant(c, c.b, ownerB, pb, pb.damage(), pb.rgb(), 0);

        ACTIVE.add(c);
        spawnOrb(lvl, c, pa, pb, axis);

        lvl.sendParticles(ModParticles.impact(pa.rgb(), 2.5f), mid.x, mid.y, mid.z,
                1, 0.0, 0.0, 0.0, 0.0);
        lvl.playSound(null, mid.x, mid.y, mid.z, com.hmc.zenkai.registry.ModSounds.KI_IMPACT_MEDIUM.get(),
                SoundSource.PLAYERS, 1.5f, 1.2f);

        for (Participant p : c.all()) {
            if (lvl.getEntity(p.uuid) instanceof ServerPlayer sp) {
                sendStart(sp, c, p);
                com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.CLASH_STARTED);
            }
        }
        rosterChanged(lvl, c, false);
    }

    /** Mete a {@code e} en el lado {@code side}: lo inmoviliza, sortea su pulsación si es un mob y
     *  lo indexa en BY_OWNER. Punto único para los fundadores y, en la fase 2, para quien se una. */
    private static Participant addParticipant(Clash c, Side side, LivingEntity e,
                                              KiProjectileEntity proj, double damage, int rgb, int visual) {
        Participant p = new Participant(e, proj, damage, rgb, c.nextRound());
        side.members.add(p);
        holdOwner(e, visual);
        newBar(c, p, e);
        BY_OWNER.put(p.uuid, c);
        return p;
    }

    /** Barra limpia para una ronda. Los mobs no la juegan: «pulsan» con la puntería de su ficha ({@code clash_skill}). */
    private static void newBar(Clash c, Participant p, LivingEntity e) {
        p.seed = ClashRules.roundSeed(c.rng, c.params);
        p.pressed = false;
        p.cursor = 0.0;
        p.counted = true;
        if (e instanceof ServerPlayer) return;
        double skill = e instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob z ? z.traitDef().clashSkill()
                : ClashRules.DEFAULT_MOB_SKILL;
        p.mobPress = ClashRules.mobPressTick(c.rng, p.seed, skill, c.params);
    }

    /** Cada lóbulo de la esfera SUSTITUYE a la cabeza de su haz (que no se pinta mientras está
     *  retenida): mismo diámetro visual, acotado para que una Genki Dama no se trague la escena
     *  entera ni un Death Beam quede en un punto invisible. */
    private static final double LOBE_MIN = 1.0, LOBE_MAX = 6.0;

    private static void spawnOrb(ServerLevel lvl, Clash c, KiProjectileEntity pa, KiProjectileEntity pb,
                                 Vec3 axisToA) {
        ClashOrbEntity orb = ModEntities.CLASH_ORB.get().create(lvl);
        if (orb == null) return;
        float dA = lobeOf(pa), dB = lobeOf(pb);
        orb.configure(pa.rgb(), pa.rgb2(), pb.rgb(), pb.rgb2(), axisToA, dA, dB);
        c.lobeA = dA;
        c.lobeB = dB;
        orb.setPos(c.mid.x, c.mid.y, c.mid.z);
        if (lvl.addFreshEntity(orb)) c.orb = orb.getUUID();
    }

    /** Con la escala por PL del tirador, como su proyectil: sin ella una esfera de PL alto encogía de golpe al chocar. */
    private static float lobeOf(KiProjectileEntity k) {
        double d = Math.max(LOBE_MIN, Math.min(LOBE_MAX, k.techniqueType().visualDiameter(k.size())));
        return (float) (d * k.visualScale());
    }

    private static ClashOrbEntity orbOf(ServerLevel lvl, Clash c) {
        return c.orb != null && lvl.getEntity(c.orb) instanceof ClashOrbEntity o ? o : null;
    }

    /** Arranque para un jugador: su rival en la ficha es el LÍDER del otro lado. */
    private static void sendStart(ServerPlayer to, Clash c, Participant me) {
        Side mine = c.sideOf(me.uuid);
        Entity rival = to.serverLevel().getEntity(c.other(mine).lead().uuid);
        if (!(rival instanceof LivingEntity r)) return;
        boolean rivalIsPlayer = r instanceof ServerPlayer;
        PacketDistributor.sendToPlayer(to, new ClashStartPacket(c.id, r.getId(),
                r.getDisplayName().getString(), rivalIsPlayer,
                rivalIsPlayer ? r.getUUID() : new UUID(0L, 0L), me.seed,
                (float) startsIn(c, me), c.params.duration(), c.params.period(), c.params.speed(),
                me.joinRound, (float) c.groundOf(mine)));
    }

    /** Lo que falta para su barra. Si espera a la ronda siguiente, como mucho esto: al cerrarse la actual llega el dato exacto. */
    private static double startsIn(Clash c, Participant p) {
        double t = c.roundStart - MinigameClock.now();
        return p.joinRound <= c.round ? t : t + c.params.duration() + ClashRules.REVEAL_TICKS;
    }

    // ── Participantes ────────────────────────────────────────────────────────

    private static void holdOwner(LivingEntity e, int visual) {
        if (e instanceof ServerPlayer sp) {
            ActionResolver.beginClash(sp, visual);
        } else if (e instanceof Mob m) {
            m.setNoAi(true);
            m.getNavigation().stop();
        }
        stop(e);
    }

    private static void releaseOwner(LivingEntity e, boolean wasNoAi) {
        if (e instanceof ServerPlayer sp) {
            ActionResolver.endClash(sp);
        } else if (e instanceof Mob m) {
            m.setNoAi(wasNoAi);
        }
    }

    /** Anula el movimiento. Los jugadores lo reciben por hurtMarked; el cliente además bloquea
     *  su propio input (ClashClientState), porque el servidor no manda sobre un jugador que se
     *  mueve por predicción. */
    private static void stop(LivingEntity e) {
        e.setDeltaMovement(0.0, Math.min(0.0, e.getDeltaMovement().y), 0.0);
        e.fallDistance = 0.0f;
        if (e instanceof ServerPlayer) e.hurtMarked = true;
    }

    /** Desvío que se tolera antes de devolver a alguien a su sitio, y a partir de cuál se entiende que se fue. */
    private static final double ANCHOR_SLACK = 0.75, ANCHOR_LEFT = 10.0;

    /**
     * Mantiene plantado a un participante. La velocidad se reenvía solo si se movió o algo lo empujó: antes salía un paquete
     * por luchador y tick aunque nadie se moviera. Caer está permitido (el ancla baja con él); andar o subir, no.
     * @return false si se fue del choque (teletransporte)
     */
    private static boolean keep(Participant p, LivingEntity e) {
        Vec3 pos = e.position();
        if (pos.y < p.anchor.y) p.anchor = new Vec3(p.anchor.x, pos.y, p.anchor.z);
        double off = pos.distanceTo(p.anchor);
        if (off > ANCHOR_LEFT) return false;
        if (off > ANCHOR_SLACK) {
            if (e instanceof ServerPlayer sp) {
                sp.connection.teleport(p.anchor.x, p.anchor.y, p.anchor.z, sp.getYRot(), sp.getXRot(), java.util.EnumSet.of(
                        net.minecraft.world.entity.RelativeMovement.X_ROT, net.minecraft.world.entity.RelativeMovement.Y_ROT));
            } else {
                e.setPos(p.anchor);
            }
            pos = p.anchor;
        }
        Vec3 v = e.getDeltaMovement();
        boolean moved = p.lastPos == null || pos.distanceToSqr(p.lastPos) > 1.0e-6
                || v.x * v.x + v.z * v.z > 1.0e-6 || v.y > 1.0e-6;
        p.lastPos = pos;
        if (moved) stop(e);
        else e.fallDistance = 0.0f;
        return true;
    }

    // ── Entrada del jugador ──────────────────────────────────────────────────

    /**
     * Pulsación de un jugador. Se evalúa en el punto de la barra que reporta el cliente (el que VIO),
     * pero solo hacia atrás y con el tope de MinigameClock.grace: clash.ping_grace_ticks y su ping
     * real. Un punto del futuro o anterior al inicio se recorta; así la compensación nunca sirve para
     * elegir puntuación, solo para no castigar una conexión lenta.
     */
    public static void press(ServerPlayer sp, int clashId, int round, float clientElapsed) {
        Clash c = BY_OWNER.get(sp.getUUID());
        if (c == null || c.id != clashId || c.round != round || c.phase == Phase.RESOLVE) return;
        Participant me = c.find(sp.getUUID());
        if (me == null || me.pressed || me.joinRound > c.round) return;

        double elapsed = MinigameClock.now() - c.roundStart;
        if (elapsed < 0.0) return; // su barra aún no ha empezado
        double t = Math.min(c.params.duration(), MinigameClock.accept(clientElapsed, elapsed, pingGrace(sp)));
        me.pressed = true;
        me.cursor = ClashRules.cursor(t, me.seed, c.params);
        rosterChanged(sp.serverLevel(), c, false);
    }

    /**
     * Remontada: quien va perdiendo vuelca una parte de su ki y recupera terreno, sin pasar del centro (si adelantara, bastaba con
     * guardarla para el final). Una por lado y choque.
     */
    public static void comeback(ServerPlayer sp, int clashId) {
        Clash c = BY_OWNER.get(sp.getUUID());
        if (c == null || c.id != clashId || c.phase == Phase.RESOLVE) return;
        Side side = c.sideOf(sp.getUUID());
        if (side == null || side.comebackUsed || !ClashRules.canComeback(c.groundOf(side))) return;
        var att = PlayerStatsAttachment.get(sp);
        double cost = att.getKiPool() * ClashRules.COMEBACK_KI;
        if (att.getKiCurrent() < cost) { joinReject(sp, "no_ki"); return; }
        att.addKi(-cost);
        com.hmc.zenkai.feature.player.PlayerLifeCycle.syncIfServer(sp);
        side.comebackUsed = true;
        double own = ClashRules.comeback(c.groundOf(side));
        c.ground = side == c.a ? own : -own;
        ServerLevel lvl = sp.serverLevel();
        int rgb = c.find(sp.getUUID()).rgb;
        burst(lvl, c, rgb, 0.8f);
        rosterChanged(lvl, c, false);
        ClashOrbEntity orb = orbOf(lvl, c);
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(sp, new ClashSurgePacket(sp.getId(), orb == null ? -1 : orb.getId(), rgb));
    }

    /**
     * Golpe a alguien retenido en un choque. Está inmóvil y no puede defenderse, así que solo entra una parte del daño; a cambio,
     * si pega alguien de fuera, su lado pierde terreno (con tope): es el papel de quien no se une.
     * @return multiplicador del daño (1 = no está retenido, o no le pega nadie)
     */
    public static float outsideHit(LivingEntity victim, Entity attacker) {
        if (!(attacker instanceof LivingEntity) || attacker == victim) return 1f;
        Clash c = BY_OWNER.get(victim.getUUID());
        Participant p = c == null ? null : c.find(victim.getUUID());
        // El haz ya le llegó: se suelta antes del golpe para que el empuje lo mueva.
        if (c == null && PLANTED.containsKey(victim.getUUID()) && victim.getServer() != null) unplant(victim.getServer(), victim.getUUID());
        if (p == null || p.freed) return 1f;
        if (c.phase != Phase.RESOLVE && c.sideOf(attacker.getUUID()) == null && victim.level() instanceof ServerLevel lvl) {
            Side s = c.sideOf(victim.getUUID());
            double loss = ClashRules.hitLoss(s.hitLost);
            if (loss > 0.0) {
                s.hitLost += loss;
                // Un golpe no cierra el choque: eso lo hace una ronda.
                c.ground = Math.max(-0.99, Math.min(0.99, c.ground + (s == c.a ? -loss : loss)));
                rosterChanged(lvl, c, false);
            }
        }
        return (float) ClashRules.HIT_DAMAGE;
    }

    /** Golpe visible y sonoro en el punto de choque: cada empujón y la remontada. */
    private static void burst(ServerLevel lvl, Clash c, int rgb, float pitch) {
        lvl.sendParticles(ModParticles.impact(rgb, 2.0f), c.at.x, c.at.y, c.at.z, 1, 0.0, 0.0, 0.0, 0.0);
        lvl.playSound(null, c.at.x, c.at.y, c.at.z, com.hmc.zenkai.registry.ModSounds.KI_IMPACT_MEDIUM.get(),
                SoundSource.PLAYERS, 1.2f, pitch);
    }

    // ── Unirse ───────────────────────────────────────────────────────────────

    /**
     * Un jugador quiere ayudar a {@code targetEntityId}. Se valida cada cosa aquí: hay choque y no se
     * ha resuelto, el objetivo es un luchador, distancia (clash.join_range), sitio en su equipo
     * (clash.team_max_size), no ser de la party de nadie del otro lado, una técnica de ki ofensiva
     * en la posición seleccionada, lista y pagable. Lo que no cuadra se rechaza con un aviso en la
     * barra de acción y sin cobrar nada.
     */
    public static void join(ServerPlayer sp, int targetEntityId, int position) {
        if (!ServerConfig.clashEnabled() || sp.isSpectator() || !sp.isAlive() || downed(sp)) return;
        if (BY_OWNER.containsKey(sp.getUUID())) return;
        ServerLevel lvl = sp.serverLevel();
        if (!(lvl.getEntity(targetEntityId) instanceof LivingEntity target)) return;
        Clash c = BY_OWNER.get(target.getUUID());
        if (c == null || c.phase == Phase.RESOLVE || !c.dim.equals(lvl.dimension())) return;
        Side side = c.sideOf(target.getUUID());
        if (side == null) return;

        if (sp.distanceTo(target) > ServerConfig.clashJoinRange()) { joinReject(sp, "far"); return; }
        if (side.members.size() >= ServerConfig.clashTeamMaxSize()) { joinReject(sp, "full"); return; }
        if (!c.joinOpen()) { joinReject(sp, "late"); return; }
        for (Participant p : c.other(side).members) {
            if (lvl.getEntity(p.uuid) instanceof LivingEntity foe && protectedByParty(sp, foe)) {
                joinReject(sp, "party");
                return;
            }
        }

        // La técnica es la de la posición seleccionada del overlay, resuelta con las asignaciones
        // del SERVIDOR (el cliente solo dice qué posición tiene marcada).
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int slot = att.techniques().binding(position);
        com.hmc.zenkai.feature.technique.KiTechnique tech = att.techniques().slot(slot);
        if (tech == null) { joinReject(sp, "no_technique"); return; }
        com.hmc.zenkai.feature.technique.KiTechniqueType type = tech.type();
        if (!type.enabled() || !att.techniques().isUnlocked(type) || type.defensive() || !type.travels()
                || type.clashMode() == ClashMode.NONE) {
            joinReject(sp, "no_technique");
            return;
        }
        if (!com.hmc.zenkai.feature.technique.KiCombatServer.isReady(sp, slot)) { joinReject(sp, "cooldown"); return; }
        // «Como si lanzara su técnica» a carga completa: mismo coste y mismo daño que un disparo
        // normal al 100 % (KiFirePacket.execute / ActionResolver.releaseKi).
        int cost = (int) Math.max(1, Math.ceil(
                com.hmc.zenkai.feature.technique.KiCombatServer.computeCost(att, type, tech.size(), tech.effect())
                        * com.hmc.zenkai.feature.technique.KiCombatServer.chargeCostFactor(1.0)
                        * att.powerFraction()
                        * com.hmc.zenkai.feature.technique.KiCombatServer.ueImbueCostMult(sp)));
        if (att.getEnergy() < cost) { joinReject(sp, "no_ki"); return; }
        if (!com.hmc.zenkai.feature.technique.KiCombatServer.tryFire(sp, slot, type, tech.size())) {
            joinReject(sp, "cooldown");
            return;
        }
        att.addEnergy(-cost);
        com.hmc.zenkai.feature.player.PlayerLifeCycle.syncIfServer(sp);
        double damage = com.hmc.zenkai.feature.technique.KiCombatServer.computePlayerDamage(
                att.computeKiPowerFinal(), type, tech.size());

        Participant joined = addParticipant(c, side, sp, null, damage, tech.rgb(), tech.visual());
        joined.techSlot = slot;
        placeAndFeed(lvl, c, side, joined, sp, type, tech.rgb(), tech.rgb2(), tech.size(), damage);
        sendStart(sp, c, joined);
        welcome(sp);
        rosterChanged(lvl, c, false);
    }

    /**
     * SOLO DEPURACIÓN (/zenkai debug dummy join): mete un mob en el choque de {@code player}, en su
     * equipo o en el contrario, para probar los choques por equipos sin un segundo cliente. En
     * juego real solo se unen jugadores ({@link #join}). Aporta el daño del líder de ese lado y
     * «pulsa» como cualquier mob (ClashRules.mobPressTick) dentro de su propia barra.
     * @return clave del motivo si no se pudo, o null si entró
     */
    public static String debugJoinMob(ServerPlayer player, LivingEntity mob, boolean ally) {
        Clash c = BY_OWNER.get(player.getUUID());
        if (c == null || c.phase == Phase.RESOLVE) return "no_clash";
        if (BY_OWNER.containsKey(mob.getUUID())) return "busy";
        Side mine = c.sideOf(player.getUUID());
        Side side = ally ? mine : c.other(mine);
        if (side.members.size() >= ServerConfig.clashTeamMaxSize()) return "full";
        if (!c.joinOpen()) return "late";
        ServerLevel lvl = player.serverLevel();
        Participant joined = addParticipant(c, side, mob, null, side.lead().damage, side.lead().rgb, 0);
        KiProjectileEntity leadProj = projectile(lvl, side.lead().proj);
        if (leadProj != null) {
            placeAndFeed(lvl, c, side, joined, mob, leadProj.techniqueType(), leadProj.rgb(),
                    leadProj.rgb2(), leadProj.size(), side.lead().damage);
        }
        rosterChanged(lvl, c, false);
        return null;
    }

    /** Tamaño máximo con que se DIBUJA el haz de un ayudante (ver placeAndFeed). */
    private static final int FEEDER_MAX_SIZE = 2;

    /** Separación lateral de cada ayudante respecto al líder de su equipo, en bloques. */
    private static final double HELPER_SIDE_OFFSET = 1.6;

    /**
     * Fase 3 (cinematográfica, pedido del usuario): quien se une se COLOCA a un lado del líder de
     * su equipo —el primer ayudante a la derecha, el segundo a la izquierda, perpendicular al eje
     * del choque— mirando a la esfera, y lanza su ALIMENTADOR: un proyectil de su técnica que sale
     * de sus manos y vuela hasta la mitad de su equipo, donde se retiene ({@link #tickFeeders}).
     * Si el hueco está ocupado por bloques no se le mueve: solo se le gira hacia la esfera.
     */
    private static void placeAndFeed(ServerLevel lvl, Clash c, Side side, Participant p, LivingEntity e,
                                     com.hmc.zenkai.feature.technique.KiTechniqueType type,
                                     int rgb, int rgb2, int size, double damage) {
        LivingEntity lead = living(lvl, side.lead().uuid);
        Vec3 axis = side == c.a ? c.axisToA : c.axisToA.scale(-1.0);
        Vec3 perp = axis.cross(new Vec3(0, 1, 0));
        perp = perp.lengthSqr() < 1.0e-6 ? new Vec3(1, 0, 0) : perp.normalize();
        if (lead != null) {
            Vec3 spot = freeSpot(lvl, side, p, e, lead, perp);
            if (spot != null) {
                p.anchor = spot;
                float[] yp = yawPitch(spot.add(0, e.getEyeHeight(), 0), c.at);
                if (e instanceof ServerPlayer sp) {
                    sp.connection.teleport(spot.x, spot.y, spot.z, yp[0], yp[1]);
                } else {
                    e.moveTo(spot.x, spot.y, spot.z, yp[0], yp[1]);
                    e.setYHeadRot(yp[0]);
                }
            } else {
                float[] yp = yawPitch(e.getEyePosition(), c.at);
                e.setYRot(yp[0]);
                e.setXRot(yp[1]);
                e.setYHeadRot(yp[0]);
                if (e instanceof ServerPlayer sp) sp.connection.teleport(sp.getX(), sp.getY(), sp.getZ(), yp[0], yp[1]);
            }
        }
        // Alimentador: de las manos hacia el centro de la mitad de su equipo.
        Vec3 eye = e.getEyePosition();
        Vec3 target = feederTarget(c, side);
        Vec3 dir = target.subtract(eye);
        dir = dir.lengthSqr() < 1.0e-6 ? axis.scale(-1.0) : dir.normalize();
        KiProjectileEntity proj = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), lvl);
        // Tamaño VISUAL acotado: es el chorro que une al ayudante con la esfera, no su técnica a
        // escala real. Con una técnica grande, la bola de origen del haz anclado envolvía al
        // jugador y tapaba la escena (capturas 2026-10-08). El daño no depende de esto.
        proj.configure(e, type, rgb, Math.min(size, FEEDER_MAX_SIZE), damage, 100,
                com.hmc.zenkai.feature.technique.TechniqueEffect.NONE);
        proj.setRgb2(rgb2);
        proj.markClashFeeder();
        Vec3 spawn = eye.add(dir.scale(0.9));
        proj.setPos(spawn.x, spawn.y - proj.getBbHeight() * 0.5, spawn.z);
        proj.setDeltaMovement(dir.scale(Math.max(0.6, type.speed())));
        if (lvl.addFreshEntity(proj)) p.proj = proj.getUUID();
    }

    /**
     * Hueco para un ayudante: primero la derecha del líder y luego la izquierda, saltando los que ya ocupa otro (antes salía
     * del índice en la lista, y al irse uno y entrar otro podían quedar superpuestos). Con el líder en el suelo, el hueco
     * también tiene que tenerlo: junto a un borde, el ayudante caía durante el choque. Null = se queda donde está.
     */
    private static Vec3 freeSpot(ServerLevel lvl, Side side, Participant p, LivingEntity e, LivingEntity lead, Vec3 perp) {
        for (int slot = 1; slot <= 2; slot++) {
            final int s = slot;
            if (side.members.stream().anyMatch(o -> o != p && o.slot == s)) continue;
            Vec3 spot = lead.position().add(perp.scale(slot == 1 ? HELPER_SIDE_OFFSET : -HELPER_SIDE_OFFSET));
            AABB box = e.getDimensions(e.getPose()).makeBoundingBox(spot);
            if (!lvl.noCollision(e, box)) continue;
            if (lead.onGround() && lvl.noCollision(e, box.move(0.0, -1.1, 0.0))) continue;
            p.slot = slot;
            return spot;
        }
        return null;
    }

    /** Centro de la mitad de la esfera de un lado: ahí acaban los alimentadores. */
    private static Vec3 feederTarget(Clash c, Side side) {
        double r = (side == c.a ? c.lobeA : c.lobeB) * 0.3;
        return c.at.add((side == c.a ? c.axisToA : c.axisToA.scale(-1.0)).scale(r));
    }

    private static float[] yawPitch(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double h = Math.sqrt(d.x * d.x + d.z * d.z);
        float yaw = (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(d.y, h));
        return new float[]{yaw, pitch};
    }

    /** Los alimentadores en vuelo se retienen al llegar a su mitad de la esfera. */
    private static void tickFeeders(ServerLevel lvl, Clash c) {
        for (Side s : new Side[]{c.a, c.b}) {
            for (int i = 1; i < s.members.size(); i++) {
                KiProjectileEntity k = projectile(lvl, s.members.get(i).proj);
                if (k == null || k.isClashHeld()) continue;
                Vec3 target = feederTarget(c, s);
                Vec3 center = k.position().add(0, k.getBbHeight() * 0.5, 0);
                double step = Math.max(0.6, k.getDeltaMovement().length());
                if (center.distanceTo(target) <= step || center.subtract(target).dot(k.getDeltaMovement()) > 0) {
                    k.setPos(target.x, target.y - k.getBbHeight() * 0.5, target.z);
                    k.setClashHeld(true);
                }
            }
        }
    }

    /** Retira el alimentador de un ayudante (no el haz de un líder). */
    private static void discardFeeder(ServerLevel lvl, Participant p) {
        KiProjectileEntity k = projectile(lvl, p.proj);
        if (k != null && k.isClashFeeder()) k.discard();
    }

    private static void joinReject(ServerPlayer sp, String why) {
        sp.displayClientMessage(net.minecraft.network.chat.Component.translatable("zenkai.clash.join." + why), true);
    }

    // ── Roster (HUD y esfera) ────────────────────────────────────────────────

    /**
     * Algo cambió en quién está o en quién pulsó: se reenvía el roster a cada jugador del choque
     * (ClashRosterPacket, desde su lado) y se actualiza la pista de la esfera para el aviso de
     * unirse. {@code reveal}: solo al resolver viajan los valores.
     */
    private static void rosterChanged(ServerLevel lvl, Clash c, boolean reveal) {
        ClashOrbEntity orb = orbOf(lvl, c);
        c.joinShown = c.joinOpen();
        if (orb != null) {
            orb.setGround((float) c.ground);
            orb.setRoster(ids(lvl, c.a), ids(lvl, c.b), c.joinShown,
                    ServerConfig.clashTeamMaxSize(), (float) ServerConfig.clashJoinRange());
            // Cada miembro extra hace crecer la mitad de su equipo: el empuje se VE.
            orb.setLobeSizes(ClashRules.teamLobe(c.lobeA, c.a.members.size()), ClashRules.teamLobe(c.lobeB, c.b.members.size()));
        }
        // Y el chorro del líder engorda con él.
        for (Side s : new Side[]{c.a, c.b}) {
            KiProjectileEntity k = projectile(lvl, s.lead().proj);
            if (k != null) k.setClashGrow(ClashRules.teamLobe(1f, s.members.size()));
        }
        float multA = (float) multOf(c, c.a), multB = (float) multOf(c, c.b);
        List<ClashRosterPacket.Member> la = members(lvl, c.a, multA, reveal);
        List<ClashRosterPacket.Member> lb = members(lvl, c.b, multB, reveal);
        for (Participant p : c.all()) {
            if (!(lvl.getEntity(p.uuid) instanceof ServerPlayer sp)) continue;
            boolean onA = c.sideOf(p.uuid) == c.a;
            PacketDistributor.sendToPlayer(sp, new ClashRosterPacket(c.id,
                    onA ? la : lb, onA ? lb : la, onA ? multA : multB, onA ? multB : multA,
                    (float) c.groundOf(onA ? c.a : c.b), !(onA ? c.a : c.b).comebackUsed));
        }
    }

    private static int[] ids(ServerLevel lvl, Side s) {
        int[] out = new int[s.members.size()];
        for (int i = 0; i < out.length; i++) {
            Entity e = lvl.getEntity(s.members.get(i).uuid);
            out[i] = e != null ? e.getId() : -1;
        }
        return out;
    }

    private static List<ClashRosterPacket.Member> members(ServerLevel lvl, Side s, float mult, boolean reveal) {
        List<ClashRosterPacket.Member> out = new ArrayList<>();
        for (Participant p : s.members) {
            Entity e = lvl.getEntity(p.uuid);
            if (e == null) continue;
            boolean isPlayer = e instanceof ServerPlayer;
            out.add(new ClashRosterPacket.Member(e.getId(), e.getDisplayName().getString(), isPlayer,
                    isPlayer ? e.getUUID() : new UUID(0L, 0L), p.pressed,
                    reveal && p.counted ? (int) Math.max(0, Math.round(p.cursor * mult)) : -1, p.rgb));
        }
        return out;
    }

    private static double multOf(Clash c, Side s) {
        if (c.phase == Phase.RESOLVE || c.phase == Phase.CONTACT && c.round > 0) return s == c.a ? c.multA : c.multB;
        return ClashRules.outnumberedMultiplier(s.members.size(), c.other(s).members.size(),
                ServerConfig.clashOutnumberedBonus());
    }

    // ── Tick ─────────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (!PLANTED.isEmpty()) tickPlanted(server);
        if (ACTIVE.isEmpty()) return;
        Iterator<Clash> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Clash c = it.next();
            if (!tickOne(server, c)) {
                it.remove();
                for (Participant p : c.all()) BY_OWNER.remove(p.uuid);
            }
        }
    }

    /** @return false cuando el choque terminó (bien o abortado) y hay que retirarlo. */
    private static boolean tickOne(MinecraftServer server, Clash c) {
        ServerLevel lvl = server.getLevel(c.dim);
        if (lvl == null) { abort(server, c, null); return false; }

        // Los LÍDERES y sus haces sostienen el choque: si cualquiera falta, se aborta entero.
        LivingEntity a = living(lvl, c.a.lead().uuid), b = living(lvl, c.b.lead().uuid);
        KiProjectileEntity ka = projectile(lvl, c.a.lead().proj), kb = projectile(lvl, c.b.lead().proj);
        // Con el resultado ya decidido, el líder PERDEDOR puede faltar (se desconectó): el haz ganador sale igual.
        boolean missingA = a == null && !(c.phase == Phase.RESOLVE && c.outcome == ClashRules.Outcome.B_WINS);
        boolean missingB = b == null && !(c.phase == Phase.RESOLVE && c.outcome == ClashRules.Outcome.A_WINS);
        if (missingA || missingB || ka == null || kb == null) {
            abort(server, c, lvl);
            return false;
        }
        // Un miembro que no es líder y desaparece (murió, se desconectó, lo derribaron) sale del
        // choque sin arrastrar a los demás.
        dropLostHelpers(lvl, c);

        long now = lvl.getGameTime();
        for (Participant p : c.all()) {
            LivingEntity e = living(lvl, p.uuid);
            if (e == null || p.freed || keep(p, e) || c.phase == Phase.RESOLVE) continue;
            Side s = c.sideOf(p.uuid);
            if (p == s.lead()) forfeit(lvl, c, s);   // irse del choque es perderlo
            else p.anchor = e.position();
        }
        slide(lvl, c, ka, kb);
        tickFeeders(lvl, c);

        if ((now - c.created) % 2 == 0) {
            lvl.sendParticles(ModParticles.spark(ka.rgb(), 1.0f), c.at.x, c.at.y, c.at.z,
                    3, 0.35, 0.35, 0.35, 0.15);
        }

        switch (c.phase) {
            case CONTACT -> {
                if (MinigameClock.now() >= c.roundStart) {
                    c.phase = Phase.MINIGAME;
                    rosterChanged(lvl, c, false);
                }
            }
            case MINIGAME -> {
                double clock = MinigameClock.now();
                for (Participant p : c.all()) {
                    if (p.mobPress >= 0 && !p.pressed && p.joinRound <= c.round && clock - c.roundStart >= p.mobPress) {
                        p.pressed = true;
                        p.cursor = ClashRules.cursor(p.mobPress, p.seed, c.params);
                        rosterChanged(lvl, c, false);
                    }
                }
                if (c.over(lvl, clock)) closeRound(lvl, c);
            }
            case RESOLVE -> {
                if (now - c.resolveStart == ClashRules.HUSH_TICKS) {
                    lvl.playSound(null, c.at.x, c.at.y, c.at.z, (c.outcome == ClashRules.Outcome.TIE
                            ? com.hmc.zenkai.registry.ModSounds.KI_CANCEL : com.hmc.zenkai.registry.ModSounds.CLASH_FINAL).get(),
                            SoundSource.PLAYERS, 1.5f, 1.0f);
                }
                if (now - c.resolveStart >= ServerConfig.clashResolveTicks()) {
                    finish(lvl, c, ka, kb);
                    return false;
                }
            }
        }
        return true;
    }

    private static LivingEntity living(ServerLevel lvl, UUID u) {
        return lvl.getEntity(u) instanceof LivingEntity e && e.isAlive() && !downed(e) ? e : null;
    }

    private static KiProjectileEntity projectile(ServerLevel lvl, UUID u) {
        return u != null && lvl.getEntity(u) instanceof KiProjectileEntity k && !k.isRemoved() ? k : null;
    }

    private static void dropLostHelpers(ServerLevel lvl, Clash c) {
        boolean changed = false;
        for (Side s : new Side[]{c.a, c.b}) {
            for (int i = s.members.size() - 1; i >= 1; i--) {
                Participant p = s.members.get(i);
                if (living(lvl, p.uuid) != null) continue;
                s.members.remove(i);
                BY_OWNER.remove(p.uuid);
                discardFeeder(lvl, p);
                changed = true;
                if (lvl.getEntity(p.uuid) instanceof LivingEntity e) {
                    releaseOwner(e, p.wasNoAi);
                    if (e instanceof ServerPlayer sp) PacketDistributor.sendToPlayer(sp,
                            ClashResultPacket.aborted(c.id));
                }
            }
        }
        if (changed) rosterChanged(lvl, c, false);
    }

    private static boolean downed(LivingEntity e) {
        return e instanceof ServerPlayer sp && PlayerStatsAttachment.get(sp).flags().isDowned();
    }

    // ── Resolución ───────────────────────────────────────────────────────────

    /** Quienes juegan esta ronda: líder primero y ayudantes de mayor a menor. Fija el valor de quien no pulsó. */
    private static List<Participant> playing(Clash c, Side s) {
        List<Participant> out = new ArrayList<>();
        for (Participant p : s.members) {
            if (p.joinRound > c.round) continue;
            if (!p.pressed) p.cursor = ClashRules.noPressValue(p.seed, c.params, ServerConfig.clashNoPressMultiplier());
            out.add(p);
        }
        if (out.size() > 2) out.subList(1, out.size()).sort((x, y) -> Double.compare(y.cursor, x.cursor));
        return out;
    }

    private static double[] cursors(List<Participant> l) { return l.stream().mapToDouble(p -> p.cursor).toArray(); }

    private static void markCounted(Side s, List<Participant> playing, int count) {
        for (Participant p : s.members) p.counted = playing.indexOf(p) >= 0 && playing.indexOf(p) < count;
    }

    private static double powerBonus(List<Participant> own, List<Participant> rival) {
        double mine = own.stream().mapToDouble(p -> p.damage).sum(), other = rival.stream().mapToDouble(p -> p.damage).sum();
        return ClashRules.statBonus(other > 1.0e-6 ? mine / other : 1.0, ServerConfig.clashStatBonusCap());
    }

    /** Se acabó la barra de cada uno: se puntúa, el punto de choque avanza y, si no está decidido, se prepara otra ronda. */
    private static void closeRound(ServerLevel lvl, Clash c) {
        List<Participant> la = playing(c, c.a), lb = playing(c, c.b);
        double bonus = ServerConfig.clashOutnumberedBonus();
        ClashRules.TeamScores ts = ClashRules.teamScores(cursors(la), cursors(lb), bonus);
        markCounted(c.a, la, ts.countA());
        markCounted(c.b, lb, ts.countB());
        c.multA = ClashRules.outnumberedMultiplier(ts.countA(), ts.countB(), bonus);
        c.multB = ClashRules.outnumberedMultiplier(ts.countB(), ts.countA(), bonus);
        c.bonusA = powerBonus(la, lb);
        c.bonusB = powerBonus(lb, la);
        c.scoreA = ts.a() + c.bonusA;
        c.scoreB = ts.b() + c.bonusB;
        double push = ClashRules.push(c.scoreA, c.scoreB);
        c.ground = ClashRules.advance(c.ground, push);
        for (Participant p : c.all()) {
            if (p.pressed && p.cursor >= ClashRules.PERFECT_FROM && lvl.getEntity(p.uuid) instanceof ServerPlayer sp) {
                awardClash(sp, false, true);
            }
        }
        if (ClashRules.decided(c.ground, c.round)) { resolve(lvl, c); return; }

        burst(lvl, c, (push >= 0.0 ? c.a : c.b).lead().rgb, (float) (0.9 + 0.4 * Math.abs(push)));
        c.phase = Phase.CONTACT;
        c.round++;
        c.roundStart = MinigameClock.now() + ClashRules.REVEAL_TICKS;
        rosterChanged(lvl, c, true);   // antes de borrar las barras: lleva lo que aportó cada uno
        for (Participant p : c.all()) {
            if (!(lvl.getEntity(p.uuid) instanceof LivingEntity e)) continue;
            newBar(c, p, e);
            if (!(e instanceof ServerPlayer sp)) continue;
            boolean onA = c.sideOf(p.uuid) == c.a;
            PacketDistributor.sendToPlayer(sp, new ClashRoundPacket(c.id, c.round, p.seed,
                    (float) (c.roundStart - MinigameClock.now()), (float) c.groundOf(onA ? c.a : c.b),
                    points(onA ? c.scoreA : c.scoreB), points(onA ? c.scoreB : c.scoreA),
                    (int) Math.round(onA ? c.bonusA : c.bonusB), (int) Math.round(onA ? c.bonusB : c.bonusA)));
        }
    }

    private static int points(double score) { return (int) Math.max(0, Math.round(score)); }

    /** Lo que se deja entre el punto de choque y el pecho de un líder con el terreno perdido, y lo más que se desplaza. */
    private static final double FACE_GAP = 1.8, SLIDE_MAX = 14.0;

    /**
     * Lleva la esfera y los haces retenidos hacia el líder que pierde terreno, por la recta que une el cruce con su pecho (el
     * camino por el que vino su propio haz, así que está libre). Persigue al terreno en vez de saltar.
     */
    private static void slide(ServerLevel lvl, Clash c, KiProjectileEntity ka, KiProjectileEntity kb) {
        double d = c.ground - c.shown;
        if (Math.abs(d) < 1.0e-3) return;
        c.shown += d * 0.3;
        boolean towardB = c.shown > 0.0;
        Vec3 way = (towardB ? c.endB : c.endA).subtract(c.mid);
        double len = way.length(), reach = Math.min(SLIDE_MAX, len - FACE_GAP - (towardB ? c.lobeB : c.lobeA) * 0.5);
        c.at = reach <= 0.0 ? c.mid : c.mid.add(way.scale(Math.abs(c.shown) * reach / len));
        place(ka, c.at.add(c.axisToA.scale(TOUCH_GAP)));
        place(kb, c.at.subtract(c.axisToA.scale(TOUCH_GAP)));
        for (Side s : new Side[]{c.a, c.b}) {
            for (int i = 1; i < s.members.size(); i++) {
                KiProjectileEntity k = projectile(lvl, s.members.get(i).proj);
                if (k != null && k.isClashHeld()) place(k, feederTarget(c, s));
            }
        }
        ClashOrbEntity orb = orbOf(lvl, c);
        if (orb != null) orb.setPos(c.at.x, c.at.y, c.at.z);
    }

    private static void place(KiProjectileEntity k, Vec3 center) {
        k.setPos(center.x, center.y - k.getBbHeight() * 0.5, center.z);
    }

    /** Cierra el choque con el terreno que haya (o con quien abandonó). */
    private static void resolve(ServerLevel lvl, Clash c) {
        c.outcome = ClashRules.outcome(c.ground);
        if (c.forfeit != null) {
            c.outcome = c.forfeit == c.a ? ClashRules.Outcome.B_WINS : ClashRules.Outcome.A_WINS;
            c.ground = c.forfeit == c.a ? -1.0 : 1.0;
        }
        if (c.outcome != ClashRules.Outcome.TIE) {
            Side loseSide = c.outcome == ClashRules.Outcome.A_WINS ? c.b : c.a;
            if (lvl.getEntity(loseSide.lead().uuid) instanceof LivingEntity ll) {
                c.loserAim = ll.position().add(0, ll.getBbHeight() * 0.5, 0);
            }
        }
        c.phase = Phase.RESOLVE;
        c.resolveStart = lvl.getGameTime();
        ClashOrbEntity orb = orbOf(lvl, c);
        if (orb != null) orb.resolve(switch (c.outcome) {
            case A_WINS -> ClashOrbEntity.OUTCOME_A;
            case B_WINS -> ClashOrbEntity.OUTCOME_B;
            case TIE -> ClashOrbEntity.OUTCOME_TIE;
        });

        int shownA = points(c.scoreA), shownB = points(c.scoreB);
        for (Participant p : c.all()) {
            boolean onA = c.sideOf(p.uuid) == c.a;
            boolean won = c.outcome == (onA ? ClashRules.Outcome.A_WINS : ClashRules.Outcome.B_WINS);
            if (!(lvl.getEntity(p.uuid) instanceof ServerPlayer sp)) continue;
            awardClash(sp, won, false);
            // Premio: la recarga de la técnica con la que ganó, y ninguna otra. El ki lo pierde el perdedor (loseKi).
            if (won && p.techSlot >= 0) com.hmc.zenkai.feature.technique.KiCombatServer.refund(sp.getUUID(), p.techSlot);
            // mine/rival son los TOTALES de equipo; la aportación de cada jugador va en el roster.
            PacketDistributor.sendToPlayer(sp, new ClashResultPacket(c.id, resultFor(c, onA),
                    onA ? shownA : shownB, onA ? shownB : shownA,
                    (int) Math.round(onA ? c.bonusA : c.bonusB), (int) Math.round(onA ? c.bonusB : c.bonusA),
                    (float) c.groundOf(onA ? c.a : c.b), won ? p.techSlot : -1));
        }
        // El PERDEDOR recupera las manos en cuanto sale «YOU LOSE»: tiene clash.resolve_ticks (14, unos 0,7 s) para la guardia, el parry
        // o el teletransporte, pero sigue CLAVADO hasta que le llega el haz (PLANTED): andando o volando no se escapa nadie. Un mob
        // no recupera la IA hasta entonces. Los ayudantes, igual.
        if (c.outcome != ClashRules.Outcome.TIE) {
            Side lose = c.outcome == ClashRules.Outcome.A_WINS ? c.b : c.a;
            for (Participant p : lose.members) {
                if (lvl.getEntity(p.uuid) instanceof LivingEntity e) {
                    if (e instanceof ServerPlayer sp) ActionResolver.endClash(sp);
                    PLANTED.put(p.uuid, new Planted(c.dim, p, c.resolveStart + loserHoldTicks()));
                    p.freed = true;
                }
            }
        }
        // Ahora sí: la aportación de cada uno (barra × multiplicador), para las fichas del HUD.
        rosterChanged(lvl, c, true);
    }

    /** El líder de {@code side} abandona: su lado pierde ya, sin esperar a la barra. */
    private static void forfeit(ServerLevel lvl, Clash c, Side side) {
        if (c.phase == Phase.RESOLVE) return;
        c.forfeit = side;
        resolve(lvl, c);
    }

    /**
     * Desconectarse a mitad de un choque lo pierde (antes lo anulaba: era la forma de librarse). Salta antes de guardar al
     * jugador, así que el castigo de ki se le aplica aquí: cuando el choque termine ya no estará en el mundo.
     */
    @SubscribeEvent
    public static void onLogout(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer sp)) return;
        Clash c = BY_OWNER.get(sp.getUUID());
        if (c == null) return;
        Side side = c.sideOf(sp.getUUID());
        if (side == null) return;
        if (side.lead().uuid.equals(sp.getUUID())) forfeit(sp.serverLevel(), c, side);
        boolean lost = c.phase == Phase.RESOLVE
                && c.outcome == (side == c.a ? ClashRules.Outcome.B_WINS : ClashRules.Outcome.A_WINS);
        if (lost) loseKi(sp);
    }

    private static void loseKi(ServerPlayer sp) {
        var att = PlayerStatsAttachment.get(sp);
        att.addKi(-att.getKiCurrent() * LOSER_KI_LOSS);
    }

    private static void awardClash(ServerPlayer sp, boolean won, boolean perfect) {
        if (won) com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.CLASH_WON);
        if (perfect) com.hmc.zenkai.feature.advancement.ZenkaiTriggers.MILESTONE.get().trigger(sp, com.hmc.zenkai.feature.advancement.ZenkaiTriggers.Kinds.CLASH_PERFECT);
    }

    private static int resultFor(Clash c, boolean forA) {
        return switch (c.outcome) {
            case TIE -> ClashResultPacket.TIE;
            case A_WINS -> forA ? ClashResultPacket.WIN : ClashResultPacket.LOSE;
            case B_WINS -> forA ? ClashResultPacket.LOSE : ClashResultPacket.WIN;
        };
    }

    /** El haz ganador llega al perdedor en estos ticks como mucho, esté donde esté (no se ve venir ni se rodea). */
    private static final int RETURN_ARRIVAL_TICKS = 4;
    /** Lo más que engorda el haz de vuelta respecto al disparo original. */
    private static final float RETURN_GROW_MAX = 2.6f;
    /** Fracción del ki ACTUAL que pierde quien pierde el choque. */
    private static final double LOSER_KI_LOSS = 0.35;

    /** Suelta a todos y lanza el golpe de vuelta (o detona, si fue empate). El perdedor puede reaccionar, pero el haz llega en pocos ticks. */
    private static void finish(ServerLevel lvl, Clash c, KiProjectileEntity ka, KiProjectileEntity kb) {
        boolean tie = c.outcome == ClashRules.Outcome.TIE;
        boolean aWins = c.outcome == ClashRules.Outcome.A_WINS;
        Side lose = aWins ? c.b : c.a;
        KiProjectileEntity winner = aWins ? ka : kb;
        KiProjectileEntity loserProj = aWins ? kb : ka;

        // El ganador «absorbe» la esfera al relanzarse; en el empate la sustituye la detonación.
        // Los alimentadores de los ayudantes se funden en ella: su daño ya va en el del equipo.
        ClashOrbEntity orb = orbOf(lvl, c);
        if (orb != null) orb.discard();
        for (Participant p : c.all()) {
            discardFeeder(lvl, p);
            p.freed = true;   // ya nadie está retenido: la detonación y el haz de vuelta pegan enteros (outsideHit)
        }

        if (tie) {
            for (Participant p : c.all()) {
                if (lvl.getEntity(p.uuid) instanceof LivingEntity e) releaseOwner(e, p.wasNoAi);
            }
            double f = ServerConfig.clashTieDamageFraction();
            ka.clashDetonate(f);
            kb.clashDetonate(f);
            return;
        }
        Side win = aWins ? c.a : c.b;
        // Blanco: el LÍDER del lado perdedor, quien disparó el haz original (decidido con el
        // usuario); el área del impacto alcanza a sus ayudantes, que están a su lado.
        LivingEntity loser = living(lvl, lose.lead().uuid);
        if (loser == null && lvl.getEntity(lose.lead().uuid) instanceof LivingEntity le) loser = le;

        for (Participant p : lose.members) {
            if (lvl.getEntity(p.uuid) instanceof ServerPlayer sp) {
                loseKi(sp);
            }
        }
        for (Participant p : win.members) {
            if (lvl.getEntity(p.uuid) instanceof LivingEntity e) releaseOwner(e, p.wasNoAi);
        }

        loserProj.clashDissipate();
        // El haz de vuelta sale con el grosor de la mitad que acaba de crecer (y de tragarse a la otra, si ganó la minoría).
        float base = aWins ? c.lobeA : c.lobeB;
        winner.setClashGrow(Math.min(RETURN_GROW_MAX, ClashRules.winnerLobe(ClashRules.teamLobe(base, win.members.size()),
                ClashRules.teamLobe(aWins ? c.lobeB : c.lobeA, lose.members.size()), win.members.size() < lose.members.size()) / base));
        if (loser == null && c.loserAim == null) return;
        Vec3 from = winner.position().add(0, winner.getBbHeight() * 0.5, 0);
        // Quien sigue clavado ha podido caer unos bloques: se le apunta donde está. A quien se fue, donde estaba.
        Vec3 to = loser != null && (c.loserAim == null || PLANTED.containsKey(loser.getUUID()))
                ? loser.position().add(0, loser.getBbHeight() * 0.5, 0) : c.loserAim;
        // Daño: el del lado ganador + una fracción del perdedor. El líder pone el de su técnica entero y
        // cada ayudante la mitad; con uno por lado es dW + dL × fracción, como siempre.
        winner.clashRelaunch(to.subtract(from),
                ServerConfig.clashReturnSpeedMultiplier(),
                win.returnDamage() + lose.returnDamage() * ServerConfig.clashDamageSumFraction(),
                loser, ServerConfig.clashReturnHoming(), ServerConfig.clashReturnHomingRange(), RETURN_ARRIVAL_TICKS);
        lvl.playSound(null, from.x, from.y, from.z, com.hmc.zenkai.registry.ModSounds.KI_ATTACK_RELEASE_2.get(),
                SoundSource.PLAYERS, 1.5f, 1.0f);
    }

    /** Alguien murió, se desconectó, cambió de dimensión o un haz desapareció: se libera a
     *  todos y los haces que sobrevivan siguen su camino. Es la red que evita dejar a un
     *  jugador inmóvil para siempre. */
    private static void abort(MinecraftServer server, Clash c, ServerLevel lvl) {
        for (ServerLevel l : server.getAllLevels()) {
            for (Participant p : c.all()) {
                Entity e = l.getEntity(p.uuid);
                if (e instanceof LivingEntity le) {
                    releaseOwner(le, p.wasNoAi);
                    PLANTED.remove(p.uuid);
                }
                if (p.proj != null && l.getEntity(p.proj) instanceof KiProjectileEntity k) {
                    if (k.isClashFeeder()) k.discard();
                    else k.setClashHeld(false);
                }
                if (e instanceof ServerPlayer sp) {
                    PacketDistributor.sendToPlayer(sp,
                            ClashResultPacket.aborted(c.id));
                }
            }
            if (c.orb != null && l.getEntity(c.orb) instanceof ClashOrbEntity orb) orb.discard();
        }
    }
}
