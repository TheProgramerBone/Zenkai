package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.block.KiContainmentChamberBlock;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.feature.forms.FormIds;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.player.PlayerFormAttachment;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.registry.ModItems;
import com.hmc.zenkai.content.item.EnergyBatteryItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Cámara de contención de ki (0.7.0, Fase 2a): la regla forma → energía, el drenaje con su corte
 * en la reserva y su rebote, el forzado que nunca mata, el corte por cambio de forma, el tanque
 * de solo extracción y las tasas del conversor a FE.
 * La carga se prueba llamando a tickCharge a mano (testStartCharge salta la puerta y la sujeción,
 * que mueven al jugador); la captura por la puerta y la extracción a mobs tienen sus propios tests.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiChamberGameTests {
    private KiChamberGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static KiContainmentChamberBlockEntity chamber(GameTestHelper helper) {
        return ZenkaiGameTestHelpers.chamber(helper, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), POS);
    }

    /** Jugador con el ki al máximo. */
    private static ServerPlayer chargedPlayer(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        att.addKi(att.getKiPool());
        return sp;
    }

    private static ResourceLocation zenkai(String path) {
        return ResourceLocation.fromNamespaceAndPath(Zenkai.MOD_ID, path);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void formDecidesEnergyType(GameTestHelper helper) {
        check(helper, FormIds.BASE, KiEnergyType.BASE);
        check(helper, FormIds.POTENTIAL_UNLOCK, KiEnergyType.BASE);
        check(helper, FormIds.SSJ1, KiEnergyType.SUPER);
        check(helper, FormIds.SSJ3, KiEnergyType.SUPER);
        check(helper, FormIds.SSJ4, KiEnergyType.SUPER);
        check(helper, zenkai("namek_super"), KiEnergyType.SUPER);
        check(helper, zenkai("namek_orange"), KiEnergyType.SUPER);
        check(helper, FormIds.GOLDEN_FORM, KiEnergyType.SUPER);
        check(helper, FormIds.BLACK_FIFTH_FORM, KiEnergyType.SUPER);
        check(helper, zenkai("human_super"), KiEnergyType.SUPER);
        check(helper, zenkai("majin_pure_evil"), KiEnergyType.SUPER);
        check(helper, FormIds.BEAST, KiEnergyType.SUPER);
        check(helper, FormIds.FINAL_FORM, KiEnergyType.BASE);
        check(helper, zenkai("ssj_god"), KiEnergyType.DIVINE);
        check(helper, FormIds.SSJ_BLUE_EVOLUTION, KiEnergyType.DIVINE);
        check(helper, FormIds.NAMEK_GOD, KiEnergyType.DIVINE);
        check(helper, FormIds.ULTRA_INSTINCT_SIGN, KiEnergyType.DIVINE);
        check(helper, FormIds.ULTRA_EGO, KiEnergyType.DIVINE);
        check(helper, FormIds.IKARI, KiEnergyType.LEGENDARY);
        check(helper, FormIds.SSJ_GREEN_MAX, KiEnergyType.LEGENDARY);
        check(helper, FormIds.NAMEK_LEGENDARY, KiEnergyType.LEGENDARY);
        check(helper, FormIds.OOZARU, null);
        check(helper, FormIds.SUPER_OOZARU, null);
        helper.succeed();
    }

    private static void check(GameTestHelper helper, ResourceLocation form, KiEnergyType expected) {
        KiEnergyType got = KiEnergyType.of(form);
        helper.assertTrue(got == expected, form + " debe dar " + expected + " y da " + got);
    }

    /** Rebote de genes: una carga entera pone 90 s y encoge ki y stamina máximos; al quitarlo vuelven exactos. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void reachingReserveAppliesGenesRebrotando(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int pool = att.getKiPool();
        int stamina = att.getStaminaMax();

        helper.assertTrue(be.testStartCharge(sp, false), "Con el ki lleno debe arrancar");
        for (int i = 0; i < 2000 && be.isCharging(); i++) be.tickCharge(sp);

        var fx = sp.getEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        helper.assertTrue(fx != null, "Al llegar a la reserva aparece «Genes rebrotando»");
        int full = KiContainmentChamberBlockEntity.REBOUND_FULL_SECONDS * 20;
        helper.assertTrue(Math.abs(fx.getDuration() - full) <= 40, "Una carga entera son " + full + "; dura " + fx.getDuration());
        helper.assertTrue(att.getKiPool() == Math.round(pool * 0.8), "Ki máximo ×0,8; era " + pool + " y es " + att.getKiPool());
        helper.assertTrue(att.getStaminaMax() == Math.round(stamina * 0.9), "Stamina máxima ×0,9");

        sp.removeEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        att.pools().setRebound(false);
        helper.assertTrue(att.getKiPool() == pool && att.getStaminaMax() == stamina, "Sin el efecto los máximos vuelven exactos");
        helper.succeed();
    }

    /** Parar antes ya no lo evita: el rebote es proporcional a lo entregado, y la siguiente carga se suma. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void stoppingEarlyGivesAProportionalReboundThatAccumulates(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var effect = com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO;
        int full = KiContainmentChamberBlockEntity.REBOUND_FULL_SECONDS * 20;

        helper.assertTrue(be.testStartCharge(sp, false), "Debe arrancar");
        for (int i = 0; i < 160; i++) be.tickCharge(sp);      // 8 s al 5 %/s: 40 % del pool = media carga
        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        form.setFormId(FormIds.SSJ1);
        be.tickCharge(sp);                                    // el cambio de forma corta
        var fx = sp.getEffect(effect);
        helper.assertTrue(fx != null && Math.abs(fx.getDuration() - full / 2) <= 40,
                "Media carga = media duración; dura " + (fx == null ? 0 : fx.getDuration()));
        int first = fx.getDuration();

        form.setFormId(FormIds.BASE);
        att.addKi(att.getKiPool());
        be.release();
        be.tank().setFluid(FluidStack.EMPTY);                 // que no corte por tanque lleno
        helper.assertTrue(be.testStartCharge(sp, false), "Con el rebote puesto se puede seguir cargando");
        for (int i = 0; i < 2000 && be.isCharging(); i++) be.tickCharge(sp);
        helper.assertTrue(sp.getEffect(effect).getDuration() > first + full / 2, "La segunda carga se suma");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chargeStopsAtReserveAndLeavesRebound(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int pool = att.getKiPool();

        helper.assertTrue(be.testStartCharge(sp, false), "Con el ki lleno debe arrancar");
        int ticks = 0;
        while (be.isCharging() && ticks < 2000) { be.tickCharge(sp); ticks++; }

        double reserve = pool * ServerConfig.kiChamberReservePercent() / 100.0;
        helper.assertTrue(!be.isCharging(), "La carga debe cortarse sola al llegar a la reserva");
        helper.assertTrue(Math.abs(att.getKiCurrent() - reserve) <= 1.5,
                "El ki debe quedar en la reserva (" + reserve + "); quedó en " + att.getKiCurrent());
        // 5 %/s desde el 100 % hasta el 20 % son 16 s = 320 ticks (con el redondeo, alguno más).
        helper.assertTrue(ticks >= 300 && ticks <= 400, "Bajar del 100 % al 20 % debe tardar unos 320 ticks; tardó " + ticks);
        helper.assertTrue(sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO),
                "Al cortarse en la reserva el jugador queda con el rebote");
        helper.assertTrue(be.tankType() == KiEnergyType.BASE && be.tank().getFluidAmount() > 0,
                "En Base el tanque debe tener Ki Base; tiene " + be.tankType() + " x" + be.tank().getFluidAmount());
        helper.assertTrue(!be.testStartCharge(sp, false), "Bajo la reserva no se puede volver a cargar sin forzar");
        // Terminó: sigue sentado hasta que acaben todos; con él solo, el siguiente tick lo saca por la puerta y abre.
        helper.assertTrue(be.isOccupant(sp) && !be.isOpen(), "Al terminar se queda dentro hasta el tick de la máquina");
        BlockPos abs = helper.absolutePos(POS);
        sp.moveTo(abs.getX() + 0.5, abs.getY(), abs.getZ() + 0.5);   // el mock no está junto a la plantilla
        KiContainmentChamberBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        helper.assertTrue(be.isFree() && be.isOpen(), "Terminaron todos (él solo): sale y la puerta se abre");
        helper.assertTrue(!new net.minecraft.world.phys.AABB(abs).expandTowards(0, 1, 0).contains(sp.position()),
                "Sale por la puerta: queda fuera de la cámara; está en " + sp.position());
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void forcingNeverKills(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

        att.addKi(-(int) Math.floor(att.getKiCurrent() - 1));
        att.setBody(Math.min(att.getBodyMax(), 3));
        helper.assertTrue(!be.testStartCharge(sp, false), "Bajo la reserva y sin el ajuste Forzar no arranca");
        helper.assertTrue(be.testStartCharge(sp, true), "Con vida, forzar debe arrancar");
        helper.assertTrue(be.isForcing(), "Quien entra bajo la reserva con Forzar encendido carga forzando");
        int ticks = 0;
        while (be.isCharging() && ticks < 20_000) { be.tickCharge(sp); ticks++; }

        helper.assertTrue(!be.isCharging(), "Forzar debe detenerse solo");
        helper.assertTrue(att.getBody() >= 1, "Forzar nunca deja la vida por debajo de 1; quedó en " + att.getBody());
        helper.assertTrue(sp.isAlive(), "Forzar no mata");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void formChangeCutsTheCharge(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

        helper.assertTrue(be.testStartCharge(sp, false), "Debe arrancar");
        for (int i = 0; i < 40; i++) be.tickCharge(sp);
        helper.assertTrue(be.isCharging(), "Tras 2 s sigue cargando");

        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        form.setFormId(FormIds.SSJ1);
        be.tickCharge(sp);

        helper.assertTrue(!be.isCharging(), "Cambiar de forma corta la carga");
        helper.assertTrue(be.tankType() == KiEnergyType.BASE, "Lo ya cargado sigue siendo Ki Base, no se convierte");
        helper.assertTrue(sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO),
                "Cortar por cambio de forma también deja rebote por lo entregado");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void forceSettingContinuesPastTheReserve(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        double reserve = att.getKiPool() * ServerConfig.kiChamberReservePercent() / 100.0;

        helper.assertTrue(be.testStartCharge(sp, true), "Con Forzar encendido y ki lleno arranca en modo normal");
        helper.assertTrue(!be.isForcing(), "Por encima de la reserva NO se fuerza todavía");
        int ticks = 0;
        while (be.isCharging() && !be.isForcing() && ticks < 2000) { be.tickCharge(sp); ticks++; }

        helper.assertTrue(be.isCharging() && be.isForcing(), "Al llegar a la reserva la carga sigue, ya forzando");
        while (be.isCharging() && ticks < 20_000) { be.tickCharge(sp); ticks++; }
        helper.assertTrue(att.getKiCurrent() < reserve, "Forzando, el ki baja de la reserva");
        helper.assertTrue(att.getBody() >= 1 && sp.isAlive(), "Y sigue sin matar");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void forcingPaysWithHealthOnlyOnceKiIsZero(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);

        att.addKi(-(int) Math.ceil(att.getKiCurrent()));
        att.setBody(att.getBodyMax());
        helper.assertTrue(be.testStartCharge(sp, true), "Con ki 0 pero con vida, forzar arranca");
        int bodyBefore = att.getBody();
        for (int i = 0; i < 100 && be.isCharging(); i++) be.tickCharge(sp);
        helper.assertTrue(att.getBody() < bodyBefore, "Sin ki, forzar convierte vida");
        helper.assertTrue(be.tankType() != null && be.fluidHandler().getFluidInTank(0).getAmount() > 0,
                "Y la vida entrega Ki al tanque");
        for (int i = 0; i < 20_000 && be.isCharging(); i++) be.tickCharge(sp);   // hasta que la corte sola (vida en 1 o tanque lleno)
        var fx = sp.getEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        helper.assertTrue(fx != null && fx.getDuration() > KiContainmentChamberBlockEntity.REBOUND_FULL_SECONDS * 20,
                "La vida entregada alarga el rebote más que una carga entera");
        helper.assertTrue(fx.getDuration() <= KiContainmentChamberBlockEntity.REBOUND_MAX_TICKS, "Sin pasar del tope");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void fluidPortAcceptsOnlyKiAndOneTypeAtATime(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        FluidStack superKi = new FluidStack(ModFluids.KI_SUPER.source().get(), 1000);

        helper.assertTrue(be.fluidHandler().fill(new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 1000),
                IFluidHandler.FluidAction.EXECUTE) == 0, "El puerto no acepta fluidos que no sean de Ki");
        helper.assertTrue(be.fluidHandler().fill(superKi.copy(), IFluidHandler.FluidAction.EXECUTE) == 1000,
                "Por tubería sí se puede meter fluido de Ki (para convertirlo a FE)");
        helper.assertTrue(be.fluidHandler().fill(new FluidStack(ModFluids.KI_BASE.source().get(), 500),
                IFluidHandler.FluidAction.EXECUTE) == 0, "Con Ki Súper dentro no entra Ki Base: no se mezclan");
        FluidStack out = be.fluidHandler().drain(400, IFluidHandler.FluidAction.EXECUTE);
        helper.assertTrue(out.getAmount() == 400 && KiEnergyType.ofFluid(out.getFluid()) == KiEnergyType.SUPER,
                "Desde fuera se sacan 400 mB de Ki Súper; salió " + out.getAmount());
        helper.assertTrue(be.tank().getFluidAmount() == 600, "Quedan 600 mB");
        int fe = be.testConvertTick();
        helper.assertTrue(fe > 0, "El fluido metido por tubería se convierte a FE");
        helper.succeed();
    }

    /** Lo drenado al jugador es exactamente lo que hay entre el tanque y lo ya convertido: no se duplica. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chargingWhileConvertingConservesFluid(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int before = att.getKiCurrent();

        helper.assertTrue(be.testStartCharge(sp, false), "Debe arrancar");
        int piped = 0;
        for (int i = 0; i < 200 && be.isCharging(); i++) {
            be.tickCharge(sp);
            be.testConvertTick();
            piped += be.fluidHandler().drain(1, IFluidHandler.FluidAction.EXECUTE).getAmount();
        }
        int drained = before - att.getKiCurrent();
        // Ki Base: 1 FE por mB y 1 mB por ki con los valores por defecto.
        double produced = be.tank().getFluidAmount() + piped
                + be.energyBuffer().get() / (double) KiEnergyType.BASE.fePerMb();
        helper.assertTrue(Math.abs(produced - drained * ServerConfig.kiChamberMbPerKi()) <= 1.5,
                "Tanque + tubería + FE deben sumar lo drenado (" + drained + "); suman " + produced);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mobGivesBaseKiAndIsNeverKilled(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        net.minecraft.world.entity.monster.Zombie zombie = ZenkaiGameTestHelpers.zombie(helper, POS.offset(2, 0, 0));

        helper.assertTrue(be.testStartMob(zombie), "Un mob con vida puede cargar");
        int ticks = 0;
        while (be.isCharging() && ticks < 2000) { be.testMobTick(zombie); ticks++; }

        helper.assertTrue(!be.isCharging(), "La extracción se detiene sola");
        helper.assertTrue(zombie.isAlive() && zombie.getHealth() >= 1f,
                "El mob queda con 1 de vida, no muere; vida " + zombie.getHealth());
        int expected = (int) ((zombie.getMaxHealth() - 1f) * ServerConfig.kiChamberMbPerMobHealth());
        helper.assertTrue(be.tankType() == KiEnergyType.BASE && Math.abs(be.tank().getFluidAmount() - expected) <= 2,
                "Un zombi da " + expected + " mB de Ki Base; dio " + be.tank().getFluidAmount());
        helper.assertTrue(!be.testStartMob(zombie), "Con 1 de vida ya no se le puede sacar más");
        helper.succeed();
    }

    /** Cebo: se apila hasta 64 de un solo ítem, el animal que lo come entra y gasta una unidad; el que no lo come, no. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void baitStacksAndIsSpentByTheAnimalThatWalksIn(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        helper.assertTrue(!be.useBait(sp, new ItemStack(net.minecraft.world.item.Items.STONE, 5)), "Un bloque de construcción no es cebo");
        ItemStack wheat = new ItemStack(net.minecraft.world.item.Items.WHEAT, 60);
        helper.assertTrue(be.useBait(sp, wheat), "El trigo vale como cebo");
        ItemStack more = new ItemStack(net.minecraft.world.item.Items.WHEAT, 10);
        helper.assertTrue(be.useBait(sp, more) && be.bait().getCount() == KiContainmentChamberBlockEntity.BAIT_MAX,
                "Se rellena hasta 64; hay " + be.bait().getCount());
        helper.assertTrue(more.getCount() == 6, "Y lo que sobra se queda en la mano; sobran " + more.getCount());

        be.toggleDoor();   // cerrada de serie: se abre
        helper.assertTrue(be.isOpen(), "La puerta debe estar abierta");
        net.minecraft.world.entity.animal.Cow cow = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.COW, POS);
        net.minecraft.world.entity.animal.Pig pig = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.PIG, POS.offset(3, 0, 3));
        cow.moveTo(POS.getX() + 0.5, helper.absolutePos(POS).getY(), POS.getZ() + 0.5);
        cow.moveTo(helper.absolutePos(POS).getX() + 0.5, helper.absolutePos(POS).getY(), helper.absolutePos(POS).getZ() + 0.5);
        be.testDetect();
        helper.assertTrue(!be.isFree(), "La vaca que entra con el cebo puesto queda dentro");
        helper.assertTrue(be.bait().getCount() == KiContainmentChamberBlockEntity.BAIT_MAX - 1, "Gasta una unidad; quedan " + be.bait().getCount());
        helper.assertTrue(!be.isOccupant(pig), "El cerdo no come trigo y no es atraído");
        helper.succeed();
    }

    /** Vacuna: gasta «Genes estabilizados» y lo que suma esa carga se divide entre 2. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void vaccineHalvesWhatTheNextChargeAdds(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS, 12_000));
        helper.assertTrue(be.testStartCharge(sp, false), "Debe arrancar");
        for (int i = 0; i < 2000 && be.isCharging(); i++) be.tickCharge(sp);
        var fx = sp.getEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO);
        helper.assertTrue(fx != null, "Hay rebote");
        helper.assertTrue(!sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS), "La vacuna se gasta");
        int half = KiContainmentChamberBlockEntity.REBOUND_FULL_SECONDS * 10;
        helper.assertTrue(Math.abs(fx.getDuration() - half) <= 20, "Dura la mitad (" + half + "); dura " + fx.getDuration());
        helper.succeed();
    }

    /** Antibiótico: quita el efecto entero y los máximos vuelven. Y las recetas existen. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void antibioticRemovesTheRebound(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        int pool = att.getKiPool();
        helper.assertTrue(be.testStartCharge(sp, false), "Debe arrancar");
        for (int i = 0; i < 2000 && be.isCharging(); i++) be.tickCharge(sp);
        helper.assertTrue(sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO) && att.getKiPool() < pool, "Hay rebote");
        ItemStack ab = new ItemStack(ModItems.GENES_ANTIBIOTIC.get());
        ab.getItem().finishUsingItem(ab, helper.getLevel(), sp);
        helper.assertTrue(!sp.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO), "El efecto se quita");
        helper.assertTrue(att.getKiPool() == pool, "El ki máximo vuelve");
        for (String r : new String[]{"willpower_q2", "willpower_q5", "constitution_q2", "constitution_q5"}) {
            helper.assertTrue(helper.getLevel().getRecipeManager().byKey(zenkai("genes_antibiotic_" + r)).isPresent(), "Receta " + r);
        }
        helper.assertTrue(helper.getLevel().getRecipeManager().byKey(zenkai("genes_vaccine")).isPresent(), "Receta de la vacuna");
        helper.succeed();
    }

    /** Medicinas en animales por clic real: la vacuna acorta su rebote a la mitad y el antibiótico lo quita y lo cura. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void medicinesWorkOnAnimals(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        var rebound = com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO;
        net.minecraft.world.entity.animal.Cow cow = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.COW, POS.offset(2, 0, 0));
        sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.GENES_VACCINE.get()));
        sp.interactOn(cow, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(cow.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_ESTABILIZADOS), "La vaca queda vacunada");

        helper.assertTrue(be.testStartMob(cow), "Puede cargar");
        for (int i = 0; i < 2000 && be.isCharging(); i++) be.testMobTick(cow);
        be.release();
        var fx = cow.getEffect(rebound);
        helper.assertTrue(fx != null && fx.getDuration() == KiContainmentChamberBlockEntity.MOB_REBOUND_TICKS / 2,
                "Su rebote dura la mitad");

        sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(ModItems.GENES_ANTIBIOTIC.get()));
        sp.interactOn(cow, net.minecraft.world.InteractionHand.MAIN_HAND);
        helper.assertTrue(!cow.hasEffect(rebound), "El antibiótico quita el rebote");
        helper.assertTrue(cow.getHealth() == cow.getMaxHealth(), "Y la deja con la vida entera");
        helper.succeed();
    }

    /** Un animal vaciado recupera la vida poco a poco mientras dura el rebote. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 200)
    public static void drainedAnimalHealsOverTheRebound(GameTestHelper helper) {
        net.minecraft.world.entity.animal.Cow cow = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.COW, POS);
        cow.setHealth(1f);
        cow.addEffect(new net.minecraft.world.effect.MobEffectInstance(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO, 100));
        helper.runAfterDelay(110, () -> {
            helper.assertTrue(cow.getHealth() >= cow.getMaxHealth() - 0.01f, "Acaba entera; tiene " + cow.getHealth());
            helper.succeed();
        });
    }

    /** La ranura de cebo de la pantalla: acepta comida hasta 64, no bloques, y es lo que dibuja la máquina. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void baitSlotAcceptsFoodUpTo64(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        var h = be.upgradeHandler();
        int slot = KiContainmentChamberBlockEntity.SLOT_BAIT;
        helper.assertTrue(h.isItemValid(slot, new ItemStack(net.minecraft.world.item.Items.CARROT)), "La zanahoria vale");
        helper.assertTrue(!h.isItemValid(slot, new ItemStack(net.minecraft.world.item.Items.STONE)), "La piedra no");
        helper.assertTrue(h.getSlotLimit(slot) == 64, "Caben 64");
        h.setStackInSlot(slot, new ItemStack(net.minecraft.world.item.Items.WHEAT, 64));
        helper.assertTrue(be.bait().getCount() == 64, "Lo que hay en la ranura es el cebo de la máquina");
        helper.succeed();
    }

    /** Un mob que sale de la cámara tras darle ki queda con «Genes rebrotando»: no se le puede cebar y sus crías no nacen. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void mobLeavesWithRebountAndCannotBreed(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        net.minecraft.world.entity.animal.Cow cow = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.COW, POS.offset(2, 0, 0));
        helper.assertTrue(be.testStartMob(cow), "Una vaca con vida puede cargar");
        for (int i = 0; i < 2000 && be.isCharging(); i++) be.testMobTick(cow);
        be.release();
        helper.assertTrue(cow.hasEffect(com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO), "La vaca queda con el rebote");
        helper.assertTrue(!be.testStartMob(cow), "Y no se le vuelve a sacar ki");
        var ev = new net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent(cow, cow, null);
        com.hmc.zenkai.feature.kichamber.KiChamberBreeding.onBaby(ev);
        helper.assertTrue(ev.isCanceled(), "Sus crías no nacen");
        helper.succeed();
    }

    /** Correa: quien lleva un mob atado lo mete sin que tenga que caber por la puerta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void leashedMobIsCapturedByRightClick(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        net.minecraft.world.entity.animal.horse.Horse horse = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.HORSE, POS.offset(3, 0, 0));
        var at = helper.absolutePos(POS);
        sp.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);   // el mock no está junto a la plantilla
        horse.setLeashedTo(sp, true);
        helper.assertTrue(be.captureLeashed(sp), "Con un caballo atado, el clic lo mete");
        helper.assertTrue(!be.isFree() && be.isOccupant(horse), "El caballo queda dentro");
        helper.assertTrue(horse.getLeashHolder() == null, "Y la correa se suelta");
        helper.succeed();
    }

    /** Ni la leche ni el tótem quitan el rebote (por defecto NeoForge dejaría que sí). */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void milkAndTotemDoNotCureTheRebound(GameTestHelper helper) {
        ServerPlayer sp = chargedPlayer(helper);
        var effect = com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO;
        sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, 1800));
        sp.removeEffectsCuredBy(net.neoforged.neoforge.common.EffectCures.MILK);
        sp.removeEffectsCuredBy(net.neoforged.neoforge.common.EffectCures.PROTECTED_BY_TOTEM);
        helper.assertTrue(sp.hasEffect(effect), "El rebote sigue tras leche y tótem");
        helper.succeed();
    }

    /** Solo la comida de animales es cebo: ni herramientas, ni correas, ni la mejora sobrante de un shift-clic. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void onlyAnimalFoodIsBait(GameTestHelper helper) {
        for (var item : new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.DIAMOND_SWORD,
                net.minecraft.world.item.Items.LEAD, net.minecraft.world.item.Items.MILK_BUCKET, ModItems.WRENCH.get(),
                ModItems.ENERGY_BATTERY.get(), ModItems.MACHINE_SPEED_UPGRADE.get()}) {
            helper.assertTrue(!KiContainmentChamberBlockEntity.isBaitItem(new ItemStack(item)), item + " no es cebo");
        }
        for (var item : new net.minecraft.world.item.Item[]{net.minecraft.world.item.Items.WHEAT,
                net.minecraft.world.item.Items.CARROT, net.minecraft.world.item.Items.WHEAT_SEEDS,
                net.minecraft.world.item.Items.HAY_BLOCK, net.minecraft.world.item.Items.BEEF}) {
            helper.assertTrue(KiContainmentChamberBlockEntity.isBaitItem(new ItemStack(item)), item + " sí es cebo");
        }
        helper.succeed();
    }

    /** Con un caballo atado y comida en la mano, el clic real mete al caballo: la comida no se vuelve cebo. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void leashWinsOverBaitInHand(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        net.minecraft.world.entity.animal.horse.Horse horse = helper.spawnWithNoFreeWill(
                net.minecraft.world.entity.EntityType.HORSE, POS.offset(3, 0, 0));
        var at = helper.absolutePos(POS);
        sp.moveTo(at.getX() + 2.5, at.getY(), at.getZ() + 0.5);
        horse.setLeashedTo(sp, true);
        ItemStack wheat = new ItemStack(net.minecraft.world.item.Items.WHEAT, 5);
        sp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, wheat);
        sp.gameMode.useItemOn(sp, helper.getLevel(), wheat, net.minecraft.world.InteractionHand.MAIN_HAND,
                new net.minecraft.world.phys.BlockHitResult(at.getCenter(), net.minecraft.core.Direction.WEST, at, false));
        helper.assertTrue(be.isOccupant(horse), "El caballo atado entra");
        helper.assertTrue(be.bait().isEmpty() && wheat.getCount() == 5, "Y el trigo sigue en la mano");
        helper.succeed();
    }

    /** Con el tanque lleno de otro tipo de Ki la cámara no puede recibir mobs, así que tampoco los llama. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chamberThatCannotTakeMobsDoesNotLure(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        helper.assertTrue(be.canTakeMob(), "Vacía puede recibir");
        be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(KiEnergyType.SUPER.fluid().source().get(), 100));
        helper.assertTrue(!be.canTakeMob(), "Con Ki Súper no");
        be.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                KiEnergyType.BASE.fluid().source().get(), be.tank().getCapacity()));
        helper.assertTrue(!be.canTakeMob(), "Llena tampoco");
        helper.succeed();
    }

    /** Más calidad de sangre, más unidades; y cada mezcla tiene UNA sola receta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void betterBloodGivesMoreMedicine(GameTestHelper helper) {
        int[][] cases = {{1, 1, 0}, {2, 2, 1}, {5, 5, 3}};     // calidad, vacunas (1 agua), antibióticos (2 aguas)
        var recipes = helper.getLevel().getRecipeManager();
        for (var blood : java.util.List.of(ModItems.WILLPOWER_BLOOD.get(), ModItems.CONSTITUTION_BLOOD.get())) {
            for (int[] c : cases) {
                for (int waters = 1; waters <= 2; waters++) {
                    var grid = new java.util.ArrayList<ItemStack>();
                    for (int i = 0; i < waters; i++) grid.add(new ItemStack(ModItems.HEALING_WATER_BOTTLE.get()));
                    grid.add(com.hmc.zenkai.content.item.BloodItem.of(blood, c[0], 1));
                    while (grid.size() < 4) grid.add(ItemStack.EMPTY);
                    var input = net.minecraft.world.item.crafting.CraftingInput.of(2, 2, grid);
                    var found = recipes.getRecipesFor(net.minecraft.world.item.crafting.RecipeType.CRAFTING, input, helper.getLevel());
                    int expected = c[waters];
                    String what = blood + " calidad " + c[0] + " con " + waters + " agua(s)";
                    helper.assertTrue(found.size() == (expected == 0 ? 0 : 1), what + ": recetas " + found.size());
                    if (expected == 0) continue;
                    ItemStack out = found.getFirst().value().assemble(input, helper.getLevel().registryAccess());
                    helper.assertTrue(out.is(waters == 1 ? ModItems.GENES_VACCINE.get() : ModItems.GENES_ANTIBIOTIC.get())
                            && out.getCount() == expected, what + ": salió " + out);
                }
            }
        }
        helper.succeed();
    }

    /** El tope de 10 min (logro oculto) no sale de un forzado: hacen falta dos, curándose en medio. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void reboundCapNeedsASecondForcedSession(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = chargedPlayer(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        var effect = com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO;
        for (int session = 1; session <= 2; session++) {
            att.setBody(att.getBodyMax());                    // curado
            be.tank().setFluid(FluidStack.EMPTY);
            helper.assertTrue(be.testStartCharge(sp, true), "Arranca la sesión " + session);
            for (int i = 0; i < 20_000 && be.isCharging(); i++) be.tickCharge(sp);
            int left = sp.getEffect(effect).getDuration();
            if (session == 1) {
                helper.assertTrue(left < KiContainmentChamberBlockEntity.REBOUND_MAX_TICKS, "Con una no basta: " + left);
            } else {
                helper.assertTrue(left == KiContainmentChamberBlockEntity.REBOUND_MAX_TICKS, "Con dos llega al tope: " + left);
            }
        }
        helper.succeed();
    }

    /** Completar el sueño quita el rebote. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void sleepingRemovesTheRebound(GameTestHelper helper) {
        ServerPlayer sp = chargedPlayer(helper);
        var effect = com.hmc.zenkai.registry.ModEffects.GENES_REBROTANDO;
        sp.addEffect(new net.minecraft.world.effect.MobEffectInstance(effect, 1200));
        com.hmc.zenkai.feature.kichamber.KiChamberRest.finishRest(sp);
        helper.assertTrue(!sp.hasEffect(effect), "El efecto desaparece");
        helper.succeed();
    }

    /** La puerta de verdad: abierta, el mob espera de pie; al cerrarla (el clic) queda atrapado y arranca, y al abrirla lo suelta. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void doorCapturesWhoWalksInAndReleasesOnClick(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        helper.assertTrue(!be.isOpen() && be.isFree(), "Recién colocada: cerrada y vacía");

        be.toggleDoor();
        helper.assertTrue(be.isOpen(), "Clic derecho abre la puerta");
        net.minecraft.world.entity.monster.Zombie zombie = ZenkaiGameTestHelpers.zombie(helper, POS);
        helper.assertTrue(be.isFree() && be.standingCount() == 1, "De pie dentro no hay sesión: espera a que se cierre la puerta");
        be.testDetect();

        helper.assertTrue(!be.isOpen(), "Al cerrar la puerta se cierra con él dentro");
        helper.assertTrue(be.isOccupant(zombie) && be.isCharging(), "El mob queda atrapado y la extracción arranca sola");
        helper.assertTrue(com.hmc.zenkai.feature.combat.StunState.isStunned(zombie), "El ocupante queda sujeto");

        be.toggleDoor();
        helper.assertTrue(be.isOpen() && be.isFree() && !be.isCharging(), "Otro clic abre, corta y libera");
        helper.assertTrue(!com.hmc.zenkai.feature.combat.StunState.isStunned(zombie), "Al liberarlo deja de estar sujeto");
        be.testDetect();
        helper.assertTrue(be.isFree(), "El recién liberado no vuelve a ser atrapado mientras siga dentro");
        helper.succeed();
    }

    // ── Fase 2b: mejoras, sobrecarga y batería ───────────────────────────────

    private static ServerPlayer ssj1Player(GameTestHelper helper) {
        ServerPlayer sp = chargedPlayer(helper);
        PlayerFormAttachment form = sp.getData(ZenkaiDataAttachments.PLAYER_FORM.get());
        form.setFormId(FormIds.SSJ1);
        return sp;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chargingWithoutToleranceHeatsUp(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = ssj1Player(helper);

        helper.assertTrue(be.tolerates(KiEnergyType.BASE), "Base viene tolerada de serie");
        helper.assertTrue(!be.tolerates(KiEnergyType.SUPER), "Sin mejora, el Ki Súper no está tolerado");
        helper.assertTrue(be.testStartCharge(sp, false), "Cargar sin tolerancia NO está prohibido");
        double heat = 0;
        for (int i = 0; i < 20; i++) heat = be.testHeatTick(sp);
        helper.assertTrue(heat > 0.0 && heat < KiContainmentChamberBlockEntity.HEAT_MAX,
                "Un segundo sin tolerancia calienta sin llegar a explotar; calor " + heat);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void toleranceUpgradeKeepsItCold(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = ssj1Player(helper);
        be.upgradeHandler().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_TOLERANCE,
                new ItemStack(ModItems.KI_TOLERANCE_SUPER.get()));

        helper.assertTrue(be.tolerates(KiEnergyType.SUPER), "Con la mejora, el Ki Súper está tolerado");
        helper.assertTrue(!be.tolerates(KiEnergyType.DIVINE), "La mejora de Súper no sirve para el Divino");
        helper.assertTrue(be.testStartCharge(sp, false), "Debe arrancar");
        double heat = 0;
        for (int i = 0; i < 60; i++) heat = be.testHeatTick(sp);
        helper.assertTrue(heat == 0.0, "Con tolerancia no hay calor; calor " + heat);
        helper.succeed();
    }

    /** Una sola ranura de tolerancia (2026-11-23): cada nivel absorbe a los de debajo, nunca a los de encima. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void toleranceAbsorbsLowerLevels(GameTestHelper helper) {
        ItemStack leg = new ItemStack(ModItems.KI_TOLERANCE_LEGENDARY.get()), div = new ItemStack(ModItems.KI_TOLERANCE_DIVINE.get());
        for (KiEnergyType t : KiEnergyType.values()) {
            helper.assertTrue(KiContainmentChamberBlockEntity.tolerates(leg, t), "La Legendaria tolera " + t);
        }
        helper.assertTrue(KiContainmentChamberBlockEntity.tolerates(div, KiEnergyType.SUPER), "La Divina tolera Súper");
        helper.assertFalse(KiContainmentChamberBlockEntity.tolerates(div, KiEnergyType.LEGENDARY), "La Divina no tolera Legendario");
        helper.assertTrue(KiContainmentChamberBlockEntity.tolerates(ItemStack.EMPTY, KiEnergyType.BASE), "Normal viene de serie");
        helper.assertTrue(KiContainmentChamberBlockEntity.validFor(KiContainmentChamberBlockEntity.SLOT_TOLERANCE, div),
                "Cualquier tolerancia entra en la misma ranura");
        helper.succeed();
    }


    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void overloadEmptiesTankAndNeverKills(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ServerPlayer sp = ssj1Player(helper);
        PlayerStatsAttachment att = PlayerStatsAttachment.get(sp);
        be.tank().fill(new FluidStack(ModFluids.KI_SUPER.source().get(), 2000), IFluidHandler.FluidAction.EXECUTE);
        att.setBody(Math.min(att.getBodyMax(), 2));

        // grief=false: una explosión que rompe bloques se llevaría las parcelas de los tests vecinos.
        be.overload(sp, false);

        helper.assertTrue(be.tank().isEmpty(), "La explosión vacía el tanque");
        helper.assertTrue(att.getBody() >= 1, "La sobrecarga no deja la vida por debajo de 1; quedó en " + att.getBody());
        helper.assertTrue(sp.isAlive(), "Quien cargaba no muere por la explosión");
        helper.assertTrue(be.heat() == 0.0, "Tras explotar, el calor vuelve a cero");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void speedAndStorageUpgradesRaiseLimits(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        int baseFe = ServerConfig.kiChamberFeMaxPerTick();
        helper.assertTrue(be.feMaxPerTick() == baseFe, "Sin mejoras, el tope es el base");

        be.upgradeHandler().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_SPEED,
                new ItemStack(ModItems.MACHINE_SPEED_UPGRADE.get(), KiContainmentChamberBlockEntity.MAX_SPEED));
        int expected = (int) (baseFe * Math.pow(ServerConfig.kiChamberSpeedMult(), KiContainmentChamberBlockEntity.MAX_SPEED));
        helper.assertTrue(be.feMaxPerTick() == expected, "Con 3 de velocidad el tope debe ser " + expected + " y es " + be.feMaxPerTick());

        be.upgradeHandler().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_STORAGE,
                new ItemStack(ModItems.MACHINE_STORAGE_UPGRADE.get(), KiContainmentChamberBlockEntity.MAX_STORAGE));
        be.testUpgradeTick();
        double factor = 1.0 + KiContainmentChamberBlockEntity.MAX_STORAGE * ServerConfig.kiChamberStoragePercent() / 100.0;
        helper.assertTrue(be.tank().getCapacity() == (int) (ServerConfig.kiChamberTankCapacity() * factor),
                "Tanque ampliado; capacidad " + be.tank().getCapacity());
        helper.assertTrue(be.energyBuffer().capacity() == (int) (ServerConfig.kiChamberFeCapacity() * factor),
                "Búfer de FE ampliado; capacidad " + be.energyBuffer().capacity());

        helper.assertTrue(!be.upgradeHandler().isItemValid(KiContainmentChamberBlockEntity.SLOT_SPEED,
                new ItemStack(ModItems.MACHINE_STORAGE_UPGRADE.get())), "Cada ranura solo acepta su mejora");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void batteryChargesFromBufferAndExposesCapability(GameTestHelper helper) {
        KiContainmentChamberBlockEntity be = chamber(helper);
        ItemStack battery = new ItemStack(ModItems.ENERGY_BATTERY.get());
        helper.assertTrue(battery.getCapability(Capabilities.EnergyStorage.ITEM) != null,
                "La batería expone la capability estándar de energía");
        be.upgradeHandler().setStackInSlot(KiContainmentChamberBlockEntity.SLOT_BATTERY, battery);
        be.energyBuffer().generate(5_000);
        int before = be.energyBuffer().get();

        be.testUpgradeTick();

        int moved = EnergyBatteryItem.stored(be.upgradeHandler().getStackInSlot(KiContainmentChamberBlockEntity.SLOT_BATTERY));
        int expected = Math.min(ServerConfig.kiChamberFeMaxPerTick(), ServerConfig.batteryMaxTransfer());
        helper.assertTrue(moved >= expected, "Un tick pasa al menos " + expected + " FE a la batería; pasó " + moved);
        helper.assertTrue(be.energyBuffer().get() <= before - expected, "Lo que entra en la batería sale del búfer");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void converterUsesTypeRateAndCap(GameTestHelper helper) {
        int cap = ServerConfig.kiChamberFeMaxPerTick();
        for (KiEnergyType type : KiEnergyType.values()) {
            KiContainmentChamberBlockEntity be = chamber(helper);
            be.tank().fill(new FluidStack(type.fluid().source().get(), 1000), IFluidHandler.FluidAction.EXECUTE);
            int rate = type.fePerMb();
            int expectedMb = (cap + rate - 1) / rate;
            int fe = be.testConvertTick();
            // §3.8: con resto, los cuatro dan el tope ENTERO (antes la Divina a 24 FE/mB daba 48 de 64).
            helper.assertTrue(fe == cap, type + ": un tick debe dar el tope (" + cap + " FE) y dio " + fe);
            helper.assertTrue(be.tank().getFluidAmount() == 1000 - expectedMb,
                    type + ": debe gastar " + expectedMb + " mB");
            helper.setBlock(POS.above(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            helper.setBlock(POS, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        // El resto con un tipo que no divide el tope (24 FE/mB contra 64 FE/t): en 3 ticks, 192 FE por 8 mB exactos, sin
        // crear ni perder FE.
        int carry = 0, mb = 0, fe = 0;
        for (int i = 0; i < 3; i++) {
            var st = com.hmc.zenkai.feature.kichamber.KiConversion.step(64, 24, carry, 1000);
            carry = st.carry(); mb += st.mb(); fe += st.fe();
            helper.assertTrue(st.fe() == 64 && carry < 24, "Tick " + i + ": 64 FE y resto menor que un mB (" + st + ")");
        }
        helper.assertTrue(mb == 8 && fe == 192 && fe + carry == mb * 24, "8 mB = 192 FE: " + mb + " mB, " + fe + " FE, resto " + carry);
        // Sin hueco en el búfer no gasta nada ni pierde el resto.
        var full = com.hmc.zenkai.feature.kichamber.KiConversion.step(0, 24, 16, 1000);
        helper.assertTrue(full.mb() == 0 && full.fe() == 0 && full.carry() == 16, "Búfer lleno: nada");
        helper.succeed();
    }
}
