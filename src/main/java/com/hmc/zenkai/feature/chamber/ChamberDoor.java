package com.hmc.zenkai.feature.chamber;

import com.hmc.zenkai.content.block.ChamberBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * La PUERTA común de las cámaras multibloque (contención y tanque de recuperación; 0.7.2, decisión del usuario del
 * 2026-12-09): antes cada máquina llevaba su copia de {@code setOpen}/{@code toggleDoor}. Reglas, que valen para las dos:
 * <ul>
 *   <li><b>Puerta cerrada = máquina trabajando.</b> Quien entra se queda DE PIE en su columna, libre de salir, mientras la
 *       puerta está abierta; al cerrarse (clic o cupo lleno) los que están dentro quedan sentados y arranca.</li>
 *   <li><b>Abierta + clic = cerrar</b> (y empezar), nunca soltar: el clic sobre una puerta abierta con alguien dentro
 *       soltaba al ocupante, y en las cámaras grandes, que no se cierran solas con columnas libres, no había forma de empezar.</li>
 *   <li><b>Cerrada + clic = abrir y soltar</b> (como se decidió el 2026-11-16: el clic de quien sea corta). Si el que hace clic
 *       es un ocupante, se suelta solo él.</li>
 *   <li><b>Cierre automático</b> cuando todas las columnas tienen a alguien válido de pie, tras {@link #FILL_GRACE_TICKS}
 *       de gracia para que no sea brusco (una 1x1x2 arranca sola, como siempre).</li>
 * </ul>
 */
public final class ChamberDoor {
    private ChamberDoor() {}

    /** Ticks que pasan con el cupo lleno antes de que la puerta se cierre sola. */
    public static final int FILL_GRACE_TICKS = 20;

    /** OPEN en cada pieza de la cámara (el frente entero es la puerta; lo lee la colisión de cada una) y su sonido. */
    public static void setOpen(Level level, BlockPos pos, @Nullable ChamberGroup g, boolean open) {
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof ChamberBlock) || st.getValue(ChamberBlock.OPEN) == open) return;
        if (g == null) {
            level.setBlock(pos, st.setValue(ChamberBlock.OPEN, open), 3);
        } else {
            for (ChamberPiece m : g.members()) {
                BlockPos q = m.self().getBlockPos();
                BlockState ms = level.getBlockState(q);
                if (ms.is(st.getBlock())) level.setBlock(q, ms.setValue(ChamberBlock.OPEN, open), 3);
            }
        }
        level.playSound(null, pos, open ? com.hmc.zenkai.registry.ModSounds.CHAMBER_DOOR_OPEN.get() : com.hmc.zenkai.registry.ModSounds.CHAMBER_DOOR_CLOSE.get(),
                SoundSource.BLOCKS, 0.8f, 1.0f);
    }

    /**
     * ¿Con estos de pie (ya validados) quedaría la cámara llena? Reparte cada uno en el cuadrado libre más al fondo de su
     * tamaño, sumado a lo que ya está {@code taken}, y mira si sobra alguna columna. Falso si no hay nadie (ni de pie ni {@code alreadyPresent}: fijados en espera). Suelta (sin
     * grupo, gametests), la columna es la propia pieza.
     */
    public static boolean wouldFill(@Nullable ChamberGroup g, BlockPos single, List<? extends Entity> standing,
                                    Predicate<BlockPos> taken, boolean alreadyPresent) {
        Set<BlockPos> temp = new HashSet<>();
        Predicate<BlockPos> tk = c -> taken.test(c) || temp.contains(c);
        for (Entity e : standing) {
            List<BlockPos> sq = g == null ? (tk.test(single) ? null : List.of(single))
                    : g.freeSquare(ChamberGroup.footprint(e), tk);
            if (sq != null) temp.addAll(sq);
        }
        if (temp.isEmpty() && !alreadyPresent) return false;
        for (BlockPos c : g == null ? List.of(single) : g.columnsRearFirst()) {
            if (!tk.test(c)) return false;
        }
        return true;
    }

    /** Separación entre el frente de la cámara y el borde de la caja de quien sale (que no roce la puerta). */
    private static final double EXIT_GAP = 0.15;

    /**
     * SALIDA SIEMPRE POR LA PUERTA (pedido del usuario 2026-12-09): un mini teletransporte que deja a quien sale de pie
     * delante del frente, a ras del suelo de la cámara, mirando hacia fuera. Antes se le soltaba donde estaba sentado y
     * salía andando (o no salía: un mob al fondo de una 3x3 se quedaba dentro y la puerta lo volvía a fijar; con la
     * puerta cerrada, el que se iba solo quedaba encerrado entre el cristal).
     *
     * Sitio: el punto del frente a la altura de su columna (así cada uno sale por delante de donde estaba) y, si está
     * tapado, los demás puntos del frente de la cámara, también un bloque más arriba (un escalón delante). Si no hay
     * ninguno libre, se abre la puerta para que salga andando: nunca se le deja dentro sin salida.
     */
    public static void exitThroughDoor(ServerLevel level, AABB box, Direction facing, LivingEntity e) {
        double half = e.getBbWidth() / 2.0;
        int w = (int) Math.round(facing.getAxis() == Direction.Axis.Z ? box.getXsize() : box.getZsize());
        // Coordenada a lo ancho del frente de quien sale, y del centro de cada columna del frente (la suya primero).
        boolean alongX = facing.getAxis() == Direction.Axis.Z;
        double min = alongX ? box.minX : box.minZ;
        double own = Math.max(min + half, Math.min(min + w - half, alongX ? e.getX() : e.getZ()));
        java.util.List<Double> lateral = new java.util.ArrayList<>();
        lateral.add(own);
        for (int i = 0; i < w; i++) {
            double c = Math.max(min + half, Math.min(min + w - half, min + i + 0.5));
            if (Math.abs(c - own) > 1e-6) lateral.add(c);
        }
        lateral.sort(java.util.Comparator.comparingDouble(c -> Math.abs(c - own)));
        // Distancia al frente: la cara de la puerta + media caja + el hueco.
        double out = switch (facing) {
            case NORTH -> box.minZ - half - EXIT_GAP;
            case SOUTH -> box.maxZ + half + EXIT_GAP;
            case WEST -> box.minX - half - EXIT_GAP;
            default -> box.maxX + half + EXIT_GAP;   // EAST
        };
        for (int dy = 0; dy <= 1; dy++) {
            for (double c : lateral) {
                Vec3 to = alongX ? new Vec3(c, box.minY + dy, out) : new Vec3(out, box.minY + dy, c);
                if (!level.noCollision(e, e.getDimensions(e.getPose()).makeBoundingBox(to))) continue;
                Vec3 from = e.position();
                if (e instanceof ServerPlayer sp) {
                    sp.teleportTo(level, to.x, to.y, to.z, facing.toYRot(), sp.getXRot());
                } else {
                    e.moveTo(to.x, to.y, to.z, facing.toYRot(), e.getXRot());
                    e.setYHeadRot(facing.toYRot());
                    if (e instanceof Mob m) m.getNavigation().stop();
                }
                e.setDeltaMovement(Vec3.ZERO);
                e.resetFallDistance();
                // Destello en los dos extremos y un «zip» corto: se lee como un teletransporte y no como un tirón.
                double hh = e.getBbHeight() / 2.0;
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, from.x, from.y + hh, from.z, 12, half, hh, half, 0.02);
                level.sendParticles(ParticleTypes.REVERSE_PORTAL, to.x, to.y + hh, to.z, 12, half, hh, half, 0.02);
                level.playSound(null, to.x, to.y, to.z, com.hmc.zenkai.registry.ModSounds.CHAMBER_EXIT.get(), SoundSource.BLOCKS, 0.5f, 1.0f);
                return;
            }
        }
        // Frente tapado por completo: la puerta se abre para que salga por su pie.
        BlockPos any = BlockPos.containing(box.minX, box.minY, box.minZ);
        BlockState st = level.getBlockState(any);
        if (st.getBlock() instanceof ChamberBlock && !st.getValue(ChamberBlock.OPEN)) {
            for (BlockPos q : BlockPos.betweenClosed(any, BlockPos.containing(box.maxX - 1e-3, box.maxY - 1e-3, box.maxZ - 1e-3))) {
                BlockState qs = level.getBlockState(q);
                if (qs.getBlock() instanceof ChamberBlock) level.setBlock(q.immutable(), qs.setValue(ChamberBlock.OPEN, true), 3);
            }
        }
    }
}
