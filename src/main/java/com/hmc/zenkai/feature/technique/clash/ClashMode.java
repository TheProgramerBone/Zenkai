package com.hmc.zenkai.feature.technique.clash;

/**
 * Qué hace una técnica al cruzarse con otra (campo {@code clash_mode} del datapack). Solo chocan los ataques que lo merecen: dos
 * bolas básicas congelaban la pelea entera, y de una ráfaga chocaba una bala mientras las otras seguían.
 */
public enum ClashMode {
    /** Abre el choque de haces contra otra igual; una bola pequeña la atraviesa sin frenarla. */
    BEAM,
    /** Bola pequeña: dos se anulan en el aire, sin choque; contra un haz se deshace. */
    CANCEL,
    /** Pasa de largo. */
    NONE;

    public static ClashMode byName(String s) {
        return "cancel".equals(s) ? CANCEL : "none".equals(s) ? NONE : BEAM;
    }
}
