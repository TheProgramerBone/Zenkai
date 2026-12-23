package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.entity.ZenkaiMasterEntity;
import com.hmc.zenkai.feature.master.MasterManager;
import com.hmc.zenkai.feature.master.MasterService;
import com.hmc.zenkai.feature.skills.SkillDef;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueDef;
import com.hmc.zenkai.registry.ModEntities;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reparto de los maestros: héroes y villanos tienen de quién aprender lo básico, y nadie cita a un maestro que no existe. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public class MasterRosterGameTests {

    private static final List<String> BASICS = List.of("fly", "ki_sense", "ki_block", "ki_fist", "ki_infuse", "quick_step", "run",
            "ki_control", "meditation", "parry_mastery", "instant_transmission");

    /** ¿Admite {@code master} a alguien con ese alineamiento? */
    private static boolean admits(String master, int alignment) {
        return MasterManager.get(master).alignmentOk(alignment);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void heroesAndVillainsCanLearnTheBasics(GameTestHelper helper) {
        for (String id : BASICS) {
            SkillDef def = SkillDef.get(id);
            helper.assertTrue(def != null, "Falta la habilidad " + id);
            for (int alignment : new int[]{-100, 0, 100}) {
                helper.assertTrue(def.masters().stream().anyMatch(m -> admits(m, alignment)),
                        "Nadie enseña " + id + " con alineamiento " + alignment + ": " + def.masters());
            }
        }
        helper.assertTrue(SkillDef.get("fly").masters().contains("kami"), "Kami debería enseñar a volar");
        helper.assertTrue(!SkillDef.get("fly").masters().contains("korin"), "Korin da la nube, no el vuelo");
        for (String god : List.of("bills", "whis")) {
            helper.assertTrue(admits(god, -100) && admits(god, 100), god + " es neutral: admite cualquier alineamiento");
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyMasterCitedExists(GameTestHelper helper) {
        Set<String> real = new HashSet<>();
        for (var type : List.of(ModEntities.KAMI, ModEntities.KORIN, ModEntities.KAIO, ModEntities.TORIBOT, ModEntities.BILLS,
                ModEntities.WHIS, ModEntities.ROSHI, ModEntities.GOKU, ModEntities.VEGETA, ModEntities.FREEZER, ModEntities.CELL,
                ModEntities.BABIDI)) {
            Entity e = type.get().create(helper.getLevel());
            helper.assertTrue(e instanceof ZenkaiMasterEntity, "No es un maestro: " + type.get());
            real.add(((ZenkaiMasterEntity) e).masterId());
        }
        for (SkillDef d : SkillDef.all()) {
            for (String m : d.masters()) helper.assertTrue(real.contains(m), d.id() + " cita a un maestro que no existe: " + m);
        }
        for (TechniqueDef d : TechniqueDef.all()) {
            for (String m : d.master().split(",")) {
                helper.assertTrue(m.isEmpty() || real.contains(m), d.id() + " cita a un maestro que no existe: " + m);
            }
        }
        String kame = KiTechniqueType.KAMEHAMEHA.master();
        helper.assertTrue(TechniqueDef.taughtBy(kame, "roshi") && TechniqueDef.taughtBy(kame, "cell")
                && !TechniqueDef.taughtBy(kame, "kami"), "Reparto del Kamehameha: " + kame);
        helper.succeed();
    }

    /** El trono es parte del modelo de Gurú: el cuerpo no puede seguir a la cabeza, y el cuello tiene tope. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60)
    public static void guruThroneNeverTurns(GameTestHelper helper) {
        var guru = ModEntities.GURU.get().create(helper.getLevel());
        helper.assertTrue(guru != null, "Gurú no se pudo crear");
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1));
        guru.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 90f, 0f);
        guru.setYBodyRot(90f);
        helper.getLevel().addFreshEntity(guru);
        guru.setYHeadRot(-100f);
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(guru.getYRot() == 90f && guru.yBodyRot == 90f, "El trono giró: " + guru.getYRot() + " / " + guru.yBodyRot);
            float neck = Math.abs(net.minecraft.util.Mth.wrapDegrees(guru.yHeadRot - 90f));
            helper.assertTrue(neck <= 50.01f, "Cuello pasado de su tope: " + neck);
            helper.assertTrue(!guru.hurt(helper.getLevel().damageSources().lava(), 1000f) && guru.isAlive(), "Gurú debe ser inmortal");
            guru.discard();
            helper.succeed();
        });
    }

    /** Un servicio de una vez se bloquea solo tras usarlo, y lo que está bloqueado no hace nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oneTimeServiceLocksAfterUse(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var roshi = ModEntities.ROSHI.get().create(helper.getLevel());
        MasterService straps = ((ZenkaiMasterEntity) roshi).service("straps");
        helper.assertTrue(straps.available(sp) && straps.claim(sp), "La primera vez debería darlos");
        helper.assertTrue(!straps.available(sp) && !straps.claim(sp), "La segunda no");
        helper.succeed();
    }
}
