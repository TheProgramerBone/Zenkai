package com.hmc.zenkai.feature.chamber;

import com.hmc.zenkai.content.block.ChamberBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Formación de las cámaras multibloque (0.7.2; decisiones del usuario del 2026-12-09). Mismo reparto que los tanques de
 * transporte ({@code TankFormation}): las piezas iguales pegadas forman PRISMAS de base cuadrada, aquí 1x1 a 3x3 y alto 2
 * a 4. Determinista: se toma el componente de piezas unidas, se recorre de abajo arriba (y, x, z) y cada pieza libre es la
 * esquina mínima de un prisma; se prueba base 3, 2 y 1, cada una crece hacia arriba mientras la capa siguiente esté
 * entera, libre y con un fluido compatible, y gana el de más volumen. Una pieza que no llega a alto 2 queda INERTE.
 *
 * NO SE UNEN: piezas de bloques distintos (cámara y tanque de recuperación), de dueños distintos ni con fluidos distintos.
 * Una pieza sin dueño sí se une, y adopta el de la cámara (la mitad de arriba de las cámaras viejas no tenía).
 *
 * CUÁNDO. Perezosa, como los tanques: cada pieza sin cámara lo intenta en su tick ({@link #tick}), y una pieza nueva al
 * lado de una cámara la deshace y la vuelve a formar con ella. Quitar una pieza o descargar su chunk deshace su cámara
 * ({@link #pieceRemoved}, {@link #pieceUnloaded}) y el resto se vuelve a formar en el siguiente tick. Inertes y aplazadas
 * reintentan cada {@link #RETRY_TICKS}.
 *
 * CHUNKS SIN CARGAR (trampa pensada antes de pagarla): si el componente toca una posición sin cargar NO se forma nada y
 * sus piezas siguen sueltas, sin trabajar. Si se formara a medias, el guía de la cámara pequeña no tendría las mejoras de
 * almacenamiento del guía de verdad y al fijar la capacidad recortaría el fluido de las partes: se perdería en cada carga.
 */
public final class ChamberFormation {
    private ChamberFormation() {}

    public static final int MAX_WIDTH = 3;
    public static final int MIN_HEIGHT = 2, MAX_HEIGHT = 4;
    /** Ticks entre dos intentos de una pieza inerte o aplazada. */
    public static final int RETRY_TICKS = 20;
    /** Tope del componente que se recorre de una vez: una pared de miles de piezas no congela el tick. */
    private static final int MAX_COMPONENT = 512;

    private static final Map<BlockEntity, Long> NEXT_TRY = new WeakHashMap<>();

    /**
     * Cada tick de servidor de cada pieza. @return true si la pieza es parte de una cámara formada al acabar.
     */
    public static boolean tick(ChamberPiece piece) {
        ChamberGroup g = piece.chamberGroup();
        if (g != null && g.valid()) return true;
        BlockEntity be = piece.self();
        Level level = be.getLevel();
        if (level == null || level.isClientSide || be.isRemoved()) return false;
        // ARMADO POR CLIC (0.7.2): una pieza colocada por el jugador espera a que le hagan clic derecho (assemble). Solo se
        // rehace sola la que YA estaba armada (su estado de bloque lo recuerda: al cargar el chunk) o la de un mundo
        // anterior, que no lleva la marca de «manual».
        if (!autoEligible(piece)) return false;
        Long next = NEXT_TRY.get(be);
        if (next != null && level.getGameTime() < next) return false;
        build(piece, false);
        g = piece.chamberGroup();
        return g != null && g.valid();
    }

    /** ¿Puede formarse sola? Armada antes (estado de unión guardado) o anterior al armado por clic. */
    private static boolean autoEligible(ChamberPiece piece) {
        return !piece.chamberManual() || ChamberBlock.isFormed(piece.self().getBlockState());
    }

    /**
     * Clic derecho del jugador en una pieza suelta: arma la cámara con todo lo que esté pegado (unir piezas nuevas a una
     * cámara formada también pasa por aquí: se deshace y se vuelve a formar con ellas).
     * @return true si la pieza queda en una cámara formada.
     */
    public static boolean assemble(ChamberPiece piece) {
        build(piece, true);
        ChamberGroup g = piece.chamberGroup();
        return g != null && g.valid();
    }

    /** Que la pieza vuelva a intentarlo en su próximo tick. */
    public static void retrySoon(ChamberPiece piece) { NEXT_TRY.remove(piece.self()); }

    private static void retryLater(ChamberPiece piece, Level level) {
        NEXT_TRY.put(piece.self(), level.getGameTime() + RETRY_TICKS);
    }

    /** Quitan la pieza: su cámara se deshace (si era el guía, las mejoras pasan a la siguiente) y el resto se rehace. */
    public static void pieceRemoved(ChamberPiece piece) {
        ChamberGroup g = piece.chamberGroup();
        if (g != null && g.valid()) {
            List<ChamberPiece> members = new ArrayList<>(g.members());
            boolean leaderLeaving = g.leader() == piece;
            dissolve(g, leaderLeaving);
            // El fluido y la FE de la cámara, enteros, acaban en UNA sola pieza (el guía, o su sucesor si se iba el guía): la parte
            // de la pieza rota y también la de cada pieza que queda (decisión del usuario 2026-12-10). Antes solo se pasaba la
            // de la rota y dissolve dejaba su parte en cada superviviente: en una 2x2x2, al ir rompiendo, siete ítems salían
            // con estado y no apilaban. Así las piezas rotas salen limpias y solo la última lleva el contenido.
            // chamberAbsorb no pasa por fill: la pieza suelta puede guardar más de su tope sin recortarlo (no trabaja ni fija
            // capacidad hasta formarse; al rehacer la cámara del mismo tamaño cabe todo). Todas las piezas están cargadas:
            // una cámara que toca un chunk sin cargar no llega a formarse.
            ChamberPiece heir = members.get(leaderLeaving ? 1 : 0);
            if (heir != piece && !heir.self().isRemoved()) {
                for (ChamberPiece m : members) {
                    if (m != heir && !(m != piece && m.self().isRemoved())) heir.chamberAbsorb(m);
                }
            }
            // Como en Oritech: sin una pieza la estructura se desarma entera; el resto vuelve a ser módulos sueltos que
            // el jugador arma otra vez con clic (las de mundos viejos, sin marca, se rehacen solas).
            Level level = piece.self().getLevel();
            if (level != null && !level.isClientSide) {
                for (ChamberPiece m : members) {
                    if (m == piece || m.self().isRemoved()) continue;
                    setState(level, m.self().getBlockPos(), m, null, 0, 0, 0, 0, 0);
                }
            }
        }
        piece.setChamberGroup(null);
    }

    /** Se descarga el chunk de la pieza: su cámara se deshace; las piezas cargadas esperan sueltas a que vuelva. */
    public static void pieceUnloaded(ChamberPiece piece) {
        ChamberGroup g = piece.chamberGroup();
        if (g != null && g.valid()) dissolve(g, false);
        piece.setChamberGroup(null);
    }

    /**
     * Deshace la cámara: el guía cierra la sesión y reparte las partes (las últimas primero y la suya al final, todas
     * calculadas sobre lo que tenía al empezar: ver {@link ChamberPiece#chamberDissolving}).
     */
    static void dissolve(ChamberGroup g, boolean leaderLeaving) {
        if (!g.valid()) return;
        g.invalidate();
        ChamberPiece leader = g.leader();
        leader.chamberDissolving();
        int n = g.size();
        for (int i = n - 1; i >= 1; i--) leader.chamberRelease(g.members().get(i), i, n, leaderLeaving && i == 1);
        leader.chamberRelease(leader, 0, n, false);
        for (ChamberPiece m : g.members()) {
            m.setChamberGroup(null);
            retrySoon(m);
        }
    }

    /** Forma las cámaras del componente de {@code start}. Solo servidor. Pública para los gametests. */
    public static void build(ChamberPiece start) { build(start, true); }

    /**
     * {@code full}: arma todo el componente (clic del jugador, gametests). Sin él (rehacer solo al cargar) el componente
     * se limita a las piezas que se pueden formar solas, para no tragarse las sueltas que el jugador aún no armó.
     */
    private static void build(ChamberPiece start, boolean full) {
        BlockEntity sbe = start.self();
        Level level = sbe.getLevel();
        if (level == null || level.isClientSide) return;
        Block block = sbe.getBlockState().getBlock();

        // 1. Componente: piezas del mismo bloque y del mismo dueño (una pieza SIN dueño vale con cualquiera y al formarse
        // adopta el de la cámara: ver MachineLock#adoptOwner). Si toca algo sin cargar, se aplaza entero.
        Map<BlockPos, ChamberPiece> comp = new HashMap<>();
        ArrayDeque<ChamberPiece> queue = new ArrayDeque<>();
        comp.put(sbe.getBlockPos(), start);
        queue.add(start);
        UUID owner = start.chamberOwner();
        boolean deferred = false;
        while (!queue.isEmpty() && comp.size() < MAX_COMPONENT) {
            ChamberPiece cur = queue.poll();
            for (Direction d : Direction.values()) {
                BlockPos np = cur.self().getBlockPos().relative(d);
                if (comp.containsKey(np)) continue;
                if (!level.isLoaded(np)) { deferred = true; continue; }
                BlockState ns = level.getBlockState(np);
                if (!ns.is(block)) continue;
                if (level.getBlockEntity(np) instanceof ChamberPiece o && !o.self().isRemoved()
                        && (full || autoEligible(o))) {
                    UUID theirs = o.chamberOwner();
                    if (theirs != null && owner != null && !theirs.equals(owner)) continue;
                    if (owner == null) owner = theirs;
                    comp.put(np, o);
                    queue.add(o);
                }
            }
        }
        if (deferred) {
            for (ChamberPiece p : comp.values()) {
                if (p.chamberGroup() == null || !p.chamberGroup().valid()) retryLater(p, level);
            }
            return;
        }

        // 2. Deshacer sus cámaras: cada pieza queda con su parte antes de repartir de nuevo.
        Set<ChamberGroup> groups = new HashSet<>();
        for (ChamberPiece p : comp.values()) {
            ChamberGroup g = p.chamberGroup();
            if (g != null && g.valid()) groups.add(g);
        }
        for (ChamberGroup g : groups) dissolve(g, false);

        // 3. Reparto en prismas, de abajo arriba.
        List<BlockPos> order = new ArrayList<>(comp.keySet());
        order.sort(Comparator.comparingInt((BlockPos q) -> q.getY()).thenComparingInt(BlockPos::getX)
                .thenComparingInt(BlockPos::getZ));
        Set<BlockPos> used = new HashSet<>();
        for (BlockPos p : order) {
            if (used.contains(p)) continue;
            int bestW = 0, bestH = 0;
            for (int w = MAX_WIDTH; w >= 1; w--) {
                int h = height(comp, used, p, w);
                if (h >= MIN_HEIGHT && w * w * h > bestW * bestW * bestH) {
                    bestW = w;
                    bestH = h;
                }
            }
            if (bestW == 0) {
                used.add(p);
                ChamberPiece lone = comp.get(p);
                lone.setChamberGroup(null);
                setState(level, p, lone, null, 0, 0, 0, 0, 0);
                retryLater(lone, level);
                continue;
            }
            List<ChamberPiece> members = new ArrayList<>();
            for (int y = 0; y < bestH; y++) {
                for (int x = 0; x < bestW; x++) {
                    for (int z = 0; z < bestW; z++) {
                        BlockPos q = p.offset(x, y, z);
                        used.add(q);
                        members.add(comp.get(q));
                    }
                }
            }
            form(level, members, p, bestW, bestH);
        }

        // 4. Las capabilities de cada pieza dependen de la cámara: que tuberías y cables vuelvan a preguntar.
        for (BlockPos p : comp.keySet()) level.invalidateCapabilities(p);
    }

    private static void form(Level level, List<ChamberPiece> members, BlockPos origin, int w, int h) {
        ChamberPiece leader = members.get(0);
        Direction facing = leader.self().getBlockState().getValue(ChamberBlock.FACING);
        ChamberGroup g = new ChamberGroup(members, origin, w, h, facing);
        // Las piezas sin dueño adoptan el de la cámara (el de cualquier pieza: en un componente solo hay uno).
        ChamberPiece owned = null;
        for (ChamberPiece m : members) if (m.chamberOwner() != null) { owned = m; break; }
        for (ChamberPiece m : members) {
            m.setChamberGroup(g);
            NEXT_TRY.remove(m.self());
            if (owned != null && m.self() instanceof com.hmc.zenkai.content.blockentity.LockableMachine a
                    && owned.self() instanceof com.hmc.zenkai.content.blockentity.LockableMachine b) {
                a.machineLock().adoptOwner(b.machineLock());
            }
        }
        for (int i = 1; i < members.size(); i++) leader.chamberAbsorb(members.get(i));
        for (ChamberPiece m : members) {
            BlockPos q = m.self().getBlockPos();
            setState(level, q, m, facing, q.getX() - origin.getX(), q.getY() - origin.getY(), q.getZ() - origin.getZ(), w, h);
        }
        leader.chamberFormed();
    }

    /**
     * Estado de bloque de una pieza: uniones según su sitio en el prisma ({@code w} = 0: suelta, todo false), frente de la
     * cámara y puerta cerrada. Solo escribe si cambia.
     */
    private static void setState(Level level, BlockPos q, ChamberPiece piece, @Nullable Direction facing,
                                 int dx, int dy, int dz, int w, int h) {
        BlockState st = piece.self().getBlockState();
        BlockState next = st.setValue(ChamberBlock.OPEN, false)
                .setValue(ChamberBlock.WEST, w > 0 && dx > 0)
                .setValue(ChamberBlock.EAST, w > 0 && dx < w - 1)
                .setValue(ChamberBlock.NORTH, w > 0 && dz > 0)
                .setValue(ChamberBlock.SOUTH, w > 0 && dz < w - 1)
                .setValue(ChamberBlock.DOWN, w > 0 && dy > 0)
                .setValue(ChamberBlock.UP, w > 0 && dy < h - 1);
        if (facing != null) next = next.setValue(ChamberBlock.FACING, facing);
        if (next != st) level.setBlock(q, next, 3);
    }

    /**
     * Alto del prisma de base {@code w} con esquina mínima {@code p} (como mucho {@link #MAX_HEIGHT}), o 0 si ni la
     * primera capa cabe. Cada capa debe estar entera en el componente, libre y con un fluido compatible con el resto.
     */
    private static int height(Map<BlockPos, ChamberPiece> comp, Set<BlockPos> used, BlockPos p, int w) {
        FluidStack[] prism = {FluidStack.EMPTY};
        int h = 0;
        while (h < MAX_HEIGHT && layerOk(comp, used, p.above(h), w, prism)) h++;
        return h;
    }

    private static boolean layerOk(Map<BlockPos, ChamberPiece> comp, Set<BlockPos> used, BlockPos base, int w,
                                   FluidStack[] prism) {
        FluidStack fluid = prism[0];
        for (int x = 0; x < w; x++) {
            for (int z = 0; z < w; z++) {
                BlockPos q = base.offset(x, 0, z);
                ChamberPiece piece = comp.get(q);
                if (piece == null || used.contains(q)) return false;
                FluidStack f = piece.chamberFluid();
                if (f.isEmpty()) continue;
                if (fluid.isEmpty()) fluid = f;
                else if (!FluidStack.isSameFluidSameComponents(fluid, f)) return false;
            }
        }
        prism[0] = fluid;   // la capa entera vale: el fluido del prisma queda fijado
        return true;
    }
}
