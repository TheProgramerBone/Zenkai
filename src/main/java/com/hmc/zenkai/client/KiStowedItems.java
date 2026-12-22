package com.hmc.zenkai.client;

import com.hmc.zenkai.client.action.ActionStateClient;
import com.hmc.zenkai.feature.action.ActionState;
import com.hmc.zenkai.feature.action.ActionType;
import com.hmc.zenkai.feature.technique.TechniqueAnimSet;
import com.hmc.zenkai.feature.technique.TechniquePosition;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.HashSet;
import java.util.Set;

/**
 * Lo que un jugador lleva en las manos se «guarda» mientras carga y suelta una técnica de ki de DOS manos (regla V4, ver
 * GuardHands.KiHands). Solo se deja de dibujar: el inventario no cambia. Sale del ActionState sincronizado, así que vale igual
 * para el jugador local y para los demás.
 */
public final class KiStowedItems {
    private KiStowedItems() {}

    /** Quienes soltaron su último disparo con las dos manos: en un choque el estado ya no dice qué técnica era. */
    private static final Set<Integer> TWO_HANDED = new HashSet<>();

    public static boolean hidden(LivingEntity e) {
        if (!(e instanceof Player)) return false;
        ActionState a = ActionStateClient.of(e.getId());
        int v = a.visual();
        if (a.type() == ActionType.KI_TECHNIQUE) {
            boolean two = twoHanded(v);
            if (two) TWO_HANDED.add(e.getId()); else TWO_HANDED.remove(e.getId());
            return two;
        }
        return a.type() == ActionType.CLASH && (v == 0 ? TWO_HANDED.contains(e.getId()) : twoHanded(v));
    }

    /** Negativo = animación impuesta por el tipo (barrera, explosión, Genki Dama): siempre con las dos. */
    private static boolean twoHanded(int visual) {
        return visual < 0 || visual > 0 && TechniqueAnimSet.positionOf(visual) == TechniquePosition.BOTH_HANDS;
    }
}
