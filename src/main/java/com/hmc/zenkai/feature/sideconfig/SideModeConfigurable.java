package com.hmc.zenkai.feature.sideconfig;

import com.hmc.zenkai.client.gui.ZenkaiTechPalette;
import com.hmc.zenkai.feature.transport.SideMode;
import net.minecraft.core.Direction;

/**
 * Puertos con el vocabulario de TRANSPORTE ({@link SideMode}: Normal / Empujar / Tirar / Desconectado): cables, tuberías,
 * tanques, Motor de Ki y puertos de la cámara de gravedad. Cada bloque guarda sus modos como ya los guardaba; aquí solo
 * se traducen al aspecto común.
 */
public interface SideModeConfigurable extends SideConfigurable {

    SideMode sideMode(Channel channel, Direction face);

    /** Solo servidor. Aplica el modo con los mismos efectos que el clic de siempre. */
    void setSideMode(Channel channel, Direction face, SideMode mode);

    /**
     * ¿Hace algo este modo en este canal con el estado actual del bloque? Solo para AVISAR en la pantalla (se pinta
     * apagado), nunca para decidir: lo decide el propio bloque al mover cosas.
     */
    default boolean sideModeUseful(Channel channel, SideMode mode) { return true; }

    /** Color de cada modo: el marco de la cruz, la leyenda y el sombreado de la llave. */
    static int color(SideMode m) {
        // Constantes de compilación: se copian aquí al compilar, el servidor no carga ninguna clase de cliente.
        return switch (m) {
            case NORMAL -> ZenkaiTechPalette.STEEL_HI;
            case PUSH -> ZenkaiTechPalette.CYAN_HI;
            case PULL -> ZenkaiTechPalette.LED_GREEN_MID;
            case NONE -> ZenkaiTechPalette.LED_RED;
        };
    }

    @Override
    default FaceLook faceLook(Channel channel, Direction face) {
        SideMode m = sideMode(channel, face);
        return new FaceLook(color(m), m.langKey(), "screen.zenkai.side_config.tip." + m.getSerializedName(),
                m == SideMode.NONE, !sideModeUseful(channel, m));
    }

    @Override
    default void cycleSide(Channel channel, Direction face, boolean backwards) {
        SideMode now = sideMode(channel, face);
        setSideMode(channel, face, backwards ? now.prev() : now.next());
    }
}
