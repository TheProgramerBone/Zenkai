package com.hmc.zenkai.feature.sideconfig;

import com.hmc.zenkai.content.block.ChamberBlock;
import com.hmc.zenkai.feature.chamber.ChamberPiece;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Máquina con puertos por GRUPO (pieza 0 del refinador y el condensador). La máquina da su spec, su configuración y sus
 * handlers enteros; de aquí salen las capabilities de cada cara, lo que enseña la llave y la pantalla, y la sincronía.
 *
 * CÁMARAS MULTIBLOQUE: la configuración es de la MÁQUINA (la del guía) y vale por lado: «izquierda = Salida» es cada
 * cara exterior de la pared izquierda. Las piezas delegan ({@link #portOwner}).
 */
public interface PortMachine extends SideConfigurable {

    /** Configuración PROPIA de este block entity (la que se guarda). Para leer o cambiar, usar {@link #ports}. */
    PortConfig ownPorts();

    default @Nullable IEnergyStorage fullEnergy() { return null; }

    default @Nullable IFluidHandler fullFluid() { return null; }

    default @Nullable IItemHandler fullItems() { return null; }

    /** Tanque de un grupo: las máquinas con varios (condensador, refinador) lo sobrescriben; por defecto, el único. */
    default @Nullable IFluidHandler fluidFor(PortGroup group) { return fullFluid(); }

    // ── Dibujo de las caras en la pestaña (solo lo lee el cliente) ────────────

    /** true si el bloque no es un cubo: la cruz lo dibuja entero visto desde cada cara en vez de una textura suelta. */
    default boolean portFaces3d() { return false; }

    /** Alto del modelo en bloques, para que quepa en la casilla. */
    default float portFaceHeight() { return 1f; }

    // ── Quién manda ──────────────────────────────────────────────────────────

    private BlockEntity portSelf() { return (BlockEntity) this; }

    /** El que guarda la configuración: el guía de la cámara, o uno mismo. */
    default PortMachine portOwner() {
        if (!(this instanceof ChamberPiece piece)) return this;
        BlockEntity be = portSelf();
        Level level = be.getLevel();
        if (level == null) return this;
        if (!level.isClientSide) return piece.chamberLeader() instanceof PortMachine m ? m : this;
        // El cliente no conoce el grupo: deduce el guía de los estados de bloque.
        BlockPos lead = ChamberBlock.controllerPos(level, be.getBlockPos());
        return level.getBlockEntity(lead) instanceof PortMachine m ? m : this;
    }

    default PortConfig ports() { return portOwner().ownPorts(); }

    /** Frente desde el que se cuentan los lados (bloque sin orientación: norte). */
    default Direction portFront() {
        var state = portSelf().getBlockState();
        return state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
                ? state.getValue(BlockStateProperties.HORIZONTAL_FACING) : Direction.NORTH;
    }

    default PortGroup portGroup(Channel channel, Direction face) {
        return ports().group(channel, RelativeSide.of(face, portFront()));
    }

    /** ¿Debe empujar por esta cara? */
    default boolean ejectsTo(Channel channel, Direction face) {
        return ports().ejects(channel) && portGroup(channel, face).ejects();
    }

    /** Bloques que forman la máquina (las piezas de una cámara; si no, uno). Solo servidor. */
    default List<BlockPos> portPositions() {
        if (this instanceof ChamberPiece piece && piece.chamberGroup() != null && piece.chamberGroup().valid()) {
            return piece.chamberGroup().members().stream().map(m -> m.self().getBlockPos()).toList();
        }
        return List.of(portSelf().getBlockPos());
    }

    // ── Capabilities por cara ────────────────────────────────────────────────

    default @Nullable IEnergyStorage energyPort(@Nullable Direction side) {
        IEnergyStorage full = fullEnergy();
        if (full == null || side == null) return full;
        return switch (portGroup(Channel.ENERGY, side)) {
            case BOTH -> full;
            case INPUT -> PortHandlers.insertOnly(full);
            case OUTPUT -> PortHandlers.extractOnly(full);
            case NONE, SEED, TRACE -> null;
        };
    }

    default @Nullable IFluidHandler fluidPort(@Nullable Direction side) {
        IFluidHandler full = fullFluid();
        if (full == null || side == null) return full;
        PortGroup group = portGroup(Channel.FLUID, side);
        IFluidHandler own = group == PortGroup.NONE ? null : fluidFor(group);
        if (own == null) return null;
        return switch (group) {
            case BOTH, SEED -> own;
            case INPUT -> PortHandlers.insertOnly(own);
            case OUTPUT, TRACE -> PortHandlers.extractOnly(own);
            case NONE -> null;
        };
    }

    default @Nullable IItemHandler itemPort(@Nullable Direction side) {
        IItemHandler full = fullItems();
        if (full == null || side == null) return full;
        return switch (portGroup(Channel.ITEMS, side)) {
            case BOTH -> full;
            case INPUT -> PortHandlers.insertOnly(full);
            case OUTPUT -> PortHandlers.extractOnly(full);
            case NONE, SEED, TRACE -> null;
        };
    }

    // ── SideConfigurable ─────────────────────────────────────────────────────

    @Override
    default List<Channel> sideChannels() { return ownPorts().spec().channels(); }

    @Override
    default boolean sideLocked(Channel channel, Direction face) {
        return ownPorts().spec().locked(channel, RelativeSide.of(face, portFront()));
    }

    @Override
    default FaceLook faceLook(Channel channel, Direction face) {
        PortGroup g = portGroup(channel, face);
        return new FaceLook(g.color(), g.langKey(), g.descKey(), g == PortGroup.NONE, false);
    }

    @Override
    default void cycleSide(Channel channel, Direction face, boolean backwards) {
        ports().cycle(channel, RelativeSide.of(face, portFront()), backwards);
        portOwner().portsChanged();
    }

    /** Solo servidor, sobre el dueño: guarda, invalida las capabilities cacheadas, avisa a vecinos y clientes. */
    default void portsChanged() { Ports.changed(this); }
}
