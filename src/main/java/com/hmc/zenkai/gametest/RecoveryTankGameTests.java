package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.feature.recovery.RecoveryTankSessions;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Tanque de recuperación (0.7.2): ritmos 4/8/12 % por segundo, consumo de FE, agua y cristal solo curando, un derribado
 * no entra, al llenarse sale solo y nada de ki en el tanque.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RecoveryTankGameTests {
    private RecoveryTankGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);
    /** Ticks hasta que la cavidad está llena y empieza la cura (el primero la paga, los {@code FILL_TICKS} siguientes la llenan). */
    private static final int FILL_AND_ONE = RecoveryTankBlockEntity.FILL_TICKS + 1;

    private static RecoveryTankBlockEntity tank(GameTestHelper helper, Fluid fluid) {
        RecoveryTankBlockEntity be = ZenkaiGameTestHelpers.chamber(helper, ModBlocks.RECOVERY_TANK.get(), POS);
        be.fillEnergyForTests(100_000);
        if (fluid != Fluids.EMPTY) be.tank().fill(new FluidStack(fluid, 1000), IFluidHandler.FluidAction.EXECUTE);
        return be;
    }

    private static ServerPlayer hurtPlayer(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.setBody(1);
        att.addStamina(-att.getStaminaMax());
        return sp;
    }

    private static void run(GameTestHelper helper, RecoveryTankBlockEntity be, int ticks) {
        BlockPos abs = helper.absolutePos(POS);
        for (int i = 0; i < ticks; i++) {
            RecoveryTankBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        }
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ratesByFluidAndCrystal(GameTestHelper helper) {
        helper.assertTrue(RecoveryTankBlockEntity.ratePercent(1, false) == 4.0, "Agua = 4 %/s");
        helper.assertTrue(RecoveryTankBlockEntity.ratePercent(2, false) == 8.0, "Agua curativa = 8 %/s");
        helper.assertTrue(RecoveryTankBlockEntity.ratePercent(2, true) == 12.0, "Curativa + cristal = 12 %/s");
        helper.assertTrue(RecoveryTankBlockEntity.ratePercent(1, true) == 6.0, "Agua + cristal = 6 %/s");
        RecoveryTankBlockEntity be = tank(helper, Fluids.EMPTY);
        helper.assertFalse(be.tank().fill(new FluidStack(ModFluids.KI_BASE.source().get(), 100),
                IFluidHandler.FluidAction.EXECUTE) > 0, "El tanque no acepta fluido de Ki");
        helper.assertTrue(be.tank().fill(new FluidStack(ModFluids.HEALING_WATER.get(), 100),
                IFluidHandler.FluidAction.EXECUTE) == 100, "Acepta agua curativa");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void healsWithWaterAndPaysOnlyWhileHealing(GameTestHelper helper) {
        RecoveryTankBlockEntity be = tank(helper, Fluids.WATER);
        ServerPlayer sp = hurtPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        helper.assertTrue(be.admit(sp), "Un jugador herido entra");
        helper.assertTrue(RecoveryTankSessions.isInside(sp), "Queda en la sesión del tanque");
        helper.assertFalse(be.isOpen(), "La puerta se cierra al entrar");
        run(helper, be, FILL_AND_ONE);   // primero se llena la cavidad; la cura empieza al terminar
        int body0 = att.getBody();
        run(helper, be, 20);
        int expected = (int) Math.round(att.getBodyMax() * 0.04);
        int healed = att.getBody() - body0;
        helper.assertTrue(Math.abs(healed - expected) <= 2, "Un segundo de agua cura ~4 %: " + healed + " de " + expected);
        helper.assertTrue(be.energyStored() == 100_000 - 20 * ServerConfig.recoveryTankFePerTick(), "Gasta 80 FE/t");
        helper.assertTrue(be.tank().getFluidAmount() == 1000 - be.fillCost() - ServerConfig.recoveryTankMbPerSecond(),
                "Gasta lo de llenar una vez y 5 mB/s curando: " + be.tank().getFluidAmount());
        be.release();
        helper.assertFalse(RecoveryTankSessions.isInside(sp), "Al soltarlo sale de la sesión");
        helper.assertTrue(be.isOpen(), "Al soltarlo se abre la puerta");
        int fe = be.energyStored();
        run(helper, be, 20);
        helper.assertTrue(be.energyStored() == fe, "Vacío no gasta FE");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void crystalBoostsAndIsConsumed(GameTestHelper helper) {
        RecoveryTankBlockEntity be = tank(helper, ModFluids.HEALING_WATER.get());
        be.items().setStackInSlot(RecoveryTankBlockEntity.SLOT_CRYSTAL, new ItemStack(ModItems.NAMEK_CRYSTAL.get(), 2));
        ServerPlayer sp = hurtPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        be.admit(sp);
        run(helper, be, FILL_AND_ONE);
        int body0 = att.getBody();
        run(helper, be, 20);
        int expected = (int) Math.round(att.getBodyMax() * 0.12);
        int healed = att.getBody() - body0;
        helper.assertTrue(Math.abs(healed - expected) <= 2, "Curativa + cristal cura ~12 %/s: " + healed + " de " + expected);
        helper.assertTrue(be.items().getStackInSlot(RecoveryTankBlockEntity.SLOT_CRYSTAL).getCount() == 1, "Se enciende un cristal");
        helper.assertTrue(be.crystalTicks() == ServerConfig.recoveryTankCrystalSeconds() * 20 - 20, "El cristal cuenta solo curando");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void downedAndHealthyAreRefusedAndFullLeaves(GameTestHelper helper) {
        RecoveryTankBlockEntity be = tank(helper, Fluids.WATER);
        ServerPlayer downed = hurtPlayer(helper);
        PlayerStatsAttachment.get(downed).flags().setDowned(true);
        helper.assertFalse(be.admit(downed), "Un derribado no entra (el tanque no toca el derribo)");
        ServerPlayer healthy = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        helper.assertFalse(be.admit(healthy), "Con la vida llena no entra");
        ServerPlayer sp = hurtPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        helper.assertTrue(be.admit(sp), "Herido entra");
        att.setBody(att.getBodyMax());
        att.addStamina(att.getStaminaMax());
        run(helper, be, FILL_AND_ONE + RecoveryTankBlockEntity.DRAIN_TICKS + 2);
        helper.assertTrue(be.isFree() && be.isOpen(), "Lleno: se vacía el tanque, sale solo y se abre la puerta");
        helper.succeed();
    }
}
