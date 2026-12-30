package com.hmc.zenkai.event;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Talado de árboles enteros: agachado y con un hacha, picar un tronco cuesta más cuanto mayor es el árbol y al romperlo cae
 * el resto (de esa altura hacia arriba; lo de abajo queda como tocón). Vale para árboles de cualquier mod que use las tags
 * {@code minecraft:logs} y {@code minecraft:leaves} (o los bloques de verruga de los hongos del Nether). Se apaga con
 * {@code tree_felling.enabled} en la config del servidor. La copa cae con los troncos, soltando lo mismo que al decaer.
 *
 * <p>Una construcción de troncos no se tala: hacen falta hojas NATURALES (no puestas a mano) pegadas a los troncos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class TreeFellingHandler {
    private TreeFellingHandler() {}

    private static final int MAX_LOGS = 256;
    /** Alcance horizontal desde el tronco picado: corta la cadena en un bosque de copas y troncos pegados. */
    private static final int MAX_SPREAD = 12;
    private static final int MIN_LEAVES = 4;
    /** Hasta dónde llega una copa, en pasos de hoja a hoja desde un tronco; las grandes de Namek pasan de 7. */
    private static final int MAX_LEAF_STEPS = 12;
    private static final int MAX_LEAVES = 2048;
    /** Cada tronco de más alarga el picado esta fracción del primero, hasta el tope. */
    private static final float SLOW_PER_LOG = 0.3f;
    private static final float MAX_SLOW = 25f;

    /** El árbol ya medido de cada jugador: {@code BreakSpeed} se pregunta en cada tick de picado. */
    private record Cached(BlockPos pos, long until, int logs) {}

    private static final Map<String, Cached> CACHE = new ConcurrentHashMap<>();
    /** Quién está talando: los troncos que rompe el talado no vuelven a talar. */
    private static final Set<UUID> FELLING = new HashSet<>();

    private static boolean wantsToFell(Player player, BlockState state) {
        return ServerConfig.treeFellingEnabled() && player.isShiftKeyDown() && state.is(BlockTags.LOGS)
                && player.getMainHandItem().canPerformAction(ItemAbilities.AXE_DIG);
    }

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        BlockPos pos = event.getPosition().orElse(null);
        if (pos == null || !wantsToFell(player, event.getState())) return;
        String key = player.level().isClientSide + ":" + player.getUUID();
        long now = player.level().getGameTime();
        Cached cached = CACHE.get(key);
        if (cached == null || !cached.pos.equals(pos) || now >= cached.until) {
            cached = new Cached(pos.immutable(), now + 10, tree(player.level(), pos).size());
            CACHE.put(key, cached);
        }
        if (cached.logs > 1) {
            float slow = Math.min(MAX_SLOW, 1f + SLOW_PER_LOG * (cached.logs - 1));
            event.setNewSpeed(event.getNewSpeed() / slow);
        }
    }

    // Última prioridad: si una protección canceló la rotura, no cae nada más.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) return;
        if (!wantsToFell(player, event.getState()) || FELLING.contains(player.getUUID())) return;
        List<BlockPos> logs = tree(player.level(), event.getPos());
        if (logs.size() <= 1) return;
        // Antes de romper nada: sin troncos ya no se sabe qué hojas eran de este árbol.
        List<BlockPos> canopy = canopy(player.level(), logs);
        FELLING.add(player.getUUID());
        try {
            // El primero es el picado: lo rompe vanilla al salir de este evento.
            for (int i = 1; i < logs.size(); i++) {
                ItemStack axe = player.getMainHandItem();
                if (!axe.canPerformAction(ItemAbilities.AXE_DIG)) break; // se rompió el hacha
                // Por el camino del jugador: permisos, protecciones, botín, desgaste y estadísticas como a mano.
                player.gameMode.destroyBlock(logs.get(i));
            }
            dropCanopy(player, canopy);
        } finally {
            FELLING.remove(player.getUUID());
        }
    }

    /**
     * Los troncos del árbol al que pertenece {@code origin} (el primero de la lista), o solo él si no parece un árbol: mismo
     * bloque, unidos también en diagonal, de su altura hacia arriba.
     */
    public static List<BlockPos> tree(BlockGetter level, BlockPos origin) {
        Block log = level.getBlockState(origin).getBlock();
        List<BlockPos> logs = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        Set<BlockPos> leaves = new HashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        open.add(origin.immutable());
        seen.add(origin.immutable());
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (!open.isEmpty() && logs.size() < MAX_LOGS) {
            BlockPos at = open.poll();
            logs.add(at);
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        m.setWithOffset(at, dx, dy, dz);
                        BlockState state = level.getBlockState(m);
                        if (naturalLeaves(state)) {
                            leaves.add(m.immutable());
                        } else if (state.is(log) && m.getY() >= origin.getY()
                                && Math.abs(m.getX() - origin.getX()) <= MAX_SPREAD
                                && Math.abs(m.getZ() - origin.getZ()) <= MAX_SPREAD && seen.add(m.immutable())) {
                            open.add(m.immutable());
                        }
                    }
                }
            }
        }
        return leaves.size() >= MIN_LEAVES ? logs : List.of(origin.immutable());
    }

    /**
     * Las hojas que son de estos troncos: alcanzables de hoja en hoja y más cerca de ellos que de cualquier otro tronco, para
     * no pelar el árbol de al lado.
     */
    public static List<BlockPos> canopy(BlockGetter level, List<BlockPos> logs) {
        Set<BlockPos> own = new HashSet<>(logs);
        Map<BlockPos, Integer> mine = spread(level, logs, null);
        Set<BlockPos> others = new HashSet<>();
        for (BlockPos leaf : mine.keySet()) {
            for (Direction d : Direction.values()) {
                BlockPos n = leaf.relative(d);
                if (!own.contains(n) && level.getBlockState(n).is(BlockTags.LOGS)) others.add(n);
            }
        }
        Map<BlockPos, Integer> theirs = spread(level, others, mine.keySet());
        List<BlockPos> out = new ArrayList<>();
        mine.forEach((leaf, steps) -> {
            if (steps < theirs.getOrDefault(leaf, Integer.MAX_VALUE)) out.add(leaf);
        });
        return out;
    }

    /** Pasos de cara en cara desde los troncos, solo a través de hojas (y, si se pide, solo de {@code within}). */
    private static Map<BlockPos, Integer> spread(BlockGetter level, Iterable<BlockPos> from, Set<BlockPos> within) {
        Map<BlockPos, Integer> steps = new LinkedHashMap<>();
        List<BlockPos> edge = new ArrayList<>();
        from.forEach(edge::add);
        for (int step = 1; step <= MAX_LEAF_STEPS && !edge.isEmpty(); step++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos at : edge) {
                for (Direction d : Direction.values()) {
                    BlockPos n = at.relative(d);
                    if (steps.size() >= MAX_LEAVES || steps.containsKey(n) || (within != null && !within.contains(n))
                            || !canopyLeaves(level.getBlockState(n))) continue;
                    steps.put(n, step);
                    next.add(n);
                }
            }
            edge = next;
        }
        return steps;
    }

    // Sin partículas ni desgaste de hacha: una copa grande son cientos de bloques.
    private static void dropCanopy(ServerPlayer player, List<BlockPos> canopy) {
        ServerLevel level = player.serverLevel();
        for (BlockPos pos : canopy) {
            BlockState state = level.getBlockState(pos);
            if (!canopyLeaves(state) || !level.mayInteract(player, pos)) continue;
            Block.dropResources(state, level, pos);
            level.removeBlock(pos, false);
        }
    }

    /**
     * Hojas que caen con el árbol. En las de Namek cuentan también las persistentes: el propio generador marca así las
     * lejanas al tronco ({@code FarLeavesDecorator}) y si no quedaría la copa flotando.
     */
    private static boolean canopyLeaves(BlockState state) {
        return naturalLeaves(state) || state.is(ModBlocks.AJISA_LEAVES.get()) || state.is(ModBlocks.MIRE_LEAVES.get());
    }

    private static boolean naturalLeaves(BlockState state) {
        if (state.is(BlockTags.WART_BLOCKS)) return true;
        return state.is(BlockTags.LEAVES)
                && !(state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT));
    }
}
