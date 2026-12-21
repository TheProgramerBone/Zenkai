package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.feature.Race;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Formas de la línea Legendaria. Desde la fase 4-5 de las razas (2026-12-20) solo queda la del Saiyan (Ikari, ssj_green, ssj_green_max,
 * la película de Broly): las legendarias de Humano, Namekiano, Arcosiano y Majin se borraron por no tener base canónica. El DESEO de ser
 * Legendario sigue valiendo para cualquier raza y da el estado (bono de stats), pero solo el Saiyan recibe formas.
 */
public final class LegendaryForms {
    private LegendaryForms() {}

    /** Raza dueña de una forma de la línea Legendaria, o null si no pertenece a ella. */
    @Nullable
    public static Race ownerOf(@Nullable ResourceLocation form) {
        if (form == null) return null;
        if (FormIds.IKARI.equals(form) || FormIds.SSJ_GREEN.equals(form) || FormIds.SSJ_GREEN_MAX.equals(form)) return Race.SAIYAN;
        return null;
    }
}
