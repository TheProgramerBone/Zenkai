package com.hmc.zenkai.feature.barrier;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.machine.HostileTargets;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Registro EN MEMORIA de las cúpulas activas de los generadores de barrera (0.7.2), por nivel. Lo mantiene cada
 * generador desde su tick (alta mientras está en pie y con FE, baja al caer, quitarse o descargarse su chunk): no se
 * guarda en disco porque al cargar el mundo cada generador se vuelve a registrar en su primer tick.
 *
 * NO va en ProtectedZones a propósito: aquello es de las estructuras. Aquí se frenan spawns hostiles, se empuja a los
 * hostiles y se paran los proyectiles de ki de fuera; el antigrifeo de bloques, con dueño y ajustes, va en BarrierGuard.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class BarrierFields {
    private BarrierFields() {}

    /** Tope de radio (bloques). Constante: es coste de rendimiento (búsquedas y render), no balance. */
    public static final int MAX_RADIUS = 48;

    public record Field(BlockPos pos, Vec3 center, double radius) {
        public boolean contains(Vec3 p) { return p.distanceToSqr(center) <= radius * radius; }
    }

    /** Punto donde un segmento entra en una cúpula, y de qué generador es. */
    public record Hit(BlockPos generator, Vec3 point) {}

    private static final Map<Level, Map<BlockPos, Field>> BY_LEVEL = new WeakHashMap<>();

    public static void set(Level level, BlockPos pos, double radius) {
        if (radius <= 0) { remove(level, pos); return; }
        double r = Math.min(MAX_RADIUS, radius);
        BY_LEVEL.computeIfAbsent(level, l -> new HashMap<>()).put(pos.immutable(), new Field(pos.immutable(), Vec3.atCenterOf(pos), r));
    }

    public static void remove(Level level, BlockPos pos) {
        Map<BlockPos, Field> m = BY_LEVEL.get(level);
        if (m != null) m.remove(pos);
    }

    public static boolean isActive(Level level, BlockPos pos) {
        Map<BlockPos, Field> m = BY_LEVEL.get(level);
        return m != null && m.containsKey(pos);
    }

    /** Generadores cuya cúpula activa contiene {@code p}. */
    public static java.util.List<BlockPos> domesAt(Level level, Vec3 p) {
        Map<BlockPos, Field> m = BY_LEVEL.get(level);
        if (m == null || m.isEmpty()) return java.util.List.of();
        java.util.List<BlockPos> out = new java.util.ArrayList<>(1);
        for (Field f : m.values()) if (f.contains(p)) out.add(f.pos());
        return out;
    }

    /** ¿Está {@code p} dentro de alguna cúpula activa de este nivel? */
    public static boolean insideAny(Level level, Vec3 p) {
        Map<BlockPos, Field> m = BY_LEVEL.get(level);
        if (m == null || m.isEmpty()) return false;
        for (Field f : m.values()) if (f.contains(p)) return true;
        return false;
    }

    /**
     * ¿Hay una cúpula que tenga dentro a {@code target} y fuera a {@code source}? Para el área de una explosión de fuera:
     * lo de dentro queda a cubierto.
     */
    public static boolean shields(Level level, Vec3 source, Vec3 target) {
        Map<BlockPos, Field> m = BY_LEVEL.get(level);
        if (m == null || m.isEmpty()) return false;
        for (Field f : m.values()) if (f.contains(target) && !f.contains(source)) return true;
        return false;
    }

    /**
     * Primera cúpula en la que ENTRA el segmento from→to (from fuera, el segmento corta la esfera), con el punto de
     * entrada. Lo que sale desde dentro (from dentro) nunca choca: los disparos de dentro salen libres.
     */
    @Nullable
    public static Hit crossing(Level level, Vec3 from, Vec3 to) {
        return crossing(level, from, to, pos -> false);
    }

    /** Igual, saltándose las cúpulas que dejan pasar este disparo ({@code open}, por posición del generador). */
    @Nullable
    public static Hit crossing(Level level, Vec3 from, Vec3 to, java.util.function.Predicate<BlockPos> open) {
        Map<BlockPos, Field> m = BY_LEVEL.get(level);
        if (m == null || m.isEmpty()) return null;
        Vec3 d = to.subtract(from);
        double a = d.lengthSqr();
        if (a < 1.0e-9) return null;
        Hit best = null;
        double bestT = Double.MAX_VALUE;
        for (Field f : m.values()) {
            if (f.contains(from) || open.test(f.pos())) continue;
            Vec3 oc = from.subtract(f.center());
            double b = 2 * oc.dot(d), c = oc.lengthSqr() - f.radius() * f.radius();
            double disc = b * b - 4 * a * c;
            if (disc < 0) continue;
            double t = (-b - Math.sqrt(disc)) / (2 * a);
            if (t < 0 || t > 1 || t >= bestT) continue;
            bestT = t;
            best = new Hit(f.pos(), from.add(d.scale(t)));
        }
        return best;
    }

    /** ¿Se frena este spawn? Hostil, por spawn del mundo (no un huevo, un generador de mobs ni un comando) y dentro. */
    public static boolean blocksSpawn(Level level, Entity e, MobSpawnType type, double x, double y, double z) {
        if (!HostileTargets.isHostile(e)) return false;
        if (type != MobSpawnType.NATURAL && type != MobSpawnType.CHUNK_GENERATION && type != MobSpawnType.PATROL
                && type != MobSpawnType.REINFORCEMENT) return false;
        return insideAny(level, new Vec3(x, y, z));
    }

    @SubscribeEvent
    public static void onPositionCheck(MobSpawnEvent.PositionCheck event) {
        if (blocksSpawn(event.getLevel().getLevel(), event.getEntity(), event.getSpawnType(), event.getX(), event.getY(), event.getZ())) {
            event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        }
    }
}
