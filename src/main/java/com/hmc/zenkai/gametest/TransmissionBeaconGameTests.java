package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.TransmissionBeaconBlock;
import com.hmc.zenkai.content.blockentity.TransmissionBeaconBlockEntity;
import com.hmc.zenkai.feature.beacon.BeaconTeleportPacket;
import com.hmc.zenkai.feature.beacon.TransmissionBeacons;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.skills.SkillEffects;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Balizas de Transmisión (0.7.2): tope por dueño y solo en el Overworld, visibles para el dueño y su party, la lente fija
 * el coste del salto y una baliza que ya no está se borra del registro al intentar saltar a ella.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TransmissionBeaconGameTests {
    private TransmissionBeaconGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static TransmissionBeaconBlockEntity beacon(GameTestHelper helper, ServerPlayer owner, KiEnergyType lens) {
        helper.setBlock(POS, ModBlocks.TRANSMISSION_BEACON.get());
        TransmissionBeaconBlockEntity be = helper.getBlockEntity(POS);
        be.placedBy(owner, null);
        if (lens != null) be.lens().setStackInSlot(0, new ItemStack(ModItems.NAMEK_LENSES.get(lens).get()));
        return be;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void limitAndOverworldOnly(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerLevel ow = helper.getLevel();
        TransmissionBeacons reg = TransmissionBeacons.get(ow.getServer());
        helper.assertTrue(TransmissionBeaconBlock.placementDenial(ow, sp) == null, "La primera se puede");
        java.util.List<UUID> fakes = new java.util.ArrayList<>();
        for (int i = 0; i < ServerConfig.beaconsMaxPerPlayer(); i++) {
            UUID id = UUID.randomUUID();
            fakes.add(id);
            reg.put(new TransmissionBeacons.Entry(id, sp.getUUID(), "t", "b" + i, new BlockPos(0, -100 - i, 0), 0));
        }
        helper.assertTrue("messages.zenkai.transmission_beacon.limit".equals(TransmissionBeaconBlock.placementDenial(ow, sp)),
                "Con el tope lleno no se puede otra");
        ServerLevel nether = ow.getServer().getLevel(Level.NETHER);
        if (nether != null) {
            helper.assertTrue("messages.zenkai.transmission_beacon.overworld_only".equals(TransmissionBeaconBlock.placementDenial(nether, sp)),
                    "Fuera del Overworld no");
        }
        helper.assertTrue(TransmissionBeacons.costFactor(0) == 1.0 && TransmissionBeacons.costFactor(1) == 0.75
                && TransmissionBeacons.costFactor(2) == 0.25 && TransmissionBeacons.costFactor(3) == 0.5,
                "100/75/25/50 % (§3.8: la Divina es la eficiente)");
        fakes.forEach(reg::remove);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void partyVisibilityCostAndCleanup(GameTestHelper helper) {
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer mate = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer stranger = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        for (ServerPlayer p : new ServerPlayer[]{owner, mate, stranger}) {
            PlayerStatsAttachment.get(p).skills().setLevel(SkillEffects.INSTANT_TRANSMISSION, 3);
        }
        TransmissionBeaconBlockEntity be = beacon(helper, owner, KiEnergyType.LEGENDARY);
        TransmissionBeacons reg = TransmissionBeacons.get(helper.getLevel().getServer());
        TransmissionBeacons.Entry e = reg.get(be.beaconId());
        helper.assertTrue(e != null && e.tier() == 3 && e.owner().equals(owner.getUUID()), "Registrada con su lente");
        helper.assertTrue(helper.getLevel().getBlockState(be.getBlockPos()).getValue(com.hmc.zenkai.content.block.LensLook.PROPERTY)
                == com.hmc.zenkai.content.block.LensLook.LEGENDARY, "El cristal de la baliza toma el aspecto de su lente (§3.8)");

        helper.assertTrue(BeaconTeleportPacket.jump(stranger, be.beaconId()) == BeaconTeleportPacket.Result.NOT_ALLOWED,
                "Un extraño no puede saltar");
        PartyManager pm = PartyManager.get(helper.getLevel().getServer());
        PartyManager.Party party = pm.createFor(owner.getUUID());
        try {
            pm.addMember(party, mate.getUUID());
            PlayerStatsAttachment att = PlayerStatsAttachment.get(mate);
            att.addKi(att.getKiPool());
            double before = att.getKiCurrent();
            double full = SkillEffects.instantTransmissionKiCost(mate);
            var r = BeaconTeleportPacket.jump(mate, be.beaconId());
            helper.assertTrue(r == BeaconTeleportPacket.Result.OK, "El de la party salta: " + r);
            double paid = before - att.getKiCurrent();
            helper.assertTrue(Math.abs(paid - full * 0.5) <= 1.0, "Lente legendaria = 50 % del ki (§3.8): pagó " + paid + " de " + full);
        } finally {
            pm.disband(party);
        }

        // Quitar la lente: deja de servir. Quitar el bloque: sale del registro.
        be.lens().setStackInSlot(0, ItemStack.EMPTY);
        helper.assertTrue(reg.get(be.beaconId()).tier() == -1, "Sin lente queda a -1");
        helper.assertTrue(BeaconTeleportPacket.jump(owner, be.beaconId()) == BeaconTeleportPacket.Result.NO_LENS, "Sin lente no salta");
        UUID id = be.beaconId();
        helper.setBlock(POS, Blocks.AIR);
        helper.assertTrue(reg.get(id) == null, "Al quitarla sale del registro");

        // Entrada vieja que apunta a un sitio sin baliza: el salto la borra.
        UUID ghost = UUID.randomUUID();
        reg.put(new TransmissionBeacons.Entry(ghost, owner.getUUID(), "t", "g", helper.absolutePos(POS), 0));
        helper.assertTrue(BeaconTeleportPacket.jump(owner, ghost) == BeaconTeleportPacket.Result.GONE, "Baliza rota = GONE");
        helper.assertTrue(reg.get(ghost) == null, "Y se borra del registro");
        helper.succeed();
    }
}
