package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.Race;
import com.hmc.zenkai.feature.player.MindBudget;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStateFlags;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skilltree.FormAccess;
import com.hmc.zenkai.feature.skilltree.FormGlimpse;
import com.hmc.zenkai.feature.skilltree.SkillTree;
import com.hmc.zenkai.feature.skilltree.SkillTreeNodes;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Descubrimiento de formas (Parte 1 de razas, fase 1): el vistazo temporal NO posee el nodo, solo lo presta; se abre con el
 * 50 % de maestría de la forma anterior; la compra sale con descuento (50 %, 70 % con furia) en TP y MIND; vence y se guarda.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FormGlimpseGameTests {
    private FormGlimpseGameTests() {}

    private static ResourceLocation id(String p) { return ResourceLocation.fromNamespaceAndPath("zenkai", p); }
    private static final ResourceLocation SSJ1 = id("ssj1"), SSJ2 = id("ssj2"), SSJ3 = id("ssj3"), GOLDEN = id("golden_form");

    private static ServerPlayer saiyanWithSsj1(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.SAIYAN);
        att.skillTree().clear();
        SkillTree.grantNode(att, SSJ1, true);
        return sp;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void opensOnlyWithHalfParentMastery(GameTestHelper helper) {
        ServerPlayer sp = saiyanWithSsj1(helper);
        PlayerFormAttachment fm = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        fm.setFormId(SSJ1);
        fm.addFormMasteryPoints(SSJ1, 49f);
        helper.assertTrue(!FormGlimpse.canTry(sp, SSJ2), "Con el 49 % de maestría no debe abrirse el vistazo");
        fm.addFormMasteryPoints(SSJ1, 1f);
        helper.assertTrue(FormGlimpse.canTry(sp, SSJ2), "Con el 50 % debe abrirse");
        helper.assertTrue(FormGlimpse.checkHint(sp) && !FormGlimpse.checkHint(sp), "El aviso sale al cumplirse, una sola vez");
        fm.forceBase();
        helper.assertTrue(!FormGlimpse.canTry(sp, SSJ2), "Fuera de la forma anterior (en Base) no se abre");
        helper.assertTrue(!FormGlimpse.canTry(sp, SSJ1), "SSJ1 no tiene vía de mantener transformar (su padre es Base)");
        helper.succeed();
    }

    /** Cada forma declara sus vías de descubrimiento y el juego no ofrece ninguna otra (ni el tooltip la anuncia). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void viasMatchWhatEachFormDeclares(GameTestHelper helper) {
        helper.assertTrue(FormGlimpse.viaOf(SSJ1, "rage") && !FormGlimpse.viaOf(SSJ1, "hold"), "SSJ1: solo furia");
        helper.assertTrue(FormGlimpse.viaOf(SSJ2, "rage") && FormGlimpse.viaOf(SSJ2, "hold"), "SSJ2: furia y mantener");
        helper.assertTrue(FormGlimpse.viaOf(SSJ3, "hold") && !FormGlimpse.viaOf(SSJ3, "rage"), "SSJ3: solo mantener (no hay despertar de furia)");
        helper.assertTrue(FormGlimpse.viaOf(GOLDEN, "hold") && !FormGlimpse.viaOf(GOLDEN, "rage"), "Golden: solo mantener");
        helper.assertTrue(FormGlimpse.viaOf(id("black_form"), "hold") && !FormGlimpse.viaOf(id("black_form"), "rage"), "Black: solo mantener");
        // Coherencia con los despertares de furia declarados: cada forma con vía «rage» tiene su entrada, y al revés.
        for (var a : com.hmc.zenkai.feature.rage.RageAwakeningManager.all()) {
            if (!a.awakens() || !FormGlimpse.isGlimpseForm(a.form())) continue;
            helper.assertTrue(FormGlimpse.viaOf(a.form(), "rage"), a.form() + " tiene despertar de furia pero su JSON no declara la vía «rage»");
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void glimpseLendsButDoesNotOwn(GameTestHelper helper) {
        ServerPlayer sp = saiyanWithSsj1(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        helper.assertTrue(!FormAccess.unlocked(sp, SSJ2), "Sin vistazo SSJ2 no está desbloqueada");
        helper.assertTrue(FormGlimpse.grant(sp, SSJ2, false), "grant debe prestar la forma");
        helper.assertTrue(FormAccess.unlocked(sp, SSJ2) && FormAccess.usable(sp, SSJ2), "Prestada, se puede usar");
        helper.assertTrue(!att.skillTree().owns(SSJ2), "El nodo NO se posee");
        helper.assertTrue(att.flags().isDiscovered(SSJ2.toString()), "Queda descubierta");
        helper.assertTrue(!FormGlimpse.canTry(sp, SSJ2), "Con un préstamo en curso no se abre otro");
        // Vencido: se cierra y deja de estar desbloqueada.
        att.flags().setGlimpse(SSJ2.toString(), sp.level().getGameTime() - 1);
        helper.assertTrue(!FormAccess.unlocked(sp, SSJ2), "Vencido, deja de estar desbloqueada");
        FormGlimpse.tick(sp);
        helper.assertTrue(!FormGlimpse.anyActive(sp) && att.flags().getGlimpseForm().isEmpty(), "tick debe cerrar el préstamo vencido");
        helper.assertTrue(!FormGlimpse.canTry(sp, SSJ2), "El enfriamiento impide repetirlo enseguida");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void discountsTpAndMind(GameTestHelper helper) {
        ServerPlayer sp = saiyanWithSsj1(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var node = SkillTreeNodes.find(Race.SAIYAN, SSJ2);
        int full = SkillTreeNodes.evaluate(sp, node).cost();
        int fullMind = SkillTreeNodes.evaluate(sp, node).mindDelta();
        helper.assertTrue(full > 0 && fullMind > 0, "SSJ2 debe tener coste y MIND");

        FormGlimpse.grant(sp, SSJ2, false);
        var e = SkillTreeNodes.evaluate(sp, node);
        helper.assertTrue(e.cost() == FormGlimpse.discounted(full, 0.5), "50 %: esperaba " + FormGlimpse.discounted(full, 0.5) + " y es " + e.cost());
        helper.assertTrue(e.mindDelta() == FormGlimpse.discounted(fullMind, 0.5), "MIND al 50 %: " + e.mindDelta());

        att.flags().setGlimpse("", 0L);
        FormGlimpse.grant(sp, SSJ2, true);   // la furia mejora el descuento
        e = SkillTreeNodes.evaluate(sp, node);
        helper.assertTrue(e.cost() == FormGlimpse.discounted(full, 0.7), "70 % con furia: esperaba " + FormGlimpse.discounted(full, 0.7) + " y es " + e.cost());

        // Poseída después, la MIND ocupada sigue rebajada.
        int before = MindBudget.used(att);
        SkillTree.grantNode(att, SSJ2, false);
        int used = MindBudget.used(att) - before;
        helper.assertTrue(used == FormGlimpse.discounted(fullMind, 0.7), "MIND ocupada con descuento: " + used);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void glimpseSurvivesSaveLoad(GameTestHelper helper) {
        PlayerStateFlags a = new PlayerStateFlags();
        a.setGlimpse("zenkai:ssj2", 1234L);
        a.setGlimpseNextAt("zenkai:ssj2", 5678L);
        a.discover("zenkai:ssj2", true);
        a.discover("zenkai:ssj3", false);
        PlayerStateFlags b = new PlayerStateFlags();
        b.load(a.save());
        helper.assertTrue("zenkai:ssj2".equals(b.getGlimpseForm()) && b.getGlimpseUntil() == 1234L && b.getGlimpseNextAt("zenkai:ssj2") == 5678L && b.getGlimpseNextAt("zenkai:ssj3") == 0L,
                "El préstamo y su enfriamiento deben sobrevivir");
        helper.assertTrue(b.isDiscoveredByRage("zenkai:ssj2") && b.isDiscovered("zenkai:ssj3") && !b.isDiscoveredByRage("zenkai:ssj3"),
                "Los descubrimientos y su origen deben sobrevivir");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void arcosianGoldenIsDiscoveredFromFinal(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setRace(Race.ARCOSIAN);
        att.skillTree().clear();
        for (String f : new String[]{"second_form", "third_form", "final_form"}) SkillTree.grantNode(att, id(f), true);
        helper.assertTrue(FormGlimpse.isGlimpseForm(GOLDEN) && FormGlimpse.isGlimpseForm(id("black_form")), "Golden y Black se descubren");
        helper.assertTrue(!FormGlimpse.isGlimpseForm(id("final_form")), "Las formas limitadoras no se descubren");
        PlayerFormAttachment fm = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        fm.setFormId(id("final_form"));
        fm.addFormMasteryPoints(id("final_form"), 50f);
        helper.assertTrue(FormGlimpse.canTry(sp, GOLDEN), "Desde la Final al 50 % se abre el vistazo de Golden");
        helper.succeed();
    }
}
