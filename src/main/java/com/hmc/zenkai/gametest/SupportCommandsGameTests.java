package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import com.hmc.zenkai.registry.commands.ConfirmCommands;
import com.hmc.zenkai.registry.commands.DebugDump;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Fase 8 (2026-11-27): volcado de estado ({@code /zenkai debug dump}, P8.1) y confirmación en dos pasos (P8.2).
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SupportCommandsGameTests {
    private SupportCommandsGameTests() {}

    /** Solo quien pidió confirma; a tiempo sí, tarde no; una petición nueva invalida la clave vieja; sin clave confirma la única. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void confirmationIsPerIssuerAndExpires(GameTestHelper helper) {
        ConfirmCommands.Store store = new ConfirmCommands.Store();
        int[] runs = {0};
        ConfirmCommands.Action act = () -> ++runs[0];
        ConfirmCommands.Pending[] out = new ConfirmCommands.Pending[1];

        var p = store.put("alice", Component.literal("x"), act, 1000);
        helper.assertTrue(store.take("bob", p.token(), 1001, out) == ConfirmCommands.Outcome.NONE, "otra cuenta no ve la petición");
        helper.assertTrue(store.take("src:Server", p.token(), 1001, out) == ConfirmCommands.Outcome.NONE, "la consola tampoco");
        helper.assertTrue(store.take("alice", "zzzzzz", 1001, out) == ConfirmCommands.Outcome.WRONG_TOKEN, "clave equivocada");
        helper.assertTrue(store.take("alice", p.token(), 1000 + ConfirmCommands.TTL_MS, out) == ConfirmCommands.Outcome.OK,
                "a tiempo (justo en el límite) se confirma");
        helper.assertTrue(store.take("alice", p.token(), 1002, out) == ConfirmCommands.Outcome.NONE, "una vez confirmada no se repite");

        var old = store.put("alice", Component.literal("a"), act, 0);
        var neu = store.put("alice", Component.literal("b"), act, 0);
        if (!old.token().equals(neu.token())) {
            helper.assertTrue(store.take("alice", old.token(), 1, out) == ConfirmCommands.Outcome.WRONG_TOKEN,
                    "un botón viejo no confirma la petición nueva");
        }
        helper.assertTrue(store.take("alice", null, 1, out) == ConfirmCommands.Outcome.OK && out[0] == neu, "sin clave confirma la única");

        store.put("alice", Component.literal("c"), act, 0);
        helper.assertTrue(store.take("alice", null, ConfirmCommands.TTL_MS + 1, out) == ConfirmCommands.Outcome.EXPIRED, "caduca a los 60 s");
        helper.assertTrue(store.take("alice", null, ConfirmCommands.TTL_MS + 2, out) == ConfirmCommands.Outcome.NONE, "la caducada se borra");
        helper.assertTrue(runs[0] == 0, "el almacén nunca ejecuta la acción por su cuenta");
        helper.succeed();
    }

    /** El volcado no mete la biblioteca de peinados, no crea attachments que el jugador no tenía y trae cada sección. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void dumpSkipsHairLibraryAndCreatesNothing(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var visual = sp.getData(ZenkaiDataAttachments.PLAYER_VISUAL);
        helper.assertTrue(visual.saveFull().contains("customHairs"), "premisa: saveFull lleva la biblioteca");
        boolean hadRage = sp.hasData(ZenkaiDataAttachments.RAGE_CHRONICLE);

        String all = DebugDump.build(sp, "all");
        helper.assertTrue(!all.contains("customHairs"), "el volcado no lleva la biblioteca de peinados");
        for (String scope : DebugDump.scopeIds()) {
            if (!scope.equals("all")) helper.assertTrue(all.contains("== " + scope + " =="), "falta la sección " + scope);
        }
        helper.assertTrue(all.contains("== stats ==") && all.contains("race"), "stats con la raza");
        helper.assertTrue(sp.hasData(ZenkaiDataAttachments.RAGE_CHRONICLE) == hadRage, "volcar no crea la crónica de Rage");
        if (!hadRage) helper.assertTrue(all.contains("(sin datos)"), "lo que falta sale como «(sin datos)»");

        String party = DebugDump.build(sp, "party");
        helper.assertTrue(party.contains("== party ==") && !party.contains("== stats =="), "un alcance solo trae su sección");
        helper.succeed();
    }
}
