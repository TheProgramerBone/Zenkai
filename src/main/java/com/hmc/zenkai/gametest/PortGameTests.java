package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.CrusherBlockEntity;
import com.hmc.zenkai.content.blockentity.EnergyGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.TransportBlockEntity;
import com.hmc.zenkai.content.item.WrenchItem;
import com.hmc.zenkai.feature.chamber.ChamberFormation;
import com.hmc.zenkai.feature.chamber.ChamberPiece;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.machinestate.MachineState;
import com.hmc.zenkai.feature.sideconfig.PortConfig;
import com.hmc.zenkai.feature.sideconfig.PortGroup;
import com.hmc.zenkai.feature.sideconfig.PortMachine;
import com.hmc.zenkai.feature.sideconfig.Ports;
import com.hmc.zenkai.feature.sideconfig.RelativeSide;
import com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/**
 * Puertos de las máquinas (0.7.2 §3.8, «pieza 0»): de fábrica nada cambia; los grupos recortan lo que da cada cara; la
 * expulsión llena al vecino; las caras giran con el bloque; la configuración sobrevive a desmontar y a las cámaras.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PortGameTests {
    private PortGameTests() {}

    private static final BlockPos POS = new BlockPos(2, 1, 2);

    private static <T extends net.minecraft.world.level.block.entity.BlockEntity> T place(GameTestHelper h, Block block) {
        h.setBlock(POS, block);
        return h.getBlockEntity(POS);
    }

    private static IEnergyStorage energyAt(GameTestHelper h, BlockPos rel, Direction side) {
        return h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(rel), side);
    }

    private static IFluidHandler fluidAt(GameTestHelper h, BlockPos rel, Direction side) {
        return h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(rel), side);
    }

    private static IItemHandler itemsAt(GameTestHelper h, BlockPos rel, Direction side) {
        return h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(rel), side);
    }

    private static FluidStack ki(int mb) {
        return new FluidStack(KiEnergyType.SUPER.fluid().source().get(), mb);
    }

    /** Pone el grupo de UNA cara del mundo y avisa como lo haría un clic. */
    private static void set(PortMachine m, Channel channel, Direction face, PortGroup group) {
        m.ports().set(channel, RelativeSide.of(face, m.portFront()), group);
        Ports.refresh(((net.minecraft.world.level.block.entity.BlockEntity) m).getLevel(),
                ((net.minecraft.world.level.block.entity.BlockEntity) m).getBlockPos());
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void factoryDefaultsKeepTheSixFaces(GameTestHelper h) {
        CrusherBlockEntity be = place(h, ModBlocks.CRUSHER.get());
        for (Direction d : Direction.values()) {
            h.assertTrue(energyAt(h, POS, d) != null && energyAt(h, POS, d).canReceive(), "FE entra por " + d);
            h.assertTrue(fluidAt(h, POS, d) != null, "Fluido por " + d);
            h.assertTrue(itemsAt(h, POS, d) != null, "Ítems por " + d);
        }
        h.assertTrue(be.ownPorts().isDefault(), "Recién puesta, de fábrica");
        h.assertTrue(!be.saveCustomOnly(h.getLevel().registryAccess()).contains(PortConfig.KEY),
                "De fábrica no escribe nada (el ítem apila)");
        // Un mundo anterior no trae la clave: cargar no toca nada.
        CompoundTag old = be.saveCustomOnly(h.getLevel().registryAccess());
        be.loadCustomOnly(old, h.getLevel().registryAccess());
        h.assertTrue(be.ownPorts().isDefault(), "Cargar un guardado sin puertos deja lo de fábrica");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void groupsCutWhatEachFaceGives(GameTestHelper h) {
        CrusherBlockEntity be = place(h, ModBlocks.CRUSHER.get());
        set(be, Channel.ENERGY, Direction.EAST, PortGroup.NONE);
        set(be, Channel.FLUID, Direction.EAST, PortGroup.INPUT);
        set(be, Channel.FLUID, Direction.WEST, PortGroup.OUTPUT);
        set(be, Channel.ITEMS, Direction.UP, PortGroup.NONE);
        h.assertTrue(energyAt(h, POS, Direction.EAST) == null, "Ninguno: sin capability");
        h.assertTrue(energyAt(h, POS, Direction.WEST) != null, "Las demás caras, como antes");
        h.assertTrue(itemsAt(h, POS, Direction.UP) == null && itemsAt(h, POS, Direction.DOWN) != null, "Ítems por cara");

        be.tank().fill(ki(1000), IFluidHandler.FluidAction.EXECUTE);
        IFluidHandler in = fluidAt(h, POS, Direction.EAST), out = fluidAt(h, POS, Direction.WEST);
        h.assertTrue(in.drain(100, IFluidHandler.FluidAction.SIMULATE).isEmpty(), "Por una entrada no se saca");
        h.assertTrue(in.fill(ki(100), IFluidHandler.FluidAction.SIMULATE) == 100, "Pero se mete");
        h.assertTrue(out.fill(ki(100), IFluidHandler.FluidAction.SIMULATE) == 0, "Por una salida no se mete");
        h.assertTrue(out.drain(100, IFluidHandler.FluidAction.SIMULATE).getAmount() == 100, "Pero se saca");
        h.assertTrue(!be.ownPorts().isDefault()
                && be.saveCustomOnly(h.getLevel().registryAccess()).contains(PortConfig.KEY), "Lo cambiado se guarda");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void generatorPushesOnlyWhereItEjects(GameTestHelper h) {
        EnergyGeneratorBlockEntity be = place(h, ModBlocks.ENERGY_GENERATOR.get());
        BlockPos east = POS.east(), west = POS.west();
        h.setBlock(east, ModBlocks.CRUSHER.get());
        h.setBlock(west, ModBlocks.CRUSHER.get());
        CrusherBlockEntity e = h.getBlockEntity(east), w = h.getBlockEntity(west);
        BlockPos abs = h.absolutePos(POS);
        Runnable tick = () -> EnergyGeneratorBlockEntity.serverTick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);

        set(be, Channel.ENERGY, Direction.WEST, PortGroup.NONE);
        ((com.hmc.zenkai.content.blockentity.MachineEnergy) be.fullEnergy()).setForTests(10_000);
        tick.run();
        h.assertTrue(e.energyStored() > 0, "Por el este empuja como siempre");
        h.assertTrue(w.energyStored() == 0, "Por la cara en Ninguno, no");

        int before = e.energyStored();
        be.ports().setEject(Channel.ENERGY, false);
        tick.run();
        h.assertTrue(e.energyStored() == before, "Con la expulsión apagada no empuja");
        h.assertTrue(energyAt(h, POS, Direction.EAST) != null && energyAt(h, POS, Direction.EAST).canExtract(),
                "Un cable todavía puede tirar de él");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ejectFillsTheNeighbor(GameTestHelper h) {
        CrusherBlockEntity be = place(h, ModBlocks.CRUSHER.get());
        h.setBlock(POS.east(), ModBlocks.FLUID_TANK.get());
        h.setBlock(POS.west(), Blocks.CHEST);
        set(be, Channel.FLUID, Direction.EAST, PortGroup.OUTPUT);
        set(be, Channel.ITEMS, Direction.WEST, PortGroup.OUTPUT);
        be.tank().fill(ki(1000), IFluidHandler.FluidAction.EXECUTE);
        be.items().setStackInSlot(CrusherBlockEntity.SLOT_OUTPUT_FIRST, new ItemStack(ModItems.KATCHIN_DUST.get(), 5));
        be.items().setStackInSlot(CrusherBlockEntity.SLOT_INPUT, new ItemStack(net.minecraft.world.item.Items.DIRT, 3));

        for (int i = 0; i < 20; i++) Ports.serverTick(be);
        h.assertTrue(be.tank().getFluidAmount() == 1000, "Sin expulsión no se mueve nada");

        be.ports().setEject(Channel.FLUID, true);
        be.ports().setEject(Channel.ITEMS, true);
        h.succeedWhen(() -> {
            Ports.serverTick(be);
            TransportBlockEntity tank = h.getBlockEntity(POS.east());
            h.assertTrue(be.tank().getFluidAmount() == 0, "El ki sale al tanque: quedan " + be.tank().getFluidAmount());
            h.assertTrue(tank != null, "El tanque sigue ahí");
            ChestBlockEntity chest = h.getBlockEntity(POS.west());
            h.assertTrue(chest.countItem(ModItems.KATCHIN_DUST.get()) == 5, "La salida va al cofre");
            h.assertTrue(chest.countItem(net.minecraft.world.item.Items.DIRT) == 0, "La entrada no se expulsa");
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void facesTurnWithTheBlock(GameTestHelper h) {
        CrusherBlockEntity be = place(h, ModBlocks.CRUSHER.get());
        Direction front = be.portFront();
        set(be, Channel.ENERGY, front, PortGroup.NONE);
        h.assertTrue(energyAt(h, POS, front) == null, "El frente, cerrado");
        h.getLevel().setBlock(h.absolutePos(POS), h.getBlockState(POS)
                .setValue(BlockStateProperties.HORIZONTAL_FACING, front.getClockWise()), 3);
        Ports.refresh(h.getLevel(), h.absolutePos(POS));
        h.assertTrue(energyAt(h, POS, front.getClockWise()) == null, "El cierre sigue al frente");
        h.assertTrue(energyAt(h, POS, front) != null, "La cara de antes vuelve a dar");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void configTravelsWithTheItem(GameTestHelper h) {
        CrusherBlockEntity be = place(h, ModBlocks.CRUSHER.get());
        h.assertTrue(MachineState.stateOf(be) == null, "Recién puesta no lleva estado");
        set(be, Channel.ITEMS, Direction.UP, PortGroup.OUTPUT);
        be.ports().setEject(Channel.ITEMS, true);
        CompoundTag state = MachineState.stateOf(be);
        h.assertTrue(state != null && state.contains(PortConfig.KEY), "La configuración viaja con el ítem");
        h.succeed();
    }

    /** Prisma de 1x1 con esquina en {@code base}, formado al momento. */
    private static KiContainmentChamberBlockEntity column(GameTestHelper h, BlockPos base, int height) {
        for (int y = 0; y < height; y++) h.setBlock(base.above(y), ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        ChamberFormation.build((ChamberPiece) h.getBlockEntity(base));
        return h.getBlockEntity(base);
    }

    /** El tanque solo tiene cristal al frente: conecta por las otras cinco caras. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void recoveryPortsSkipOnlyTheFront(GameTestHelper h) {
        BlockPos base = POS.above();
        for (int y = 0; y < 2; y++) h.setBlock(base.above(y), ModBlocks.RECOVERY_TANK.get());
        ChamberFormation.build((ChamberPiece) h.getBlockEntity(base));
        com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity be = h.getBlockEntity(base);
        for (Direction d : Direction.values()) {
            boolean port = d != be.portFront();
            h.assertTrue((fluidAt(h, base.above(), d) != null) == port, "Fluido solo donde no hay cristal: " + d);
            h.assertTrue((energyAt(h, base.above(), d) != null) == port, "FE solo donde no hay cristal: " + d);
        }
        h.succeed();
    }

    /** Las cámaras no se configuran: cristal al frente y a los costados, puertos fijos en espalda, techo y suelo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chamberPortsSkipTheGlass(GameTestHelper h) {
        BlockPos base = POS.above();
        KiContainmentChamberBlockEntity be = column(h, base, 2);
        Direction front = be.portFront();
        for (BlockPos piece : new BlockPos[]{base, base.above()}) {
            for (Direction d : Direction.values()) {
                boolean port = d.getAxis().isVertical() || d == front.getOpposite();
                h.assertTrue((fluidAt(h, piece, d) != null) == port, "Fluido solo donde no hay cristal: " + d);
                h.assertTrue((energyAt(h, piece, d) != null) == port, "FE solo donde no hay cristal: " + d);
            }
        }
        h.assertTrue(!be.ports().set(Channel.FLUID, RelativeSide.BACK, PortGroup.NONE), "El puerto de atrás no se cambia");
        h.assertTrue(!be.ports().set(Channel.ENERGY, RelativeSide.LEFT, PortGroup.OUTPUT), "Ni se abre uno en el cristal");
        h.assertTrue(be.ownPorts().isDefault(), "Fijos es lo de fábrica");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void wrenchPicksTheChannel(GameTestHelper h) {
        CrusherBlockEntity crusher = place(h, ModBlocks.CRUSHER.get());
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        h.assertTrue(WrenchItem.channelFor(wrench, crusher) == Channel.ENERGY, "De serie, energía");
        WrenchItem.Mode m = WrenchItem.Mode.ENERGY;
        h.assertTrue(m.next() == WrenchItem.Mode.FLUID && m.next().next() == WrenchItem.Mode.ITEMS
                && m.next().next().next() == WrenchItem.Mode.ROTATE, "Energía → Fluido → Ítems → Rotar");
        for (Direction d : Direction.values()) {
            PortGroup before = crusher.portGroup(Channel.ITEMS, d);
            crusher.cycleSide(Channel.ITEMS, d, false);
            h.assertTrue(crusher.portGroup(Channel.ITEMS, d) != before, "El clic cambia el grupo de " + d);
        }
        h.succeed();
    }

    /** Los bloques que no son un cubo cierran las caras que no tienen, y en ÍTEMS la llave no toca otro canal. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void modelsCloseTheFacesTheyLack(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.GRAVITY_CHAMBER.get());
        for (Direction d : Direction.values()) {
            h.assertTrue((energyAt(h, POS, d) != null) == (d == Direction.DOWN), "Consola: FE solo por debajo, no por " + d);
        }
        for (Block b : new Block[]{ModBlocks.BARRIER_GENERATOR.get(), ModBlocks.SCOUTER_BENCH.get(), ModBlocks.KI_TURRET.get()}) {
            h.setBlock(POS, b);
            h.assertTrue(energyAt(h, POS, Direction.UP) == null, "Sin puerto arriba: " + b);
            h.assertTrue(energyAt(h, POS, Direction.DOWN) != null, "Por debajo sí: " + b);
        }
        ItemStack wrench = new ItemStack(ModItems.WRENCH.get());
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, wrench,
                t -> t.putInt("Mode", WrenchItem.Mode.ITEMS.ordinal()));
        for (Block b : new Block[]{ModBlocks.BARRIER_GENERATOR.get(), ModBlocks.SCOUTER_BENCH.get(), ModBlocks.KI_TURRET.get()}) {
            h.setBlock(POS, b);
            PortMachine m = h.getBlockEntity(POS);
            h.assertTrue(!m.sideChannels().contains(Channel.ITEMS), "Sin canal de ítems (torreta sin recolector): " + b);
            h.assertTrue(WrenchItem.channelFor(wrench, m) == null, "La llave avisa en vez de cambiar la energía: " + b);
        }
        h.setBlock(POS, ModBlocks.KI_TURRET.get());
        com.hmc.zenkai.content.blockentity.KiTurretBlockEntity turret = h.getBlockEntity(POS);
        turret.items().setStackInSlot(com.hmc.zenkai.content.blockentity.KiTurretBlockEntity.LOOT_FIRST,
                new ItemStack(ModItems.KATCHIN_DUST.get()));
        h.assertTrue(turret.sideChannels().contains(Channel.ITEMS), "Con botín dentro hay por dónde sacarlo");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void lockStopsStrangers(GameTestHelper h) {
        CrusherBlockEntity be = place(h, ModBlocks.CRUSHER.get());
        be.machineLock().setOwnerForTests(java.util.UUID.randomUUID(), "otro");
        be.machineLock().setMode(com.hmc.zenkai.content.blockentity.MachineLock.Mode.OWNER);
        boolean allowed = Ports.canConfigure(ZenkaiGameTestHelpers.raceChosenPlayer(h), be);
        h.assertTrue(!allowed, "Un ajeno no cambia los puertos de una máquina con candado");
        h.succeed();
    }
}
