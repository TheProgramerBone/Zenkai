package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.event.tick.MajinRepairSystem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.MajinAbsorption;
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

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void primevalMajinReformsOncePerCooldown(GameTestHelper helper) {
        ServerPlayer sp = majin(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.flags().setAbsorbMass(5);
        att.flags().setAbsorbMassUntil(helper.getLevel().getGameTime() + 1000);
        att.setBody(0);

        helper.assertTrue(!MajinAbsorption.tryReform(sp), "sin la forma Primigenia no hay Reforma");

        sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get())
                .setFormId(ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "majin_god"));
        helper.assertTrue(MajinAbsorption.tryReform(sp), "con masa y la forma debe recomponerse");
        helper.assertTrue(att.getBody() > 0, "debe recuperar cuerpo");
        helper.assertTrue(att.flags().getAbsorbMass() == 1, "gasta 4 pilas, quedan " + att.flags().getAbsorbMass());

        att.setBody(0);
        helper.assertTrue(!MajinAbsorption.tryReform(sp), "en enfriamiento no se recompone");
        helper.succeed();
    }
}
