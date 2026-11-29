package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.CrusherBlockEntity;
import com.hmc.zenkai.content.blockentity.EnergyGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.MachineLock;
import com.hmc.zenkai.feature.machinelock.MachineLocks;
import com.hmc.zenkai.feature.party.PartyManager;
import com.hmc.zenkai.registry.ModBlocks;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * Dueño y candado de máquina (P6.2): el dueño entra, un ajeno no con «solo yo», un miembro de la party sí con «mi
 * party», una máquina sin dueño se abre siempre, el NBT conserva dueño y modo (y uno viejo sin la clave queda sin
 * dueño), un ajeno no la rompe, y una tolva sigue metiendo ítems con el candado puesto.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MachineLockGameTests {
    private MachineLockGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000a001");
    private static final UUID MATE = UUID.fromString("00000000-0000-0000-0000-00000000a002");
    private static final UUID STRANGER = UUID.fromString("00000000-0000-0000-0000-00000000a003");

    private static CrusherBlockEntity crusher(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.CRUSHER.get());
        return (CrusherBlockEntity) h.getBlockEntity(POS);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ownerOnlyKeepsStrangersOut(GameTestHelper h) {
        MachineLock lock = crusher(h).machineLock();
        lock.setOwnerForTests(OWNER, "Dueno");
        var server = h.getLevel().getServer();
        h.assertTrue(lock.mode() == MachineLock.Mode.EVERYONE, "Por defecto, abierta a cualquiera");
        h.assertTrue(lock.canAccess(server, STRANGER), "Con EVERYONE entra un ajeno");
        lock.setMode(MachineLock.Mode.OWNER);
        h.assertTrue(lock.canAccess(server, OWNER), "El dueño entra con «solo yo»");
        h.assertTrue(!lock.canAccess(server, STRANGER), "Un ajeno NO entra con «solo yo»");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void partyModeLetsMembersIn(GameTestHelper h) {
        MachineLock lock = crusher(h).machineLock();
        lock.setOwnerForTests(OWNER, "Dueno");
        var server = h.getLevel().getServer();
        PartyManager mgr = PartyManager.get(server);
        PartyManager.Party party = mgr.createFor(OWNER);
        try {
            mgr.addMember(party, MATE);
            lock.setMode(MachineLock.Mode.PARTY);
            h.assertTrue(lock.canAccess(server, OWNER), "El dueño entra con «mi party»");
            h.assertTrue(lock.canAccess(server, MATE), "Un miembro de su party entra con «mi party»");
            h.assertTrue(!lock.canAccess(server, STRANGER), "Un ajeno no entra con «mi party»");
            lock.setMode(MachineLock.Mode.OWNER);
            h.assertTrue(!lock.canAccess(server, MATE), "Con «solo yo» ni la party");
        } finally {
            mgr.disband(party);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void unownedMachineAlwaysOpens(GameTestHelper h) {
        MachineLock lock = crusher(h).machineLock();
        lock.setMode(MachineLock.Mode.OWNER);   // modo cerrado sin dueño (no debería pasar, pero no cierra)
        h.assertTrue(!lock.hasOwner(), "Recién colocada por un no jugador: sin dueño");
        h.assertTrue(lock.canAccess(h.getLevel().getServer(), STRANGER), "Sin dueño = sin candado");
        var fake = FakePlayerFactory.get(h.getLevel(), new GameProfile(STRANGER, "Ajeno"));
        h.assertTrue(MachineLocks.tryOpen(fake, h.getBlockEntity(POS)), "tryOpen deja abrir una máquina sin dueño");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void strangerCannotOpenOrBreak(GameTestHelper h) {
        crusher(h).machineLock().setOwnerForTests(OWNER, "Dueno");
        ((CrusherBlockEntity) h.getBlockEntity(POS)).machineLock().setMode(MachineLock.Mode.OWNER);
        var fake = FakePlayerFactory.get(h.getLevel(), new GameProfile(STRANGER, "Ajeno"));
        if (MachineLock.bypass(fake)) { h.succeed(); return; }   // servidor de pruebas con OP por defecto: nada que medir
        h.assertTrue(!MachineLocks.tryOpen(fake, h.getBlockEntity(POS)), "Un ajeno no abre con «solo yo»");
        BlockPos abs = h.absolutePos(POS);
        var ev = new BlockEvent.BreakEvent(h.getLevel(), abs, h.getLevel().getBlockState(abs), fake);
        NeoForge.EVENT_BUS.post(ev);
        h.assertTrue(ev.isCanceled(), "Un ajeno no rompe una máquina con candado");
        var owner = FakePlayerFactory.get(h.getLevel(), new GameProfile(OWNER, "Dueno"));
        var ev2 = new BlockEvent.BreakEvent(h.getLevel(), abs, h.getLevel().getBlockState(abs), owner);
        NeoForge.EVENT_BUS.post(ev2);
        h.assertTrue(!ev2.isCanceled(), "El dueño sí la rompe");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void nbtKeepsOwnerAndOldMachinesStayOpen(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.ENERGY_GENERATOR.get());
        EnergyGeneratorBlockEntity be = (EnergyGeneratorBlockEntity) h.getBlockEntity(POS);
        be.machineLock().setOwnerForTests(OWNER, "Dueno");
        be.machineLock().setMode(MachineLock.Mode.PARTY);
        CompoundTag tag = be.saveWithoutMetadata(h.getLevel().registryAccess());
        h.assertTrue(tag.contains(MachineLock.TAG), "El NBT guarda el candado");

        MachineLock copy = new MachineLock(() -> { });
        copy.load(tag);
        h.assertTrue(OWNER.equals(copy.owner()) && copy.mode() == MachineLock.Mode.PARTY
                && "Dueno".equals(copy.ownerName()), "Al cargar vuelven dueño, nombre y modo");

        MachineLock old = new MachineLock(() -> { });
        old.load(new CompoundTag());
        h.assertTrue(!old.hasOwner() && old.canAccess(h.getLevel().getServer(), STRANGER),
                "Una máquina vieja (sin la clave) queda sin dueño y abierta");
        h.succeed();
    }

    /** La automatización no mira el candado: una tolva encima mete la mena con «solo yo» puesto. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void hopperStillFeedsLockedMachine(GameTestHelper h) {
        CrusherBlockEntity be = crusher(h);
        be.machineLock().setOwnerForTests(OWNER, "Dueno");
        be.machineLock().setMode(MachineLock.Mode.OWNER);
        BlockPos hopper = POS.above();
        h.setBlock(hopper, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.DOWN));
        ((HopperBlockEntity) h.getBlockEntity(hopper)).setItem(0, new ItemStack(ModBlocks.KATCHIN_ORE.get(), 1));
        h.succeedWhen(() -> h.assertTrue(
                !be.items().getStackInSlot(CrusherBlockEntity.SLOT_INPUT).isEmpty(), "La tolva mete la mena"));
    }
}
