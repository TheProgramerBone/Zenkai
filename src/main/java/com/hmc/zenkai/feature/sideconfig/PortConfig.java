package com.hmc.zenkai.feature.sideconfig;

import net.minecraft.nbt.CompoundTag;

import java.util.EnumMap;

/**
 * La configuración de puertos de UNA máquina: un grupo por canal y lado relativo, y la expulsión por canal.
 *
 * NBT bajo {@link #KEY} (no «Ports»: esa clave la borra {@code MachineState} en la cámara de gravedad y esto debe viajar
 * con el ítem). Solo se escribe si difiere de fábrica, así un ítem recién fabricado sigue apilando; si la clave falta al
 * cargar NO se toca nada (las etiquetas parciales de sincronía no traen la configuración).
 */
public final class PortConfig {

    public static final String KEY = "SidePorts";

    private final PortSpec spec;
    private final EnumMap<SideConfigurable.Channel, PortGroup[]> faces = new EnumMap<>(SideConfigurable.Channel.class);
    private final EnumMap<SideConfigurable.Channel, Boolean> eject = new EnumMap<>(SideConfigurable.Channel.class);
    /** Cargada desde NBT y aún sin contar a los clientes (ver Ports#serverTick). */
    private boolean unsynced;

    public PortConfig(PortSpec spec) {
        this.spec = spec;
        reset();
    }

    public PortSpec spec() { return spec; }

    public void reset() {
        for (SideConfigurable.Channel c : spec.channels()) {
            PortGroup[] g = new PortGroup[RelativeSide.values().length];
            for (RelativeSide s : RelativeSide.values()) g[s.ordinal()] = spec.defaultGroup(c, s);
            faces.put(c, g);
            eject.put(c, spec.defaultEject(c));
        }
    }

    public PortGroup group(SideConfigurable.Channel channel, RelativeSide side) {
        PortGroup[] g = faces.get(channel);
        return g == null ? PortGroup.NONE : g[side.ordinal()];
    }

    public boolean set(SideConfigurable.Channel channel, RelativeSide side, PortGroup group) {
        PortGroup[] g = faces.get(channel);
        if (g == null || spec.locked(channel, side) || !spec.groups(channel).contains(group)) return false;
        g[side.ordinal()] = group;
        return true;
    }

    public void cycle(SideConfigurable.Channel channel, RelativeSide side, boolean backwards) {
        var groups = spec.groups(channel);
        if (groups.isEmpty()) return;
        int i = groups.indexOf(group(channel, side));
        set(channel, side, groups.get(Math.floorMod(i + (backwards ? -1 : 1), groups.size())));
    }

    public boolean ejects(SideConfigurable.Channel channel) { return eject.getOrDefault(channel, false); }

    public void setEject(SideConfigurable.Channel channel, boolean on) {
        if (spec.canEject(channel)) eject.put(channel, on);
    }

    public boolean isDefault() {
        for (SideConfigurable.Channel c : spec.channels()) {
            if (ejects(c) != spec.defaultEject(c)) return false;
            for (RelativeSide s : RelativeSide.values()) if (group(c, s) != spec.defaultGroup(c, s)) return false;
        }
        return true;
    }

    /** Toma la configuración de {@code other} (misma clase de máquina). */
    public void copyFrom(PortConfig other) {
        read(other.write());
        unsynced = true;
    }

    /** La configuración entera (también para la sincronía al cliente). */
    public CompoundTag write() {
        CompoundTag tag = new CompoundTag();
        for (SideConfigurable.Channel c : spec.channels()) {
            CompoundTag ch = new CompoundTag();
            for (RelativeSide s : RelativeSide.values()) ch.putString(s.name(), group(c, s).name());
            ch.putBoolean("Eject", ejects(c));
            tag.put(c.name(), ch);
        }
        return tag;
    }

    /** Sustituye la configuración por la de {@code tag}: lo que falte o no valga queda de fábrica. */
    public void read(CompoundTag tag) {
        reset();
        for (SideConfigurable.Channel c : spec.channels()) {
            if (!tag.contains(c.name())) continue;
            CompoundTag ch = tag.getCompound(c.name());
            for (RelativeSide s : RelativeSide.values()) {
                for (PortGroup g : PortGroup.values()) {
                    if (g.name().equals(ch.getString(s.name()))) set(c, s, g);
                }
            }
            // Sin pestaña no habría cómo volver a encender una expulsión apagada en un guardado anterior.
            if (ch.contains("Eject") && !spec.fixed()) setEject(c, ch.getBoolean("Eject"));
        }
    }

    public void save(CompoundTag tag) {
        if (!isDefault()) tag.put(KEY, write());
    }

    public void load(CompoundTag tag) {
        if (!tag.contains(KEY)) return;
        read(tag.getCompound(KEY));
        unsynced = true;
    }

    boolean consumeUnsynced() {
        boolean u = unsynced;
        unsynced = false;
        return u;
    }
}
