package com.hmc.zenkai.feature.sideconfig;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/**
 * Qué puertos tiene UNA CLASE de máquina: sus canales, los grupos que admite cada uno, el de fábrica, si expulsa de
 * fábrica y las caras fijas. Constante y compartida; lo que el jugador cambia vive en {@link PortConfig}.
 *
 * REGLA: los valores de fábrica reproducen lo que la máquina hacía antes de tener puertos.
 */
public final class PortSpec {

    record Entry(List<PortGroup> groups, PortGroup def, boolean eject, EnumMap<RelativeSide, PortGroup> locked,
                 EnumMap<RelativeSide, PortGroup> presets) {}

    private final EnumMap<SideConfigurable.Channel, Entry> channels = new EnumMap<>(SideConfigurable.Channel.class);

    private PortSpec() {}

    private PortSpec copy() {
        PortSpec s = new PortSpec();
        channels.forEach((c, e) -> s.channels.put(c, new Entry(e.groups(), e.def(), e.eject(), new EnumMap<>(e.locked()),
                new EnumMap<>(e.presets()))));
        return s;
    }

    /** Copia con un canal más (o cambiado). {@code def} debe estar entre {@code groups}; el orden es el del ciclo. */
    private PortSpec with(SideConfigurable.Channel channel, PortGroup def, boolean eject, PortGroup... groups) {
        PortSpec s = copy();
        s.channels.put(channel, new Entry(List.of(groups), def, eject, new EnumMap<>(RelativeSide.class),
                new EnumMap<>(RelativeSide.class)));
        return s;
    }

    /** Copia con una cara fija en un canal. */
    public PortSpec lock(SideConfigurable.Channel channel, RelativeSide side, PortGroup group) {
        PortSpec s = copy();
        s.channels.get(channel).locked().put(side, group);
        return s;
    }

    /** Copia con otro grupo DE FÁBRICA en un lado (se puede cambiar, a diferencia de {@link #lock}). */
    public PortSpec preset(SideConfigurable.Channel channel, RelativeSide side, PortGroup group) {
        PortSpec s = copy();
        s.channels.get(channel).presets().put(side, group);
        return s;
    }

    /** Copia sin puertos en esos lados, en ningún canal: el modelo del bloque no los tiene (cabezal, instrumentos…). */
    public PortSpec closed(RelativeSide... sides) {
        PortSpec s = this;
        for (SideConfigurable.Channel c : channels.keySet()) {
            for (RelativeSide side : sides) s = s.lock(c, side, PortGroup.NONE);
        }
        return s;
    }

    /**
     * Cámaras multibloque: los puertos van FIJOS donde no hay cristal, cada canal con su grupo de fábrica, y en los lados
     * de cristal no hay ninguno. Sin nada que elegir, no tienen pestaña de puertos ({@link #fixed}).
     */
    private PortSpec behindGlass(RelativeSide... glass) {
        PortSpec s = closed(glass);
        for (SideConfigurable.Channel c : channels.keySet()) {
            for (RelativeSide side : RelativeSide.values()) {
                if (!java.util.Arrays.asList(glass).contains(side)) s = s.lock(c, side, channels.get(c).def());
            }
        }
        return s;
    }

    // ── Canales habituales ───────────────────────────────────────────────────

    /** Consume FE: Entrada o Ninguno. */
    public PortSpec energyInput() {
        return with(SideConfigurable.Channel.ENERGY, PortGroup.INPUT, false, PortGroup.INPUT, PortGroup.NONE);
    }

    /** Produce FE: Salida o Ninguno, expulsando de fábrica (el generador y la contención ya empujaban). */
    public PortSpec energyOutput() {
        return with(SideConfigurable.Channel.ENERGY, PortGroup.OUTPUT, true, PortGroup.OUTPUT, PortGroup.NONE);
    }

    /** Un tanque que se llena y se vacía. */
    public PortSpec fluidTank() {
        return with(SideConfigurable.Channel.FLUID, PortGroup.BOTH, false,
                PortGroup.BOTH, PortGroup.INPUT, PortGroup.OUTPUT, PortGroup.NONE);
    }

    /** Ítems que entran y salen. */
    public PortSpec items() {
        return with(SideConfigurable.Channel.ITEMS, PortGroup.BOTH, false,
                PortGroup.BOTH, PortGroup.INPUT, PortGroup.OUTPUT, PortGroup.NONE);
    }

    /** Ítems que solo salen (el botín de la torreta). */
    public PortSpec itemsOutput() {
        return with(SideConfigurable.Channel.ITEMS, PortGroup.OUTPUT, false, PortGroup.OUTPUT, PortGroup.NONE);
    }

    // ── Las de serie ─────────────────────────────────────────────────────────

    /** Solo consume FE. */
    public static final PortSpec POWERED = new PortSpec().energyInput();
    /** Barrera y banco de scouter: arriba van las antenas y los instrumentos, no hay puerto. */
    public static final PortSpec POWERED_OPEN_TOP = POWERED.closed(RelativeSide.TOP);
    /** Consola de gravedad: es un atril sobre una peana, la energía solo entra por debajo (o por un puerto de pared). */
    public static final PortSpec CONSOLE = POWERED.closed(RelativeSide.FRONT, RelativeSide.BACK, RelativeSide.LEFT,
            RelativeSide.RIGHT, RelativeSide.TOP);
    /** Consume FE y fluido (fabricadora, imbuido). */
    public static final PortSpec FLUID_MACHINE = POWERED.fluidTank();
    /** Consume FE y fluido, y mueve ítems (triturador, infusora). */
    public static final PortSpec ITEM_MACHINE = FLUID_MACHINE.items();
    /** Torreta: FE, fluido y el botín que se puede sacar; arriba está el cabezal. */
    public static final PortSpec TURRET = FLUID_MACHINE.itemsOutput().closed(RelativeSide.TOP);
    /** Generador de FE: energía que sale y combustible que entra. */
    public static final PortSpec GENERATOR = new PortSpec().energyOutput().items();
    /** Cámara de contención: energía que sale y su tanque, solo por donde no hay cristal. */
    public static final PortSpec CONTAINMENT = new PortSpec().energyOutput().fluidTank()
            .behindGlass(RelativeSide.FRONT, RelativeSide.LEFT, RelativeSide.RIGHT);
    /** Tanque de recuperación: consume FE y fluido; su único cristal es el frente. */
    public static final PortSpec RECOVERY = FLUID_MACHINE.behindGlass(RelativeSide.FRONT);

    /**
     * Condensador: FE por cualquier cara; el Ki Normal sale de fábrica por la derecha (las trazas, por ninguna) y empuja
     * solo, así que puesto a la izquierda de un refinador lo alimenta sin tuberías.
     */
    public static final PortSpec CONDENSER = POWERED
            .with(SideConfigurable.Channel.FLUID, PortGroup.NONE, true, PortGroup.OUTPUT, PortGroup.TRACE, PortGroup.NONE)
            .preset(SideConfigurable.Channel.FLUID, RelativeSide.RIGHT, PortGroup.OUTPUT);
    /** Refinador: entrada a la izquierda, salida a la derecha; arriba, la escotilla de siembra (fija). */
    public static final PortSpec REFINER = POWERED
            .with(SideConfigurable.Channel.FLUID, PortGroup.NONE, true, PortGroup.INPUT, PortGroup.OUTPUT, PortGroup.NONE)
            .preset(SideConfigurable.Channel.FLUID, RelativeSide.LEFT, PortGroup.INPUT)
            .preset(SideConfigurable.Channel.FLUID, RelativeSide.RIGHT, PortGroup.OUTPUT)
            .lock(SideConfigurable.Channel.FLUID, RelativeSide.TOP, PortGroup.SEED)
            .items();

    // ── Consulta ─────────────────────────────────────────────────────────────

    public List<SideConfigurable.Channel> channels() { return new ArrayList<>(channels.keySet()); }

    public boolean has(SideConfigurable.Channel channel) { return channels.containsKey(channel); }

    public List<PortGroup> groups(SideConfigurable.Channel channel) {
        Entry e = channels.get(channel);
        return e == null ? List.of() : e.groups();
    }

    PortGroup defaultGroup(SideConfigurable.Channel channel, RelativeSide side) {
        Entry e = channels.get(channel);
        if (e == null) return PortGroup.NONE;
        return e.locked().getOrDefault(side, e.presets().getOrDefault(side, e.def()));
    }

    /** Los grupos que enseña la leyenda: los del ciclo y los de las caras fijas (la siembra). */
    public List<PortGroup> legend(SideConfigurable.Channel channel) {
        List<PortGroup> out = new ArrayList<>(groups(channel));
        Entry e = channels.get(channel);
        if (e != null) for (PortGroup g : e.locked().values()) if (!out.contains(g)) out.add(g);
        return out;
    }

    public boolean locked(SideConfigurable.Channel channel, RelativeSide side) {
        Entry e = channels.get(channel);
        return e != null && e.locked().containsKey(side);
    }

    /** ¿Todas las caras fijas? Entonces el jugador no configura nada: ni pestaña ni interruptor «Expulsar». */
    public boolean fixed() {
        return channels.values().stream().allMatch(e -> e.locked().size() == RelativeSide.values().length);
    }

    public boolean defaultEject(SideConfigurable.Channel channel) {
        Entry e = channels.get(channel);
        return e != null && e.eject();
    }

    /** ¿Tiene sentido el interruptor «Expulsar» en este canal? */
    public boolean canEject(SideConfigurable.Channel channel) {
        return groups(channel).stream().anyMatch(PortGroup::ejects);
    }
}
