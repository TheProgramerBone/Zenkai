package com.hmc.zenkai.gametest;

import com.google.gson.JsonParser;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.combat.CombatModeServerState;
import com.hmc.zenkai.feature.combat.ComboTracker;
import com.hmc.zenkai.feature.combat.KiInfusedShot;
import com.hmc.zenkai.feature.combat.KiResistance;
import com.hmc.zenkai.feature.combat.ZenkaiStats;
import com.hmc.zenkai.feature.combat.entity.BossFight;
import com.hmc.zenkai.feature.combat.entity.EntityStats;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.skills.SkillToggles;
import com.hmc.zenkai.feature.technique.PhysicalCombatServer;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Resistencia al plus de Ki Fist y Ki Infuse: recorta solo el plus, en las tres vías por las que llega, y nunca el golpe limpio. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiResistanceGameTests {
    private KiResistanceGameTests() {}

    private static boolean near(double a, double b, double tolerance) { return Math.abs(a - b) <= tolerance; }

    private static PlayerStatsAttachment fighter(ServerPlayer sp) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        for (var a : ZenkaiAttributes.values()) att.setAttribute(a, 100);
        att.setPowerPercent(100, 100);
        att.skills().setLevel(SkillEffects.KI_FIST, 5);
        att.skills().setLevel(SkillEffects.KI_INFUSE, 5);
        ZenkaiGameTestHelpers.invokeHandler(() -> CombatModeServerState.update(sp, true));
        return att;
    }

    /** Blanco sin defensa y con vida de sobra: el daño sale proporcional al golpe. */
    private static LivingEntity target(GameTestHelper helper, ServerPlayer sp, EntityType<? extends net.minecraft.world.entity.Mob> type) {
        LivingEntity le = helper.spawnWithNoFreeWill(type, new Vec3(2.5, 2, 2.5));
        BossFight.onHit(le, sp);   // un jefe relee su ficha al empezar la pelea: antes de cambiársela
        ZenkaiStats.entityStats(le).mirrorPlayer(1, 0, 0, 10_000_000, le);
        return le;
    }

    /** Menor de tres golpes: Ki Fist puede sacar un Black Flash al azar. */
    private static double hit(ServerPlayer sp, LivingEntity le, Runnable blow) {
        EntityStats st = ZenkaiStats.entityStats(le);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        double least = Double.MAX_VALUE;
        for (int i = 0; i < 3; i++) {
            att.addStamina(att.getStaminaMax());
            att.addEnergy(att.getEnergyMax());
            le.invulnerableTime = 0;
            ComboTracker.reset(sp.getUUID());
            CombatEffectsGameTests.fullCharge(sp);
            int before = st.getBody();
            blow.run();
            least = Math.min(least, before - st.getBody());
        }
        return least;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bossesResistOnlyTheKiBonus(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = fighter(sp);
        LivingEntity boss = target(helper, sp, EntityType.ELDER_GUARDIAN), mob = target(helper, sp, EntityType.HUSK);
        helper.assertTrue(KiResistance.of(boss).equals(KiResistance.BOSS) && KiResistance.of(mob).equals(KiResistance.NONE), "resistencia por defecto");

        double cleanBoss = hit(sp, boss, () -> sp.attack(boss)), cleanMob = hit(sp, mob, () -> sp.attack(mob));
        helper.assertTrue(cleanBoss > 0 && near(cleanBoss / cleanMob, 1.0, 0.03), "el puño limpio no debe cambiar: " + cleanBoss + " / " + cleanMob);

        SkillToggles.set(sp, SkillEffects.KI_FIST, true);
        double fistMob = hit(sp, mob, () -> sp.attack(mob)) / cleanMob, fistBoss = hit(sp, boss, () -> sp.attack(boss)) / cleanBoss;
        helper.assertTrue(fistMob > 1.2 && near(fistBoss - 1, (fistMob - 1) / 2, 0.03), "Ki Fist: mob ×" + fistMob + ", jefe ×" + fistBoss);

        // Técnica física: su golpe ya lleva Ki Fist dentro.
        att.addEnergy(att.getEnergyMax());
        PhysicalCombatServer.execute(sp, PhysicalTechnique.DASH_PUNCH, 0);
        double kept = PhysicalCombatServer.fistShareAgainst(sp, boss);
        helper.assertTrue(PhysicalCombatServer.fistShareAgainst(sp, mob) == 1.0 && near(kept * fistMob, fistBoss, 0.03), "técnica: deja pasar " + kept);
        SkillToggles.set(sp, SkillEffects.KI_FIST, false);

        SkillToggles.set(sp, SkillEffects.KI_INFUSE, true);
        sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        // Sin tick el equipo no aplica sus atributos: se pone a mano.
        sp.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE).addTransientModifier(
                new net.minecraft.world.entity.ai.attributes.AttributeModifier(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                        Zenkai.MOD_ID, "test_sword"), 6.0, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
        double armedMob = hit(sp, mob, () -> sp.attack(mob)), armedBoss = hit(sp, boss, () -> sp.attack(boss));
        SkillToggles.set(sp, SkillEffects.KI_INFUSE, false);
        double plainMob = hit(sp, mob, () -> sp.attack(mob)), plainBoss = hit(sp, boss, () -> sp.attack(boss));
        helper.assertTrue(armedMob > plainMob * 1.1 && near(armedBoss / plainBoss - 1, (armedMob / plainMob - 1) / 2, 0.03),
                "Ki Infuse: mob " + plainMob + " -> " + armedMob + ", jefe " + plainBoss + " -> " + armedBoss);

        // Flecha infusionada: el bono va escrito en el proyectil.
        var arrow = EntityType.ARROW.create(helper.getLevel());
        arrow.setOwner(sp);
        arrow.setData(ZenkaiDataAttachments.KI_SHOT.get(), new KiInfusedShot(5000, 1000));
        double shotMob = hit(sp, mob, () -> mob.hurt(sp.damageSources().arrow(arrow, sp), 6f));
        double shotBoss = hit(sp, boss, () -> boss.hurt(sp.damageSources().arrow(arrow, sp), 6f));
        helper.assertTrue(near(shotBoss / shotMob, 0.5, 0.03), "flecha: mob " + shotMob + ", jefe " + shotBoss);
        boss.discard();
        mob.discard();
        helper.succeed();
    }

    /** La ficha manda, se acota a 0..1 y lo que no declara vale 0. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void sheetValuesAreClamped(GameTestHelper helper) {
        var r = KiResistance.parse(JsonParser.parseString("{\"ki_fist\": 3}").getAsJsonObject());
        helper.assertTrue(r.fist() == 1f && r.infuse() == 0f, "leído " + r);
        helper.succeed();
    }
}
