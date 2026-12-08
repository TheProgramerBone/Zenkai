package com.hmc.zenkai.feature.beacon;

import com.hmc.zenkai.feature.party.PartyManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Balizas de Transmisión Instantánea colocadas (0.7.2; diseño §3.8 de pendientes-0.7.0, decisión del usuario 2026-12-07):
 * id de la baliza → dueño, nombre, posición en el OVERWORLD y tier de su lente (-1 = sin lente: no sirve de destino). Vive
 * en el Overworld como CapsuleLinkRegistry, porque las balizas solo existen allí.
 *
 * Lo mantiene el block entity: alta al colocarla o cargarla (onLoad, así una baliza pegada por una cápsula vuelve a
 * figurar), cambio al poner o quitar la lente o renombrarla, y baja al quitarla (por POSICIÓN: cuando la cápsula la captura
 * el block entity ya no existe al llegar onRemove). Una entrada vieja no hace daño: el salto comprueba que en esa posición
 * siga habiendo una baliza con ese id y, si no, la borra y avisa.
 */
public final class TransmissionBeacons extends SavedData {

    private static final String ID = "zenkai_transmission_beacons";
    public static final SavedData.Factory<TransmissionBeacons> FACTORY =
            new SavedData.Factory<>(TransmissionBeacons::new, TransmissionBeacons::load, null);

    /**
     * Coste del salto por tier de lente (base, súper, divina, legendaria): constante de diseño, no opción. La Divina es la
     * eficiente (25 %) y la Legendaria se queda en el 50 % (§3.8, «igual pero distinta», 2026-12-08).
     */
    private static final double[] COST_FACTOR = { 1.0, 0.75, 0.25, 0.5 };

    public static double costFactor(int tier) {
        return tier < 0 ? 1.0 : COST_FACTOR[Math.min(COST_FACTOR.length - 1, tier)];
    }

    public record Entry(UUID id, UUID owner, String ownerName, String name, BlockPos pos, int tier) {
        Entry withName(String n) { return new Entry(id, owner, ownerName, n, pos, tier); }
        Entry withTier(int t) { return new Entry(id, owner, ownerName, name, pos, t); }
    }

    private final Map<UUID, Entry> beacons = new LinkedHashMap<>();

    public static TransmissionBeacons get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, ID);
    }

    @Nullable public Entry get(UUID id) { return beacons.get(id); }

    public int countOf(UUID owner) {
        int n = 0;
        for (Entry e : beacons.values()) if (e.owner().equals(owner)) n++;
        return n;
    }

    public void put(Entry e) {
        if (!e.equals(beacons.put(e.id(), e))) setDirty();
    }

    public void rename(UUID id, String name) {
        Entry e = beacons.get(id);
        if (e != null && !e.name().equals(name)) { beacons.put(id, e.withName(name)); setDirty(); }
    }

    public void setTier(UUID id, int tier) {
        Entry e = beacons.get(id);
        if (e != null && e.tier() != tier) { beacons.put(id, e.withTier(tier)); setDirty(); }
    }

    public void remove(UUID id) {
        if (beacons.remove(id) != null) setDirty();
    }

    public void removeAt(BlockPos pos) {
        if (beacons.values().removeIf(e -> e.pos().equals(pos))) setDirty();
    }

    /** ¿Puede {@code viewer} usar esta baliza? La suya, o la de alguien de su party ACTUAL. */
    public static boolean visibleTo(MinecraftServer server, ServerPlayer viewer, Entry e) {
        if (e.owner().equals(viewer.getUUID())) return true;
        PartyManager.Party party = PartyManager.get(server).partyOf(viewer.getUUID());
        return party != null && party.members.contains(e.owner());
    }

    /** Balizas que ve {@code viewer}: primero las suyas, luego las de la party; cada grupo por nombre. */
    public List<Entry> visibleTo(ServerPlayer viewer) {
        List<Entry> out = new ArrayList<>();
        if (viewer.getServer() == null) return out;
        for (Entry e : beacons.values()) if (visibleTo(viewer.getServer(), viewer, e)) out.add(e);
        out.sort(Comparator.<Entry>comparingInt(e -> e.owner().equals(viewer.getUUID()) ? 0 : 1)
                .thenComparing(e -> e.name().isEmpty() ? "~" : e.name(), String.CASE_INSENSITIVE_ORDER));
        return out;
    }

    @Override
    public @NotNull CompoundTag save(@NotNull CompoundTag tag, HolderLookup.@NotNull Provider registries) {
        ListTag list = new ListTag();
        for (Entry e : beacons.values()) {
            CompoundTag c = new CompoundTag();
            c.putUUID("Id", e.id());
            c.putUUID("Owner", e.owner());
            c.putString("OwnerName", e.ownerName());
            c.putString("Name", e.name());
            c.putLong("Pos", e.pos().asLong());
            c.putInt("Tier", e.tier());
            list.add(c);
        }
        tag.put("Beacons", list);
        return tag;
    }

    public static TransmissionBeacons load(CompoundTag tag, HolderLookup.Provider registries) {
        TransmissionBeacons r = new TransmissionBeacons();
        for (Tag t : tag.getList("Beacons", Tag.TAG_COMPOUND)) {
            CompoundTag c = (CompoundTag) t;
            if (!c.hasUUID("Id") || !c.hasUUID("Owner")) continue;
            Entry e = new Entry(c.getUUID("Id"), c.getUUID("Owner"), c.getString("OwnerName"), c.getString("Name"),
                    BlockPos.of(c.getLong("Pos")), c.getInt("Tier"));
            r.beacons.put(e.id(), e);
        }
        return r;
    }
}
