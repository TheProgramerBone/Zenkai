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
        helper.assertTrue(!MajinSatiety.ready(sp), "sin barra no se compra el grado I");
        att.flags().setSatiety(20);
        helper.assertTrue(MajinSatiety.ready(sp), "con la barra al umbral se puede comprar el grado I");
        att.skills().setLevel(MajinSatiety.SKILL, 1);
        helper.assertTrue(!MajinSatiety.ready(sp), "el grado II pide más barra");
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
        helper.assertTrue(MajinSatiety.fillForPoints(0) == 0.0, "sin puntos no llena");
        att.flags().setSatiety(0);
        att.flags().clearAbsorbedTypes();
        sp.discard();
        helper.succeed();
    }
}
