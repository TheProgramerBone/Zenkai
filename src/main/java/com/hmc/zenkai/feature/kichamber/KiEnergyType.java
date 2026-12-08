package com.hmc.zenkai.feature.kichamber;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.FormRegistry;
import com.hmc.zenkai.feature.forms.LegendaryForms;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Los cuatro tipos de energía de Ki (0.7.0, Fase 2a). Cada uno es un FLUIDO propio: el tipo lo
 * decide la forma que lleva puesta el jugador que carga en la cámara de contención.
 *
 * {@link #of(ResourceLocation)} es el EMBUDO ÚNICO de la regla forma → energía: lo consultan el
 * block entity, el menú y la pantalla. Con la tabla replicada, la pantalla podría anunciar un
 * tipo y la máquina producir otro. Orden de la regla (decidido con el usuario, 2026-11-16):
 *   1. Oozaru y Súper Oozaru: no cargan (null). Ni caben en la cámara ni tienen energía propia.
 *   2. Línea Legendaria (ikari, ssj_green, ssj_green_max y las *_legendary) → LEGENDARY. Cuenta
 *      la forma PUESTA, no el flag isLegendary: un Legendario en Base da Base.
 *   3. La forma, o algún ancestro por parent, es un peldaño divino (divine_tier), o es Ultra
 *      Instinto (Señal incluida) o Ultra Ego → DIVINE.
 *   4. SSJ1 a SSJ4, Súper Namekiano, Namekiano Naranja, las formas Golden/Black del Arcosiano,
 *      Humano Super/Ultra, Majin Super/Mal Puro, Bestia y cualquier forma de tier EVOLUTION → SUPER
 *      (uniformado el 2026-11-17: antes caían en BASE por no tener regla).
 *   5. El resto (Base, Potencial Desatado, 2ª/3ª/5ª/Final del Arcosiano y Kaioken sin forma) → BASE.
 * El Kaioken no cuenta: es una capa aparte de la forma y no cambia el tipo.
 *
 * El orden del enum es el que viaja por ContainerData y por NBT (ordinal): añadir tipos SOLO al final.
 */
public enum KiEnergyType {
    BASE("ki_base", 0xFF2D78F0),
    SUPER("ki_super", 0xFFE6B428),
    DIVINE("ki_divine", 0xFFDC283C),
    LEGENDARY("ki_legendary", 0xFF6EDC3C);

    private static final Set<ResourceLocation> SUPER_FORMS = Set.of(
            FormIds.SSJ1, FormIds.SSJ2, FormIds.SSJ3, FormIds.SSJ4,
            ResourceLocation.fromNamespaceAndPath("zenkai", "namek_super"),
            ResourceLocation.fromNamespaceAndPath("zenkai", "namek_orange"),
            FormIds.GOLDEN_FORM, FormIds.BLACK_FORM, FormIds.GOLDEN_FIFTH_FORM, FormIds.BLACK_FIFTH_FORM,
            ResourceLocation.fromNamespaceAndPath("zenkai", "human_super"),
            ResourceLocation.fromNamespaceAndPath("zenkai", "human_ultra"),
            ResourceLocation.fromNamespaceAndPath("zenkai", "majin_super"),
            ResourceLocation.fromNamespaceAndPath("zenkai", "majin_pure_evil"),
            FormIds.BEAST);

    private static final Set<ResourceLocation> DIVINE_FORMS = Set.of(
            FormIds.ULTRA_INSTINCT_SIGN, FormIds.ULTRA_INSTINCT, FormIds.ULTRA_EGO);

    private final String fluidName;
    /** == ZenkaiTechPalette.KI_BASE / KI_SUPER / KI_DIVINE / KI_LEGENDARY. Se duplica aquí porque
     *  esta clase es común (servidor incluido) y la paleta vive en el paquete de cliente. */
    private final int argb;

    KiEnergyType(String fluidName, int argb) {
        this.fluidName = fluidName;
        this.argb = argb;
    }

    /** Id del fluido sin namespace (también el nombre de sus sprites y de su clave de lang). */
    public String fluidName() { return fluidName; }
    public int argb() { return argb; }

    /**
     * Color de la lente de este tipo (RGB sin alfa), la fuente ÚNICA para lo que enseña qué lente lleva una máquina: la
     * cúpula de la barrera, el disparo de la torreta y el cristal de los modelos (§3.8, 2026-12-08). Es el tono medio de
     * la rampa de ki de la biblia (paso 3 de 4), el mismo que la faceta central de los iconos namek_lens_* y de las
     * texturas lens_crystal_* (tools/gen_tech_items.py y tools/gen_base_machines.py); coincide con {@link #argb()}.
     */
    public int lensRgb() { return argb & 0xFFFFFF; }
    public String langKey() { return "fluid.zenkai." + fluidName; }

    public ModFluids.KiFluid fluid() {
        return switch (this) {
            case BASE -> ModFluids.KI_BASE;
            case SUPER -> ModFluids.KI_SUPER;
            case DIVINE -> ModFluids.KI_DIVINE;
            case LEGENDARY -> ModFluids.KI_LEGENDARY;
        };
    }

    /** FE que rinde un mB de este tipo en el conversor de la cámara (y en el Motor de Ki). */
    public int fePerMb() { return ServerConfig.kiChamberFePerMb(ordinal()); }

    /**
     * Escalón del tipo para COMPARAR tiers (2026-12-08, §3.8, decisión del usuario «Legendaria igual pero distinta»):
     * Base 0, Super 1, Divina 2 y Legendaria 2. La Divina y la Legendaria están en el mismo escalón; cada una gana en lo
     * suyo (la Divina en eficiencia, la Legendaria en fuerza bruta), así que ninguna «supera» a la otra. Usar esto, nunca
     * {@code ordinal()}, para «¿es este tipo mayor que aquel?» (rebajas por escalón, topes por escalón). El ordinal sigue
     * siendo el índice de las listas por tipo y lo que viaja por NBT y ContainerData.
     */
    public int rank() { return this == LEGENDARY ? 2 : ordinal(); }

    @Nullable
    public static KiEnergyType byOrdinal(int i) {
        KiEnergyType[] v = values();
        return i >= 0 && i < v.length ? v[i] : null;
    }

    /** Tipo de un fluido, o null si no es un fluido de Ki. */
    @Nullable
    public static KiEnergyType ofFluid(Fluid fluid) {
        for (KiEnergyType t : values()) {
            if (t.fluid().source().get().isSame(fluid)) return t;
        }
        return null;
    }

    /** Tipo que produce el jugador AHORA, o null si con esta forma no puede cargar. */
    @Nullable
    public static KiEnergyType of(Player p) {
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        return of(form.getFormId());
    }

    /** La regla, sin jugador (también la usan los gametests). Ver el javadoc de la clase. */
    @Nullable
    public static KiEnergyType of(@Nullable ResourceLocation formId) {
        if (formId == null || FormIds.BASE.equals(formId)) return BASE;
        if (FormIds.OOZARU.equals(formId) || FormIds.SUPER_OOZARU.equals(formId)) return null;
        if (LegendaryForms.ownerOf(formId) != null) return LEGENDARY;
        if (DIVINE_FORMS.contains(formId) || hasDivineAncestor(formId)) return DIVINE;
        if (SUPER_FORMS.contains(formId)) return SUPER;
        FormDef def = FormRegistry.get(formId);
        if (def != null && def.tier() == FormDef.Tier.EVOLUTION) return SUPER;
        return BASE;
    }

    /** ¿La forma o alguno de sus ancestros es un peldaño divino? Con tope de pasos por si un
     *  datapack trae un ciclo de parent. */
    private static boolean hasDivineAncestor(ResourceLocation formId) {
        ResourceLocation cur = formId;
        for (int i = 0; i < 16 && cur != null; i++) {
            FormDef def = FormRegistry.get(cur);
            if (def == null) return false;
            if (def.divineTier()) return true;
            cur = def.parent();
        }
        return false;
    }
}
