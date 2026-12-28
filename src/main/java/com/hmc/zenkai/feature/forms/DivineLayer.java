package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

import java.util.List;

/**
 * Ki divino como CAPA sobre la cima mortal de cada raza ({@code divine_layer} del JSON de la forma, 0.8.0). La capa pide ki:
 * al bajar de {@link #RESERVE} se apaga y el jugador vuelve a su cima mortal en vez de caer a Base.
 */
public final class DivineLayer {
    private DivineLayer() {}

    /**
     * Parte del ki máximo a la que la capa se apaga. No es 0: la cima mortal también gasta ki, así que sin este resto
     * volver a ella duraría un instante y acabaría en Base igual.
     */
    public static final double RESERVE = 0.10;

    public static boolean isLayered(FormDef d) { return d != null && d.layerBase() != null; }

    /** Escalón de la capa (0 si la forma no lo es). */
    public static int stepOf(ResourceLocation form) {
        FormDef d = FormDef.get(form);
        return isLayered(d) ? d.layerStep() : 0;
    }

    /** ¿Toca apagar la capa? (ya consumió su parte del ki) */
    public static boolean exhausted(FormDef d, PlayerStatsAttachment att) {
        return isLayered(d) && att.getKiCurrent() <= att.getEnergyMax() * RESERVE;
    }

    /**
     * Dónde queda el jugador al apagarse la capa: la base declarada si puede llevarla; si no, el peldaño mortal más alto que
     * tenga; si ninguno, Base.
     */
    public static ResourceLocation mortalForm(Player p, FormDef d) {
        ResourceLocation base = d.layerBase();
        if (base == null || FormIds.BASE.equals(base)) return FormIds.BASE;
        if (FormDef.get(base) != null && FormAccess.usable(p, base)) return base;
        List<ResourceLocation> chain = FormAccess.purchasableChain(FormAccess.raceOf(p));
        for (int i = chain.size() - 1; i >= 0; i--) if (FormAccess.usable(p, chain.get(i))) return chain.get(i);
        return FormIds.BASE;
    }
}
