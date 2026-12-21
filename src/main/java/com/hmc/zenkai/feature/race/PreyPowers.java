package com.hmc.zenkai.feature.race;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.entity.ZenkaiDefaultMob;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.player.PlayerLifeCycle;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.player.PlayerTechniques;
import com.hmc.zenkai.feature.skilltree.SkillTreeData;
import com.hmc.zenkai.feature.technique.InnateTechniques;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.registry.ModDataMaps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Técnica copiada de la presa (Majin): al TRAGAR a un jugador o a un NPC de combate, una técnica FÍSICA suya (la última que usó, o
 * una de las enlazadas a su barra) pasa a ser del Majin para siempre. Solo físicas: una de ki necesita una instancia propia
 * (nombre, color, tamaño) y no se puede copiar sin inventarla. Se prohíbe con {@code majin.copy_techniques = false}.
 * Los rasgos permanentes de criatura se quitaron (2026-12-20): de eso ya se encarga el catálogo de puntos por tipo.
 */
@EventBusSubscriber(modid = Zenkai.MOD_ID)
public final class PreyPowers {
    private PreyPowers() {}

    /** Última técnica física lanzada por cada jugador (solo servidor, no se guarda: una presa sale de lo que hacía AHORA). */
    private static final Map<UUID, PhysicalTechnique> LAST_USED = new ConcurrentHashMap<>();

    /** Lo llama {@code PhysicalCombatServer.execute} al lanzar una técnica. */
    public static void noteCast(ServerPlayer sp, PhysicalTechnique t) {
        if (isCopyable(t)) LAST_USED.put(sp.getUUID(), t);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent e) {
        LAST_USED.remove(e.getEntity().getUUID());
    }

    /** ¿Se puede prestar? Fuera las especiales (Evasiva, Agarre…), las innatas de raza y las que enseña un nodo del árbol. */
    public static boolean isCopyable(PhysicalTechnique t) {
        return t.enabled() && !t.special() && t.innateRace().isEmpty() && SkillTreeData.forTechnique(t.id()) == null;
    }

    // ── Qué sabía la presa ───────────────────────────────────────────────────

    /** Técnicas copiables de la víctima, la última que usó primero. Vacío si no copiar o si no sabe ninguna. */
    public static List<PhysicalTechnique> candidates(LivingEntity victim) {
        List<PhysicalTechnique> out = new ArrayList<>();
        if (!ServerConfig.majinCopyTechniques()) return out;
        if (victim instanceof ServerPlayer sp) {
            PhysicalTechnique last = LAST_USED.get(sp.getUUID());
            if (last != null) out.add(last);
            PlayerTechniques tech = PlayerStatsAttachment.get(sp).techniques();
            for (int pos = 0; pos < PlayerTechniques.BIND_POSITIONS; pos++) {
                PhysicalTechnique t = tech.physicalBinding(pos);
                if (t != null && isCopyable(t) && !out.contains(t)) out.add(t);
            }
        } else if (victim instanceof ZenkaiDefaultMob) {
            var def = EntityStatsManager.get(BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()));
            if (def != null && def.hasPhysicalAttacks()) {
                for (var a : def.physicalAttacks()) {
                    if (isCopyable(a.type()) && !out.contains(a.type())) out.add(a.type());
                }
            }
        }
        return out;
    }

    /** Lista para guardar en la ficha: ids separados por coma. */
    public static String encode(List<PhysicalTechnique> techs) {
        StringBuilder sb = new StringBuilder();
        for (PhysicalTechnique t : techs) sb.append(sb.length() == 0 ? "" : ",").append(t.id());
        return sb.toString();
    }

    /**
     * Presa engullida sin hueco (se digiere al instante): igual que al digerir, la técnica que prestaba pasa a ser del Majin.
     * Antes solo se copiaba por el camino lento y el mismo acto daba cosas distintas según los huecos.
     */
    public static void keepNow(ServerPlayer sp, String techs) {
        if (techs == null || techs.isEmpty() || !ServerConfig.majinCopyTechniques()) return;
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        PhysicalTechnique t = PhysicalTechnique.byName(techs.split(",")[0]);
        if (t == null || att.techniques().isUnlocked(t) || !InnateTechniques.availableTo(t, att.getRace())) return;
        att.techniques().unlock(t);
        att.flags().copiedTechs().add(t.id());
    }
}
