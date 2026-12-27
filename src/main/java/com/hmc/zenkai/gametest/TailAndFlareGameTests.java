package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.combat.SenseServerState;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.forms.TailCut;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.technique.PhysicalTechnique;
import com.hmc.zenkai.feature.technique.SolarFlare;
import com.hmc.zenkai.registry.ModDamageTypes;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Cola cortada en Oozaru (solo por la espalda y con un corte) y Destello Solar (mirar, dar la espalda). */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TailAndFlareGameTests {
    private TailAndFlareGameTests() {}

    private static ServerPlayer at(GameTestHelper helper, double x, double z, float yaw) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 p = helper.absoluteVec(new Vec3(x, 2, z));
        sp.moveTo(p.x, p.y, p.z, yaw, 0f);
        sp.setYHeadRot(yaw);
        return sp;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tailIsCutOnlyInOozaruAndFromBehind(GameTestHelper helper) {
        ServerPlayer ape = at(helper, 1.5, 2.5, 0f);          // mira a +Z
        ServerPlayer front = at(helper, 1.5, 4.5, 180f), back = at(helper, 1.5, 0.5, 0f);
        PlayerStatsAttachment st = PlayerStatsAttachment.get(ape);
        st.setRace(Race.SAIYAN);
        st.setHasTail(true);
        PlayerFormAttachment form = ape.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        var slashBack = ape.damageSources().source(ModDamageTypes.SKY_CLEAVE, back);
        helper.assertTrue(!TailCut.onHurt(ape, slashBack), "En base no se corta");
        form.setFormId(ape, FormIds.OOZARU);
        helper.assertTrue(!TailCut.onHurt(ape, ape.damageSources().source(ModDamageTypes.SKY_CLEAVE, front)), "De frente no se corta");
        helper.assertTrue(!TailCut.onHurt(ape, ape.damageSources().source(ModDamageTypes.HEAVY_BLOW, back)), "Un puño no corta");
        helper.assertTrue(TailCut.onHurt(ape, slashBack), "Un tajo por la espalda en Oozaru sí");
        helper.assertTrue(!st.hasTail() && FormIds.BASE.equals(form.getFormId()), "Sin cola y de vuelta a base");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void flareBlindsOnlyWhoLooks(GameTestHelper helper) {
        ServerPlayer caster = at(helper, 1.5, 0.5, 0f);
        ServerPlayer looking = at(helper, 1.0, 3.5, 180f), away = at(helper, 2.0, 3.5, 0f);
        Zombie zombie = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, 1, 2, 3);
        zombie.setTarget(caster);
        SenseServerState.setLock(looking, caster.getId());
        SenseServerState.setLock(away, caster.getId());
        SolarFlare.cast(caster, PhysicalTechnique.SOLAR_FLARE.range());
        helper.assertTrue(SenseServerState.lockOf(looking) < 0, "Quien mira pierde el fijado");
        helper.assertTrue(SenseServerState.lockOf(away) == caster.getId(), "De espaldas se libra");
        helper.assertTrue(zombie.getTarget() == null && SolarFlare.isBlind(zombie), "El mob pierde el objetivo");
        helper.assertTrue(StunState.isStunned(zombie) && !StunState.isStunned(looking), "El mob se aturde; el jugador solo pierde la vista");
        zombie.setTarget(caster);
        helper.assertTrue(zombie.getTarget() == null, "y ciego no vuelve a fijarlo");
        SenseServerState.clearLock(away);
        helper.succeed();
    }
}
