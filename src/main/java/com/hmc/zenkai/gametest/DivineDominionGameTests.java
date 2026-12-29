package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.ZenkaiAttributes;
import com.hmc.zenkai.feature.forms.DivineDominion;
import com.hmc.zenkai.feature.forms.FormDef;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.sense.SenseKiScanPacket;
import com.hmc.zenkai.feature.skills.DivineForms;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.training.ShadowTrainingManager;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Dominio divino: cómo sube, qué da en 25, 50 y 100, y con cuánto empieza una partida anterior a él. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DivineDominionGameTests {
    private DivineDominionGameTests() {}

    private static ServerPlayer god(GameTestHelper helper, Race race, net.minecraft.resources.ResourceLocation form) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setNoGravity(true);
        sp.setPos(helper.absoluteVec(new Vec3(1.5, 30, 1.5)));
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(race);
        for (var a : ZenkaiAttributes.values()) att.setAttribute(a, 1000);
        att.skills().setLevel(DivineForms.SKILL, 1);
        att.skills().setLevel(SkillEffects.KI_CONTROL, 10);
        att.setPowerPercent(100, 100);
        att.flags().setDivineDominion(0);
        forms(sp).setFormId(form);
        return sp;
    }

    private static PlayerFormAttachment forms(ServerPlayer sp) { return sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get()); }
    private static PlayerStateFlags flags(ServerPlayer sp) { return PlayerStatsAttachment.get(sp).flags(); }

    private static void blow(LivingEntity from, LivingEntity to) {
        var source = from instanceof ServerPlayer p ? p.damageSources().playerAttack(p) : from.damageSources().mobAttack(from);
        DivineDominion.onAttack(new LivingIncomingDamageEvent(to, new DamageContainer(source, 1f)));
    }

    private static double second(ServerPlayer sp) {
        double before = flags(sp).getDivineDominion();
        ZenkaiGameTestHelpers.invokeHandler(() -> DivineDominion.second(sp));
        return flags(sp).getDivineDominion() - before;
    }

    /** Solo con intercambio de golpes, con el ki divino encendido y contra alguien que cuente. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dominionGrowsOnlyTradingBlows(GameTestHelper helper) {
        ServerPlayer sp = god(helper, Race.SAIYAN, FormIds.SSJ_BLUE);
        LivingEntity[] shadow = new LivingEntity[1];
        ZenkaiGameTestHelpers.invokeHandler(() -> shadow[0] = ShadowTrainingManager.start(sp, 1f, FormIds.BASE));
        helper.assertTrue(second(sp) == 0, "Llevar la forma no basta");
        blow(sp, shadow[0]);
        helper.assertTrue(second(sp) == 0, "Pegar sin que te respondan no basta");
        blow(shadow[0], sp);
        double gain = second(sp);
        helper.assertTrue(gain > 0 && gain < 0.05, "El intercambio debe enseñar, despacio: " + gain);
        forms(sp).setFormId(FormIds.SSJ3);
        helper.assertTrue(second(sp) == 0, "Una forma mortal no enseña");
        shadow[0].discard();

        ServerPlayer other = god(helper, Race.SAIYAN, FormIds.SSJ_BLUE);
        var zombie = ZenkaiGameTestHelpers.zombie(helper, new Vec3(2.5, 2, 2.5));
        blow(other, zombie);
        blow(zombie, other);
        helper.assertTrue(second(other) == 0, "Un zombi no enseña");
        helper.succeed();
    }

    /** Calma: desde 50, sin firma para quien no tiene God Ki; atacar delata un rato y en una forma mortal no hay Calma. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void calmErasesTheSignature(GameTestHelper helper) {
        ServerPlayer sp = god(helper, Race.ARCOSIAN, FormIds.BLACK_FORM), viewer = god(helper, Race.HUMAN, FormIds.BASE);
        PlayerStatsAttachment.get(viewer).skills().setLevel(DivineForms.SKILL, 0);
        // El servidor de gametests arranca con distancia de visión 0, y el sentido nunca llega más allá de ella.
        if (sp.server.getPlayerList().getViewDistance() < 2) sp.server.getPlayerList().setViewDistance(2);
        PlayerStatsAttachment.get(viewer).skills().setLevel(SkillEffects.KI_SENSE, 1);
        flags(sp).setDivineDominion(49);
        helper.assertTrue(!DivineDominion.hiddenFrom(sp, viewer) && felt(viewer, sp), "Con 49 aún se le nota");
        flags(sp).setDivineDominion(50);
        helper.assertTrue(DivineDominion.hiddenFrom(sp, viewer) && !felt(viewer, sp), "Con 50, en calma, no llega nada");
        PlayerStatsAttachment.get(viewer).skills().setLevel(DivineForms.SKILL, 1);
        helper.assertTrue(!DivineDominion.hiddenFrom(sp, viewer) && felt(viewer, sp), "Quien tiene God Ki sí lo siente");
        PlayerStatsAttachment.get(viewer).skills().setLevel(DivineForms.SKILL, 0);
        forms(sp).setFormId(FormIds.FINAL_FORM);
        helper.assertTrue(!DivineDominion.hiddenFrom(sp, viewer), "En una forma mortal no hay Calma");
        forms(sp).setFormId(FormIds.BLACK_FORM);
        blow(sp, viewer);
        helper.assertTrue(!DivineDominion.hiddenFrom(sp, viewer) && felt(viewer, sp), "Atacar delata");
        helper.runAfterDelay(DivineDominion.EXPOSED_TICKS + 2, () -> {
            helper.assertTrue(DivineDominion.hiddenFrom(sp, viewer), "Pasado el rato vuelve la Calma");
            helper.succeed();
        });
    }

    private static boolean felt(ServerPlayer viewer, ServerPlayer target) {
        return SenseKiScanPacket.scan(viewer, SenseKiScanPacket.Mode.NORMAL).entries().stream().anyMatch(e -> e.entityId() == target.getId());
    }

    /** 25: la mitad de carga entre divinas, y solo entre ellas. 100: un cuarto menos de gasto, y solo en ellas. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void perksApplyOnlyToDivineForms(GameTestHelper helper) {
        ServerPlayer sp = god(helper, Race.SAIYAN, FormIds.SSJ_GOD);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        PlayerFormAttachment fm = forms(sp);
        FormDef blue = FormDef.get(FormIds.SSJ_BLUE), ssj3 = FormDef.get(FormIds.SSJ3);
        int slow = fm.holdTicksFor(blue), mortal = fm.holdTicksFor(ssj3);
        double drain = blue.kiDrainPerSecond(100, att), mortalDrain = ssj3.kiDrainPerSecond(100, att);
        flags(sp).setDivineDominion(25);
        helper.assertTrue(fm.refreshPotentialCeiling(sp), "El cambio debe sincronizarse");
        helper.assertTrue(fm.holdTicksFor(blue) == Math.round(slow / 2.0) && fm.holdTicksFor(ssj3) == mortal, "Carga: " + slow + " -> " + fm.holdTicksFor(blue));
        helper.assertTrue(blue.kiDrainPerSecond(100, att) == drain, "Con 25 el gasto no cambia");
        fm.setFormId(FormIds.SSJ3);
        helper.assertTrue(fm.holdTicksFor(blue) == slow, "Desde una forma mortal se carga como siempre");
        flags(sp).setDivineDominion(100);
        helper.assertTrue(Math.abs(blue.kiDrainPerSecond(100, att) / drain - 0.75) < 1e-6 && ssj3.kiDrainPerSecond(100, att) == mortalDrain, "Gasto con 100");
        helper.succeed();
    }

    /** Con «siempre larga», el cambio rápido entre divinas se ve corto; subir desde una forma mortal sigue siendo largo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void quickSwitchSkipsTheLongScene(GameTestHelper helper) {
        PlayerStatsAttachment att = PlayerStatsAttachment.get(god(helper, Race.SAIYAN, FormIds.SSJ_GOD));
        att.flags().setDivineDominion(24);
        helper.assertTrue(!DivineDominion.quickSwitch(att, FormIds.SSJ_GOD, FormIds.SSJ_BLUE), "Con 24 aún no es rápido");
        att.flags().setDivineDominion(25);
        helper.assertTrue(DivineDominion.quickSwitch(att, FormIds.SSJ_GOD, FormIds.SSJ_BLUE), "Con 25, de God a Blue");
        helper.assertTrue(!DivineDominion.quickSwitch(att, FormIds.SSJ3, FormIds.SSJ_BLUE), "Desde una mortal, no");
        helper.succeed();
    }

    /** El Celestial aclara el pelo del jugador; el Gran Kaioshin lo pone blanco del todo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void celestialKeepsPartOfTheHairColor(GameTestHelper helper) {
        FormDef first = FormDef.get(FormIds.HUMAN_GOD), second = FormDef.get(FormIds.HUMAN_GOD_EVOLUTION);
        int dark = first.hairRgb(0x000000), red = first.hairRgb(0xFF0000);
        helper.assertTrue(dark != red && (dark & 255) > 100, "Celestial: " + Integer.toHexString(dark) + " / " + Integer.toHexString(red));
        helper.assertTrue(second.hairRgb(0x000000) == 0xFFFFFF && second.hairRgb(0xFF0000) == 0xFFFFFF, "Gran Kaioshin: blanco entero");
        helper.succeed();
    }

    /** Una partida de antes empieza con la mitad de su mejor maestría divina; se guarda y no se vuelve a calcular. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oldSavesStartWithPartOfTheirMastery(GameTestHelper helper) {
        ServerPlayer sp = god(helper, Race.SAIYAN, FormIds.BASE);
        forms(sp).setMastery(FormIds.SSJ3, 100f);
        forms(sp).setMastery(FormIds.SSJ_BLUE, 60f);
        CompoundTag tag = flags(sp).save();
        tag.remove("divineDominion");
        flags(sp).load(tag);
        second(sp);
        helper.assertTrue(Math.abs(flags(sp).getDivineDominion() - 30) < 0.01, "Empieza con " + flags(sp).getDivineDominion());
        forms(sp).setMastery(FormIds.SSJ_BLUE, 100f);
        flags(sp).load(flags(sp).save());
        second(sp);
        helper.assertTrue(Math.abs(flags(sp).getDivineDominion() - 30) < 0.01, "Se recalculó: " + flags(sp).getDivineDominion());
        helper.succeed();
    }
}
