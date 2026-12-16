package com.hmc.zenkai.feature.nest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekCrabEntity;
import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity;
import com.hmc.zenkai.feature.barrier.BarrierFields;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.worldgen.NamekNest;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Población de cangrejos de los nidos de Namek. Mientras hay un jugador en una cámara mantiene hasta {@link #MAX_CRABS}
 * saliendo de sus madrigueras y a su madre enterrada ({@link NamekNests}), y lanza a unos y otra contra quien rompa un huevo. Fuera de las cámaras no hace nada.
 * Cifras fijas en código, como las del nido de Saibaman: son un tope contra granjas y contra el rendimiento.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekNestSystem {
    private NamekNestSystem() {}

    public static final ResourceLocation NAMEK = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "namek");
    public static final int MAX_CRABS = 5;
    private static final int STEP = 20;
    private static final int REFILL_MIN = 1200, REFILL_SPREAD = 1200;
    /** Sin nadie en la cámara durante esto, la siguiente visita la encuentra llena otra vez. */
    private static final int FORGET_AFTER = 2400;
    /** Desde el centro, en planta y en altura, hasta donde un jugador cuenta como «en el nido». */
    private static final double NEAR = 40.0, NEAR_Y = 30.0;
    /** Alcance del recuento: la cámara, sus galerías y lo que un cangrejo pueda perseguir. */
    private static final double COUNT_RADIUS = 72.0;
    private static final double ALARM_RADIUS = 48.0;

    private static final class Clock {
        long lastSeen = Long.MIN_VALUE / 2;
        long nextSpawn;
    }

    private static final Map<ServerLevel, Map<BlockPos, Clock>> CLOCKS = new WeakHashMap<>();

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) return;
        if (level.getGameTime() % STEP != 0 || !level.dimension().location().equals(NAMEK)) return;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            NamekNest.Chamber ch = NamekNest.chamberAt(level, player.getBlockX(), player.getBlockZ());
            if (ch == null) continue;
            double dx = player.getX() - ch.x(), dz = player.getZ() - ch.z();
            if (dx * dx + dz * dz > NEAR * NEAR || Math.abs(player.getY() - ch.floor()) > NEAR_Y) continue;
            tickChamber(level, ch);
        }
    }

    private static void tickChamber(ServerLevel level, NamekNest.Chamber ch) {
        long now = level.getGameTime();
        Clock clock = CLOCKS.computeIfAbsent(level, l -> new HashMap<>()).computeIfAbsent(center(ch), p -> new Clock());
        boolean fresh = now - clock.lastSeen > FORGET_AFTER;
        clock.lastSeen = now;
        if (fresh) {
            // Un respiro antes de contar: las entidades guardadas cargan después que los bloques y se duplicarían.
            clock.nextSpawn = now + 2 * STEP;
            return;
        }
        NamekNests.get(level).tick(level, ch, now);
        if (now < clock.nextSpawn) return;
        int have = count(level, ch);
        if (have >= MAX_CRABS) {
            clock.nextSpawn = now + REFILL_MIN;
            return;
        }
        // Con el nido vacío salen de golpe; si solo faltan algunos, de uno en uno.
        fill(level, ch, have == 0 ? MAX_CRABS : 1);
        clock.nextSpawn = now + REFILL_MIN + level.getRandom().nextInt(REFILL_SPREAD);
    }

    public static BlockPos center(NamekNest.Chamber ch) {
        return new BlockPos(ch.x(), ch.floor(), ch.z());
    }

    public static List<NamekCrabEntity> crabsOf(ServerLevel level, NamekNest.Chamber ch) {
        BlockPos center = center(ch);
        return level.getEntitiesOfClass(NamekCrabEntity.class, new AABB(center).inflate(COUNT_RADIUS),
                crab -> crab.isAlive() && center.equals(crab.nest()));
    }

    public static int count(ServerLevel level, NamekNest.Chamber ch) {
        return crabsOf(level, ch).size();
    }

    /** Saca hasta {@code amount} cangrejos por las madrigueras, sin pasar del tope. Devuelve cuántos salieron. */
    public static int fill(ServerLevel level, NamekNest.Chamber ch, int amount) {
        int room = Math.min(amount, MAX_CRABS - count(level, ch));
        List<BlockPos> burrows = NamekNest.burrowSpots(ch);
        int first = level.getRandom().nextInt(burrows.size());
        int out = 0;
        for (int i = 0; i < room; i++) {
            if (spawn(level, ch, burrows.get((first + i) % burrows.size()))) out++;
        }
        return out;
    }

    private static boolean spawn(ServerLevel level, NamekNest.Chamber ch, BlockPos burrow) {
        if (!level.isLoaded(burrow)) return false;
        if (BarrierFields.insideAny(level, Vec3.atCenterOf(burrow))) return false;
        NamekCrabEntity crab = ModEntities.NAMEK_CRAB.get().create(level);
        if (crab == null) return false;
        var random = level.getRandom();
        for (int attempt = 0; attempt < 24; attempt++) {
            int spread = 1 + attempt / 8;
            BlockPos p = burrow.offset(random.nextInt(2 * spread + 1) - spread, random.nextInt(4), random.nextInt(2 * spread + 1) - spread);
            if (!level.getBlockState(p.below()).blocksMotion()) continue;
            crab.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, random.nextFloat() * 360f, 0f);
            if (!level.noCollision(crab) || level.containsAnyLiquid(crab.getBoundingBox())) continue;
            crab.setNest(center(ch));
            EventHooks.finalizeMobSpawn(crab, level, level.getCurrentDifficultyAt(p), MobSpawnType.EVENT, null);
            level.addFreshEntity(crab);
            crab.playEmerge();
            return true;
        }
        return false;
    }

    /** Lo llama el bloque de huevos al desaparecer. Solo cuenta un puesto de huevo de la cámara de esa mancha. */
    public static void onEggRemoved(ServerLevel level, BlockPos pos) {
        if (!level.dimension().location().equals(NAMEK)) return;
        NamekNest.Chamber ch = NamekNest.chamberAt(level, pos.getX(), pos.getZ());
        if (ch == null) return;
        Player culprit = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, ALARM_RADIUS,
                EntitySelector.NO_CREATIVE_OR_SPECTATOR);
        onEggRemoved(level, ch, pos, culprit);
    }

    /** La parte que no depende de la dimensión ni del generador (la usan los gametests). Devuelve a cuántos enfureció. */
    public static int onEggRemoved(ServerLevel level, NamekNest.Chamber ch, BlockPos pos, @Nullable LivingEntity culprit) {
        if (culprit == null || !NamekNest.isEggSpot(ch, pos)) return 0;
        List<NamekCrabEntity> crabs = crabsOf(level, ch);
        for (NamekCrabEntity crab : crabs) crab.setTarget(culprit);
        BlockPos center = center(ch);
        for (NamekCrabMotherEntity mother : level.getEntitiesOfClass(NamekCrabMotherEntity.class, new AABB(center).inflate(COUNT_RADIUS),
                m -> m.isAlive() && center.equals(m.nest()))) {
            mother.wake(culprit);
        }
        return crabs.size();
    }
}
