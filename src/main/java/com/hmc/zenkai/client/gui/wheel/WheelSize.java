package com.hmc.zenkai.client.gui.wheel;

/**
 * Tamaño de la rueda de poder (opción de cliente {@code wheel.size}). Son radios en píxeles de GUI y no una escala
 * libre: el arte es pixel art. Si la ventana no llega a {@code minScreen}, se usa el primero que quepa por debajo.
 */
public enum WheelSize {
    SMALL(44, 90, 0),
    MEDIUM(56, 118, 280),
    LARGE(72, 168, 356);

    final int inner, outer, minScreen;

    WheelSize(int inner, int outer, int minScreen) {
        this.inner = inner;
        this.outer = outer;
        this.minScreen = minScreen;
    }

    WheelSize fitting(int screenSide) {
        WheelSize s = this;
        while (screenSide < s.minScreen) s = values()[s.ordinal() - 1];
        return s;
    }
}
