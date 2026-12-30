package com.hmc.zenkai.content.entity.namek;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.nest.NamekNestSystem;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;

/**
 * Repoblación de las aldeas namek. Los namekianos no crían (abriría granjas de comercio) y la Fusión y la fauna los
 * gastan, así que cada aldea repone uno por día de juego mientras esté por debajo de su mínimo. Una aldea se apunta por
 * su altar cuando un habitante la reconoce; solo valen las generadas por el mundo, o una campana y un huevo bastarían para
 * fabricar aldeanos en una base.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class NamekVillages extends SavedData {
    private static final String ID = "zenkai_namek_villages";

    public static final long INTERVAL = 24000L;
    public static final int MIN_VILLAGERS = 6, MIN_WARRIORS = 3;
    private static final int STEP = 200;
    private static final double COUNT_RADIUS = 72.0, PLAYER_NEAR = 96.0, PLAYER_TOO_CLOSE = 8.0;

    /** Altar y gameTime de su última reposición (o de cuando se apuntó). */
    private final Map<BlockPos, Long> villages = new HashMap<>();

    public static NamekVillages get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(NamekVillages::new, NamekVillages::load), ID);
    }

    /** Apunta el altar si está en Namek y dentro de una aldea generada. */
    public static void register(ServerLevel level, BlockPos center) {
        if (!level.dimension().location().equals(NamekNestSystem.NAMEK)) return;
        NamekVillages data = get(level);
        if (data.villages.containsKey(center) || !inVillage(level, center)) return;
        data.villages.put(center.immutable(), level.getGameTime());
        data.setDirty();
    }

    private static boolean inVillage(ServerLevel level, BlockPos pos) {
        return level.structureManager().getStructureWithPieceAt(pos, holder -> holder.unwrapKey()
                .map(key -> key.location().getPath().startsWith("namek_village")).orElse(false)).isValid();
    }

    @SubscribeEvent
    public static void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().location().equals(NamekNestSystem.NAMEK)) return;
        if (level.getGameTime() % STEP != 0) return;
        NamekVillages data = get(level);
        long now = level.getGameTime();
        for (var entry : data.villages.entrySet()) {
            BlockPos center = entry.getKey();
            if (now - entry.getValue() < INTERVAL) continue;
            // Con las entidades aún sin cargar el recuento daría cero y duplicaría la aldea.
            if (!level.isLoaded(center) || !level.areEntitiesLoaded(ChunkPos.asLong(center))) continue;
            if (level.getNearestPlayer(center.getX(), center.getY(), center.getZ(), PLAYER_NEAR, false) == null) continue;
            replenish(level, center);
            entry.setValue(now);
            data.setDirty();
        }
    }

    /** Repone como mucho un habitante: primero civiles, luego guardianes. Devuelve el que ha salido, o null. */
    public static Mob replenish(ServerLevel level, BlockPos center) {
        AABB area = new AABB(center).inflate(COUNT_RADIUS, 32.0, COUNT_RADIUS);
        Mob mob;
        if (level.getEntitiesOfClass(NamekianEntity.class, area, NamekianEntity::isAlive).size() < MIN_VILLAGERS) {
            mob = ModEntities.NAMEKIAN.get().create(level);
        } else if (level.getEntitiesOfClass(NamekianWarriorEntity.class, area,
                w -> w.isAlive() && !(w instanceof NailEntity)).size() < MIN_WARRIORS) {
            mob = ModEntities.NAMEKIAN_WARRIOR.get().create(level);
        } else {
            return null;
        }
        if (mob == null) return null;
        var random = level.getRandom();
        for (int attempt = 0; attempt < 24; attempt++) {
            int x = center.getX() + random.nextInt(33) - 16, z = center.getZ() + random.nextInt(33) - 16;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - center.getY()) > 6) continue;   // ni tejados ni barrancos
            BlockPos pos = new BlockPos(x, y, z);
            mob.moveTo(x + 0.5, y, z + 0.5, random.nextFloat() * 360f, 0f);
            if (!level.getBlockState(pos.below()).blocksMotion() || !level.noCollision(mob)
                    || level.containsAnyLiquid(mob.getBoundingBox())
                    || level.getNearestPlayer(mob, PLAYER_TOO_CLOSE) != null) continue;
            EventHooks.finalizeMobSpawn(mob, level, level.getCurrentDifficultyAt(pos), MobSpawnType.EVENT, null);
            level.addFreshEntity(mob);
            return mob;
        }
        return null;
    }

    @Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        ListTag list = new ListTag();
        villages.forEach((pos, last) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("Center", pos.asLong());
            t.putLong("Last", last);
            list.add(t);
        });
        tag.put("Villages", list);
        return tag;
    }

    private static NamekVillages load(CompoundTag tag, HolderLookup.Provider registries) {
        NamekVillages out = new NamekVillages();
        for (Tag raw : tag.getList("Villages", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            out.villages.put(BlockPos.of(t.getLong("Center")), t.getLong("Last"));
        }
        return out;
    }
}
