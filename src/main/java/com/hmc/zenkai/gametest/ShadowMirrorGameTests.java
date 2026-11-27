package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ai.KiAttackGoal;
import com.hmc.zenkai.content.entity.ai.PhysicalAttackGoal;
import com.hmc.zenkai.content.entity.misc.ShadowCloneEntity;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.feature.technique.KiTechnique;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * La Sombra de entrenamiento es el reflejo de su dueño (ShadowCloneEntity.mirrorOwnerKit, 2026-11-27):
 *  - pelea con las técnicas de ki del dueño (tipo, tamaño y color), salvo defensivas, EXPLOSION y Genki Dama;
 *  - usa las físicas del dueño que un NPC sabe usar (dash, golpe pesado, ráfaga, kiai), no las demás;
 *  - siempre puede parar golpes, e infunde los puños si el dueño tiene Ki Fist / Ki Infuse.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ShadowMirrorGameTests {
    private ShadowMirrorGameTests() {}

    private static ShadowCloneEntity shadow(GameTestHelper helper) {
        ShadowCloneEntity s = ModEntities.SHADOW_CLONE.get().create(helper.getLevel());
        helper.assertTrue(s != null, "no se pudo crear la Sombra");
        s.moveTo(helper.absoluteVec(new Vec3(2.5, 2.0, 2.5)));
        s.setNoAi(true);
        return s;
    }

    private static List<KiAttackGoalView> kiGoals(ShadowCloneEntity s) {
        List<KiAttackGoalView> out = new ArrayList<>();
        s.goalSelector.getAvailableGoals().forEach(w -> {
            if (w.getGoal() instanceof KiAttackGoal<?> g) out.add(new KiAttackGoalView(g));
        });
        return out;
    }

    private record KiAttackGoalView(KiAttackGoal<?> goal) {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 40)
    public static void shadowFightsWithTheOwnersKiAndPhysicalTechniques(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var techs = PlayerStatsAttachment.get(owner).techniques();
        techs.addSlot(new KiTechnique("Mi bola", KiTechniqueType.BLAST, 0x33CCFF, 4, TechniqueEffect.NONE));
        techs.addSlot(new KiTechnique("Mi barrera", KiTechniqueType.BARRIER, 0xFFFFFF, 3, TechniqueEffect.NONE));
        techs.addSlot(new KiTechnique("Mi explosión", KiTechniqueType.EXPLOSION, 0xFF8800, 3, TechniqueEffect.NONE));
        techs.addSlot(new KiTechnique("Mi genki", KiTechniqueType.SPIRIT_BOMB, 0x66AAFF, 3, TechniqueEffect.NONE));
        techs.unlock(PhysicalTechnique.HEAVY_BLOW);
        techs.unlock(PhysicalTechnique.EVADE);   // un jugador la tiene, un NPC no sabe usarla

        ShadowCloneEntity s = shadow(helper);
        s.mirrorOwnerKit(owner);

        var ki = kiGoals(s);
        helper.assertTrue(ki.size() == 1, "debe haber una sola meta de ki, hay " + ki.size());
        var attacks = ki.get(0).goal().attacks();
        helper.assertTrue(attacks.size() == 1 && attacks.get(0).type() == KiTechniqueType.BLAST,
                "solo debe copiar la bola (sin barrera, explosión ni Genki Dama): " + attacks.stream().map(a -> a.type()).toList());
        helper.assertTrue(attacks.get(0).rgb() == 0x33CCFF && attacks.get(0).size() == 4, "no copió el color ni el tamaño del dueño");

        List<PhysicalTechnique> phys = new ArrayList<>();
        s.goalSelector.getAvailableGoals().forEach(w -> {
            if (w.getGoal() instanceof PhysicalAttackGoal<?> g) g.attacks().forEach(a -> phys.add(a.type()));
        });
        helper.assertTrue(phys.contains(PhysicalTechnique.HEAVY_BLOW), "falta el golpe pesado del dueño: " + phys);
        helper.assertTrue(!phys.contains(PhysicalTechnique.EVADE), "copió una física que un NPC no sabe usar: " + phys);
        helper.assertTrue(!s.knowsKiai(), "sin Kiai en el kit del dueño no debe saber Kiai");
        helper.assertTrue(s.canParry(), "la Sombra siempre puede parar golpes");
        s.discard();
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 40)
    public static void shadowInfusesItsFistsOnlyIfTheOwnerHasKiFist(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(owner);
        att.techniques().unlock(PhysicalTechnique.KIAI);

        ShadowCloneEntity plain = shadow(helper);
        plain.mirrorOwnerKit(owner);
        helper.assertTrue(plain.traitDef().kiInfuse() == 0.0, "sin Ki Fist/Infuse no debe infundir");
        helper.assertTrue(plain.knowsKiai(), "el dueño tiene Kiai: la Sombra debe saberlo");
        plain.discard();

        att.skills().setLevel(SkillEffects.KI_FIST, 1);
        double expected = SkillEffects.kiFistFactor(owner);
        helper.assertTrue(expected > 0.0, "Ki Fist nivel 1 debería dar bono de daño (" + expected + ")");
        ShadowCloneEntity infused = shadow(helper);
        infused.mirrorOwnerKit(owner);
        helper.assertTrue(Math.abs(infused.traitDef().kiInfuse() - expected) < 1.0e-9,
                "la Sombra debe tomar el bono del dueño (" + expected + "): " + infused.traitDef().kiInfuse());
        helper.assertTrue(infused.traitDef().canParry(), "debe poder parar");
        infused.discard();
        helper.succeed();
    }
}
