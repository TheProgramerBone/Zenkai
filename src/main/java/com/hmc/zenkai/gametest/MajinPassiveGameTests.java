package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.MajinRepairSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
import com.hmc.zenkai.feature.race.MajinSatiety;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Las dos pasivas del Majin: reparar la armadura con su masa y «Reforma» del Primigenio. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MajinPassiveGameTests {
    private MajinPassiveGameTests() {}

    private static ServerPlayer majin(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.MAJIN);
        att.addEnergy(att.getEnergyMax());
        return sp;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void majinRepairsWornArmorForKi(GameTestHelper helper) {
        ServerPlayer sp = majin(helper);
        ItemStack chest = new ItemStack(Items.IRON_CHESTPLATE);
        chest.setDamageValue(20);
        sp.setItemSlot(EquipmentSlot.CHEST, chest);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int ki = att.getEnergy();

        helper.assertTrue(MajinRepairSystem.repair(sp) > 0, "un Majin con ki debe reparar");
        helper.assertTrue(chest.getDamageValue() < 20, "la pechera debe recuperar durabilidad");
        helper.assertTrue(att.getEnergy() < ki, "reparar cuesta ki");

        att.consumeEnergy(att.getEnergy());
        int before = chest.getDamageValue();
        helper.assertTrue(MajinRepairSystem.repair(sp) == 0 && chest.getDamageValue() == before, "sin ki no repara");

        att.addEnergy(att.getEnergyMax());
        att.setRace(Race.HUMAN);
        helper.assertTrue(MajinRepairSystem.repair(sp) == 0, "solo el Majin repara");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "majinSatiety")
    public static void fullSatietyReformsOncePerCooldown(GameTestHelper helper) {
        ServerPlayer sp = majin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody(0);

        helper.assertTrue(!MajinAbsorption.tryReform(sp), "sin Saciedad III no hay Reforma");

        att.skills().setLevel(com.hmc.zenkai.feature.race.MajinSatiety.SKILL, 3);
        helper.assertTrue(MajinAbsorption.tryReform(sp), "con Saciedad III debe recomponerse");
        helper.assertTrue(att.getBody() >= Math.round(att.getBodyMax() * 0.45) - 1, "devuelve el 45 % del cuerpo");
        helper.assertTrue(com.hmc.zenkai.feature.race.MajinReform.age(sp, 0f) >= 0f
                && com.hmc.zenkai.feature.race.MajinReform.cooldownLeft(sp) > 0, "queda recomponiéndose y en enfriamiento");

        att.setBody(0);
        helper.assertTrue(!MajinAbsorption.tryReform(sp), "en enfriamiento no se recompone");
        att.skills().setLevel(com.hmc.zenkai.feature.race.MajinSatiety.SKILL, 0);
        sp.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "majinSatiety")
    public static void satietyGradesNeedTheBarAndSetPower(GameTestHelper helper) {
        ServerPlayer sp = majin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setLevel(MajinSatiety.SKILL, 0);
        att.flags().setSatiety(0);
        var def = com.hmc.zenkai.feature.skills.SkillDef.get(MajinSatiety.SKILL);
        helper.assertTrue(com.hmc.zenkai.feature.skills.FormDrivenSkills.tpCostForLevel(def, sp, 1) == 10_000, "sin barra, el grado I cuesta el doble");
        att.flags().setSatiety(10);
        helper.assertTrue(com.hmc.zenkai.feature.skills.FormDrivenSkills.tpCostForLevel(def, sp, 1) == 7_500, "a medias, x1.5");
        att.flags().setSatiety(20);
        helper.assertTrue(com.hmc.zenkai.feature.skills.FormDrivenSkills.tpCostForLevel(def, sp, 1) == 5_000, "con la barra en su umbral, precio normal");
        att.skills().setLevel(MajinSatiety.SKILL, 1);
        helper.assertTrue(com.hmc.zenkai.feature.skills.FormDrivenSkills.tpCostForLevel(def, sp, 2) == 30_000, "el grado II empieza su propio tramo");
        helper.assertTrue(MajinSatiety.bonus(sp) == 1.5, "I = ×2,5");
        att.skills().setLevel(MajinSatiety.SKILL, 2);
        helper.assertTrue(MajinSatiety.bonus(sp) == 3.0, "II = ×4");
        att.skills().setLevel(MajinSatiety.SKILL, 3);
        helper.assertTrue(MajinSatiety.bonus(sp) == 6.0, "III = ×7");
        att.setRace(Race.HUMAN);
        helper.assertTrue(MajinSatiety.bonus(sp) == 0.0, "solo el Majin");
        att.setRace(Race.MAJIN);
        att.skills().setLevel(MajinSatiety.SKILL, 0);
        sp.discard();
        helper.succeed();
    }

    /** Tragar es instantáneo: un tipo nuevo da barra y puntos al momento; el valor sale del catálogo, no del PL de la presa. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "majinSatiety")
    public static void swallowingPaysAtOnceAndByCatalogPoints(GameTestHelper helper) {
        ServerPlayer sp = majin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.skills().setLevel(MajinSatiety.SKILL, 0);
        att.flags().setSatiety(0);
        att.flags().clearAbsorbedTypes();
        MajinAbsorption.reward(sp, new MajinAbsorption.Prey(net.minecraft.world.entity.EntityType.ZOMBIE,
                net.minecraft.network.chat.Component.literal("z"), 1L));
        helper.assertTrue(att.flags().getSatiety() == MajinSatiety.fillForPoints(2), "un zombi (2 CON) llena 2 puntos de catálogo: " + att.flags().getSatiety());
        MajinAbsorption.reward(sp, new MajinAbsorption.Prey(net.minecraft.world.entity.EntityType.ZOMBIE,
                net.minecraft.network.chat.Component.literal("z"), 1L));
        helper.assertTrue(Math.abs(att.flags().getSatiety() - MajinSatiety.fillForPoints(2) * 1.1) < 1e-9, "repetir especie da una décima parte");
        att.skills().raise(MajinSatiety.SKILL, 3);
        int bought = att.skills().level(MajinSatiety.SKILL);
        double shown = MajinSatiety.bonus(sp);
        helper.assertTrue(shown > 0 && com.hmc.zenkai.feature.skills.SkillToggles.flip(sp, MajinSatiety.SKILL)
                && MajinSatiety.bonus(sp) == 0.0 && MajinSatiety.activeGrade(sp) == 0 && MajinSatiety.grade(sp) == bought, "escondida: sin poder, pero sigue comprada");
        com.hmc.zenkai.feature.skills.SkillToggles.flip(sp, MajinSatiety.SKILL);
        helper.assertTrue(MajinSatiety.bonus(sp) == shown, "y vuelve al mostrarla");
        int tp = att.getTP();
        ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.feature.skills.ForgetSkillPacket.handle(
                new com.hmc.zenkai.feature.skills.ForgetSkillPacket(MajinSatiety.SKILL), ZenkaiGameTestHelpers.fakeCtx(sp)));
        helper.assertTrue(att.skills().level(MajinSatiety.SKILL) == bought && att.getTP() == tp, "un grado no se olvida ni se reembolsa");
        var absorb = com.hmc.zenkai.feature.technique.PhysicalTechnique.ABSORB;
        var passive = com.hmc.zenkai.feature.skilltree.SkillTreeNodes.passiveNode(Race.MAJIN);
        att.skillTree().setOwned(passive, 1);
        com.hmc.zenkai.feature.technique.InnateTechniques.grantNode(att, absorb);
        att.techniques().unlock(absorb);
        ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.feature.technique.PhysicalTechniquePacket.handle(
                com.hmc.zenkai.feature.technique.PhysicalTechniquePacket.forget(absorb), ZenkaiGameTestHelpers.fakeCtx(sp)));
        helper.assertTrue(att.techniques().isUnlocked(absorb) && att.getTP() == tp, "una técnica del árbol de transformaciones tampoco");
        var kiai = com.hmc.zenkai.feature.technique.PhysicalTechnique.KIAI;
        att.techniques().unlock(kiai);
        att.flags().copiedTechs().add(kiai.id());
        ZenkaiGameTestHelpers.invokeHandler(() -> com.hmc.zenkai.feature.technique.PhysicalTechniquePacket.handle(
                com.hmc.zenkai.feature.technique.PhysicalTechniquePacket.forget(kiai), ZenkaiGameTestHelpers.fakeCtx(sp)));
        helper.assertTrue(!att.techniques().isUnlocked(kiai) && att.getTP() == tp, "una copiada se olvida, pero no devuelve TP");
        att.respec();
        helper.assertTrue(att.skillTree().ownedLevel(passive) == 1 && att.techniques().isUnlocked(absorb)
                && att.skills().level(MajinSatiety.SKILL) == bought, "ni con el respec general, y la pasiva se queda");
        var mystic = com.hmc.zenkai.feature.skilltree.SkillTreeNodes.find(Race.MAJIN, com.hmc.zenkai.feature.skilltree.SkillTreeMigration.NODE_POTENTIAL_UNLOCK);
        helper.assertTrue(mystic != null && !com.hmc.zenkai.feature.skilltree.SkillTreeNodes.revealed(sp, mystic), "Potencial Desatado no se ve sin la skill");
        att.skills().grantAdmin("potential_unlock", 1);
        helper.assertTrue(com.hmc.zenkai.feature.skilltree.SkillTreeNodes.revealed(sp, mystic), "y aparece al aprenderla");
        helper.assertTrue(MajinSatiety.fillForPoints(0) == 0.0, "sin puntos no llena");
        att.flags().setSatiety(0);
        att.flags().clearAbsorbedTypes();
        sp.discard();
        helper.succeed();
    }
}
