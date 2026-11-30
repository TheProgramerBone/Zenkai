package com.hmc.zenkai.client.capsule;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.client.fx.PostFx;
import com.hmc.zenkai.feature.capsule.CapsuleReveal;
import com.hmc.zenkai.feature.capsule.CapsuleRevealPayload;
import com.hmc.zenkai.feature.capsule.CapsuleZone;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Cliente del escaneo por capas de las cápsulas (P6.6). Retiene los bloques que el pegado del servidor manda a la zona y
 * los suelta capa a capa cuando el plano del escaneo los deja atrás: lo que aparece es SIEMPRE el bloque real que llegó
 * (el fallo del plan era «la animación no coincide con los bloques reales»).
 *
 * POR QUÉ RETENER Y NO ESCONDER AL DIBUJAR: esconder bloques del render de chunks obliga a tocar la compilación de
 * secciones, y con Sodium (instalado con Iris para los shaderpacks) esa ruta no es la de vanilla. Retener la actualización
 * en {@code ClientLevel.setServerVerifiedBlockState} (mixin {@code ClientLevelRevealMixin}) vale con cualquier
 * renderizador y con pack. Los datos de block entity de esas posiciones se retienen igual ({@code BlockEntityDataRevealMixin}):
 * vanilla los descarta si el bloque aún no existe en el cliente, y un cartel perdería su texto.
 *
 * Coste del atajo: durante el escaneo (1-3 s) el cliente no choca con lo que aún no ve y la luz que manda el servidor
 * ya cuenta con el tejado escondido. El servidor sigue mandando: un jugador dentro de la zona recibe la corrección de vanilla.
 *
 * NUNCA QUEDA A MEDIAS: cada escaneo se termina solo a los {@link #TIMEOUT_S} segundos de su final aunque el reloj vaya
 * raro; al cambiar de nivel, reaparecer o desconectar se sueltan o se tiran sus retenidos; y un chunk que se descarga o
 * se vuelve a recibir entero pierde sus retenidos (el chunk nuevo ya trae los bloques reales).
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID, value = Dist.CLIENT)
public final class CapsuleRevealClient {
    private CapsuleRevealClient() {}

    /** Segundos de gracia tras el final calculado antes de soltar a la fuerza lo que quede retenido. */
    static final double TIMEOUT_S = 3.0;
    /** Segundos que el efecto sigue vivo tras revelar la última capa (destellos que se apagan). */
    static final double TAIL_S = 0.8;

    static final List<Reveal> ACTIVE = new ArrayList<>();
    /**
     * Banderas al poner un bloque retenido: las mismas que vanilla para un bloque que manda el servidor. Se probó (2026-11-29)
     * soltar a 10 Hz y forzar la reconstrucción inmediata de la sección porque en capturas seguidas faltaban bloques bajo el
     * plano: era la ráfaga de capturas, que bloquea el render y no deja subir las mallas; con UNA captura y el juego
     * corriendo coincide exacto. Se quitó lo uno y lo otro (restaban fluidez sin arreglar nada).
     */
    private static final int APPLY_FLAGS = 19;

    /** Un escaneo en curso. Capas relativas a {@link #min} (0..side−1). */
    static final class Reveal {
        final ClientLevel level;
        final BlockPos min;
        final int side;
        final CapsuleReveal.Plan plan;
        final int tier;
        final double t0;
        /** Retenidos por capa: posición (asLong) → último estado recibido. */
        final Long2ObjectOpenHashMap<BlockState>[] pending;
        final Long2ObjectOpenHashMap<List<ClientboundBlockEntityDataPacket>> pendingBe = new Long2ObjectOpenHashMap<>();
        /** Capas por debajo de este número ya reveladas. */
        int revealed;
        /** Reloj de {@link PostFx} en que se reveló cada capa (NaN = aún no). */
        final double[] revealedAt;
        /** Celdas (x, z empaquetadas como x·64 + z) con bloque visible de cada capa, para el contorno y las chispas. */
        final IntArrayList[] cells;
        /** Las mismas celdas como conjunto (índice x·64 + z), para saber qué lado de una celda da al exterior de su capa. */
        final java.util.BitSet[] mask;
        double finishedAt = Double.NaN;
        /** Bloques que acaban de aparecer y cuándo: el destello con el que entra cada uno (se purga en el render). */
        final it.unimi.dsi.fastutil.longs.LongArrayList recentPos = new it.unimi.dsi.fastutil.longs.LongArrayList();
        final it.unimi.dsi.fastutil.doubles.DoubleArrayList recentAt = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();

        @SuppressWarnings("unchecked")
        Reveal(ClientLevel level, BlockPos min, int side, CapsuleReveal.Plan plan, int tier, double t0) {
            this.level = level;
            this.min = min;
            this.side = side;
            this.plan = plan;
            this.tier = tier;
            this.t0 = t0;
            this.pending = new Long2ObjectOpenHashMap[side];
            this.revealedAt = new double[side];
            this.cells = new IntArrayList[side];
            this.mask = new java.util.BitSet[side];
            for (int i = 0; i < side; i++) {
                pending[i] = new Long2ObjectOpenHashMap<>();
                revealedAt[i] = Double.NaN;
                cells[i] = new IntArrayList();
                mask[i] = new java.util.BitSet();
            }
        }

        /** Capa relativa de la posición, o −1 si cae fuera de la zona. */
        int layerOf(BlockPos p) {
            int x = p.getX() - min.getX(), y = p.getY() - min.getY(), z = p.getZ() - min.getZ();
            if (x < 0 || y < 0 || z < 0 || x >= side || y >= side || z >= side) return -1;
            return y;
        }

        /** Ticks (con fracción) desde el arranque, en el reloj de efectos: se para en pausa y frena con la cámara lenta. */
        double ticks(double now) { return (now - t0) * 20.0; }

        boolean done() { return revealed >= side; }

        /** Tick de aparición de una posición de la zona (su capa y su anillo, {@link CapsuleReveal.Plan#blockTick}). */
        double blockTick(BlockPos p, int y) {
            return plan.blockTick(y, CapsuleReveal.ring(p.getX() - min.getX(), p.getZ() - min.getZ(), side));
        }

        /** ¿Sigue escondida? Capas ya completas no; la capa en curso, hasta el tick de su anillo; las de arriba, sí. */
        boolean held(BlockPos p, int y, double now) {
            if (y < revealed) return false;
            if (y > revealed) return true;
            return ticks(now) < blockTick(p, y);
        }
    }

    // ------------------------------------------------------------------ arranque

    public static void start(CapsuleRevealPayload p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (p.side() <= 0 || p.side() > 64) return;
        start(mc.level, p.min(), p.side(), p.plan(), p.tier());
    }

    static Reveal start(ClientLevel level, BlockPos min, int side, CapsuleReveal.Plan plan, int tier) {
        // Otro escaneo en la misma zona (dos aperturas seguidas): el viejo se termina ya, sin dejar nada retenido.
        Iterator<Reveal> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Reveal o = it.next();
            if (o.level == level && overlaps(o, min, side)) {
                flushAll(o);
                it.remove();
            }
        }
        Reveal r = new Reveal(level, min, side, plan, tier, PostFx.clock());
        ACTIVE.add(r);
        return r;
    }

    private static boolean overlaps(Reveal o, BlockPos min, int side) {
        return o.min.getX() < min.getX() + side && min.getX() < o.min.getX() + o.side
                && o.min.getY() < min.getY() + side && min.getY() < o.min.getY() + o.side
                && o.min.getZ() < min.getZ() + side && min.getZ() < o.min.getZ() + o.side;
    }

    /**
     * Solo depuración ({@code /zkvfx capsule} y el puente): repite el escaneo sobre lo que YA hay construido en la zona de
     * una cápsula soltada en {@code anchor}. Quita en el cliente los bloques de la zona y los vuelve a poner con el escaneo;
     * el servidor no se entera (un cartel pierde el texto hasta que se recargue el chunk). Devuelve los bloques retenidos.
     */
    public static int startDebug(BlockPos anchor, int radius) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return 0;
        BlockPos min = CapsuleZone.pasteMin(anchor, radius);
        int side = CapsuleZone.side(radius);
        IntArrayList order = new IntArrayList();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = 0; y < side; y++) {
            for (int x = 0; x < side; x++) {
                for (int z = 0; z < side; z++) {
                    m.set(min.getX() + x, min.getY() + y, min.getZ() + z);
                    BlockState st = level.getBlockState(m);
                    // Como la captura: el fluido suelto no se guarda.
                    if (st.isAir() || st.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) continue;
                    order.add(CapsuleZone.pack(x, y, z));
                }
            }
        }
        CapsuleReveal.Plan plan = CapsuleReveal.plan(order.toIntArray(), Integer.MAX_VALUE);
        if (plan == null) return 0;
        Reveal r = start(level, min, side, plan, tierForRadius(radius));
        for (int i = 0; i < order.size(); i++) {
            int p = order.getInt(i);
            m.set(min.getX() + CapsuleZone.unpackX(p), min.getY() + CapsuleZone.unpackY(p), min.getZ() + CapsuleZone.unpackZ(p));
            r.pending[CapsuleZone.unpackY(p)].put(m.asLong(), level.getBlockState(m));
            level.setBlock(m, Blocks.AIR.defaultBlockState(), APPLY_FLAGS);
        }
        return order.size();
    }

    private static int tierForRadius(int radius) {
        for (com.hmc.zenkai.feature.capsule.CapsuleTier t : com.hmc.zenkai.feature.capsule.CapsuleTier.values()) {
            if (t.radius() == radius) return t.ordinal();
        }
        return 0;
    }

    // ------------------------------------------------------------------ retener (desde los mixins)

    /** true = retenido (el mixin cancela la actualización). Solo hilo principal, como la propia actualización. */
    public static boolean interceptBlock(ClientLevel level, BlockPos pos, BlockState state) {
        if (ACTIVE.isEmpty()) return false;
        for (Reveal r : ACTIVE) {
            if (r.level != level) continue;
            int y = r.layerOf(pos);
            if (y < 0 || applying) continue;
            if (!r.held(pos, y, PostFx.clock())) continue;
            // Aire sin nada retenido ahí (la cápsula que se quita al abrirla, o un bloque roto): nada que revelar, pasa ya.
            // Con algo retenido, se anota encima para que al revelar quede lo último que dijo el servidor.
            if (state.isAir() && !r.pending[y].containsKey(pos.asLong())) continue;
            r.pending[y].put(pos.asLong(), state);
            return true;
        }
        return false;
    }

    /** true = retenido hasta que se revele su bloque. */
    public static boolean interceptBlockEntity(ClientboundBlockEntityDataPacket packet) {
        if (ACTIVE.isEmpty()) return false;
        ClientLevel level = Minecraft.getInstance().level;
        BlockPos pos = packet.getPos();
        for (Reveal r : ACTIVE) {
            if (r.level != level) continue;
            int y = r.layerOf(pos);
            if (y < 0 || applying || !r.held(pos, y, PostFx.clock())) continue;
            r.pendingBe.computeIfAbsent(pos.asLong(), k -> new ArrayList<>(1)).add(packet);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ revelar

    /** Avanza los escaneos con el reloj de efectos. Lo llaman el tick del cliente y el render (cada fotograma). */
    static void update() {
        if (ACTIVE.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        double now = PostFx.clock();
        Iterator<Reveal> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Reveal r = it.next();
            if (r.level != mc.level) { it.remove(); continue; }   // otro nivel: sus chunks ya no existen
            double t = r.ticks(now);
            while (!r.done() && (r.revealed < r.plan.yFrom() || r.revealed > r.plan.yTo()
                    || t >= r.plan.revealTick(r.revealed))) {
                revealLayer(r, r.revealed, now);
            }
            // Capa en curso: suelta los bloques cuyo anillo ya ha llegado (del centro hacia fuera).
            if (!r.done() && t >= r.plan.layerStart(r.revealed)) revealPartial(r, r.revealed, t, now);
            if (!r.done() && t >= r.plan.totalTicks() + TIMEOUT_S * 20.0) flushAll(r);
            if (r.done() && Double.isNaN(r.finishedAt)) r.finishedAt = now;
            if (r.done() && now - r.finishedAt > TAIL_S) it.remove();
        }
    }

    private static void revealLayer(Reveal r, int y, double now) {
        r.revealed = y + 1;   // ANTES de aplicar: así el mixin ya no retiene esta capa
        r.revealedAt[y] = now;
        Long2ObjectOpenHashMap<BlockState> layer = r.pending[y];
        if (layer.isEmpty()) return;
        for (Long2ObjectMap.Entry<BlockState> e : layer.long2ObjectEntrySet()) apply(r, y, e.getLongKey(), e.getValue(), now);
        layer.clear();
    }

    /** Suelta de la capa en curso los bloques cuyo tick de aparición ya pasó (≤ 529 por fotograma en netherita). */
    private static void revealPartial(Reveal r, int y, double t, double now) {
        Long2ObjectOpenHashMap<BlockState> layer = r.pending[y];
        if (layer.isEmpty()) return;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        var it = layer.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            Long2ObjectMap.Entry<BlockState> e = it.next();
            m.set(e.getLongKey());
            if (t < r.blockTick(m, y)) continue;
            long key = e.getLongKey();
            BlockState st = e.getValue();
            it.remove();
            apply(r, y, key, st, now);
        }
    }

    /** Pone el bloque retenido (sin que el mixin lo vuelva a retener), su block entity y lo anota para el dibujo. */
    private static void apply(Reveal r, int y, long key, BlockState st, double now) {
        BlockPos p = BlockPos.of(key);
        applying = true;
        try {
            r.level.setServerVerifiedBlockState(p, st, APPLY_FLAGS);
            List<ClientboundBlockEntityDataPacket> be = r.pendingBe.remove(key);
            ClientPacketListener conn = Minecraft.getInstance().getConnection();
            if (be != null && conn != null) for (ClientboundBlockEntityDataPacket pk : be) conn.handleBlockEntityData(pk);
        } finally {
            applying = false;
        }
        if (!st.isAir()) {
            int cell = (p.getX() - r.min.getX()) * 64 + (p.getZ() - r.min.getZ());
            r.cells[y].add(cell);
            r.mask[y].set(cell);
            r.recentPos.add(key);
            r.recentAt.add(now);
        }
    }

    /** true mientras se pone un bloque retenido: el mixin lo deja pasar. */
    private static boolean applying;

    /** Revela de golpe lo que quede (final forzado, cambio de escaneo o reaparición). */
    static void flushAll(Reveal r) {
        double now = PostFx.clock();
        while (!r.done()) revealLayer(r, r.revealed, now);
        r.pendingBe.clear();
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post e) { update(); }

    /** Chunk descargado o recibido entero: lo retenido allí sobra (el chunk nuevo trae los bloques reales). */
    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load e) {
        if (e.getLevel().isClientSide()) dropChunk(e.getChunk().getPos());
    }

    @SubscribeEvent
    public static void onChunkUnload(ChunkEvent.Unload e) {
        if (e.getLevel().isClientSide()) dropChunk(e.getChunk().getPos());
    }

    private static void dropChunk(ChunkPos cp) {
        for (Reveal r : ACTIVE) {
            for (Long2ObjectOpenHashMap<BlockState> layer : r.pending) {
                if (layer.isEmpty()) continue;
                layer.keySet().removeIf(l -> (BlockPos.getX(l) >> 4) == cp.x && (BlockPos.getZ(l) >> 4) == cp.z);
            }
            r.pendingBe.keySet().removeIf(l -> (BlockPos.getX(l) >> 4) == cp.x && (BlockPos.getZ(l) >> 4) == cp.z);
        }
    }

    /** Reaparecer en el mismo nivel conserva los chunks: se suelta lo retenido. Con otro nivel, se descarta. */
    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone e) {
        ClientLevel level = Minecraft.getInstance().level;
        for (Reveal r : ACTIVE) if (r.level == level) flushAll(r);
        ACTIVE.clear();
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut e) { ACTIVE.clear(); }
}
