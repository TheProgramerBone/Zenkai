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
        for (String id : List.of("ki_sense", "meditation", "quick_step")) {
            helper.assertTrue(SkillDef.get(id).masters().contains("popo"), "Popo debería enseñar " + id);
        }
        for (String god : List.of("bills", "whis", "popo")) {
            helper.assertTrue(admits(god, -100) && admits(god, 100), god + " es neutral: admite cualquier alineamiento");
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void everyMasterCitedExists(GameTestHelper helper) {
        Set<String> real = new HashSet<>();
        for (var type : List.of(ModEntities.KAMI, ModEntities.KORIN, ModEntities.KAIO, ModEntities.TORIBOT, ModEntities.BILLS,
                ModEntities.WHIS, ModEntities.ROSHI, ModEntities.GOKU, ModEntities.VEGETA, ModEntities.FREEZER, ModEntities.CELL,
                ModEntities.BABIDI, ModEntities.POPO, ModEntities.PICCOLO)) {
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

    /** La silla y los papeles de Yemma son su modelo: no gira. Atiende mientras dura la charla y el veredicto espera al sello. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void yemmaStaysSeatedAndStampsFirst(GameTestHelper helper) {
        var yemma = (com.hmc.zenkai.content.entity.otherworld.YemmaEntity) ModEntities.YEMMA.get().create(helper.getLevel());
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1));
        yemma.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 90f, 0f);
        helper.getLevel().addFreshEntity(yemma);
        sp.moveTo(yemma.getX() + 1, yemma.getY(), yemma.getZ());
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        att.setInOtherworld(true);
        att.setOtherworldSince(helper.getLevel().getGameTime() - com.hmc.zenkai.feature.player.OtherworldManager.reviveDelayTicks() - 1);
        yemma.setYHeadRot(-100f);
        yemma.onDialogueChoice(sp, "revive");
        helper.assertTrue(att.isInOtherworld(), "Revivió antes del sellazo");
        helper.runAfterDelay(5, () -> helper.assertTrue(yemma.isListening(), "Con un sello en marcha debe seguir atento"));
        helper.runAfterDelay(50, () -> {
            helper.assertTrue(!yemma.isListening(), "Sin nadie delante vuelve a escribir");
            helper.assertTrue(yemma.getYRot() == 90f && yemma.yBodyRot == 90f, "La silla giró: " + yemma.getYRot() + " / " + yemma.yBodyRot);
            yemma.discard();
            helper.succeed();
        });
    }

    /** Baba atiende mientras dura la charla y vuelve a dormitar al cerrarla; una visita que no toca no se concede. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 60)
    public static void babaListensAndRests(GameTestHelper helper) {
        var baba = (com.hmc.zenkai.content.entity.otherworld.UranaiBabaEntity) ModEntities.URANAI_BABA.get().create(helper.getLevel());
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var pos = helper.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1));
        baba.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0f, 0f);
        helper.getLevel().addFreshEntity(baba);
        sp.moveTo(baba.getX() + 1, baba.getY(), baba.getZ());
        baba.interact(sp, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(baba.isListening(), "Al hablarle debe atender");
        baba.onDialogueChoice(sp, "visit");
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(!baba.isListening(), "Cerrada la charla vuelve al reposo");
            helper.assertTrue(!com.hmc.zenkai.feature.player.EarthVisit.isOnVisit(sp), "Un vivo no puede irse de visita");
            baba.discard();
            helper.succeed();
        });
    }

    /** Un servicio de una vez se bloquea solo tras usarlo, y lo que está bloqueado no hace nada. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oneTimeServiceLocksAfterUse(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var roshi = ModEntities.ROSHI.get().create(helper.getLevel());
        MasterService shell = ((ZenkaiMasterEntity) roshi).service("shell");
        helper.assertTrue(shell.available(sp) && shell.claim(sp), "La primera vez debería darlo");
        helper.assertTrue(!shell.available(sp) && !shell.claim(sp), "La segunda no");
        helper.succeed();
    }

    /** La Kame House está registrada como isla y su plantilla carga. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void kameHouseStructureIsRegistered(GameTestHelper helper) {
        var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "kame_house");
        var access = helper.getLevel().registryAccess();
        helper.assertTrue(access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE).containsKey(id), "Falta la estructura");
        helper.assertTrue(access.registryOrThrow(net.minecraft.core.registries.Registries.STRUCTURE_SET).containsKey(id), "Falta el structure_set");
        var tiles = com.hmc.zenkai.worldgen.structure.TemplateTiles.get(helper.getLevel().getStructureManager(), id);
        helper.assertTrue(tiles.isPresent() && !tiles.get().isEmpty(), "La plantilla no carga");
        helper.succeed();
    }

    /** Entrar en la armada de Freezer y salir; el scouter solo la primera vez. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void friezaForceJoinAndResign(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var freezer = (ZenkaiMasterEntity) ModEntities.FREEZER.get().create(helper.getLevel());
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        helper.assertTrue(freezer.service("oath").claim(sp) && att.isFriezaForce(), "Debería entrar");
        helper.assertTrue(!freezer.service("oath").claim(sp), "Dos veces no");
        helper.assertTrue(freezer.service("resign").claim(sp) && !att.isFriezaForce(), "Debería salir");
        helper.assertTrue(freezer.service("oath").claim(sp), "Se puede volver");
        int scouters = sp.getInventory().countItem(com.hmc.zenkai.registry.ModItems.SCOUTER.get());
        helper.assertTrue(scouters == 1, "Scouters: " + scouters);
        helper.succeed();
    }

    /** La tropa de Freezer: al miembro no lo toca, al disfrazado solo si saquea delante de ella. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void friezaForceLootAnger(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        var chest = new net.minecraft.core.BlockPos(1, 1, 1);
        helper.setBlock(chest, net.minecraft.world.level.block.Blocks.CHEST);
        var pos = helper.absolutePos(chest);
        sp.moveTo(pos.getX() + 1.5, pos.getY(), pos.getZ() + 0.5);
        var soldier = helper.spawn(ModEntities.FRIEZA_SOLDIER.get(), new net.minecraft.core.BlockPos(2, 1, 2));
        helper.assertTrue(com.hmc.zenkai.content.entity.namek.FriezaForceWatch.isIntruder(sp), "Un extraño es intruso");
        sp.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation
                        .fromNamespaceAndPath(Zenkai.MOD_ID, "frieza_force_armor_chestplate"))));
        helper.assertTrue(!com.hmc.zenkai.content.entity.namek.FriezaForceWatch.isIntruder(sp), "Con la pechera pasa");
        att.setFriezaForce(true);
        com.hmc.zenkai.content.entity.namek.FriezaForceWatch.onLoot(sp, pos);
        att.setFriezaForce(false);
        helper.assertTrue(!com.hmc.zenkai.content.entity.namek.FriezaForceWatch.isWanted(sp), "Un miembro puede saquear");
        com.hmc.zenkai.content.entity.namek.FriezaForceWatch.onLoot(sp, pos);
        helper.assertTrue(com.hmc.zenkai.content.entity.namek.FriezaForceWatch.isIntruder(sp) && soldier.getTarget() == sp,
                "Saquear disfrazado echa encima a la tropa");
        soldier.discard();
        helper.succeed();
    }

    /** Gurú bendice también a quien no tiene raza, pero no le libera el potencial; con raza, una vez por semana. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void guruServices(GameTestHelper helper) {
        var sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var guru = (ZenkaiMasterEntity) ModEntities.GURU.get().create(helper.getLevel());
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        int before = att.getTP();
        helper.assertTrue(guru.service("unleash").claim(sp) && att.getTP() > before, "Debería regalar TP");
        helper.assertTrue(!guru.service("unleash").claim(sp), "Hasta la semana que viene no");
        att.setRaceChosen(false);
        helper.assertTrue(com.hmc.zenkai.feature.master.MasterManager.check(sp, "guru", null)
                == com.hmc.zenkai.feature.master.MasterManager.Result.NO_RACE, "Sin entidad manda la regla general");
        helper.assertTrue(guru.service("harvest").claim(sp), "Sin raza también bendice");
        var potion = com.hmc.zenkai.content.entity.namek.GuruEntity.harvestPotion();
        helper.assertTrue(sp.getInventory().items.stream().anyMatch(st -> net.minecraft.world.item.ItemStack.isSameItemSameComponents(st, potion)),
                "Debe entregar la botella");
        helper.assertTrue(potion.getHoverName().getString().contains("harvest") || potion.getHoverName().getString().contains("Harvest"),
                "Nombre: " + potion.getHoverName().getString());
        potion.finishUsingItem(helper.getLevel(), sp);
        helper.assertTrue(sp.hasEffect(com.hmc.zenkai.registry.ModEffects.HARVEST), "Al beberla debe dar la cosecha");
        helper.succeed();
    }

    /** Un marcador en modo grupo saca la cantidad pedida de una vez. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void npcMarkerSpawnsGroup(GameTestHelper helper) {
        var pos = new net.minecraft.core.BlockPos(1, 2, 1);
        helper.setBlock(pos, com.hmc.zenkai.registry.ModBlocks.NPC_MARKER.get());
        com.hmc.zenkai.content.blockentity.NpcMarkerBlockEntity be = helper.getBlockEntity(pos);
        be.applyFrom("zenkai:frieza_soldier,zenkai:frieza_scout", 0f, 0, 1, 0, -1, 4, 2, 0);
        be.forceRespawn();
        helper.assertTrue(be.getGroupSize() == 4, "Salieron " + be.getGroupSize());
        helper.assertTrue(com.hmc.zenkai.content.blockentity.NpcMarkerBlockEntity.parseTypes("zenkai:no_existe").isEmpty(), "Id falso");
        helper.succeed();
    }
}
