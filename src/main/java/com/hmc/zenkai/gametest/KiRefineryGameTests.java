package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.KiRefinerBlock;
import com.hmc.zenkai.content.blockentity.KiCondenserBlockEntity;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.KiMachineBlockEntity;
import com.hmc.zenkai.content.blockentity.KiRefinerBlockEntity;
import com.hmc.zenkai.content.blockentity.MachineStatus;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.kicondenser.CondenserMath;
import com.hmc.zenkai.feature.kirefine.KiRefiningRecipe;
import com.hmc.zenkai.feature.sideconfig.PortGroup;
import com.hmc.zenkai.feature.sideconfig.Ports;
import com.hmc.zenkai.feature.sideconfig.RelativeSide;
import com.hmc.zenkai.feature.sideconfig.SideConfigurable.Channel;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.registry.ModRecipes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;

/** Condensador y refinador de Ki (0.7.2 §3.8). Los bloques miran al norte: su izquierda es el este. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiRefineryGameTests {
    private KiRefineryGameTests() {}

    private static final BlockPos POS = new BlockPos(2, 1, 2);
    private static final IFluidHandler.FluidAction DO = IFluidHandler.FluidAction.EXECUTE;
    private static final IFluidHandler.FluidAction SIM = IFluidHandler.FluidAction.SIMULATE;

    private static FluidStack ki(KiEnergyType t, int mb) { return new FluidStack(t.fluid().source().get(), mb); }

    private static ItemStack lens(KiEnergyType t) { return new ItemStack(ModItems.NAMEK_LENSES.get(t).get()); }

    private static KiCondenserBlockEntity condenser(GameTestHelper h, BlockPos at) {
        h.setBlock(at, ModBlocks.KI_CONDENSER.get());
        return h.getBlockEntity(at);
    }

    private static KiRefinerBlockEntity refiner(GameTestHelper h, BlockPos at) {
        h.setBlock(at, ModBlocks.KI_REFINER.get());
        return h.getBlockEntity(at);
    }

    private static void tick(GameTestHelper h, KiCondenserBlockEntity be, int n) {
        BlockPos abs = be.getBlockPos();
        for (int i = 0; i < n; i++) KiCondenserBlockEntity.serverTick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);
    }

    private static void tick(GameTestHelper h, KiRefinerBlockEntity be, int n) {
        BlockPos abs = be.getBlockPos();
        for (int i = 0; i < n; i++) KiRefinerBlockEntity.serverTick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);
    }

    private static IFluidHandler fluidAt(GameTestHelper h, BlockPos rel, Direction side) {
        return h.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, h.absolutePos(rel), side);
    }

    private static IEnergyStorage energyAt(GameTestHelper h, BlockPos rel, Direction side) {
        return h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(rel), side);
    }

    private static IItemHandler itemsAt(GameTestHelper h, BlockPos rel, Direction side) {
        return h.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, h.absolutePos(rel), side);
    }

    // ── Condensador ──────────────────────────────────────────────────────────

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void condenserMathAndFeInvariant(GameTestHelper h) {
        CondenserMath.Environment normal = CondenserMath.Environment.NORMAL;
        // La cuenta con 2 mB/s base = 0,1 mB/tick; sin lente, la mitad.
        h.assertTrue(CondenserMath.microMbPerTick(2, KiEnergyType.BASE, normal, false, 1) == 100_000, "0,1 mB/t");
        h.assertTrue(CondenserMath.microMbPerTick(2, null, normal, false, 1) == 50_000, "Sin lente ×0,5");
        h.assertTrue(CondenserMath.microMbPerTick(2, KiEnergyType.SUPER, normal, false, 1) == 200_000, "Super ×2");
        h.assertTrue(CondenserMath.microMbPerTick(2, KiEnergyType.DIVINE, normal, false, 1) == 400_000, "Divina ×4");
        h.assertTrue(CondenserMath.microMbPerTick(2, KiEnergyType.LEGENDARY, normal, false, 1) == 300_000, "Legendaria ×3");
        h.assertTrue(CondenserMath.microMbPerTick(2, KiEnergyType.BASE, CondenserMath.Environment.RICH, true, 3)
                == Math.round(100_000 * 1.5 * 1.25 * 3), "Se multiplican entre sí");

        CondenserMath.Traces t = CondenserMath.traces(150, 260, 10);
        h.assertTrue(t.superMb() == 2 && t.acc() == 10, "1 de Super por cada 200 de Normal");
        h.assertTrue(CondenserMath.traces(0, 1000, 0).superMb() == 0, "Sin sitio no hay trazas");

        // Con todos los bonus, un mB sigue costando más FE de lo que vale.
        long best = CondenserMath.microMbPerTick(6, KiEnergyType.DIVINE, CondenserMath.Environment.RICH, true, 1);
        double fePerMb = 24 * 20 / 20.0 / (best / (double) CondenserMath.MICRO);
        h.assertTrue(fePerMb > KiEnergyType.BASE.fePerMb(), "FE por mB con todo: " + fePerMb);
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void condenserBiomeTags(GameTestHelper h) {
        var biomes = h.getLevel().registryAccess().registryOrThrow(Registries.BIOME);
        h.assertTrue(CondenserMath.environment(biomes.getHolderOrThrow(com.hmc.zenkai.registry.ModBiomes.NAMEK_PLAINS))
                == CondenserMath.Environment.RICH, "Namek es rico");
        h.assertTrue(CondenserMath.environment(biomes.getHolderOrThrow(Biomes.MUSHROOM_FIELDS))
                == CondenserMath.Environment.FANTASTIC, "Champiñón es fantástico");
        h.assertTrue(CondenserMath.environment(biomes.getHolderOrThrow(Biomes.NETHER_WASTES))
                == CondenserMath.Environment.POOR, "El Nether es pobre");
        h.assertTrue(CondenserMath.environment(biomes.getHolderOrThrow(com.hmc.zenkai.registry.ModBiomes.HFIL_FROZEN_LAKE))
                == CondenserMath.Environment.POOR, "El HFIL es pobre");
        h.assertTrue(CondenserMath.environment(biomes.getHolderOrThrow(Biomes.PLAINS))
                == CondenserMath.Environment.NORMAL, "La llanura, normal");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void condenserProducesOnlyBaseAndSpendsFe(GameTestHelper h) {
        KiCondenserBlockEntity be = condenser(h, POS);
        be.items().setStackInSlot(KiCondenserBlockEntity.SLOT_LENS, lens(KiEnergyType.DIVINE));
        be.fillEnergyForTests(100_000);
        tick(h, be, 200);
        CondenserMath.Environment env = be.environment();
        long micro = CondenserMath.microMbPerTick(ServerConfig.kiCondenserMbPerSecond(), KiEnergyType.DIVINE, env,
                CondenserMath.isNight(h.getLevel()), 1);
        int expected = (int) (micro * 200 / CondenserMath.MICRO);
        h.assertTrue(be.tank().getFluidAmount() == expected, "Producido " + be.tank().getFluidAmount() + " de " + expected);
        h.assertTrue(be.tankType() == KiEnergyType.BASE, "La lente Divina no cambia el tipo");
        h.assertTrue(be.energyStored() == 100_000 - 200 * ServerConfig.kiCondenserFePerTick(), "FE por tick: " + be.energyStored());

        be.toggle();
        int before = be.tank().getFluidAmount();
        tick(h, be, 40);
        h.assertTrue(be.tank().getFluidAmount() == before && be.telemetryStatus() == MachineStatus.PAUSED, "Apagado no hace nada");

        h.assertTrue(!KiCondenserBlockEntity.validFor(KiContainmentChamberBlockEntity.SLOT_TOLERANCE,
                new ItemStack(ModItems.KI_TOLERANCE_SUPER.get())), "Sin mejora de tolerancia");
        h.assertTrue(!KiCondenserBlockEntity.validFor(KiMachineBlockEntity.SLOT_EFFICIENCY,
                new ItemStack(ModItems.MACHINE_EFFICIENCY_UPGRADE.get())), "Sin mejora de eficiencia");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void condenserFeedsRefinerWithoutPipes(GameTestHelper h) {
        // Mirando al norte, la derecha del condensador es el oeste: ahí va el refinador, que entra por su izquierda.
        KiCondenserBlockEntity c = condenser(h, POS);
        KiRefinerBlockEntity r = refiner(h, POS.west());
        for (Direction d : Direction.values()) {
            h.assertTrue((fluidAt(h, POS, d) != null) == (d == Direction.WEST), "Fluido del condensador solo a la derecha: " + d);
            h.assertTrue(energyAt(h, POS, d) != null, "FE por " + d);
        }
        h.assertTrue(fluidAt(h, POS, Direction.WEST).fill(ki(KiEnergyType.BASE, 100), SIM) == 0, "Por la salida no se mete");
        c.tank().fill(ki(KiEnergyType.BASE, 800), DO);
        Ports.serverTick(c);
        h.assertTrue(r.tank().getFluidAmount() == 500, "Empuja al refinador: " + r.tank().getFluidAmount());
        h.assertTrue(r.outputTank().isEmpty() && r.seedTank().isEmpty(), "Solo entra en la entrada");
        // Las caras se pueden cambiar: la de fábrica es solo el valor inicial.
        c.ports().set(Channel.FLUID, RelativeSide.TOP, PortGroup.TRACE);
        Ports.refresh(h.getLevel(), h.absolutePos(POS));
        c.trace().fill(ki(KiEnergyType.SUPER, 30), DO);
        IFluidHandler top = fluidAt(h, POS, Direction.UP);
        h.assertTrue(top != null && top.drain(1000, SIM).getAmount() == 30, "Por Trazas sale solo el Super");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void condenserFillsContainers(GameTestHelper h) {
        KiCondenserBlockEntity be = condenser(h, POS);
        be.tank().fill(ki(KiEnergyType.BASE, 2000), DO);
        be.fluidSlot().setStackInSlot(0, new ItemStack(Items.BUCKET));
        tick(h, be, 3);
        h.assertTrue(be.fluidSlot().getStackInSlot(0).is(ModItems.KI_BASE_BUCKET.get()), "El cubo vacío se llena: "
                + be.fluidSlot().getStackInSlot(0));
        h.assertTrue(be.tank().getFluidAmount() < 1100, "Sale del tanque");
        h.succeed();
    }

    // ── Refinador ────────────────────────────────────────────────────────────

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refiningRecipesKeepFeInvariant(GameTestHelper h) {
        var all = h.getLevel().getRecipeManager().getAllRecipesFor(ModRecipes.KI_REFINING.get());
        h.assertTrue(all.size() >= 6, "Las seis recetas de serie: " + all.size());
        for (RecipeHolder<KiRefiningRecipe> r : all) {
            h.assertTrue(r.value().keepsFeInvariant(), "Crea FE: " + r.id());
        }
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refiningLensIsTheTier(GameTestHelper h) {
        var rm = h.getLevel().getRecipeManager();
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.BASE, null).isEmpty(), "Sin lente, nada");
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.BASE, KiEnergyType.BASE).isEmpty(), "La Normal solo baja");
        h.assertTrue(KiRefiningRecipe.select(rm, false, KiEnergyType.SUPER, KiEnergyType.BASE).isPresent(), "La Normal baja");
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.BASE, KiEnergyType.SUPER).orElseThrow()
                .value().outputKi() == KiEnergyType.SUPER, "La Super hace Super");
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.SUPER, KiEnergyType.SUPER).isEmpty(), "Y no pasa de ahí");
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.SUPER, KiEnergyType.DIVINE).orElseThrow()
                .value().outputKi() == KiEnergyType.DIVINE, "La Divina hace Divino");
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.SUPER, KiEnergyType.LEGENDARY).orElseThrow()
                .value().outputKi() == KiEnergyType.LEGENDARY, "La Legendaria, Legendario");
        h.assertTrue(KiRefiningRecipe.select(rm, true, KiEnergyType.BASE, KiEnergyType.LEGENDARY).isPresent(),
                "Una lente mayor también hace lo de abajo");
        for (KiEnergyType from : new KiEnergyType[]{KiEnergyType.DIVINE, KiEnergyType.LEGENDARY}) {
            h.assertTrue(KiRefiningRecipe.select(rm, false, from, KiEnergyType.BASE).orElseThrow()
                    .value().outputKi() == KiEnergyType.SUPER, "Bajar de " + from);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refinerUpgradesAtExactCost(GameTestHelper h) {
        KiRefinerBlockEntity be = refiner(h, POS);
        be.items().setStackInSlot(KiRefinerBlockEntity.SLOT_LENS, lens(KiEnergyType.SUPER));
        be.tank().fill(ki(KiEnergyType.BASE, 4000), DO);
        be.fillEnergyForTests(100_000);
        tick(h, be, 1);
        h.assertTrue(be.telemetryStatus() == MachineStatus.NO_CATALYST, "Sin cristal: " + be.telemetryStatus());
        be.items().setStackInSlot(KiRefinerBlockEntity.SLOT_CATALYST, new ItemStack(ModItems.NAMEK_CRYSTAL.get(), 2));
        be.items().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_SPEED,
                new ItemStack(ModItems.MACHINE_SPEED_UPGRADE.get(), 2));
        tick(h, be, 70);   // 200 t a ×3 = 67
        h.assertTrue(be.outputTank().getFluidAmount() == 1000 && be.tank().isEmpty(), "Lote hecho: "
                + be.outputTank().getFluidAmount());
        h.assertTrue(be.items().getStackInSlot(KiRefinerBlockEntity.SLOT_CATALYST).getCount() == 1, "Un cristal");
        h.assertTrue(be.energyStored() == 60_000, "40 000 FE exactos también con velocidad: " + be.energyStored());
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refinerCrystalLastsFourBatches(GameTestHelper h) {
        KiRefinerBlockEntity be = refiner(h, POS);
        be.items().setStackInSlot(KiRefinerBlockEntity.SLOT_LENS, lens(KiEnergyType.SUPER));
        be.items().setStackInSlot(KiRefinerBlockEntity.SLOT_CATALYST, new ItemStack(ModItems.NAMEK_CRYSTAL.get(), 2));
        for (int batch = 1; batch <= 5; batch++) {
            be.tank().fill(ki(KiEnergyType.BASE, 4000), DO);
            be.fillEnergyForTests(100_000);
            tick(h, be, 200);
            h.assertTrue(be.tank().isEmpty(), "Lote " + batch);
            be.outputTank().drain(100_000, DO);
            int crystals = be.items().getStackInSlot(KiRefinerBlockEntity.SLOT_CATALYST).getCount();
            h.assertTrue(crystals == (batch < 5 ? 1 : 0), "Cristales tras el lote " + batch + ": " + crystals);
        }
        h.assertTrue(be.catalystLeft() == 3, "Quedan 3 lotes del segundo: " + be.catalystLeft());
        CompoundTag tag = be.saveCustomOnly(h.getLevel().registryAccess());
        KiRefinerBlockEntity again = refiner(h, POS.above());
        again.loadCustomOnly(tag, h.getLevel().registryAccess());
        h.assertTrue(again.catalystLeft() == 3, "El resto se guarda");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refinerSeedIsAKeyNotAnIngredient(GameTestHelper h) {
        KiRefinerBlockEntity be = refiner(h, POS);
        be.items().setStackInSlot(KiRefinerBlockEntity.SLOT_LENS, lens(KiEnergyType.DIVINE));
        be.items().setStackInSlot(KiRefinerBlockEntity.SLOT_CATALYST, new ItemStack(ModItems.NAMEK_CRYSTAL.get()));
        be.tank().fill(ki(KiEnergyType.SUPER, 4000), DO);
        be.fillEnergyForTests(100_000);
        tick(h, be, 1);
        h.assertTrue(be.telemetryStatus() == MachineStatus.NO_SEED, "Sin siembra no sube");
        be.seedTank().fill(ki(KiEnergyType.LEGENDARY, 60), DO);
        tick(h, be, 1);
        h.assertTrue(be.telemetryStatus() == MachineStatus.NO_SEED && be.progress() == 0, "La de otro tipo no vale");
        h.assertTrue(h.getBlockState(POS).getValue(KiRefinerBlock.HATCH) == KiRefinerBlock.Hatch.LEGENDARY, "Escotilla lima");
        be.seedTank().drain(1000, DO);
        be.seedTank().fill(ki(KiEnergyType.DIVINE, 49), DO);
        tick(h, be, 1);
        h.assertTrue(be.progress() == 0, "Con 49 mB no");
        h.assertTrue(h.getBlockState(POS).getValue(KiRefinerBlock.HATCH) == KiRefinerBlock.Hatch.EMPTY, "Ni se enciende");
        be.seedTank().fill(ki(KiEnergyType.DIVINE, 1), DO);
        // 120 000 FE no caben en el búfer de 100 000: se cobra por tick y se rellena a mitad.
        tick(h, be, 200);
        h.assertTrue(be.progress() == 200, "Arranca con menos FE que el lote entero");
        be.fillEnergyForTests(100_000);
        tick(h, be, 200);
        h.assertTrue(be.outputTank().getFluidAmount() == 1000, "1000 mB de Divino");
        h.assertTrue(be.seedTank().getFluidAmount() == 50, "La siembra no se gasta");
        h.assertTrue(h.getBlockState(POS).getValue(KiRefinerBlock.HATCH) == KiRefinerBlock.Hatch.DIVINE, "Escotilla carmesí");

        // Con Divino en la salida no empieza un lote de otra cosa (Bajar da Super).
        be.toggleMode();
        be.tank().fill(ki(KiEnergyType.DIVINE, 1000), DO);
        be.fillEnergyForTests(100_000);
        tick(h, be, 25);
        h.assertTrue(be.tank().getFluidAmount() == 1000 && be.telemetryStatus() == MachineStatus.OUTPUT_FULL, "No mezcla tipos");
        be.outputTank().drain(100_000, DO);
        tick(h, be, 25);
        h.assertTrue(be.outputTank().getFluid().getAmount() == 1000 && be.tank().isEmpty(), "Bajar es 1:1");
        h.assertTrue(be.seedTank().getFluidAmount() == 50, "Bajar Divino no toca la siembra");
        h.assertTrue(!KiRefinerBlockEntity.validFor(KiMachineBlockEntity.SLOT_EFFICIENCY,
                new ItemStack(ModItems.MACHINE_EFFICIENCY_UPGRADE.get())), "Sin mejora de eficiencia");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refinerPortsKeepTanksApart(GameTestHelper h) {
        KiRefinerBlockEntity be = refiner(h, POS);
        h.assertTrue(fluidAt(h, POS, Direction.NORTH) == null && fluidAt(h, POS, Direction.DOWN) == null, "De fábrica, Ninguno");
        IFluidHandler in = fluidAt(h, POS, Direction.EAST), out = fluidAt(h, POS, Direction.WEST), top = fluidAt(h, POS, Direction.UP);
        h.assertTrue(in != null && out != null && top != null, "Entrada, salida y escotilla");
        in.fill(ki(KiEnergyType.DIVINE, 100), DO);
        h.assertTrue(be.tank().getFluidAmount() == 100 && be.seedTank().isEmpty(), "La entrada no toca la siembra");
        h.assertTrue(in.drain(100, SIM).isEmpty() && out.fill(ki(KiEnergyType.DIVINE, 100), SIM) == 0, "Sentidos");
        h.assertTrue(top.fill(ki(KiEnergyType.SUPER, 100), SIM) == 0, "La siembra solo admite Divino o Legendario");
        h.assertTrue(top.fill(ki(KiEnergyType.DIVINE, 100), DO) == 100 && be.seedTank().getFluidAmount() == 100, "Por arriba");
        h.assertTrue(top.drain(40, DO).getAmount() == 40, "Y se puede vaciar");

        h.assertTrue(be.sideLocked(Channel.FLUID, Direction.UP), "La escotilla es fija");
        be.cycleSide(Channel.FLUID, Direction.UP, false);
        h.assertTrue(be.portGroup(Channel.FLUID, Direction.UP) == PortGroup.SEED, "La llave no la cambia");
        h.assertTrue(!be.sideLocked(Channel.ENERGY, Direction.UP) && energyAt(h, POS, Direction.UP) != null, "Arriba sí va FE");
        be.cycleSide(Channel.FLUID, Direction.NORTH, false);
        h.assertTrue(be.portGroup(Channel.FLUID, Direction.NORTH) == PortGroup.INPUT, "Las demás caras sí se cambian");

        IItemHandler items = itemsAt(h, POS, Direction.EAST);
        h.assertTrue(items.insertItem(0, lens(KiEnergyType.DIVINE), true).getCount() == 1, "La lente, solo a mano");
        h.assertTrue(items.insertItem(0, new ItemStack(ModItems.NAMEK_CRYSTAL.get()), false).isEmpty(), "El cristal entra");
        h.assertTrue(items.extractItem(0, 1, true).isEmpty(), "Y no sale");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refinerSeedContainerDoesNotPingPong(GameTestHelper h) {
        KiRefinerBlockEntity be = refiner(h, POS);
        h.assertTrue(!be.fluidSlot2().isItemValid(0, new ItemStack(ModItems.KI_SUPER_BUCKET.get())), "Cubo Super, no");
        be.fluidSlot2().setStackInSlot(0, new ItemStack(ModItems.KI_DIVINE_BUCKET.get()));
        tick(h, be, 5);
        h.assertTrue(be.seedTank().getFluidAmount() == 1000, "El cubo lleno se vacía");
        h.assertTrue(be.fluidSlot2().getStackInSlot(0).is(Items.BUCKET), "Y se queda vacío, sin volver a llenarse");
        // Sacarlo y volverlo a meter: ahora vacío, se llena.
        be.fluidSlot2().setStackInSlot(0, ItemStack.EMPTY);
        be.fluidSlot2().setStackInSlot(0, new ItemStack(Items.BUCKET));
        tick(h, be, 5);
        h.assertTrue(be.fluidSlot2().getStackInSlot(0).is(ModItems.KI_DIVINE_BUCKET.get()) && be.seedTank().isEmpty(),
                "Uno vacío se llena desde la siembra");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void refineryStateSurvivesSaving(GameTestHelper h) {
        KiRefinerBlockEntity r = refiner(h, POS);
        r.seedTank().fill(ki(KiEnergyType.DIVINE, 70), DO);
        r.outputTank().fill(ki(KiEnergyType.SUPER, 300), DO);
        r.toggleMode();
        CompoundTag tag = r.saveCustomOnly(h.getLevel().registryAccess());
        KiRefinerBlockEntity again = refiner(h, POS.above());
        again.loadCustomOnly(tag, h.getLevel().registryAccess());
        h.assertTrue(again.seedTank().getFluidAmount() == 70 && again.outputTank().getFluidAmount() == 300 && !again.upMode(),
                "Siembra, salida y modo");
        h.assertTrue(com.hmc.zenkai.feature.machinestate.MachineState.stateOf(r) != null, "Viaja con el ítem");
        h.assertTrue(com.hmc.zenkai.feature.machinestate.MachineState.stateOf(condenser(h, POS.north())) == null,
                "Uno recién puesto apila");
        h.succeed();
    }
}
