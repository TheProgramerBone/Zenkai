package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.item.ScissorsItem;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.race.body.BodyCatalog;
import com.hmc.zenkai.feature.player.PlayerVisualAttachment;
import com.hmc.zenkai.feature.race.face.FaceCategory;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Lista blanca de UpdatePlayerVisualPacket (PlayerVisualAttachment.loadCosmeticFromClient).
 * Antes el servidor hacía load() del NBT completo del cliente: un cliente modificado podía
 * escribir majinMark (PersistentEffectsSystem añade/quita el efecto MAJIN según ese flag)
 * y el resto de campos que solo fija el servidor. Lógica pura sobre el attachment, sin jugador.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PlayerVisualWhitelistGameTests {
    private PlayerVisualWhitelistGameTests() {}

    private static final ResourceLocation EYES_4 = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "eyes/expressive");
    private static final ResourceLocation MOUTH_1 = ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, "mouth/neutral");

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void clientCannotWriteServerOnlyFields(GameTestHelper helper) {
        PlayerVisualAttachment v = new PlayerVisualAttachment();
        v.setMajinMark(true);
        v.setTailStyleId("waist");

        // Lo que mandaría un cliente modificado: el NBT de un visual "limpio" con cada campo cambiado.
        PlayerVisualAttachment forged = new PlayerVisualAttachment();
        forged.setMajinMark(false);
        forged.setTailStyleId("loose");
        v.loadCosmeticFromClient(forged.save());

        helper.assertTrue(v.hasMajinMark(), "majinMark no debe poder venir del cliente");
        helper.assertTrue("waist".equals(v.getTailStyleId()), "tailStyleId no debe poder venir del cliente");

        // Y a la inversa: un cliente no puede ACTIVARSE majinMark.
        PlayerVisualAttachment clean = new PlayerVisualAttachment();
        PlayerVisualAttachment forgedOn = new PlayerVisualAttachment();
        forgedOn.setMajinMark(true);
        clean.loadCosmeticFromClient(forgedOn.save());
        helper.assertTrue(!clean.hasMajinMark(), "un cliente no debe poder ponerse majinMark");

        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void cosmeticFieldsStillApplyAndAreBounded(GameTestHelper helper) {
        PlayerVisualAttachment v = new PlayerVisualAttachment();

        PlayerVisualAttachment chosen = new PlayerVisualAttachment();
        chosen.setSkinColorRgb(0x123456);
        chosen.setHairColorRgb(0xABCDEF);
        chosen.setEyeColorRgb(0x2E86C1);
        chosen.setAuraColorRgb(0xFF0000);
        chosen.setFacePart(FaceCategory.EYES, EYES_4);
        chosen.setFacePart(FaceCategory.MOUTH, MOUTH_1);
        chosen.setFacePart(FaceCategory.NOSE, null);
        chosen.setHairStyleId("zenkai:classic");
        chosen.setCustomSkinColor(true);
        chosen.setCustomAuraColor(true);
        chosen.setGender(PlayerVisualAttachment.Gender.FEMALE);
        chosen.setRenderRaceSkin(false);
        chosen.setHideVanillaBody(false);
        chosen.setLayerColorRgb(1, 0x00FF00);
        v.loadCosmeticFromClient(chosen.save());

        helper.assertTrue(v.getSkinColorRgb() == 0x123456, "skinColor debe aplicarse");
        helper.assertTrue(v.getHairColorRgb() == 0xABCDEF, "hairColor debe aplicarse");
        helper.assertTrue(v.getEyeColorRgb() == 0x2E86C1, "eyeColor debe aplicarse");
        helper.assertTrue(v.getAuraColorRgb() == 0xFF0000, "auraColor debe aplicarse");
        helper.assertTrue(EYES_4.equals(v.getFacePart(FaceCategory.EYES))
                && MOUTH_1.equals(v.getFacePart(FaceCategory.MOUTH))
                && v.getFacePart(FaceCategory.NOSE) == null, "rasgos faciales deben aplicarse");
        helper.assertTrue("zenkai:classic".equals(v.getHairStyleId()), "hairStyleId válido debe aplicarse");
        helper.assertTrue(v.isCustomSkinColor() && v.isCustomAuraColor(), "modos de color deben aplicarse");
        helper.assertTrue(v.getGender() == PlayerVisualAttachment.Gender.FEMALE, "gender debe aplicarse");
        helper.assertTrue(!v.shouldRenderRaceSkin() && !v.shouldHideVanillaBody(), "skin de raza on/off debe aplicarse");
        helper.assertTrue(v.getLayerColorRgb(1) == 0x00FF00 && !v.hasLayerColor(0), "layerColors debe aplicarse");

        // Valores absurdos: acotados o ignorados, nunca aceptados tal cual.
        CompoundTag evil = new CompoundTag();
        CompoundTag evilFace = new CompoundTag();
        evilFace.putString("eyes", "x".repeat(5000));      // demasiado largo: se descarta
        evilFace.putString("mouth", "NO ES UN ID VALIDO"); // no parsea: se descarta
        evil.put("faceParts", evilFace);
        evil.putString("hairStyleId", "NO ES UN ID VALIDO");
        evil.putString("gender", "NOT_A_GENDER");
        evil.putIntArray("layerColors", new int[10_000]);
        v.loadCosmeticFromClient(evil);

        helper.assertTrue(v.getFacePart(FaceCategory.EYES) == null && v.getFacePart(FaceCategory.MOUTH) == null,
                "ids de rasgo malformados deben descartarse (después los repone FaceBans.reconcile)");
        helper.assertTrue("zenkai:classic".equals(v.getHairStyleId()), "hairStyleId inválido debe ignorarse");
        helper.assertTrue(v.getGender() == PlayerVisualAttachment.Gender.FEMALE, "gender inválido debe ignorarse");
        helper.assertTrue(v.layerColorCount() <= 16, "layerColors debe acotarse, tiene " + v.layerColorCount());

        helper.succeed();
    }

    /** La marca Majin se guarda como «majin_mark» y las partidas con la clave vieja la conservan. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void majinMarkSurvivesOldSaves(GameTestHelper helper) {
        CompoundTag old = new CompoundTag();
        old.putBoolean("majinControlled", true);
        PlayerVisualAttachment v = new PlayerVisualAttachment();
        v.load(old);
        helper.assertTrue(v.hasMajinMark(), "una partida con la clave vieja debe conservar la marca");

        PlayerVisualAttachment again = new PlayerVisualAttachment();
        again.load(v.save());
        helper.assertTrue(again.hasMajinMark() && v.save().contains("majin_mark"), "la marca debe guardarse como majin_mark");
        helper.succeed();
    }

    /** Tijeras: qué cortan en cada raza, y lo que el Majin confirma llega (y lo inventado no). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void scissorsCutHairOrMajinHead(GameTestHelper helper) {
        helper.assertTrue(ScissorsItem.cutFor(Race.MAJIN) == ScissorsItem.Cut.HEAD, "el Majin cambia la cabeza");
        helper.assertTrue(ScissorsItem.cutFor(Race.HUMAN) == ScissorsItem.Cut.HAIR, "el humano cambia el pelo");
        helper.assertTrue(ScissorsItem.cutFor(Race.SAIYAN) == ScissorsItem.Cut.HAIR, "el saiyan cambia el pelo");
        helper.assertTrue(ScissorsItem.cutFor(Race.NAMEKIAN) == ScissorsItem.Cut.NOTHING, "el namekiano no corta nada");
        helper.assertTrue(ScissorsItem.cutFor(Race.ARCOSIAN) == ScissorsItem.Cut.NOTHING, "el arcosiano no corta nada");

        PlayerVisualAttachment v = new PlayerVisualAttachment();
        for (String head : new String[]{"tail", "horns", "crest", "strands", "none", "antenna"}) {
            PlayerVisualAttachment chosen = new PlayerVisualAttachment();
            chosen.setBodyOption(BodyCatalog.HEAD, head);
            v.loadCosmeticFromClient(chosen.save());
            helper.assertTrue(head.equals(v.getBodyOption(BodyCatalog.HEAD)), "la cabeza " + head + " no llegó al servidor");
        }
        CompoundTag forged = v.save();
        CompoundTag options = new CompoundTag();
        options.putString(BodyCatalog.HEAD, "inventada");
        forged.put("bodyOptions", options);
        v.loadCosmeticFromClient(forged);
        helper.assertTrue("antenna".equals(v.getBodyOption(BodyCatalog.HEAD)), "una opción fuera del catálogo no debe entrar");
        helper.succeed();
    }
}
