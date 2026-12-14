package com.hmc.zenkai.feature.sideconfig;

import net.minecraft.core.Direction;

/**
 * Lado de una máquina RELATIVO a su frente, para que girarla con la llave no desordene los puertos. «Izquierda» y
 * «derecha» son las de quien mira el frente (igual que la cruz de la pantalla).
 */
public enum RelativeSide {
    FRONT, BACK, LEFT, RIGHT, TOP, BOTTOM;

    public static RelativeSide of(Direction world, Direction front) {
        if (world == Direction.UP) return TOP;
        if (world == Direction.DOWN) return BOTTOM;
        if (world == front) return FRONT;
        if (world == front.getOpposite()) return BACK;
        return world == front.getClockWise() ? LEFT : RIGHT;
    }

    public Direction toWorld(Direction front) {
        return switch (this) {
            case FRONT -> front;
            case BACK -> front.getOpposite();
            case LEFT -> front.getClockWise();
            case RIGHT -> front.getCounterClockWise();
            case TOP -> Direction.UP;
            case BOTTOM -> Direction.DOWN;
        };
    }
}
