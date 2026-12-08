package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.feature.sense.ScouterAllyDataPacket;
import com.hmc.zenkai.feature.sense.ScouterAllyRadar;
import com.hmc.zenkai.feature.sense.ScouterUpgrade;
import com.hmc.zenkai.feature.sense.ScouterUpgrades;
import io.netty.buffer.Unpooled;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Radar de aliados del scouter (0.7.2): el componente guarda y viaja con su séptimo campo, los ordinales de las mejoras
 * de antes no se mueven (el banco guarda el trabajo como ordinal) y el radar solo ve a la party, en rango.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ScouterAllyRadarGameTests {
    private ScouterAllyRadarGameTests() {}

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void upgradesCodecKeepsAllFieldsAndOrdinals(GameTestHelper helper) {
        helper.assertTrue(ScouterUpgrade.TELEMETRY.ordinal() == 5, "TELEMETRY sigue en el ordinal 5");
        helper.assertTrue(ScouterUpgrade.ALLY_RADAR.ordinal() == 6, "ALLY_RADAR va la última");
        ScouterUpgrades up = new ScouterUpgrades(5, 4, 1, 1, 0, 1, 3);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        ScouterUpgrades.STREAM_CODEC.encode(buf, up);
        helper.assertTrue(ScouterUpgrades.STREAM_CODEC.decode(buf).equals(up), "Ida y vuelta por red");
        var json = ScouterUpgrades.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, up).getOrThrow();
        helper.assertTrue(ScouterUpgrades.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow().equals(up),
                "Ida y vuelta por disco");
        helper.assertTrue(up.with(ScouterUpgrade.ALLY_RADAR, 9).allyRadar() == 4, "Nivel tope 4");
        helper.assertTrue(ScouterUpgrade.allyRangeFor(1) == 256 && ScouterUpgrade.allyRangeFor(3) == 1024
                && ScouterUpgrade.allyRangeUnlimited(4), "Alcances 256/512/1024/dimensión");

        FriendlyByteBuf pb = new FriendlyByteBuf(Unpooled.buffer());
        ScouterAllyDataPacket pkt = new ScouterAllyDataPacket(true,
                List.of(new ScouterAllyDataPacket.Mark("A", 1, 2, 3)), new ScouterAllyDataPacket.Mark("T", 4, 5, 6), 42);
        ScouterAllyDataPacket.STREAM_CODEC.encode(pb, pkt);
        helper.assertTrue(ScouterAllyDataPacket.STREAM_CODEC.decode(pb).equals(pkt), "Paquete de aliados ida y vuelta");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void radarSeesOnlyPartyInRange(GameTestHelper helper) {
        ServerPlayer viewer = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer near = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer far = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer stranger = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        Vec3 base = helper.absoluteVec(new Vec3(1, 1, 1));
        viewer.moveTo(base);
        near.moveTo(base.add(10, 0, 0));
        far.moveTo(base.add(300, 0, 0));
        stranger.moveTo(base.add(5, 0, 0));

        PartyManager pm = PartyManager.get(helper.getLevel().getServer());
        PartyManager.Party party = pm.createFor(viewer.getUUID());
        try {
            pm.addMember(party, near.getUUID());
            pm.addMember(party, far.getUUID());
            List<ServerPlayer> r1 = ScouterAllyRadar.alliesOf(viewer, ScouterUpgrade.allyRangeFor(1));
            helper.assertTrue(r1.size() == 1 && r1.get(0) == near, "A 256 m solo el cercano de la party: " + r1.size());
            List<ServerPlayer> r2 = ScouterAllyRadar.alliesOf(viewer, ScouterUpgrade.allyRangeFor(2));
            helper.assertTrue(r2.size() == 2 && r2.get(0) == near, "A 512 m los dos, el cercano primero");
            helper.assertFalse(r2.contains(stranger), "Un extraño nunca sale");
            pm.removeMember(party, far.getUUID());
            helper.assertTrue(ScouterAllyRadar.alliesOf(viewer, ScouterUpgrade.allyRangeFor(4)).size() == 1,
                    "Al salir de la party deja de salir al momento");
        } finally {
            pm.disband(party);
        }
        helper.assertTrue(ScouterAllyRadar.alliesOf(viewer, ScouterUpgrade.allyRangeFor(4)).isEmpty(), "Sin party, nadie");
        helper.succeed();
    }
}
