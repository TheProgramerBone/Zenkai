package com.hmc.zenkai.feature.master;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Último día en que cada jugador usó cada servicio de maestro. Con eso basta para las dos clases que hay: los diarios
 * (el día guardado es el de hoy) y los de una sola vez (hay día guardado, sea cual sea). Va en el store del overworld por
 * lo mismo que {@link KorinSenzuData}, que conserva su propio contador de semillas.
 */
public class MasterFavors extends SavedData {

    private static final String ID = "zenkai_master_favors";
    public static final SavedData.Factory<MasterFavors> FACTORY =
            new SavedData.Factory<>(MasterFavors::new, MasterFavors::load, null);

    private final Map<UUID, Map<String, Long>> used = new HashMap<>();

    public static MasterFavors get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, ID);
    }

    public static boolean usedEver(ServerPlayer sp, String favor) {
        return get(sp.server).used.getOrDefault(sp.getUUID(), Map.of()).containsKey(favor);
    }

    public static boolean usedToday(ServerPlayer sp, String favor) {
        Long day = get(sp.server).used.getOrDefault(sp.getUUID(), Map.of()).get(favor);
        return day != null && day == KorinSenzuData.dayOf(sp.server);
    }

    /** Días de juego que faltan para volver a usarlo si el plazo es {@code days}; 0 = ya se puede. */
    public static long daysLeft(ServerPlayer sp, String favor, int days) {
        Long day = get(sp.server).used.getOrDefault(sp.getUUID(), Map.of()).get(favor);
        return day == null ? 0 : Math.max(0, day + days - KorinSenzuData.dayOf(sp.server));
    }

    public static void mark(ServerPlayer sp, String favor) {
        MasterFavors data = get(sp.server);
        data.used.computeIfAbsent(sp.getUUID(), k -> new HashMap<>()).put(favor, KorinSenzuData.dayOf(sp.server));
        data.setDirty();
    }

    public static MasterFavors load(CompoundTag tag, HolderLookup.Provider registries) {
        MasterFavors d = new MasterFavors();
        for (String key : tag.getAllKeys()) {
            try {
                UUID id = UUID.fromString(key);
                CompoundTag favors = tag.getCompound(key);
                Map<String, Long> m = new HashMap<>();
                for (String f : favors.getAllKeys()) m.put(f, favors.getLong(f));
                d.used.put(id, m);
            } catch (IllegalArgumentException ignored) {
                // UUID corrupto: se descarta esa entrada, como en KorinSenzuData.
            }
        }
        return d;
    }

    @Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider reg) {
        used.forEach((id, favors) -> {
            CompoundTag t = new CompoundTag();
            favors.forEach(t::putLong);
            tag.put(id.toString(), t);
        });
        return tag;
    }
}
