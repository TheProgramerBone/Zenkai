package com.hmc.zenkai.feature.combat.entity;

import com.hmc.zenkai.feature.ZenkaiAttributes;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.List;

/**
 * Definición de stats de una entidad, tal cual viene del JSON de datapack
 * (data/&lt;ns&gt;/zenkai_entities/*.json). Es solo el "plano"; el runtime resuelto es EntityStats.
 * Ejemplo:
 * {
 *   "entity": "zenkai:saibaman",
 *   "power_level": 1200,
 *   "archetype": "brawler",
 *   "alignment": -80,
 *   "overrides": { "attributes": { "spirit": "+20%", "strength": 250 },
 *                  "body_mult": 1.1, "ki_mult": 1.0 },
 *   "moveset": {
 *     "melee": true,
 *     "ki_attacks": [
 *       { "type": "wave", "size": 3, "rgb": "0x33CCFF", "cooldown": 80,  "range": 20 },
 *       { "type": "big_blast", "size": 5, "rgb": "0xFFAA00", "cooldown": 140, "range": 24, "damage_mult": 1.2 }
 *     ],
 *     "physical_attacks": [
 *       { "type": "dash_punch", "cooldown": 60, "range": 4, "damage_mult": 1.0 }
 *     ]
 *   },
 *   "ki_resistance": { "ki_fist": 0.5, "ki_infuse": 0.5 }, // ver KiResistance; sin ella, 0,5 si es jefe y 0 si no
 *   "rewards": { "tp": "auto" }   // o un entero, o "animal" (por vida máxima: fauna criable)
 * }
 */
public record EntityStatDef(
        ResourceLocation entity,
        long powerLevel,
        boolean displayOnly,       // true = solo PL de display (sin stats de combate); "display_only" en JSON
        String archetype,
        Integer alignment,         // null = no declarado; se cae al heurístico por hostilidad
        EnumMap<ZenkaiAttributes, AttrOverride> attributeOverrides,
        double bodyMultOverride,   // 1.0 = usar el del arquetipo
        double kiMultOverride,     // 1.0 = usar el del arquetipo
        List<EntityKiAttack> kiAttacks, // ataques de ki que puede lanzar (vacío = ninguno)
        boolean movesetMelee,           // false = no persigue cuerpo a cuerpo
        String rewardTp,                // "auto" (escala por PL) o número en string
        List<EntityPhysicalAttack> physicalAttacks, // técnicas físicas que puede usar (vacío = ninguna)
        boolean canFly,                 // "moveset.can_fly" — ver ZenkaiDefaultMob (vuelo estilo Vex)
        boolean canBlock,               // "moveset.can_block" — ver ZenkaiDefaultMob (guardia, BlockHabitGoal)
        List<EntityTransformation> transformations // "transformations": fases por vida, de mayor a menor umbral (vacío = ninguna)
) {
    /** Sin transformación: la aridad de siempre, para quien construye una ficha a mano. */
    public EntityStatDef(ResourceLocation entity, long powerLevel, boolean displayOnly, String archetype,
            Integer alignment, EnumMap<ZenkaiAttributes, AttrOverride> attributeOverrides,
            double bodyMultOverride, double kiMultOverride, List<EntityKiAttack> kiAttacks,
            boolean movesetMelee, String rewardTp, List<EntityPhysicalAttack> physicalAttacks,
            boolean canFly, boolean canBlock) {
        this(entity, powerLevel, displayOnly, archetype, alignment, attributeOverrides, bodyMultOverride,
                kiMultOverride, kiAttacks, movesetMelee, rewardTp, physicalAttacks, canFly, canBlock, List.of());
    }

    /** Un override de atributo: absoluto (percent=false) o relativo en % (percent=true). */
    public record AttrOverride(boolean percent, double value) {}

    public boolean hasTransformation() { return transformations != null && !transformations.isEmpty(); }

    /** ¿La entidad tiene al menos un ataque de ki definido? */
    public boolean hasKiAttacks() { return kiAttacks != null && !kiAttacks.isEmpty(); }

    /** ¿La entidad tiene al menos una técnica física definida? */
    public boolean hasPhysicalAttacks() { return physicalAttacks != null && !physicalAttacks.isEmpty(); }

    /** Alineamiento -100..+100. Si el JSON no lo declara, lo decide quien pregunte
     *  (SenseKiScanPacket) según si la entidad es hostil. */
    public boolean hasAlignment() { return alignment != null; }
}