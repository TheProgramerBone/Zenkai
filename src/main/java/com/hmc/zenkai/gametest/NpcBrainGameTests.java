package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ai.NpcCombatBrain;
import com.hmc.zenkai.content.entity.ai.NpcCombatBrain.Context;
import com.hmc.zenkai.content.entity.ai.NpcCombatBrain.Intent;
import com.hmc.zenkai.feature.combat.entity.EntityKiAttack;
import com.hmc.zenkai.feature.combat.entity.EntityPhysicalAttack;
import com.hmc.zenkai.feature.combat.entity.EntityStatDef;
import com.hmc.zenkai.feature.combat.entity.EntityStatsManager;
import com.hmc.zenkai.feature.combat.entity.NpcTier;
import com.hmc.zenkai.feature.combat.entity.SkillRole;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * P3.3 (2026-11-29): tiers de balance, roles y cerebro de intención de los NPC. «Contexto dado → intención esperada», roles de serie
 * de cada técnica y enfriamientos derivados del tier (con un número escrito a mano que sigue ganando).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NpcBrainGameTests {
    private NpcBrainGameTests() {}

    private static Context ctx(boolean charging, boolean transforming, boolean blocking, double targetHp, double ownHp) {
        return new Context(charging, transforming, blocking, targetHp, ownHp);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void intentFollowsPriority(GameTestHelper helper) {
        helper.assertTrue(NpcCombatBrain.decide(ctx(true, false, true, 0.1, 0.1)) == Intent.PUNISH,
                "cargar gana a todo (bloqueo, vida baja)");
        helper.assertTrue(NpcCombatBrain.decide(ctx(false, true, false, 1, 1)) == Intent.PUNISH, "transformarse = castigo");
        helper.assertTrue(NpcCombatBrain.decide(ctx(false, false, true, 0.1, 1)) == Intent.BREAK_GUARD,
                "bloquear gana a rematar");
        helper.assertTrue(NpcCombatBrain.decide(ctx(false, false, false, 0.2, 0.2)) == Intent.FINISH,
                "rematar gana a recuperarse");
        helper.assertTrue(NpcCombatBrain.decide(ctx(false, false, false, 0.9, 0.2)) == Intent.RECOVER, "poca vida propia");
        helper.assertTrue(NpcCombatBrain.decide(ctx(false, false, false, 0.9, 0.9)) == Intent.NEUTRAL, "nada especial");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void filterNeverLeavesNpcIdle(GameTestHelper helper) {
        List<SkillRole> slow = List.of(SkillRole.RANGED_TRAVEL, SkillRole.AOE_BURST);
        helper.assertTrue(NpcCombatBrain.filter(Intent.PUNISH, slow, r -> r).equals(slow),
                "sin nada rápido listo, castigo cae a la lista entera (esquiva como antes)");
        List<SkillRole> mixed = List.of(SkillRole.RANGED_TRAVEL, SkillRole.HITSCAN, SkillRole.GUARD_BREAK);
        helper.assertTrue(NpcCombatBrain.filter(Intent.PUNISH, mixed, r -> r).equals(List.of(SkillRole.HITSCAN)), "castigo → rápido");
        helper.assertTrue(NpcCombatBrain.filter(Intent.BREAK_GUARD, mixed, r -> r).equals(List.of(SkillRole.GUARD_BREAK)),
                "guardia → rompeguardia");
        helper.assertTrue(NpcCombatBrain.filter(Intent.NEUTRAL, mixed, r -> r).equals(mixed), "neutral no filtra");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void defaultRolesFromTechnique(GameTestHelper helper) {
        helper.assertTrue(SkillRole.of(KiTechniqueType.LAZER) == SkillRole.HITSCAN, "láser = hitscan");
        helper.assertTrue(SkillRole.of(KiTechniqueType.BLAST) == SkillRole.PROJECTILE_FAST, "bola = rápida");
        helper.assertTrue(SkillRole.of(KiTechniqueType.BURST) == SkillRole.GUARD_BREAK, "ráfaga = rompeguardia");
        helper.assertTrue(SkillRole.of(KiTechniqueType.WAVE) == SkillRole.RANGED_TRAVEL, "onda = viaja");
        helper.assertTrue(SkillRole.of(KiTechniqueType.BIG_BLAST) == SkillRole.AOE_BURST, "bola enorme = área");
        helper.assertTrue(SkillRole.of(KiTechniqueType.BARRIER) == SkillRole.DEFENSIVE, "barrera = defensa");
        helper.assertTrue(SkillRole.of(KiTechniqueType.DISK) == SkillRole.ZONING, "disco = zona");
        helper.assertTrue(SkillRole.of(PhysicalTechnique.DASH_PUNCH) == SkillRole.PROJECTILE_FAST, "embestida castiga");
        helper.assertTrue(SkillRole.of(PhysicalTechnique.HEAVY_BLOW) == SkillRole.GUARD_BREAK, "golpe pesado rompe guardia");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tierDerivesCooldownAndExplicitWins(GameTestHelper helper) {
        // Misma técnica: el tier alto pega más y vuelve más tarde («el jefe la usa menos veces»).
        EntityKiAttack weak = new EntityKiAttack(KiTechniqueType.WAVE, 3, 0, -1, 20, Double.NaN, 0, null, 0, NpcTier.WEAK, null);
        EntityKiAttack strong = new EntityKiAttack(KiTechniqueType.WAVE, 3, 0, -1, 20, Double.NaN, 0, null, 0, NpcTier.STRONG, null);
        helper.assertTrue(strong.cooldownTicks() == 2 * weak.cooldownTicks(), "STRONG = el doble de enfriamiento: "
                + weak.cooldownTicks() + " / " + strong.cooldownTicks());
        helper.assertTrue(strong.damageMult() > weak.damageMult(), "STRONG pega más");
        EntityKiAttack manual = new EntityKiAttack(KiTechniqueType.WAVE, 3, 0, 77, 20, 0.9, 0, null, 0, NpcTier.STRONG, null);
        helper.assertTrue(manual.cooldownTicks() == 77 && manual.damageMult() == 0.9, "lo escrito a mano gana al tier");
        EntityPhysicalAttack heavy = new EntityPhysicalAttack(PhysicalTechnique.HEAVY_BLOW, -1, 3, Double.NaN, NpcTier.MEDIUM, null);
        helper.assertTrue(heavy.cooldownTicks() == Math.round(PhysicalTechnique.HEAVY_BLOW.cooldownTicks() * 1.5),
                "física MEDIUM = enfriamiento de la técnica ×1,5: " + heavy.cooldownTicks());

        // El Saibaman del datagen: onda WEAK y bola MEDIUM, sin números sueltos.
        EntityStatDef sai = EntityStatsManager.get(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "saibaman"));
        helper.assertTrue(sai != null && sai.kiAttacks().size() == 2, "kit del Saibaman cargado");
        EntityKiAttack wave = sai.kiAttacks().get(0), blast = sai.kiAttacks().get(1);
        helper.assertTrue(wave.tier() == NpcTier.WEAK && blast.tier() == NpcTier.MEDIUM, "tiers del Saibaman");
        // Onda ~609 y bola ~518 desde el cierre 105 (2026-11-29): las recargas de wave (80) y blast (40) subieron en JSON al
        // correr enteras tras soltar.
        helper.assertTrue(wave.cooldownTicks() > 500 && wave.cooldownTicks() < 700, "onda ~609: " + wave.cooldownTicks());
        helper.assertTrue(blast.cooldownTicks() > 560 && blast.cooldownTicks() < 740, "bola ~648 (suelta sus tres cargas seguidas): " + blast.cooldownTicks());
        helper.succeed();
    }
}
