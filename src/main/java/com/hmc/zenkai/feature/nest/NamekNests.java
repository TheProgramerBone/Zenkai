package com.hmc.zenkai.feature.nest;

import com.hmc.zenkai.content.entity.namek.NamekCrabMotherEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.worldgen.NamekNest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.EventHooks;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Qué madre tiene cada nido de cangrejos, por centro de cámara. Se guarda por dimensión. Manda el registro: una madre cuyo
 * nido apunta a otra se descarta sola ({@link #isUsurped}), así que nunca conviven dos aunque una estuviera descargada.
 */
public final class NamekNests extends SavedData {
    private static final String ID = "zenkai_namek_nests";

    /** De su muerte a que otra se entierre, en ticks de juego (5 días). */
    public static final long RESPAWN_TICKS = 5 * 24000L;
    /** Cada cuánto pone un huevo una madre viva. */
    public static final long EGG_TICKS = 24000L;
    /** Comprobaciones seguidas sin encontrarla, con sus chunks cargados, antes de darla por perdida. */
    private static final int LOST_AFTER = 10;

    private static final class Entry {
        @Nullable UUID mother;
        /** gameTime en que murió, o -1. */
        long diedAt = -1;
        long eggAt;
        int missing;
    }

    private final Map<BlockPos, Entry> entries = new HashMap<>();

    public static NamekNests get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(NamekNests::new, NamekNests::load), ID);
    }

    public boolean isUsurped(BlockPos nest, UUID mother) {
        Entry e = entries.get(nest);
        return e != null && (e.mother == null ? e.diedAt >= 0 : !e.mother.equals(mother));
    }

    public void onMotherDied(BlockPos nest, UUID mother, long now) {
        Entry e = entries.get(nest);
        if (e == null || !mother.equals(e.mother)) return;
        e.mother = null;
        e.diedAt = now;
        setDirty();
    }

    /** Mantiene la madre y los huevos del nido; se llama mientras hay alguien en la cámara. */
    public void tick(ServerLevel level, NamekNest.Chamber ch, long now) {
        BlockPos key = NamekNestSystem.center(ch);
        Entry e = entries.computeIfAbsent(key, k -> new Entry());
        if (e.mother != null) {
            Entity found = level.getEntity(e.mother);
            if (found instanceof NamekCrabMotherEntity mother && mother.isAlive()) {
                e.missing = 0;
                if (mother.state() == NamekCrabMotherEntity.State.BURIED) layEggs(level, ch, e, now);
                return;
            }
            if (!level.areEntitiesLoaded(ChunkPos.asLong(key)) || ++e.missing < LOST_AFTER) return;
            e.mother = null;
            setDirty();
        }
        if (e.diedAt >= 0 && now - e.diedAt < RESPAWN_TICKS) return;
        if (!hasEggs(level, ch)) return;
        spawn(level, ch, e, now);
    }

    private void layEggs(ServerLevel level, NamekNest.Chamber ch, Entry e, long now) {
        if (now < e.eggAt) {
            e.eggAt = now;
            setDirty();
        }
        long due = (now - e.eggAt) / EGG_TICKS;
        if (due <= 0) return;
        placeEggs(level, ch, due);
        e.eggAt += due * EGG_TICKS;
        setDirty();
    }

    private static void placeEggs(ServerLevel level, NamekNest.Chamber ch, long max) {
        BlockState egg = ModBlocks.NAMEK_PEARL_EGGS.get().defaultBlockState();
        long placed = 0;
        for (BlockPos p : NamekNest.eggSpots(ch)) {
            if (placed >= max) return;
            if (!level.getBlockState(p).isAir() || !egg.canSurvive(level, p)) continue;
            level.setBlock(p, egg, Block.UPDATE_ALL);
            placed++;
        }
    }

    private static boolean hasEggs(ServerLevel level, NamekNest.Chamber ch) {
        for (BlockPos p : NamekNest.eggSpots(ch)) {
            if (level.getBlockState(p).is(ModBlocks.NAMEK_PEARL_EGGS.get())) return true;
        }
        return false;
    }

    private void spawn(ServerLevel level, NamekNest.Chamber ch, Entry e, long now) {
        NamekCrabMotherEntity mother = ModEntities.NAMEK_CRAB_MOTHER.get().create(level);
        if (mother == null) return;
        BlockPos home = NamekNest.motherSpot(ch);
        mother.setNest(NamekNestSystem.center(ch), home);
        mother.moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, level.getRandom().nextFloat() * 360f, 0f);
        EventHooks.finalizeMobSpawn(mother, level, level.getCurrentDifficultyAt(home), MobSpawnType.EVENT, null);
        if (!level.addFreshEntity(mother)) return;
        e.mother = mother.getUUID();
        e.diedAt = -1;
        e.eggAt = now;
        e.missing = 0;
        setDirty();
    }

    /** La madre registrada de ese nido, si está cargada. */
    @Nullable
    public NamekCrabMotherEntity motherOf(ServerLevel level, NamekNest.Chamber ch) {
        Entry e = entries.get(NamekNestSystem.center(ch));
        if (e == null || e.mother == null) return null;
        return level.getEntity(e.mother) instanceof NamekCrabMotherEntity m && m.isAlive() ? m : null;
    }

    /** Deja el nido como nuevo: montón completo y una madre enterrada. Para probar. */
    public void reset(ServerLevel level, NamekNest.Chamber ch) {
        BlockPos key = NamekNestSystem.center(ch);
        List<NamekCrabMotherEntity> old = level.getEntitiesOfClass(NamekCrabMotherEntity.class, new AABB(key).inflate(96),
                m -> key.equals(m.nest()));
        old.forEach(Entity::discard);
        placeEggs(level, ch, Long.MAX_VALUE);
        Entry e = new Entry();
        entries.put(key, e);
        spawn(level, ch, e, level.getGameTime());
        setDirty();
    }

    /** Olvida el nido (gametests). */
    public void forget(NamekNest.Chamber ch) {
        entries.remove(NamekNestSystem.center(ch));
        setDirty();
    }

    @Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        ListTag list = new ListTag();
        entries.forEach((pos, e) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("Nest", pos.asLong());
            if (e.mother != null) t.putUUID("Mother", e.mother);
            t.putLong("DiedAt", e.diedAt);
            t.putLong("EggAt", e.eggAt);
            list.add(t);
        });
        tag.put("Nests", list);
        return tag;
    }

    private static NamekNests load(CompoundTag tag, HolderLookup.Provider registries) {
        NamekNests out = new NamekNests();
        for (Tag raw : tag.getList("Nests", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            Entry e = new Entry();
            if (t.hasUUID("Mother")) e.mother = t.getUUID("Mother");
            e.diedAt = t.getLong("DiedAt");
            e.eggAt = t.getLong("EggAt");
            out.entries.put(BlockPos.of(t.getLong("Nest")), e);
        }
        return out;
    }
}
