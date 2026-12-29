package com.hmc.zenkai.feature.forms;

import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.registry.ModTags;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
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

    /**
     * Parte del ki máximo que hace falta para ENTRAR en la capa. Por encima de {@link #RESERVE} a propósito: con el mismo valor se
     * cargaba la transformación entera para perderla al tick siguiente.
     */
    public static final double ENTRY = 0.25;

    /** ¿Le falta ki para entrar en esta forma? Quien ya lleva la capa puede cambiar de escalón mientras le dure. */
    public static boolean lacksKi(FormDef target, FormDef current, PlayerStatsAttachment att) {
        return isLayered(target) && !isLayered(current) && att.getKiCurrent() < att.getEnergyMax() * ENTRY;
    }

    /**
     * ¿Irradia ki divino AHORA? Única pregunta del Ki Sense y del escáner. En Base o en una forma mortal el God Ki duerme y se le
     * lee normal; cuentan las formas divinas, las doctrinas de los dioses y las divinidades con cargo.
     */
    public static boolean radiates(LivingEntity le) {
        if (!(le instanceof Player p)) return le.getType().is(ModTags.EntityTypes.DIVINE);
        return PlayerStatsAttachment.get(p).isDivine() || arcosianPeak(p)
                || KiEnergyType.of(p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId()) == KiEnergyType.DIVINE;
    }

    /** Golden y Black son mortales, pero quien aprendió God Ki lo enciende con ellas: es lo que hace por él lo que una divina en las demás razas. */
    public static boolean arcosianPeak(Player p) {
        return FormIds.isArcosianPeak(p.getData(ZenkaiDataAttachments.PLAYER_FORM.get()).getFormId())
                && com.hmc.zenkai.feature.skilltree.SkillTree.hasGodKi(p);
    }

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
