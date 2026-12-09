package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * La MEJOR transformación que un jugador es capaz de alcanzar, lleve puesta la que lleve (decisión del usuario,
 * 2026-12-08, para la torreta de ki: quien baja su poder al mínimo no debe dejar su base indefensa). Cuenta solo la
 * forma, con su maestría actual: ni Kaioken, ni bonos temporales o de estado. Oozaru y Súper Oozaru quedan fuera:
 * son estados de luna, no una forma que se pueda sostener.
 */
public final class PeakForm {
    private PeakForm() {}

    /** Fracción que suma esa forma al multiplicador (0 si no tiene ninguna): el poder máximo es base × (1 + esto). */
    public static double statPercent(Player p) {
        Race race = FormAccess.raceOf(p);
        if (race == null) return 0.0;
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        List<ResourceLocation> candidates = new ArrayList<>(FormAccess.unlockedChain(p));
        candidates.add(FormIds.POTENTIAL_UNLOCK);   // cuelga fuera de la cadena: el recorrido no lo alcanza
        double best = 0.0;
        for (ResourceLocation id : candidates) {
            if (FormIds.OOZARU.equals(id) || FormIds.SUPER_OOZARU.equals(id) || !FormAccess.usable(p, id)) continue;
            best = Math.max(best, form.formStatPercent(id, race));
        }
        return best;
    }
}
