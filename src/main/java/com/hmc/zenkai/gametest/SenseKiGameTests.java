package com.hmc.zenkai.gametest;

import com.hmc.zenkai.feature.sense.SenseKiScanPacket;
import com.hmc.zenkai.feature.sense.SenseKiDataPacket;
import com.hmc.zenkai.feature.combat.SenseServerState;
import com.hmc.zenkai.feature.combat.StunState;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ModTags;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Sentir el ki: lo que se puede comprobar sin cliente. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SenseKiGameTests {
    private SenseKiGameTests() {}

    /**
     * Un solo criterio de jefe: {@code zenkai:bosses} contiene los de la convención {@code c:bosses}, así que un jefe de otro
     * mod lo es también para el sentido, el nivel de poder y el agarre.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void conventionBossesAreZenkaiBosses(GameTestHelper helper) {
        int checked = 0;
        for (var holder : BuiltInRegistries.ENTITY_TYPE.getTagOrEmpty(Tags.EntityTypes.BOSSES)) {
            EntityType<?> type = holder.value();
            helper.assertTrue(type.is(ModTags.EntityTypes.BOSSES), "jefe de c:bosses fuera de zenkai:bosses: " + type);
            checked++;
        }
        helper.assertTrue(checked > 0, "c:bosses llegó vacío");
        helper.assertTrue(EntityType.WARDEN.is(ModTags.EntityTypes.BOSSES), "el warden sigue siendo jefe");
        helper.succeed();
    }

    /** El sentido cuenta el aturdimiento de cualquier criatura, pero no el inmóvil oculto de una escena. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void stunIsSensedButNotTheHiddenHold(GameTestHelper helper) {
        var husk = helper.spawnWithNoFreeWill(net.minecraft.world.entity.EntityType.HUSK, new net.minecraft.core.BlockPos(1, 2, 1));
        helper.assertTrue((SenseKiScanPacket.actionFlags(husk) & SenseKiDataPacket.FLAG_STUNNED) == 0, "de entrada no está aturdido");
        StunState.apply(husk, 40);
        helper.assertTrue((SenseKiScanPacket.actionFlags(husk) & SenseKiDataPacket.FLAG_STUNNED) != 0, "aturdido");
        StunState.release(husk, false);
        StunState.hold(husk, 40, false);
        helper.assertTrue((SenseKiScanPacket.actionFlags(husk) & SenseKiDataPacket.FLAG_STUNNED) == 0, "el inmóvil oculto no cuenta");
        helper.succeed();
    }

    /** Los siete escalones de fuerza: cada corte cae donde dice, y sin PL conocido se lee como parejo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void strengthHasSevenSteps(GameTestHelper helper) {
        long mine = 1000L;
        long[] theirs = {300, 600, 1000, 1600, 2500, 5000, 9000};
        for (int step = 0; step < theirs.length; step++) {
            int got = SenseKiScanPacket.strengthOf(theirs[step], mine);
            helper.assertTrue(got == step, "fuerza " + theirs[step] + " frente a " + mine + ": esperaba " + step + ", salió " + got);
        }
        helper.assertTrue(SenseKiScanPacket.strengthOf(0, mine) == SenseKiDataPacket.STRENGTH_COMPARABLE, "sin PL, parejo");
        helper.succeed();
    }

    /** La fuerza se mide de aparente a aparente: al 50 % igualas a quien muestra esa misma cifra, y al subir lo superas. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ownStrengthFollowsPowerPercent(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 500);
        att.setPowerPercent(50, 100);
        long theirs = att.getApparentPowerLevel();
        helper.assertTrue(SenseKiScanPacket.strengthOf(theirs, SenseKiScanPacket.ownPowerLevel(sp))
                == SenseKiDataPacket.STRENGTH_COMPARABLE, "al 50 % y el otro mostrando lo mismo: parejo");
        att.setPowerPercent(100, 100);
        helper.assertTrue(SenseKiScanPacket.strengthOf(theirs, SenseKiScanPacket.ownPowerLevel(sp))
                == SenseKiDataPacket.STRENGTH_INFERIOR, "al 100 % el otro pasa a ser más débil");
        att.setPowerPercent(30, 100);
        helper.assertTrue(SenseKiScanPacket.strengthOf(theirs, SenseKiScanPacket.ownPowerLevel(sp))
                == SenseKiDataPacket.STRENGTH_SUPERIOR, "al 30 % el otro pasa a ser más fuerte");
        helper.succeed();
    }

    /** El peligro se mide contra tu máximo: escondido, alguien igual que tú se lee enorme pero no dispara la alarma. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void threatIgnoresOwnSuppression(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = PlayerStatsAttachment.get(sp);
        for (var a : com.hmc.zenkai.feature.ZenkaiAttributes.values()) att.setAttribute(a, 500);
        att.setPowerPercent(100, 100);
        long theirs = att.getApparentPowerLevel();
        att.setPowerPercent(10, 100);
        int strength = SenseKiScanPacket.strengthOf(theirs, SenseKiScanPacket.ownPowerLevel(sp));
        int threat = SenseKiScanPacket.strengthOf(theirs, SenseKiScanPacket.ownMaxPowerLevel(sp));
        helper.assertTrue(strength >= SenseKiDataPacket.STRENGTH_OVERWHELMING, "al 10 % se lee abrumador");
        helper.assertTrue(threat == SenseKiDataPacket.STRENGTH_COMPARABLE, "pero como peligro sigue parejo: " + threat);
        var entry = new SenseKiDataPacket.Entry(1, 0f, 0f, 0f, 1.8f, false, strength, threat,
                SenseKiDataPacket.NO_ALIGNMENT, -1, -1, -1, 0);
        helper.assertTrue(!entry.isDanger(), "y no cuenta como peligro");
        helper.succeed();
    }

    /** Fijar con el sentido apagado: solo viaja el fijado, filtrado por nivel, y no cuenta como sentido encendido. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void lockOnlyScanReadsJustTheTarget(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var target = helper.spawnWithNoFreeWill(EntityType.HUSK, new net.minecraft.core.BlockPos(1, 2, 1));
        helper.spawnWithNoFreeWill(EntityType.HUSK, new net.minecraft.core.BlockPos(2, 2, 1));
        sp.moveTo(target.getX(), target.getY(), target.getZ() + 1.0);
        // El servidor de gametests arranca con distancia de visión 0, y el sentido nunca llega más allá de ella.
        if (sp.server.getPlayerList().getViewDistance() < 2) sp.server.getPlayerList().setViewDistance(2);
        SenseServerState.forget(sp.getUUID());
        var skills = PlayerStatsAttachment.get(sp).skills();

        skills.setLevel(SkillEffects.KI_SENSE, 1);
        var none = SenseKiScanPacket.scan(sp, SenseKiScanPacket.Mode.LOCK_ONLY);
        helper.assertTrue(none.lockOnly() && none.entries().isEmpty(), "sin nadie fijado no llega nada");

        SenseServerState.setLock(sp, target.getId());
        var first = SenseKiScanPacket.scan(sp, SenseKiScanPacket.Mode.LOCK_ONLY);
        helper.assertTrue(first.entries().size() == 1 && first.entries().get(0).entityId() == target.getId(), "solo el fijado");
        helper.assertTrue(!first.entries().get(0).hasHealth() && first.reading() == null, "el nivel 1 no lee la vida");

        skills.setLevel(SkillEffects.KI_SENSE, 5);
        var fifth = SenseKiScanPacket.scan(sp, SenseKiScanPacket.Mode.LOCK_ONLY);
        helper.assertTrue(fifth.entries().get(0).hasHealth() && fifth.reading() != null, "el nivel 5 trae la lectura");
        helper.assertTrue(!SenseServerState.senseActive(sp), "leer al fijado no es tener el sentido encendido");

        helper.assertTrue(SenseKiScanPacket.scan(sp, SenseKiScanPacket.Mode.NORMAL).entries().size() >= 2, "encendido se siente el resto");
        helper.assertTrue(SenseServerState.senseActive(sp), "y entonces sí cuenta como encendido");
        SenseServerState.forget(sp.getUUID());
        helper.succeed();
    }

    /** Con alguien fijado, del resto solo queda a la vista lo que es un peligro. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void onlyDangerSurvivesTheLockFilter(GameTestHelper helper) {
        helper.assertTrue(!presence(SenseKiDataPacket.STRENGTH_SUPERIOR, 0).isDanger(), "lo superior se calla");
        helper.assertTrue(presence(SenseKiDataPacket.STRENGTH_OVERWHELMING, 0).isDanger(), "lo abrumador no");
        helper.assertTrue(presence(SenseKiDataPacket.STRENGTH_FAINT, SenseKiDataPacket.FLAG_TARGETING_YOU).isDanger(), "ni quien te fija");
        helper.succeed();
    }

    private static SenseKiDataPacket.Entry presence(int strength, int flags) {
        return new SenseKiDataPacket.Entry(1, 0f, 0f, 0f, 1.8f, false, strength, strength, SenseKiDataPacket.NO_ALIGNMENT, -1, -1, -1, flags);
    }
}
