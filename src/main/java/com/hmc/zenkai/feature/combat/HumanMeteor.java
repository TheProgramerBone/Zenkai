package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.DragonBalls.DragonBalls;
import com.hmc.zenkai.content.blockentity.DragonBalls.NamekDragonBalls;
import com.hmc.zenkai.registry.ModDimensions;
import com.hmc.zenkai.registry.ModGameRules;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.worldgen.ProtectedZones;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * «Meteorito humano» (P5.1): un rival lanzado (agarre, o golpe pesado desde media carga) sale en LÍNEA RECTA, atraviesa los
 * bloques blandos y, contra algo duro, deja un cráter; el recorrido depende de cuánto más PL tenga quien lanza y al agotarse
 * el impulso cae. Solo servidor.
 * <p>
 * Se vigila desde el tick del SERVIDOR y no desde el del atacante: los NPC también lanzan. Cada vuelo guarda su propia
 * velocidad porque la de la entidad muere al chocar (y la de un jugador la mueve su cliente): tras romper se la devolvemos.
 * <p>
 * Reglas de rotura: {@code zenkai_enableKiGriefing}; nunca zonas protegidas (se comprueba ANTES de publicar el evento, para
 * no soltar el aviso «no puedes romper» por cada bloque ni borrar registros de bloques puestos por jugadores); con atacante
 * jugador un {@link BlockEvent.BreakEvent} por bloque (claims); con atacante NPC, {@code mobGriefing}. Nada suelta objetos.
 * Los topes son constantes a propósito: protegen el rendimiento del servidor.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class HumanMeteor {
    private HumanMeteor() {}

    public static final float MAX_HARDNESS = 3.0f;
    public static final int MAX_BLOCKS_PER_FLIGHT = 120;
    private static final int MAX_BLOCKS_PER_TICK = 12;
    private static final int MAX_BLOCKS_PER_SERVER_TICK = 48;
    private static final int MAX_CRATER_BLOCKS = 40;
    private static final int MAX_DEBRIS = 6;
    private static final int MAX_TICKS = 80;
    /** Velocidad (bloques/tick) por debajo de la cual un golpe no lanza y un choque no deja cráter. */
    public static final double MIN_SPEED = 0.9;
    /** Bloques por tick mientras dura el impulso (el paquete de velocidad admite hasta 3,9). */
    private static final double SPEED = 1.8;
    /** Recorrido que cuesta cada bloque roto: atravesar frena. */
    private static final double BLOCK_COST = 0.35;
    /** Con menos recorrido que este no hay lanzamiento (resistencia al empuje casi total). */
    private static final double MIN_DISTANCE = 1.5;

    /** Recorrido según PL de quien lanza ÷ PL del lanzado (tabla elegida por el usuario, 2026-12-07). Función pura. */
    public static double distanceFor(double ratio) {
        if (ratio < 1.0) return 3.0 + 2.0 * Math.max(0.0, ratio);
        if (ratio < 2.0) return 8.0 + (ratio - 1.0) * 8.0;
        if (ratio < 5.0) return 16.0 + (ratio - 2.0) / 3.0 * 16.0;
        return 32.0 + Math.min(1.0, (ratio - 5.0) / 5.0) * 16.0;
    }

    /** Recorrido real: la tabla, por la carga (0-1) y por lo que no aguante la resistencia al empuje. */
    public static double launchDistance(LivingEntity attacker, LivingEntity victim, double charge) {
        double ratio = (double) ImpactFx.physicalOf(attacker) / Math.max(1L, ImpactFx.physicalOf(victim));
        double resist = victim.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE);
        return distanceFor(ratio) * charge * Math.max(0.0, 1.0 - resist);
    }

    /** Recorrido que cuesta llevarse por delante a alguien, y a cuántos como mucho. */
    private static final double BOWL_COST = 3.0;
    private static final int MAX_BOWLED = 8;
    /** Se arrolla a quien valga menos que esto respecto al lanzado; contra el resto, el lanzado se estrella. */
    private static final double BOWL_RATIO = 0.75;
    /** Parte del daño que queda cuando el impulso ya se agotó. */
    private static final double FORCE_FLOOR = 0.6;

    /**
     * Qué pasa al golpear (daño, aturdimiento): lo pone quien lanza. {@code victim} = el lanzado al estrellarse, null si solo
     * arrolla a {@code other} y sigue. {@code force} = 0,6 a 1 según el impulso que le quedaba.
     */
    @FunctionalInterface
    public interface Impact {
        void crash(@Nullable LivingEntity victim, @Nullable LivingEntity other, double force);
    }

    private static final class Flight {
        final UUID attacker;
        final ResourceKey<Level> dimension;
        final Impact impact;
        final Vec3 direction;
        Vec3 velocity;
        /** Recorrido que le queda al impulso; a 0 deja de ir recto y cae. */
        double remaining;
        final double full;
        /** A quiénes se llevó ya por delante: cada uno cobra una vez. */
        final java.util.Set<UUID> bowled = new java.util.HashSet<>();
        boolean powered = true;
        Vec3 last;
        int age;
        int broken;
        /** Ticks en los que se ignoran las colisiones: acabamos de abrirle paso y el aviso de choque es viejo. */
        int grace;

        Flight(UUID attacker, ResourceKey<Level> dimension, Vec3 direction, double distance, Vec3 from, Impact impact) {
            this.attacker = attacker;
            this.dimension = dimension;
            this.direction = direction;
            this.velocity = direction.scale(SPEED);
            this.remaining = this.full = distance;
            this.last = from;
            this.impact = impact;
        }

        double force() { return FORCE_FLOOR + (1.0 - FORCE_FLOOR) * Math.max(0.0, Math.min(1.0, remaining / full)); }
    }

    private static final Map<UUID, Flight> FLIGHTS = new HashMap<>();
    private static int serverBudget;

    /** Lanza a {@code victim} en línea recta hacia {@code aim}. Falso si el recorrido no da para lanzar. */
    public static boolean launch(LivingEntity victim, LivingEntity attacker, Vec3 aim, double distance, Impact impact) {
        if (!(victim.level() instanceof ServerLevel level) || !victim.isAlive() || distance < MIN_DISTANCE) return false;
        if (victim instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultNPC) return false;
        // Casi horizontal = horizontal: apuntando a un rival pegado al suelo, medio grado hacia abajo lo clavaba al salir.
        Vec3 dir = Math.abs(aim.y) < 0.2 ? new Vec3(aim.x, 0, aim.z) : aim;
        if (dir.lengthSqr() < 1.0e-6) return false;
        dir = dir.normalize();
        FLIGHTS.put(victim.getUUID(), new Flight(attacker.getUUID(), level.dimension(), dir, distance, victim.position(), impact));
        victim.setDeltaMovement(dir.scale(SPEED));
        victim.hurtMarked = true;
        GrabPulsePacket.send(victim, attacker.getId(), GrabPulsePacket.THROWN);
        return true;
    }

    public static boolean isFlying(UUID victim) {
        return FLIGHTS.containsKey(victim);
    }

    /** Un lanzado cuyo atacante se va deja de vigilarse (no hay quién cobre el impacto). */
    public static void removeByAttacker(UUID attacker) {
        FLIGHTS.values().removeIf(f -> f.attacker.equals(attacker));
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FLIGHTS.clear();
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (FLIGHTS.isEmpty()) return;
        serverBudget = MAX_BLOCKS_PER_SERVER_TICK;
        MinecraftServer server = event.getServer();
        // Copia: el choque hace daño, y una muerte puede volver a tocar el mapa mientras se recorre.
        for (UUID id : new ArrayList<>(FLIGHTS.keySet())) {
            Flight flight = FLIGHTS.get(id);
            if (flight == null) continue;
            if (!tick(server, id, flight)) {
                FLIGHTS.remove(id, flight);
                ServerLevel level = server.getLevel(flight.dimension);
                if (level != null && level.getEntity(id) instanceof LivingEntity victim) GrabPulsePacket.send(victim, -1, GrabPulsePacket.LANDED);
            }
        }
    }

    /** Falso = el vuelo terminó y hay que olvidarlo. */
    private static boolean tick(MinecraftServer server, UUID id, Flight flight) {
        ServerLevel level = server.getLevel(flight.dimension);
        if (level == null) return false;
        // Víctima descargada, muerta o en otra dimensión: fuera, sin dejar nada pendiente.
        if (!(level.getEntity(id) instanceof LivingEntity victim) || !victim.isAlive()) return false;
        if (!(level.getEntity(flight.attacker) instanceof LivingEntity attacker) || !attacker.isAlive()) return false;
        if (++flight.age > MAX_TICKS) return false;

        LivingEntity other = null;
        for (LivingEntity o : level.getEntitiesOfClass(LivingEntity.class, victim.getBoundingBox().inflate(0.3),
                x -> x != victim && x != attacker && x.isAlive() && !(x instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultNPC))) {
            if (flight.bowled.contains(o.getUUID())) continue;
            if (flight.powered && flight.bowled.size() < MAX_BOWLED && weaker(o, victim)) {
                bowl(o, flight);
                continue;
            }
            other = o;
            break;
        }
        if (other != null) return crash(level, attacker, victim, other, flight);

        Path path = clearPath(level, attacker, victim, flight);
        if (path == Path.BLOCKED) return crash(level, attacker, victim, null, flight);
        if (path == Path.OPENED) flight.grace = 2;

        // ¿Se quedó pegado a algo? Con jugadores el aviso de colisión del servidor no es fiable: se mira cuánto avanzó,
        // dándole margen a que le llegue la velocidad.
        double moved = victim.position().distanceTo(flight.last);
        flight.last = victim.position();
        if (flight.grace > 0) {
            flight.grace--;
        } else if (flight.powered) {
            boolean stuck = flight.age > (victim instanceof ServerPlayer ? 8 : 2) && moved < SPEED * 0.3;
            boolean hitWall = flight.age > 2 && (victim.horizontalCollision
                    || victim.verticalCollision && Math.abs(flight.direction.y) > 0.2);
            if (stuck || hitWall) return crash(level, attacker, victim, null, flight);
        } else if (victim.horizontalCollision || victim.verticalCollision || victim.onGround()) {
            return crash(level, attacker, victim, null, flight);
        }

        if (flight.powered) {
            flight.remaining -= SPEED;
            if (flight.remaining <= 0) {
                flight.powered = false;   // se acabó el impulso: conserva algo de inercia y cae
                flight.velocity = flight.direction.scale(0.5);
            }
            victim.setDeltaMovement(flight.velocity);
            victim.hurtMarked = true;
            victim.fallDistance = 0.0f;
        } else {
            // Caída libre de una entidad viva en el aire (gravedad y rozamiento vanilla).
            Vec3 v = flight.velocity;
            flight.velocity = new Vec3(v.x * 0.91, (v.y - 0.08) * 0.98, v.z * 0.91);
        }
        return true;
    }

    private static boolean weaker(LivingEntity other, LivingEntity thrown) {
        return ImpactFx.physicalOf(other) < ImpactFx.physicalOf(thrown) * BOWL_RATIO;
    }

    /** El lanzado se lleva por delante a alguien más débil y sigue, con menos impulso. */
    private static void bowl(LivingEntity other, Flight flight) {
        flight.bowled.add(other.getUUID());
        flight.impact.crash(null, other, flight.force());
        flight.remaining -= BOWL_COST;
        // Sale despedido hacia delante y arriba: si se quedara en medio, el lanzado parecería atravesarlo sin tocarlo.
        other.setDeltaMovement(flight.direction.x * 0.7, 0.4, flight.direction.z * 0.7);
        other.hurtMarked = true;
    }

    private enum Path { CLEAR, OPENED, BLOCKED }

    /** Abre el camino del próximo tramo. {@code BLOCKED} = hay algo que no se puede romper o se acabó el cupo. */
    private static Path clearPath(ServerLevel level, LivingEntity attacker, LivingEntity victim, Flight flight) {
        if (!ModGameRules.enableKiGriefing(level.getServer())) return Path.CLEAR;   // choca como siempre
        Vec3 v = flight.velocity;
        // El suelo solo cuenta si cae con fuerza: si no, cualquier vuelo rasante lo iría excavando.
        double vy = v.y < 0 && v.y > -MIN_SPEED ? 0 : v.y;
        AABB box = victim.getBoundingBox();
        box = new AABB(box.minX, box.minY + 0.05, box.minZ, box.maxX, box.maxY, box.maxZ);
        AABB swept = box.expandTowards(v.x * 1.5, vy * 1.5, v.z * 1.5);

        List<BlockPos> inTheWay = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(BlockPos.containing(swept.minX, swept.minY, swept.minZ),
                BlockPos.containing(swept.maxX, swept.maxY, swept.maxZ))) {
            BlockState state = level.getBlockState(p);
            if (state.isAir() || state.getCollisionShape(level, p).isEmpty()) continue;
            inTheWay.add(p.immutable());
        }
        if (inTheWay.isEmpty()) return Path.CLEAR;
        inTheWay.sort((a, b) -> Double.compare(a.distToCenterSqr(victim.position()), b.distToCenterSqr(victim.position())));

        // Contra lo que no se rompe (o sin cupo) solo hay choque cuando YA lo toca: el barrido mira casi tres bloques
        // por delante y cortar ahí lo dejaría clavado en el aire antes de llegar.
        AABB touching = victim.getBoundingBox().inflate(0.35, 0.0, 0.35);
        int now = 0;
        for (BlockPos p : inTheWay) {
            if (now >= MAX_BLOCKS_PER_TICK || serverBudget <= 0) break;   // el resto, en el siguiente tick
            if (flight.broken >= MAX_BLOCKS_PER_FLIGHT || !breakable(level, p, level.getBlockState(p))
                    || !allowedBy(level, p, attacker)) {
                if (now == 0 && touching.intersects(new AABB(p))) return Path.BLOCKED;
                break;                                                    // y tampoco se excava por detrás
            }
            destroy(level, p, now < 4);
            flight.broken++;
            flight.remaining -= BLOCK_COST;
            serverBudget--;
            now++;
        }
        return now > 0 ? Path.OPENED : Path.CLEAR;
    }

    /** Filtros que no dependen de quién ataca. */
    private static boolean breakable(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.hasBlockEntity() || state.is(ModTags.Blocks.KI_INDESTRUCTIBLE)) return false;
        // Las esferas del dragón no tienen dureza: sin esto un lanzamiento las borraría del mundo.
        if (state.getBlock() instanceof DragonBalls || state.getBlock() instanceof NamekDragonBalls) return false;
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0f || hardness > MAX_HARDNESS) return false;
        // enableStructureProtection devuelve la NEGACIÓN de la gamerule: falso = protección activa.
        if (ModGameRules.enableStructureProtection(level.getServer())) return true;
        return level.dimension() != ModDimensions.HTC_LEVEL && !ProtectedZones.isProtected(level, pos);
    }

    private static boolean allowedBy(ServerLevel level, BlockPos pos, LivingEntity attacker) {
        if (attacker instanceof ServerPlayer sp) {
            return sp.mayInteract(level, pos)
                    && !NeoForge.EVENT_BUS.post(new BlockEvent.BreakEvent(level, pos, level.getBlockState(pos), sp)).isCanceled();
        }
        return EventHooks.canEntityGrief(level, attacker)
                && !com.hmc.zenkai.feature.barrier.BarrierGuard.blocksMobGrief(level, pos);
    }

    /** Quita el bloque sin soltar nada (deja su fluido si lo tenía). */
    private static void destroy(ServerLevel level, BlockPos pos, boolean fx) {
        BlockState state = level.getBlockState(pos);
        if (fx) level.levelEvent(2001, pos, Block.getId(state));
        level.setBlock(pos, state.getFluidState().createLegacyBlock(), Block.UPDATE_ALL);
    }

    private static boolean crash(ServerLevel level, LivingEntity attacker, LivingEntity victim,
                                 @Nullable LivingEntity other, Flight flight) {
        double speed = flight.velocity.length();
        // Cráter si llega con impulso (o cayendo con fuerza); una caída suave tras agotarlo no abre nada.
        if (flight.powered || speed >= MIN_SPEED) {
            Vec3 dir = speed < 1.0e-4 ? new Vec3(0, -1, 0) : flight.velocity.scale(1.0 / speed);
            // Contra el suelo el cráter nace EN el suelo: centrado en el cuerpo apenas rozaba unos bloques (usuario, 2026-12-07).
            Vec3 center = victim.onGround()
                    ? new Vec3(victim.getX() + dir.x * 0.8, victim.getY() - 0.3, victim.getZ() + dir.z * 0.8)
                    : victim.getBoundingBox().getCenter().add(dir.scale(0.8));
            strike(level, attacker, center, Math.max(2.0, Math.min(3.0, 1.5 + speed * 0.8)));
        }
        victim.setDeltaMovement(Vec3.ZERO);
        victim.hurtMarked = true;
        flight.impact.crash(victim, other, flight.force());
        return false;
    }

    /** Un cráter con sus efectos en {@code c}, con las mismas reglas que un lanzado. También lo usa el golpe pesado al
     *  máximo contra un bloque. */
    public static void strike(ServerLevel level, LivingEntity attacker, Vec3 c, double radius) {
        level.sendParticles(ParticleTypes.EXPLOSION, c.x, c.y, c.z, 3, radius * 0.4, radius * 0.3, radius * 0.4, 0);
        level.sendParticles(ParticleTypes.CLOUD, c.x, c.y, c.z, 14, radius * 0.5, 0.3, radius * 0.5, 0.04);
        level.playSound(null, c.x, c.y, c.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.9f, 0.9f);
        if (!ModGameRules.enableKiGriefing(level.getServer())) return;

        int r = (int) Math.ceil(radius);
        BlockPos center = BlockPos.containing(c);
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-r, -r, -r), center.offset(r, r, r))) {
            if (Vec3.atCenterOf(p).distanceToSqr(c) > radius * radius) continue;
            BlockState state = level.getBlockState(p);
            if (!state.isAir() && !state.getCollisionShape(level, p).isEmpty()) found.add(p.immutable());
        }
        // De dentro afuera: si se alcanza el tope, el hueco sigue siendo redondo.
        found.sort((a, b) -> Double.compare(Vec3.atCenterOf(a).distanceToSqr(c), Vec3.atCenterOf(b).distanceToSqr(c)));

        int removed = 0, debris = 0;
        for (BlockPos p : found) {
            if (removed >= MAX_CRATER_BLOCKS) break;
            BlockState state = level.getBlockState(p);
            if (!breakable(level, p, state) || !allowedBy(level, p, attacker)) continue;
            // Unos pocos saltan como escombro y el resto desaparece.
            if (debris < MAX_DEBRIS && removed % 3 == 0 && state.getFluidState().isEmpty()
                    && level.getBlockState(p.above()).isAir()) {
                FallingBlockEntity falling = FallingBlockEntity.fall(level, p, state);
                falling.dropItem = false;
                falling.disableDrop();   // al caer se deshace: sin esto volvía a colocarse y tapaba el cráter
                Vec3 out = Vec3.atCenterOf(p).subtract(c);
                double len = Math.max(0.3, out.horizontalDistance());
                falling.setDeltaMovement(out.x / len * 0.3, 0.45 + level.random.nextDouble() * 0.25, out.z / len * 0.3);
                falling.hurtMarked = true;
                debris++;
            } else {
                destroy(level, p, removed % 6 == 0);
            }
            removed++;
        }
    }
}
