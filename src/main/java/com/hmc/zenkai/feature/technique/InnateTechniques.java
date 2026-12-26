package com.hmc.zenkai.feature.technique;

import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.SkillTreeData;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Locale;

/**
 * Técnicas que NO se compran en la pantalla de técnicas: las INNATAS de raza ({@code innate_race} en el JSON de la
 * técnica, ver {@link TechniqueDef}) y las que enseña un nodo del árbol ({@code "technique"} en
 * {@code zenkai_skill_tree}: Absorción, Rayo de caramelo, Luna Falsa). Las de nodo se tienen mientras se posee el nodo;
 * las innatas sin nodo, desde el principio. Las demás razas ni las ven ni pueden comprarlas.
 *
 * {@link #ensure} corre una vez por segundo para cada jugador (y al comprar un nodo): desbloquea lo que toque y retira
 * lo que un reinicio del árbol o un cambio de raza haya quitado. NO la enlaza a ninguna casilla: eso lo decide el
 * jugador en Técnicas.
 */
public final class InnateTechniques {
    private InnateTechniques() {}

    /** ¿Puede esta raza ver/usar la técnica? Sin raza dueña ni requerida, cualquiera (la requerida solo limita, no regala). */
    public static boolean availableTo(PhysicalTechnique t, Race race) {
        String owner = t.innateRace();
        String required = t.requiredRace();
        String mine = race == null ? "" : race.name().toLowerCase(Locale.ROOT);
        return (owner.isEmpty() || mine.equals(owner)) && (required.isEmpty() || mine.equals(required));
    }

    /**
     * ¿Se puede olvidar para recuperar su TP? No las que da un nodo del árbol de transformaciones ni las innatas: ese árbol no
     * tiene reembolso (decisión del usuario, 2026-12-25; solo se reembolsa lo del árbol de skills), y ensure las devolvería igual.
     */
    public static boolean refundable(PhysicalTechnique t) {
        return t.innateRace().isEmpty() && SkillTreeData.forTechnique(t.id()) == null;
    }

    /** Regala (comandos) el nodo del árbol que enseña {@code t}, si es de su raza y no lo tiene. Sin nodo, ensure la retiraría. */
    public static boolean grantNode(PlayerStatsAttachment att, PhysicalTechnique t) {
        SkillTreeData node = SkillTreeData.forTechnique(t.id());
        if (node == null || !t.enabled() || !att.isRaceChosen() || !availableTo(t, att.getRace()) || att.skillTree().owns(node.node())) return false;
        com.hmc.zenkai.feature.skilltree.SkillTree.grantNode(att, node.node(), true);
        return true;
    }

    public static void ensure(ServerPlayer sp, PlayerStatsAttachment att) {
        if (!att.isRaceChosen()) return;
        boolean changed = false;
        for (PhysicalTechnique t : PhysicalTechnique.values()) {
            if (!t.enabled()) continue;
            SkillTreeData node = SkillTreeData.forTechnique(t.id());
            if (node == null && t.innateRace().isEmpty()) continue;
            boolean due = availableTo(t, att.getRace()) && (node == null || att.skillTree().owns(node.node()));
            if (due && !att.techniques().isUnlocked(t)) {
                att.techniques().unlock(t);
                changed = true;
                if (node != null) {
                    sp.displayClientMessage(Component.translatable("messages.zenkai.technique.innate_unlocked",
                            Component.translatable(t.nameKey())), false);
                }
            } else if (!due && att.techniques().forget(t)) {
                changed = true;   // nodo perdido (reinicio del árbol, reencarnación) u otra raza
            }
        }
        if (changed) PlayerLifeCycle.sync(sp);
    }
}
