package com.hmc.zenkai.feature.chamber;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Block entity de una pieza de cámara multibloque ({@link com.hmc.zenkai.content.block.ChamberBlock}). Cada pieza tiene
 * el suyo; mientras la cámara está formada solo el del bloque guía trabaja y guarda el contenido entero (tanque, FE,
 * mejoras, sesión) y los demás le delegan. Reunir y repartir el contenido es cosa de cada máquina: esta interfaz es lo
 * que {@link ChamberFormation} necesita de ella.
 *
 * REGLA DE LAS PARTES (como los tanques de transporte): una cámara de n piezas guarda en cada pieza 1/n del fluido y de la
 * FE ({@link ChamberGroup#share}). Al formarse, el guía suma las partes; al deshacerse las reparte; al GUARDAR, cada pieza
 * escribe la parte que le toca en ese momento. Así una cámara partida entre dos chunks no pierde ni duplica nada aunque
 * solo cargue uno. Romper una pieza NO se lleva su parte en el ítem: se la queda otra pieza de la cámara (2026-12-10).
 */
public interface ChamberPiece {

    default BlockEntity self() { return (BlockEntity) this; }

    @Nullable ChamberGroup chamberGroup();

    void setChamberGroup(@Nullable ChamberGroup group);

    /** Dueño de la pieza: las piezas de dueños distintos no se unen (si no, pegar una pieza abriría la cámara de otro). */
    @Nullable UUID chamberOwner();

    /** Fluido del tanque PROPIO de la pieza (suelta) o vacío. Dos fluidos distintos no van en la misma cámara. */
    FluidStack chamberFluid();

    /** Guía: suma lo de {@code member} (tanque, FE y ranuras) a lo suyo y deja vacío lo del miembro. */
    void chamberAbsorb(ChamberPiece member);

    /**
     * Guía, al deshacerse la cámara: deja en {@code member} (que puede ser él mismo, índice 0) su parte {@code index} de
     * {@code count}. Con {@code successor} el guía se va (lo rompen) y {@code member} es la siguiente pieza: recibe además
     * mejoras y ajustes, para que la cámara que quede no los pierda.
     */
    void chamberRelease(ChamberPiece member, int index, int count, boolean successor);

    /** Guía, recién formada la cámara: cerrar, fijar topes de capacidad, etc. */
    void chamberFormed();

    /** Guía, antes de repartir: cierra la sesión y suelta al ocupante. */
    void chamberDissolving();

    /**
     * ¿La pieza guarda fluido o FE propios? Solo entonces su ítem viaja con estado ({@code MachineState}); si no, sale
     * limpio y apila. Al romper una pieza de una cámara formada su parte pasa a otra pieza ({@link ChamberFormation#pieceRemoved}),
     * así que el contenido acaba en UN solo ítem: el de la última pieza.
     */
    boolean chamberHoldsContent();

    /** Suelta al suelo lo que la pieza tenga en sus ranuras (al romperla sin ítem que lo lleve). */
    void chamberDropContents();

    /**
     * ¿La pieza se colocó con la regla de armado por clic (0.7.2)? Las colocadas antes (cámaras de mundos viejos) no lo
     * tienen y se forman solas, como siempre; las nuevas esperan a que el jugador haga clic derecho para armar la cámara.
     */
    boolean chamberManual();

    void setChamberManual(boolean manual);

    /** ¿Es el guía de una cámara formada (el único que trabaja y da capabilities)? */
    default boolean isChamberLeader() {
        ChamberGroup g = chamberGroup();
        return g != null && g.valid() && g.leader() == this;
    }

    /** El guía de la cámara de esta pieza, o null si no está formada. */
    @Nullable
    default ChamberPiece chamberLeader() {
        ChamberGroup g = chamberGroup();
        return g != null && g.valid() ? g.leader() : null;
    }
}
