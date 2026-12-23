package com.hmc.zenkai.feature.master;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Dónde se encuentra a los maestros que no tienen estructura propia: al pasear por uno de los biomas de su tag
 * {@code zenkai:master_home/<id>} aparece cerca, de pie en el suelo, como mucho uno por región ({@link #REGION} bloques).
 * Sin esto las técnicas que enseñan solo saldrían con el huevo de creativo. Vaciar el tag en un datapack lo apaga; cuando un
 * maestro tenga su casa (la Kame House de Roshi) se quita de la lista.
 * No genera nada en el terreno: solo pone la entidad en chunks ya cargados, así que vale en mundos viejos.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class MasterHomes {
    private MasterHomes() {}

    private record Home(String id, Supplier<? extends EntityType<?>> type) {
        TagKey<Biome> biomes() {
            return TagKey.create(Registries.BIOME, ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "master_home/" + id));
        }
    }

    private static final List<Home> HOMES = List.of(new Home("roshi", ModEntities.ROSHI), new Home("goku", ModEntities.GOKU),
            new Home("vegeta", ModEntities.VEGETA), new Home("freezer", ModEntities.FREEZER),
            new Home("cell", ModEntities.CELL), new Home("babidi", ModEntities.BABIDI));

    /** Distancia mínima entre dos apariciones del mismo maestro en una dimensión. */
    private static final int REGION = 2000;
    private static final int CHECK_TICKS = 200, TRIES = 12, MIN_DIST = 20, MAX_DIST = 44, VERTICAL = 14;
    /** Una de cada tantas comprobaciones intenta colocarlo, para que no salga nada más pisar el bioma. */
    private static final int ODDS = 4;

    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer sp) || sp.isSpectator()) return;
        if ((sp.tickCount + sp.getId()) % CHECK_TICKS != 0 || sp.getRandom().nextInt(ODDS) != 0) return;
        ServerLevel level = sp.serverLevel();
        var biome = level.getBiome(sp.blockPosition());
        for (Home h : HOMES) {
            if (biome.is(h.biomes()) && tryPlace(level, sp, h)) return;   // de uno en uno
        }
    }

    private static boolean tryPlace(ServerLevel level, ServerPlayer sp, Home h) {
        Placed placed = Placed.get(level);
        if (placed.near(h.id(), sp.blockPosition())) return false;
        var rnd = sp.getRandom();
        for (int i = 0; i < TRIES; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = MIN_DIST + rnd.nextDouble() * (MAX_DIST - MIN_DIST);
            BlockPos column = BlockPos.containing(sp.getX() + Math.cos(a) * d, sp.getY(), sp.getZ() + Math.sin(a) * d);
            if (!level.isLoaded(column) || !level.getBiome(column).is(h.biomes())) continue;
            BlockPos floor = findFloor(level, column);
            if (floor == null) continue;
            Entity e = h.type().get().create(level);
            if (e == null) return false;
            e.moveTo(floor.getX() + 0.5, floor.getY(), floor.getZ() + 0.5, 180f, 0f);
            if (!level.addFreshEntity(e)) return false;
            placed.add(h.id(), floor);
            return true;
        }
        return false;
    }

    /** Suelo firme con tres bloques libres y secos encima, buscando desde la altura del jugador (el HFIL tiene techo). */
    private static @Nullable BlockPos findFloor(ServerLevel level, BlockPos column) {
        for (int dy = VERTICAL; dy >= -VERTICAL; dy--) {
            BlockPos p = column.above(dy);
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) continue;
            boolean free = true;
            for (int k = 0; k < 3 && free; k++) {
                BlockPos q = p.above(k);
                free = level.getFluidState(q).isEmpty() && level.getBlockState(q).getCollisionShape(level, q).isEmpty();
            }
            if (free) return p;
        }
        return null;
    }

    /** Dónde se ha puesto ya a cada maestro, por dimensión. */
    private static final class Placed extends SavedData {
        private static final SavedData.Factory<Placed> FACTORY = new SavedData.Factory<>(Placed::new, Placed::load, null);
        private final Map<String, long[]> spots = new HashMap<>();

        static Placed get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(FACTORY, "zenkai_master_homes");
        }

        boolean near(String id, BlockPos pos) {
            for (long l : spots.getOrDefault(id, new long[0])) {
                BlockPos p = BlockPos.of(l);
                double dx = p.getX() - pos.getX(), dz = p.getZ() - pos.getZ();
                if (dx * dx + dz * dz < (double) REGION * REGION) return true;
            }
            return false;
        }

        void add(String id, BlockPos pos) {
            long[] old = spots.getOrDefault(id, new long[0]);
            long[] now = java.util.Arrays.copyOf(old, old.length + 1);
            now[old.length] = pos.asLong();
            spots.put(id, now);
            setDirty();
        }

        static Placed load(CompoundTag tag, HolderLookup.Provider registries) {
            Placed p = new Placed();
            for (String k : tag.getAllKeys()) p.spots.put(k, tag.getLongArray(k));
            return p;
        }

        @Override
        public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
            spots.forEach(tag::putLongArray);
            return tag;
        }
    }
}
