package com.hmc.zenkai.feature.master;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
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

    private static final String TASTED = "tasted";
    private static final String REVEALED = "revealed";
    private static final String NAMES = "revealed_names";
    private static final String HELD = "held";

    private final Map<UUID, Map<String, Long>> used = new HashMap<>();
    /** Comidas (ids de ítem) que cada jugador ya le ofreció a Bills. */
    private final Map<UUID, Set<String>> tasted = new HashMap<>();

    /** Ubicaciones que Kaio ya apuntó a cada jugador, para no repetirlas (clave: dimensión y estructura). */
    private final Map<UUID, Set<String>> revealed = new HashMap<>();

    /** Nombre de cada jugador con algo apuntado: se enseña aunque esté desconectado. */
    private final Map<UUID, String> names = new HashMap<>();

    /** Lo que un maestro tiene en la mano durante su escena. Aquí y no en la entidad: así vuelve a su dueño pase lo que pase. */
    private final Map<UUID, ItemStack> held = new HashMap<>();

    public static boolean isHolding(ServerPlayer sp) { return get(sp.server).held.containsKey(sp.getUUID()); }

    public static void hold(ServerPlayer sp, ItemStack stack) {
        MasterFavors data = get(sp.server);
        data.held.put(sp.getUUID(), stack);
        data.setDirty();
    }

    /** Lo que se le guardaba, que deja de estar guardado; EMPTY si nada. */
    public static ItemStack release(ServerPlayer sp) {
        MasterFavors data = get(sp.server);
        ItemStack stack = data.held.remove(sp.getUUID());
        if (stack == null) return ItemStack.EMPTY;
        data.setDirty();
        return stack;
    }

    /** Posiciones ({@code BlockPos#asLong}) ya apuntadas a CUALQUIER jugador con esa clave: una ubicación se entrega una vez. */
    public static Set<Long> revealed(ServerPlayer sp, String key) {
        Set<Long> out = new HashSet<>();
        for (Set<String> entries : get(sp.server).revealed.values()) {
            for (String entry : entries) {
                int cut = entry.lastIndexOf('|');
                if (cut > 0 && entry.substring(0, cut).equals(key)) out.add(Long.parseLong(entry.substring(cut + 1)));
            }
        }
        return out;
    }

    /** Una ubicación apuntada ({@code clave|posición}) y el nombre de quien la pidió. */
    public record Revealed(String entry, String requester) {}

    /** El conjunto de lo apuntado en el mundo, pidiera quien pidiera. */
    public static List<Revealed> allRevealed(MinecraftServer server) {
        MasterFavors data = get(server);
        List<Revealed> out = new ArrayList<>();
        data.revealed.forEach((id, entries) -> {
            String name = data.names.getOrDefault(id, "");
            entries.forEach(e -> out.add(new Revealed(e, name)));
        });
        return out;
    }

    public static void reveal(ServerPlayer sp, String key, long pos) {
        MasterFavors data = get(sp.server);
        data.revealed.computeIfAbsent(sp.getUUID(), k -> new HashSet<>()).add(key + "|" + pos);
        data.names.put(sp.getUUID(), sp.getGameProfile().getName());
        data.setDirty();
    }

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

    /** Valor que distingue lo de una sola vez de lo que vuelve con los días. */
    private static final long ONCE = -1L;

    /** Como {@link #mark}, para lo que no vuelve con los días. */
    public static void markOnce(ServerPlayer sp, String favor) {
        MasterFavors data = get(sp.server);
        data.used.computeIfAbsent(sp.getUUID(), k -> new HashMap<>()).put(favor, ONCE);
        data.setDirty();
    }

    /** Devuelve solo los de una sola vez, o solo los que tienen plazo (con las semillas y la nube de Korin). */
    public static void reset(ServerPlayer sp, Kind kind) {
        MasterFavors data = get(sp.server);
        var mine = data.used.get(sp.getUUID());
        if (mine != null) mine.values().removeIf(day -> (day == ONCE) == (kind == Kind.ONCE));
        data.setDirty();
        if (kind == Kind.REPEATABLE) KorinSenzuData.get(sp.server).reset(sp.getUUID());
    }

    public enum Kind { REPEATABLE, ONCE }

    /** Devuelve los servicios, también los de una sola vez. Las comidas que Bills ya probó, solo si {@code foods}. */
    public static void reset(ServerPlayer sp, boolean foods) {
        MasterFavors data = get(sp.server);
        data.used.remove(sp.getUUID());
        if (foods) {
            data.tasted.remove(sp.getUUID());
            data.revealed.remove(sp.getUUID());
        }
        data.setDirty();
        KorinSenzuData.get(sp.server).reset(sp.getUUID());
    }

    /** Ids de las comidas que Bills ya probó de ese jugador. */
    public static List<String> tasted(ServerPlayer sp) {
        return List.copyOf(get(sp.server).tasted.getOrDefault(sp.getUUID(), Set.of()));
    }

    /** Apunta una comida ofrecida; true si es la primera vez. */
    public static boolean taste(ServerPlayer sp, String itemId) {
        MasterFavors data = get(sp.server);
        boolean first = data.tasted.computeIfAbsent(sp.getUUID(), k -> new HashSet<>()).add(itemId);
        if (first) data.setDirty();
        return first;
    }

    public static MasterFavors load(CompoundTag tag, HolderLookup.Provider registries) {
        MasterFavors d = new MasterFavors();
        CompoundTag foods = tag.getCompound(TASTED);
        for (String key : foods.getAllKeys()) {
            Set<String> set = new HashSet<>();
            for (Tag t : foods.getList(key, Tag.TAG_STRING)) set.add(t.getAsString());
            try {
                d.tasted.put(UUID.fromString(key), set);
            } catch (IllegalArgumentException ignored) {
                // UUID corrupto: se descarta esa entrada.
            }
        }
        CompoundTag shown = tag.getCompound(REVEALED);
        for (String key : shown.getAllKeys()) {
            Set<String> set = new HashSet<>();
            for (Tag t : shown.getList(key, Tag.TAG_STRING)) set.add(t.getAsString());
            try {
                d.revealed.put(UUID.fromString(key), set);
            } catch (IllegalArgumentException ignored) {
                // UUID corrupto: se descarta esa entrada.
            }
        }
        CompoundTag named = tag.getCompound(NAMES);
        for (String key : named.getAllKeys()) {
            try {
                d.names.put(UUID.fromString(key), named.getString(key));
            } catch (IllegalArgumentException ignored) {
                // UUID corrupto: se descarta esa entrada.
            }
        }
        CompoundTag kept = tag.getCompound(HELD);
        for (String key : kept.getAllKeys()) {
            try {
                ItemStack.parse(registries, kept.getCompound(key)).ifPresent(s -> d.held.put(UUID.fromString(key), s));
            } catch (IllegalArgumentException ignored) {
                // UUID corrupto: se descarta esa entrada.
            }
        }
        for (String key : tag.getAllKeys()) {
            if (HELD.equals(key) || TASTED.equals(key) || REVEALED.equals(key) || NAMES.equals(key)) continue;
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
        CompoundTag foods = new CompoundTag();
        tasted.forEach((id, set) -> {
            ListTag list = new ListTag();
            set.forEach(f -> list.add(StringTag.valueOf(f)));
            foods.put(id.toString(), list);
        });
        tag.put(TASTED, foods);
        CompoundTag shown = new CompoundTag();
        revealed.forEach((id, set) -> {
            ListTag list = new ListTag();
            set.forEach(e -> list.add(StringTag.valueOf(e)));
            shown.put(id.toString(), list);
        });
        tag.put(REVEALED, shown);
        CompoundTag named = new CompoundTag();
        names.forEach((id, name) -> named.putString(id.toString(), name));
        tag.put(NAMES, named);
        CompoundTag kept = new CompoundTag();
        held.forEach((id, stack) -> kept.put(id.toString(), stack.save(reg)));
        tag.put(HELD, kept);
        return tag;
    }
}
