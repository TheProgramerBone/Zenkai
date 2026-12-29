package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.namek.NamekianEntity;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.race.NamekFusion;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.feature.skilltree.FormGlimpse;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Fusión namekiana (fase 3): una por donante, hasta dos, TP según el PL del donante y vistazo del Súper Namekiano en la primera. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NamekFusionGameTests {
    private NamekFusionGameTests() {}

    /** El jugador de mentira y los donantes no se quedan en el nivel: alteraban las pruebas de la fauna de Namek que corren después. */
    private static void cleanUp(ServerPlayer sp, net.minecraft.world.entity.Entity... others) {
        for (var e : others) e.discard();
        sp.discard();
    }

    private static void learn(ServerPlayer sp, int grade) {
        PlayerStatsAttachment.get(sp).skills().setLevel(NamekFusion.SKILL, grade);
    }

    private static void rest(ServerPlayer sp) {
        PlayerStatsAttachment.get(sp).flags().setFusedAt(0L);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFusion")
    public static void needsTheSkillWaitsAndTakesTheDonor(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.NAMEKIAN);
        att.skillTree().clear();
        NamekianEntity a = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(2, 1, 2));
        NamekianEntity b = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(4, 1, 2));
        helper.assertTrue(NamekFusion.fuse(sp, a) == 0 && a.isAlive(), "Sin aprenderla no hay fusión");
        learn(sp, 3);
        helper.assertTrue(NamekFusion.fuse(sp, a) > 0 && a.isRemoved(), "El donante sin oficio desaparece");
        long left = NamekFusion.cooldownLeft(sp, sp.server.overworld().getGameTime());
        helper.assertTrue(left == 20L * 60L * 20L, "El grado III espera 20 minutos; quedan " + left);
        helper.assertTrue(NamekFusion.fuse(sp, b) == 0 && b.isAlive(), "En enfriamiento no se funde");

        // La espera es la del grado de AHORA: cambiarlo ajusta la que está en curso.
        learn(sp, 1);
        long slow = NamekFusion.cooldownLeft(sp, sp.server.overworld().getGameTime());
        learn(sp, 3);
        helper.assertTrue(slow == 60L * 60L * 20L && NamekFusion.cooldownLeft(sp, sp.server.overworld().getGameTime()) == left,
                "Mejorar la skill acorta la espera: " + slow);
        cleanUp(sp, b);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFusion")
    public static void fusionGivesTpOpensSuperAndIsOncePerDonor(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.NAMEKIAN);
        att.skillTree().clear();
        NamekianEntity a = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(2, 1, 2));
        NamekianEntity b = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(4, 1, 2));
        NamekianEntity c = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(6, 1, 2));

        learn(sp, 1);
        int tp0 = att.getTP();
        int pts = NamekFusion.fuse(sp, a);
        helper.assertTrue(pts > 0, "La primera fusión debe dar puntos; dio " + pts);
        helper.assertTrue(att.getTP() > tp0, "Y TP: antes=" + tp0 + " ahora=" + att.getTP());
        helper.assertTrue(FormAccess.unlocked(sp, NamekFusion.SUPER) && FormGlimpse.active(sp, NamekFusion.SUPER),
                "La primera fusión presta el Súper Namekiano");
        helper.assertTrue(att.flags().isDiscovered(NamekFusion.SUPER.toString()) && !att.skillTree().owns(NamekFusion.SUPER),
                "Queda descubierto pero sin poseer");
        rest(sp);
        helper.assertTrue(NamekFusion.fuse(sp, a) == 0, "Una sola fusión por donante");
        // El vistazo es único: acabado el préstamo, otra fusión NO lo vuelve a abrir.
        sp.getData(com.hmc.zenkai.registry.ZenkaiDataAttachments.PLAYER_STATS.get()).flags().setGlimpse("", 0L);
        helper.assertTrue(NamekFusion.fuse(sp, b) > 0 && !FormGlimpse.anyActive(sp), "La segunda fusión no repite el vistazo");
        helper.assertTrue(att.flags().fusionCount() == 2, "La segunda fusión cuenta");
        rest(sp);
        NamekFusion.fuse(sp, c);
        helper.assertTrue(att.flags().fusionCount() == 3, "Sin tope: una tercera con otro donante");
        rest(sp);
        helper.assertTrue(NamekFusion.fuse(sp, c) == 0 && att.flags().fusionCount() == 3, "Pero nunca dos con el mismo donante");
        cleanUp(sp, a, b, c);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFusion")
    public static void pointsGrowWithDonorPowerAndAreBounded(GameTestHelper helper) {
        int base = NamekFusion.pointsFor(5, 1000, 1000);
        helper.assertTrue(base > 5, "Una fusión rinde más que un Zenkai (5): " + base);
        helper.assertTrue(NamekFusion.pointsFor(5, 4000, 1000) > base, "Un donante más fuerte da más");
        helper.assertTrue(NamekFusion.pointsFor(5, 1_000_000, 1000) == NamekFusion.pointsFor(5, 4000, 1000), "Acotado a ×4");
        helper.assertTrue(NamekFusion.pointsFor(5, 1, 1_000_000) >= 1, "Nunca menos de 1");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFusion")
    public static void forcedFusionKillsTheDonorAndPaysMore(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.NAMEKIAN);
        att.skillTree().clear();
        NamekianEntity willing = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(2, 1, 2));
        NamekianEntity victim = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(4, 1, 2));
        learn(sp, 1);
        int align0 = att.getAlignment();
        int a = NamekFusion.fuse(sp, willing, false);
        helper.assertTrue(willing.isRemoved() && att.getAlignment() > align0, "De buena voluntad: el aldeano sin oficio se va y el alineamiento sube");
        rest(sp);
        int alignMid = att.getAlignment();
        int b = NamekFusion.fuse(sp, victim, true);
        helper.assertTrue(!victim.isAlive(), "Forzada: el donante muere");
        helper.assertTrue(b > a, "Y rinde más: " + b + " frente a " + a);
        helper.assertTrue(att.getAlignment() < alignMid, "Y el alineamiento baja");
        cleanUp(sp, willing, victim);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = "namekFusion")
    public static void onlyNamekiansFuse(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment.get(sp).setRace(Race.SAIYAN);
        NamekianEntity a = helper.spawn(ModEntities.NAMEKIAN.get(), new BlockPos(2, 1, 2));
        helper.assertTrue(NamekFusion.fuse(sp, a) == 0, "Un Saiyan no se funde");
        cleanUp(sp, a);
        helper.succeed();
    }
}
