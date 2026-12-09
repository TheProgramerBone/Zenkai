package com.hmc.zenkai.feature.chamber;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cámaras multibloque (0.7.2, pieza 2 del plan): antes un ítem de cámara de contención o de tanque de recuperación era la
 * cámara ENTERA (dos bloques de alto); ahora es una pieza 1x1x1 y hacen falta dos. Decisión del usuario (2026-12-09): un
 * ítem viejo pasa a 2 piezas.
 *
 * <b>Cómo se sabe que un ítem es viejo.</b> No se puede: el ítem viejo y la pieza nueva son el mismo id con los mismos
 * componentes. Por eso la conversión se hace UNA sola vez por dueño del inventario, con una marca guardada: el jugador la
 * primera vez que entra con esta versión ({@link ZenkaiDataAttachments#CHAMBERS_MIGRATED}, conservada al morir y al
 * reencarnar) y cada chunk la primera vez que se carga ({@link ZenkaiDataAttachments#CHUNK_CHAMBERS_MIGRATED}). En ese
 * momento lo que hay dentro solo puede ser de antes. Un chunk recién generado se marca sin más.
 *
 * <b>Qué se convierte.</b> Jugador: inventario (y las shulkers que lleve, un nivel) y cofre de Ender. Chunk: los block
 * entities que son {@link Container} (cofres, barriles, tolvas, shulkers colocadas y los de otros mods que usan esa base).
 * NO: ítems tirados en el suelo, marcos, cofres de vagonetas o de burros, ni inventarios de mods que no son Container
 * (cajones, redes de almacenamiento): se perdería poco y tocar un «controlador» que enseña inventarios ajenos duplicaría.
 *
 * <b>Contra duplicados.</b> Un ítem CON estado guardado (MachineState: fluido, mejoras) se queda como está y suma UNA pieza
 * sin estado: el contenido viaja una vez. Sin estado, la cuenta se dobla y lo que no quepa en el stack va a otro hueco
 * del mismo inventario, al inventario del jugador o al suelo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class LegacyChamberItems {
    private LegacyChamberItems() {}

    /** Chunks cargados a la espera de convertir (al final del tick: tocar contenedores en plena carga no es seguro). */
    private static final Map<ServerLevel, Set<Long>> PENDING = new ConcurrentHashMap<>();

    public static boolean isChamberItem(ItemStack s) {
        return !s.isEmpty() && (s.is(ModBlocks.KI_CONTAINMENT_CHAMBER.get().asItem()) || s.is(ModBlocks.RECOVERY_TANK.get().asItem()));
    }

    /**
     * Convierte un stack en su sitio y devuelve lo que no cupo en él (piezas extra para otro hueco). Vacío si no es una
     * cámara. Pública para los gametests.
     */
    public static List<ItemStack> convert(ItemStack s) {
        List<ItemStack> extra = new ArrayList<>();
        if (!isChamberItem(s)) return extra;
        if (s.has(DataComponents.BLOCK_ENTITY_DATA)) {
            extra.add(new ItemStack(s.getItem()));   // la segunda pieza, sin estado
            return extra;
        }
        int add = s.getCount();
        int fit = Math.min(add, s.getMaxStackSize() - s.getCount());
        s.grow(fit);
        add -= fit;
        while (add > 0) {
            int n = Math.min(add, s.getMaxStackSize());
            extra.add(s.copyWithCount(n));
            add -= n;
        }
        return extra;
    }

    /** Las shulkers (y cualquier ítem con contenido) se convierten por dentro; lo que no quepa sale fuera. */
    private static List<ItemStack> convertNested(ItemStack s) {
        ItemContainerContents contents = s.get(DataComponents.CONTAINER);
        if (contents == null || contents == ItemContainerContents.EMPTY) return List.of();
        // Las 27 ranuras de una shulker, con sus huecos (copyInto copia cada stack: se puede tocar).
        net.minecraft.core.NonNullList<ItemStack> slots = net.minecraft.core.NonNullList.withSize(27, ItemStack.EMPTY);
        contents.copyInto(slots);
        boolean changed = false;
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack st : slots) {
            if (!isChamberItem(st)) continue;
            out.addAll(convert(st));
            changed = true;
        }
        if (!changed) return List.of();
        List<ItemStack> leftover = new ArrayList<>();
        for (ItemStack e : out) {
            ItemStack rest = insert(slots, e);
            if (!rest.isEmpty()) leftover.add(rest);
        }
        s.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(slots));
        return leftover;
    }

    /** Mete un stack en una lista de ranuras (primero juntando, después en huecos). Devuelve lo que no cupo. */
    private static ItemStack insert(List<ItemStack> slots, ItemStack stack) {
        for (ItemStack cur : slots) {
            if (stack.isEmpty()) return ItemStack.EMPTY;
            if (!cur.isEmpty() && ItemStack.isSameItemSameComponents(cur, stack)) {
                int move = Math.min(stack.getCount(), cur.getMaxStackSize() - cur.getCount());
                cur.grow(move);
                stack.shrink(move);
            }
        }
        for (int i = 0; i < slots.size() && !stack.isEmpty(); i++) {
            if (slots.get(i).isEmpty()) {
                slots.set(i, stack.copy());
                stack.setCount(0);
            }
        }
        return stack;
    }

    // ── Jugador ──────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) migratePlayer(sp);
    }

    /** Una sola vez por jugador. Pública para los gametests. @return piezas añadidas */
    public static int migratePlayer(ServerPlayer sp) {
        if (sp.getData(ZenkaiDataAttachments.CHAMBERS_MIGRATED.get())) return 0;
        sp.setData(ZenkaiDataAttachments.CHAMBERS_MIGRATED.get(), true);
        List<ItemStack> extra = new ArrayList<>();
        var inv = sp.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            extra.addAll(convert(s));
            extra.addAll(convertNested(s));
        }
        var ender = sp.getEnderChestInventory();
        List<ItemStack> enderExtra = new ArrayList<>();
        for (int i = 0; i < ender.getContainerSize(); i++) {
            ItemStack s = ender.getItem(i);
            enderExtra.addAll(convert(s));
            enderExtra.addAll(convertNested(s));
        }
        for (ItemStack s : enderExtra) {
            ItemStack rest = ender.addItem(s);
            if (!rest.isEmpty()) extra.add(rest);
        }
        int added = 0;
        for (ItemStack s : extra) {
            added += s.getCount();
            inv.placeItemBackInInventory(s);   // lo que no quepa cae al suelo junto al jugador
        }
        if (added > 0) Zenkai.LOGGER.info("Cámaras multibloque: {} pieza(s) extra para {}", added, sp.getGameProfile().getName());
        return added;
    }

    // ── Chunks ───────────────────────────────────────────────────────────────

    @SubscribeEvent
    public static void onChunkLoad(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || !(e.getChunk() instanceof LevelChunk chunk)) return;
        if (chunk.getData(ZenkaiDataAttachments.CHUNK_CHAMBERS_MIGRATED.get())) return;
        if (e.isNewChunk()) {
            chunk.setData(ZenkaiDataAttachments.CHUNK_CHAMBERS_MIGRATED.get(), true);
            chunk.setUnsaved(true);
            return;
        }
        PENDING.computeIfAbsent(sl, k -> ConcurrentHashMap.newKeySet()).add(chunk.getPos().toLong());
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post e) {
        if (PENDING.isEmpty()) return;
        for (var entry : PENDING.entrySet()) {
            ServerLevel sl = entry.getKey();
            for (Long key : List.copyOf(entry.getValue())) {
                entry.getValue().remove(key);
                net.minecraft.world.level.ChunkPos cp = new net.minecraft.world.level.ChunkPos(key);
                LevelChunk chunk = sl.getChunkSource().getChunkNow(cp.x, cp.z);
                if (chunk != null) migrateChunk(sl, chunk);   // descargado antes de tiempo: se hará en la próxima carga
            }
        }
        PENDING.values().removeIf(Set::isEmpty);
    }

    /** Una sola vez por chunk. Pública para los gametests. @return piezas añadidas */
    public static int migrateChunk(ServerLevel sl, LevelChunk chunk) {
        if (chunk.getData(ZenkaiDataAttachments.CHUNK_CHAMBERS_MIGRATED.get())) return 0;
        chunk.setData(ZenkaiDataAttachments.CHUNK_CHAMBERS_MIGRATED.get(), true);
        chunk.setUnsaved(true);
        int added = 0;
        for (BlockEntity be : List.copyOf(chunk.getBlockEntities().values())) {
            if (be instanceof Container c) added += migrateContainer(sl, be.getBlockPos(), c);
        }
        return added;
    }

    /** Convierte un contenedor; lo que no quepa cae encima del bloque. Pública para los gametests. */
    public static int migrateContainer(ServerLevel sl, BlockPos pos, Container c) {
        List<ItemStack> extra = new ArrayList<>();
        for (int i = 0; i < c.getContainerSize(); i++) {
            ItemStack s = c.getItem(i);
            extra.addAll(convert(s));
            extra.addAll(convertNested(s));
        }
        if (extra.isEmpty()) return 0;
        int added = 0;
        for (ItemStack s : extra) {
            added += s.getCount();
            for (int i = 0; i < c.getContainerSize() && !s.isEmpty(); i++) {
                ItemStack cur = c.getItem(i);
                if (cur.isEmpty() && c.canPlaceItem(i, s)) {
                    c.setItem(i, s.copy());
                    s.setCount(0);
                } else if (ItemStack.isSameItemSameComponents(cur, s)) {
                    int move = Math.min(s.getCount(), cur.getMaxStackSize() - cur.getCount());
                    cur.grow(move);
                    s.shrink(move);
                }
            }
            if (!s.isEmpty()) Containers.dropItemStack(sl, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, s);
        }
        c.setChanged();
        return added;
    }
}
