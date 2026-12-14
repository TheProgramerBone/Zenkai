package com.hmc.zenkai.feature.sideconfig;

import net.minecraft.core.Direction;

import java.util.List;
import java.util.Locale;

/**
 * Un block entity con PUERTOS por cara configurables. Es lo único que necesitan la llave (WrenchItem, clic en la cara),
 * su sombreado (WrenchOverlay), la cruz de la pantalla (SideConfigWidget) y {@link SideConfigPacket}: cada cara y canal
 * tiene un «aspecto» ({@link FaceLook}) y se puede ciclar.
 *
 * Hay dos vocabularios debajo, y aquí no se ve cuál es:
 * <ul>
 *   <li>transporte (cables, tuberías, tanques, Motor de Ki, puertos de gravedad): {@link SideModeConfigurable};</li>
 *   <li>máquinas (un GRUPO de la máquina por cara, más expulsión, como Mekanism): {@link PortMachine}.</li>
 * </ul>
 *
 * Interfaz SIN clases de Create a propósito: el motor la implementa y el packet, que se registra en cada entorno, solo
 * nombra esto.
 */
public interface SideConfigurable {

    /** Qué se configura. El orden viaja por ordinal en {@link SideConfigPacket}: lo nuevo, AL FINAL. */
    enum Channel {
        ENERGY, FLUID, ITEMS;
        public String langKey() { return "screen.zenkai.side_config.channel." + name().toLowerCase(Locale.ROOT); }
    }

    /**
     * Cómo se pinta y se cuenta una cara en un canal.
     *
     * @param off  desconectada: se oscurece.
     * @param idle el modo no hace nada con el estado actual del bloque (solo avisa, no decide).
     */
    record FaceLook(int color, String nameKey, String descKey, boolean off, boolean idle) {}

    List<Channel> sideChannels();

    FaceLook faceLook(Channel channel, Direction face);

    /** Solo servidor. Siguiente (o anterior) modo de la cara, con sus efectos (capabilities, red, aspecto). */
    void cycleSide(Channel channel, Direction face, boolean backwards);

    /** Cara sin puertos en ningún canal (el eje del motor). */
    default boolean sideLocked(Direction face) { return false; }

    /** Cara que no se puede cambiar en ese canal: se pinta bloqueada. */
    default boolean sideLocked(Channel channel, Direction face) { return sideLocked(face); }
}
