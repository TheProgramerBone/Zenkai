package com.hmc.zenkai.feature.sideconfig;

import com.hmc.zenkai.client.gui.ZenkaiTechPalette;

import java.util.Locale;

/**
 * Grupo de una máquina que se puede poner en una cara (como el Side Config de Mekanism). Cada grupo tiene SU color,
 * igual en cada máquina. Se guarda por NOMBRE en el NBT, así que el orden solo decide el ciclo de la llave.
 *
 * {@link #BOTH} es lo que hacían las seis caras antes de poder configurarlas (meter y sacar): es el valor por defecto
 * de lo que ya existía.
 */
public enum PortGroup {
    BOTH(ZenkaiTechPalette.STEEL_HI),
    INPUT(ZenkaiTechPalette.LED_GREEN_MID),
    OUTPUT(ZenkaiTechPalette.CYAN_HI),
    NONE(ZenkaiTechPalette.LED_RED),
    /** La escotilla de siembra del refinador (cara fija): mete y saca SOLO su tanque. */
    SEED(ZenkaiTechPalette.PORT_SEED),
    /** Las trazas de Super del condensador: solo salen, y por sus propias caras. */
    TRACE(ZenkaiTechPalette.KI_SUPER);

    private final int color;

    PortGroup(int color) { this.color = color; }

    public int color() { return color; }

    public String id() { return name().toLowerCase(Locale.ROOT); }

    public String langKey() { return "screen.zenkai.side_config.group." + id(); }

    public String descKey() { return langKey() + ".desc"; }

    /** ¿Las caras de este grupo expulsan cuando la máquina tiene la expulsión encendida? */
    public boolean ejects() { return this == OUTPUT || this == TRACE; }
}
