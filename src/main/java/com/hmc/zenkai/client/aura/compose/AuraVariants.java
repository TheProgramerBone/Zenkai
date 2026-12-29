package com.hmc.zenkai.client.aura.compose;

import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.client.player.AbstractClientPlayer;

/**
 * Variantes de estilo de aura por ESTADO del jugador (no por forma). Hoy una: el SSJ1 de un Saiyan con estado Legendario lleva un
 * guiño verde (motas verdes sueltas + un contorno de humo verde tenue) sobre su aura dorada de siempre, para que la sangre
 * Legendaria se note sin cambiar la forma ni inventar un apilado con Ikari (decisión del usuario 2026-11-25, por canon).
 *
 * El estilo de la variante es un JSON propio, {@code zenkai_aura_styles/<aura_type>_legendary.json}; si falta, el tipo cae en
 * su familia por defecto como cualquier aura desconocida. El estado Legendario de los DEMÁS jugadores llega por el attachment de
 * formas ({@link PlayerFormAttachment#isLegendaryState}), que sí se sincroniza a los que te ven.
 */
public final class AuraVariants {
    private AuraVariants() {}

    public static final String LEGENDARY_SUFFIX = "_legendary";

    private static final java.util.Map<net.minecraft.resources.ResourceLocation, String> BY_FORM = java.util.Map.of(
            FormIds.HUMAN_DISCIPLINE_2, "human_discipline_2",
            FormIds.HUMAN_INDOMITABLE, "human_discipline_3",
            FormIds.HUMAN_GOD, "human_celestial",
            FormIds.HUMAN_GOD_EVOLUTION, "human_kaioshin",
            FormIds.MAJIN_GOD, "majin_primordial",
            FormIds.MAJIN_GOD_EVOLUTION, "majin_kaioshin");

    /**
     * El aura_type a dibujar: el de la forma, o su variante Legendaria si el jugador está en SSJ1 con el estado Legendario.
     * SSJ2/SSJ3 no la llevan (un Legendario no puede usarlas) y SSJ4 conserva su identidad roja.
     */
    public static String of(AbstractClientPlayer p, String auraType) {
        PlayerFormAttachment form = p.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        FormDef active = form.auraDef();
        // Variantes POR FORMA (P4.10, 2026-11-27): comparten el aura_type de otra forma (firma de poder y sonido) pero llevan su
        // propio estilo: el Súper Oozaru la llama de ssj con brasas (su transformación dorada sale entre llamas, GT) y el SSJ
        // Legendario al máximo el de legendary con el doble de brasas. Si falta el JSON, cae en su familia como cualquier tipo.
        if (active != null && "ssj".equals(auraType) && FormIds.SUPER_OOZARU.equals(active.id())) return "super_oozaru";
        if (active != null && "legendary".equals(auraType) && FormIds.SSJ_GREEN_MAX.equals(active.id())) return "legendary_max";
        // Humano y Majin (2026-12-29): cada grado o escalón tiene estilo propio, pero comparte firma de poder y sonido con su aura_type.
        String own = active == null ? null : BY_FORM.get(active.id());
        if (own != null) return own;
        if (!"ssj".equals(auraType)) return auraType;
        if (!form.isLegendaryState()) return auraType;
        FormDef def = form.auraDef();
        return def != null && FormIds.SSJ1.equals(def.id()) ? auraType + LEGENDARY_SUFFIX : auraType;
    }
}
