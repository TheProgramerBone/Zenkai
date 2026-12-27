package com.hmc.zenkai.feature.combat;

import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.feature.combat.entity.EntityStatDef;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.registry.ModGameRules;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * Puente: dada cualquier entidad, devuelve su {@link ZenkaiCombatStats} (jugador o entidad con
 * stats), o null si no participa. El pipeline de combate solo habla con la interfaz.
 */
public final class ZenkaiStats {
    private ZenkaiStats() {}

    public static ZenkaiCombatStats of(Entity e) {
        if (e instanceof Player p) {
            return PlayerStatsAttachment.get(p);
        }
        if (e instanceof LivingEntity le && le.hasData(ZenkaiDataAttachments.ENTITY_STATS.get())) {
            EntityStats s = le.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
            return s.isInitialized() ? s : null;
        }
        return null;
    }

    /** Los stats de entidad (no jugador) ya resueltos, o null. */
    public static EntityStats entityStats(LivingEntity le) {
        if (le instanceof Player || !le.hasData(ZenkaiDataAttachments.ENTITY_STATS.get())) return null;
        EntityStats s = le.getData(ZenkaiDataAttachments.ENTITY_STATS.get());
        return s.isInitialized() ? s : null;
    }

    /**
     * PL "de display" de CUALQUIER entidad viva (scouter / sentir ki), por prioridad:
     *  1. Jugador con raza / entidad con stats -> su PL real.
     *  2. Entidad con JSON display_only -> la fuerza de su PL fijo.
     *  3. Fallback vanilla -> vida_max * factor (config power_level.vanilla_factor).
     */
    public static long resolveDisplayPowerLevel(LivingEntity le) {
        // Game rule apagado: la capa Zenkai no aplica -> PL vanilla (vida_max x factor) para cualquiera.
        if (le.getServer() == null
                || !ModGameRules.enableRaceBoosts(le.getServer())) {
            return Math.round(le.getMaxHealth() * ServerConfig.vanillaPowerLevelFactor());
        }

        ZenkaiCombatStats stats = of(le);
        if (stats != null && stats.isCombatActive()) {
            // APARENTE: esto existe para alimentar scouter y sentir el ki, que son
            // justo los aparatos a los que la supresión debe engañar.
            return stats.getApparentPowerLevel();
        }
        if (!(le instanceof Player)) {
            ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(le.getType());
            EntityStatDef def = EntityStatsManager.get(id);
            if (def != null && def.displayOnly()) return Math.round(PowerLevel.strengthFromShown(displayOnlyPl(le, def)));
        }
        return Math.round(le.getMaxHealth() * ServerConfig.vanillaPowerLevelFactor());
    }

    /** PL visible de quien solo lo enseña (no pelea): el de su ficha, salvo que el maestro diga otra cosa. */
    public static long displayOnlyPl(LivingEntity le, EntityStatDef def) {
        return le instanceof com.hmc.zenkai.content.entity.ZenkaiMasterEntity m ? m.shownPl(def.powerLevel()) : def.powerLevel();
    }

    /** Lo que sube el PL de {@code le} por el ataque de ki que está cargando ({@link PowerLevel#chargeSurge}). Solo servidor. */
    public static double chargeSurge(LivingEntity le) {
        if (le instanceof net.minecraft.server.level.ServerPlayer sp) return com.hmc.zenkai.feature.technique.KiCombatServer.chargeSurge(sp);
        return le instanceof com.hmc.zenkai.content.entity.ZenkaiDefaultMob mob ? mob.chargeSurge() : 1.0;
    }

    /** Jugador sin raza: un humano corriente marca 5 con 20 de vida, por debajo del recién creado (10). */
    private static final double UNRACED_SHOWN_PER_HEALTH = 0.25;

    /**
     * PL VISIBLE de cualquier entidad viva (scouter). Mismas prioridades que
     * {@link #resolveDisplayPowerLevel}, que sigue siendo la FUERZA para las mecánicas.
     */
    public static long shownPowerLevel(LivingEntity le) {
        if (le.getServer() != null && ModGameRules.enableRaceBoosts(le.getServer())) {
            ZenkaiCombatStats stats = of(le);
            if (stats != null && stats.isCombatActive()) return Math.round(stats.getShownApparentPowerLevel() * chargeSurge(le));
            EntityStatDef def = le instanceof Player ? null : EntityStatsManager.get(BuiltInRegistries.ENTITY_TYPE.getKey(le.getType()));
            if (def != null && def.displayOnly()) return displayOnlyPl(le, def);
        }
        long plain = resolveDisplayPowerLevel(le);
        return le instanceof Player ? Math.max(1L, Math.round(plain * UNRACED_SHOWN_PER_HEALTH)) : plain;
    }

    /**
     * Desglose de combate: [melee, defensa, kiPower]. Son los tres sumandos del PL con los
     * pesos a 1.0, así que su suma ES el power level.
     * @return null si la entidad no tiene stats del mod (mob vanilla, jugador sin raza).
     */
    public static long[] resolveBreakdown(LivingEntity le) {
        ZenkaiCombatStats s = of(le);
        if (s == null || !s.isCombatActive()) return null;
        return new long[]{
                Math.round(s.computeMeleeFinal()),
                Math.round(s.computeDefenseFinal()),
                Math.round(s.computeKiPowerFinal())
        };
    }
}