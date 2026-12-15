package com.hmc.zenkai.client.overlay;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Lo que se apila sobre la cabeza de alguien, de abajo arriba: su nombre (vanilla, en el mundo), las marcas del Majin, la
 * llama del Ki Sense y el rombo de la party. Cada overlay calculaba su altura por su cuenta y se pisaban: aquí está la
 * única base y cuánto ocupa cada piso, y quien se dibuja se apoya en lo que tiene debajo.
 */
final class HeadStack {
    private HeadStack() {}

    /** Bloques sobre la coronilla a los que empieza la pila; con nombre deja su hueco aunque ahora no se vea, para no saltar. */
    private static final double LIFT = 0.3, NAMED_LIFT = 0.7;
    /** Aire entre la llama y lo que va encima. */
    private static final int GAP = 2;

    static final double DEFAULT_LIFT = LIFT;

    static double lift(LivingEntity le) {
        return le.hasCustomName() || le instanceof Player ? NAMED_LIFT : LIFT;
    }

    /** Base de la pila en pantalla ({@code SenseKiOverlayRenderer.projectWorld}), o null si queda detrás de la cámara. */
    static float @Nullable [] base(LivingEntity le, float partial, int guiW, int guiH) {
        Vec3 at = le.getPosition(partial).add(0, le.getBbHeight() + lift(le), 0);
        return SenseKiOverlayRenderer.projectWorld(at, guiW, guiH);
    }

    /**
     * Altura en pantalla desde la que se apila. Muy de cerca la coronilla se sale por arriba: baja la pila ENTERA lo justo
     * para que la llama quepa, en vez de recortar cada piso por su lado y que se monten.
     */
    static int floor(int entityId, float headY) {
        int flame = SenseKiClientState.flameHeightOver(entityId);
        return flame == 0 ? Math.round(headY) : Math.max(Math.round(headY), underFlame(entityId) + flame + GAP);
    }

    /** Píxeles de GUI que hay ocupados bajo la llama. */
    static int underFlame(int entityId) {
        return MajinMarksOverlay.heightOver(entityId);
    }

    /** Píxeles de GUI que hay ocupados bajo el rombo de la party. */
    static int underDiamond(int entityId) {
        int flame = SenseKiClientState.flameHeightOver(entityId);
        return underFlame(entityId) + (flame > 0 ? flame + GAP : 0);
    }
}
