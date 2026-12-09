package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.config.ServerConfig;
import com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity;
import com.hmc.zenkai.content.blockentity.RecoveryTankBlockEntity;
import com.hmc.zenkai.feature.chamber.ChamberFormation;
import com.hmc.zenkai.feature.chamber.ChamberPiece;
import com.hmc.zenkai.feature.chamber.LegacyChamberItems;
import com.hmc.zenkai.feature.player.PlayerStatsAttachment;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModFluids;
import com.hmc.zenkai.registry.ZenkaiDataAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * Cámaras multibloque (0.7.2), piezas 2 y 3 del plan: un ocupante por columna (cámara de contención y tanque de
 * recuperación), la columna libre más al fondo, la puerta que solo se cierra sola con la cámara llena, y la conversión
 * única de los ítems viejos (1 ítem = cámara entera) en 2 piezas.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ChamberOccupantsGameTests {
    private ChamberOccupantsGameTests() {}

    private static final BlockPos O = new BlockPos(2, 1, 2);

    /** Cámara de 2x2x2 con esquina mínima en O, formada al momento. */
    private static <T> T square(GameTestHelper h, Block block) {
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) h.setBlock(O.offset(x, y, z), block);
        ChamberFormation.build((ChamberPiece) h.getBlockEntity(O));
        @SuppressWarnings("unchecked") T be = (T) h.getBlockEntity(O);
        return be;
    }

    private static BlockPos columnOf(LivingEntity e) {
        return new BlockPos((int) Math.floor(e.getX()), (int) Math.floor(e.getY()), (int) Math.floor(e.getZ()));
    }

    private static void tick(GameTestHelper h, KiContainmentChamberBlockEntity be) {
        BlockPos abs = h.absolutePos(O);
        KiContainmentChamberBlockEntity.serverTick(h.getLevel(), abs, h.getLevel().getBlockState(abs), be);
    }

    /** Un zombi en el centro de la cámara (dentro de la planta, no en el umbral). */
    private static Zombie zombieInside(GameTestHelper h) {
        return ZenkaiGameTestHelpers.zombie(h, new Vec3(O.getX() + 1.0, O.getY(), O.getZ() + 1.0));
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void oneOccupantPerColumnFromTheBack(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        List<BlockPos> order = be.chamberGroup().columnsRearFirst();
        be.toggleDoor();
        Zombie first = zombieInside(h);
        be.testDetect();
        h.assertTrue(be.isOccupant(first), "El primero queda dentro");
        h.assertTrue(columnOf(first).equals(order.get(0)), "Y se sienta en la columna más al fondo: " + columnOf(first) + " vs " + order.get(0));
        h.assertTrue(be.isOpen(), "Con columnas libres la puerta sigue abierta");
        Zombie second = zombieInside(h);
        be.testDetect();
        h.assertTrue(be.isOccupant(second) && !columnOf(second).equals(columnOf(first)), "El segundo, en otra columna");
        h.assertTrue(be.chamberGroup().columnsRearFirst().indexOf(columnOf(second)) == 1, "La siguiente más al fondo");
        zombieInside(h);
        be.testDetect();
        zombieInside(h);
        be.testDetect();
        h.assertTrue(be.occupantCount() == 4, "Cuatro columnas, cuatro ocupantes: " + be.occupantCount());
        h.assertTrue(!be.isOpen(), "Llena, la puerta se cierra sola");
        Zombie fifth = zombieInside(h);
        be.testDetect();
        h.assertTrue(!be.isOccupant(fifth) && be.occupantCount() == 4, "No cabe un quinto");
        be.toggleDoor();
        h.assertTrue(be.isFree() && be.isOpen(), "El clic los suelta a todos y abre");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void whoFinishesLeavesAloneAndOpensTheDoor(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        Zombie a = zombieInside(h), b = zombieInside(h);
        h.assertTrue(!be.isOpen(), "Cerrada de serie");
        // Montaje directo de las dos sesiones (como hacen los demás tests de la cámara).
        h.assertTrue(be.testStartMob(a) && be.testStartMob(b), "Las dos sesiones arrancan");
        h.assertTrue(be.occupantCount() == 2 && be.isCharging(), "Dos cargando");
        a.setHealth(1f);
        be.testMobTick(a);
        h.assertTrue(!be.isOccupant(a) && be.isOccupant(b), "Sale solo el que terminó");
        h.assertTrue(be.isOpen(), "Y la puerta se abre para él");
        h.assertTrue(be.isCharging(), "El otro sigue cargando");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void twoOccupantsFillTheTankTwiceAsFast(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        Zombie a = zombieInside(h), b = zombieInside(h);
        a.setHealth(a.getMaxHealth());
        b.setHealth(b.getMaxHealth());
        be.testStartMob(a);
        for (int i = 0; i < 40; i++) be.testMobTick(a);
        int one = be.tank().getFluidAmount();
        be.release();                       // a se lleva su rebote: para la segunda vuelta, dos zombis nuevos
        be.tank().setFluid(FluidStack.EMPTY);
        Zombie c = zombieInside(h);
        be.testStartMob(b);
        be.testStartMob(c);
        for (int i = 0; i < 40; i++) { be.testMobTick(b); be.testMobTick(c); }
        int two = be.tank().getFluidAmount();
        h.assertTrue(one > 0 && Math.abs(two - 2 * one) <= 2, "Ritmo por ocupante sin cambios: " + one + " y " + two);
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void recoveryTankHealsSeveralAndChargesEach(GameTestHelper h) {
        RecoveryTankBlockEntity be = square(h, ModBlocks.RECOVERY_TANK.get());
        BlockPos abs = h.absolutePos(O);
        RecoveryTankBlockEntity.serverTick(h.getLevel(), abs, h.getBlockState(O), be);   // capacidades de la 2x2x2
        be.fillEnergyForTests(100_000);
        be.tank().fill(new FluidStack(ModFluids.HEALING_WATER.get(), 4000), IFluidHandler.FluidAction.EXECUTE);
        be.toggleDoor();   // abierta: con columnas libres no se cierra sola
        ServerPlayer[] ps = new ServerPlayer[2];
        for (int i = 0; i < 2; i++) {
            ps[i] = ZenkaiGameTestHelpers.raceChosenPlayer(h);
            PlayerStatsAttachment att = PlayerStatsAttachment.get(ps[i]);
            att.setBody(1);
            att.addStamina(-att.getStaminaMax());
            h.assertTrue(be.admit(ps[i]), "Entra el paciente " + i);
        }
        h.assertTrue(be.patientCount() == 2 && be.isOpen(), "Dos dentro y la puerta sigue abierta (quedan columnas)");
        h.assertTrue(columnOf(ps[0]).equals(be.chamberGroup().columnsRearFirst().get(0)), "El primero, al fondo");
        int fe0 = be.energyStored(), water0 = be.tank().getFluidAmount();
        for (int i = 0; i < 20; i++) RecoveryTankBlockEntity.serverTick(h.getLevel(), abs, h.getBlockState(O), be);
        int fe = fe0 - be.energyStored(), water = water0 - be.tank().getFluidAmount();
        h.assertTrue(fe == 2 * 20 * ServerConfig.recoveryTankFePerTick(), "FE por paciente: " + fe);
        h.assertTrue(water == 2 * ServerConfig.recoveryTankMbPerSecond(), "Agua por paciente: " + water);
        for (ServerPlayer p : ps) h.assertTrue(PlayerStatsAttachment.get(p).getBody() > 1, "Los dos se curan");
        h.succeed();
    }

    // ── Pieza 2: ítems viejos ────────────────────────────────────────────────

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void legacyItemsBecomeTwoPieces(GameTestHelper h) {
        ItemStack plain = new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 3);
        h.assertTrue(LegacyChamberItems.convert(plain).isEmpty() && plain.getCount() == 6, "3 cámaras viejas = 6 piezas");
        ItemStack big = new ItemStack(ModBlocks.RECOVERY_TANK.get(), 40);
        List<ItemStack> rest = LegacyChamberItems.convert(big);
        h.assertTrue(big.getCount() == 64 && rest.size() == 1 && rest.get(0).getCount() == 16, "Lo que no cabe sale aparte");
        ItemStack withState = new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        CompoundTag state = new CompoundTag();
        state.putBoolean("Convert", false);
        BlockItem.setBlockEntityData(withState, com.hmc.zenkai.registry.ModBlockEntities.KI_CONTAINMENT_CHAMBER.get(), state);
        List<ItemStack> second = LegacyChamberItems.convert(withState);
        h.assertTrue(withState.getCount() == 1 && second.size() == 1 && !second.get(0).has(DataComponents.BLOCK_ENTITY_DATA),
                "Con estado: el ítem se queda y suma una pieza SIN estado (el contenido no se duplica)");
        h.assertTrue(LegacyChamberItems.convert(new ItemStack(Blocks.STONE, 5)).isEmpty(), "Lo demás no se toca");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void playerAndChestAreConvertedOnce(GameTestHelper h) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        sp.setData(ZenkaiDataAttachments.CHAMBERS_MIGRATED.get(), false);
        sp.getInventory().clearContent();
        sp.getInventory().setItem(0, new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 2));
        sp.getEnderChestInventory().setItem(0, new ItemStack(ModBlocks.RECOVERY_TANK.get(), 1));
        LegacyChamberItems.migratePlayer(sp);
        h.assertTrue(sp.getInventory().getItem(0).getCount() == 4, "Inventario: 2 → 4");
        h.assertTrue(sp.getEnderChestInventory().getItem(0).getCount() == 2, "Cofre de Ender: 1 → 2");
        LegacyChamberItems.migratePlayer(sp);
        h.assertTrue(sp.getInventory().getItem(0).getCount() == 4, "Una sola vez por jugador");

        h.setBlock(new BlockPos(6, 1, 6), Blocks.CHEST);
        ChestBlockEntity chest = h.getBlockEntity(new BlockPos(6, 1, 6));
        chest.setItem(0, new ItemStack(ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 5));
        LegacyChamberItems.migrateContainer(h.getLevel(), h.absolutePos(new BlockPos(6, 1, 6)), chest);
        h.assertTrue(chest.getItem(0).getCount() == 10, "Cofre: 5 → 10");
        h.succeed();
    }

    // ── Pieza 4: ocupantes grandes ───────────────────────────────────────────

    /** Prisma de w x w x ht con esquina mínima en O, formado al momento. */
    private static <T> T prism(GameTestHelper h, Block block, int w, int ht) {
        for (int y = 0; y < ht; y++) for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) h.setBlock(O.offset(x, y, z), block);
        ChamberFormation.build((ChamberPiece) h.getBlockEntity(O));
        @SuppressWarnings("unchecked") T be = (T) h.getBlockEntity(O);
        return be;
    }

    private static <E extends net.minecraft.world.entity.Mob> E mobInside(GameTestHelper h, net.minecraft.world.entity.EntityType<E> type) {
        E m = h.spawnWithNoFreeWill(type, new Vec3(O.getX() + 1.0, O.getY(), O.getZ() + 1.0));
        m.setPersistenceRequired();
        return m;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bigMobTakesTheSquareItTreadsOn(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        be.toggleDoor();
        var horse = mobInside(h, net.minecraft.world.entity.EntityType.HORSE);
        h.assertTrue(com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(horse) == 2, "Un caballo pisa 2x2 columnas");
        be.testDetect();
        h.assertTrue(be.isOccupant(horse) && be.occupantCount() == 1, "Entra el caballo");
        BlockPos abs = h.absolutePos(O);
        h.assertTrue(Math.abs(horse.getX() - (abs.getX() + 1.0)) < 0.01 && Math.abs(horse.getZ() - (abs.getZ() + 1.0)) < 0.01,
                "Sentado en el centro de su cuadrado: " + horse.position());
        h.assertTrue(!be.isOpen(), "Ocupa las cuatro columnas: la puerta se cierra sola");
        Zombie z = zombieInside(h);
        be.testDetect();
        h.assertTrue(!be.isOccupant(z), "Ya no cabe nadie más");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bigMobNeedsAFreeHoleItsSize(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        be.toggleDoor();
        Zombie z = zombieInside(h);
        be.testDetect();
        h.assertTrue(be.isOccupant(z), "El zombi ocupa una columna");
        var horse = mobInside(h, net.minecraft.world.entity.EntityType.HORSE);
        be.testDetect();
        h.assertTrue(!be.isOccupant(horse) && be.isOpen(), "Con una columna ocupada no queda un hueco de 2x2: el caballo no entra");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tooTallStaysOutOfALowChamber(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        be.toggleDoor();
        var ender = mobInside(h, net.minecraft.world.entity.EntityType.ENDERMAN);
        be.testDetect();
        h.assertTrue(!be.isOccupant(ender), "Un enderman (2,9) no cabe en una cámara de 2 de alto");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void tallMobFitsATallerChamber(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 2, 3);
        be.toggleDoor();
        var ender = mobInside(h, net.minecraft.world.entity.EntityType.ENDERMAN);
        be.testDetect();
        h.assertTrue(be.isOccupant(ender), "En una de 3 de alto, sí");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void singleSquaresFollowTheRearFirstOrder(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = prism(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get(), 3, 2);
        var g = be.chamberGroup();
        java.util.Set<BlockPos> used = new java.util.HashSet<>();
        for (BlockPos expected : g.columnsRearFirst()) {
            List<BlockPos> sq = g.freeSquare(1, used::contains);
            h.assertTrue(sq != null && sq.size() == 1 && sq.get(0).equals(expected), "De uno en uno, el orden de siempre: " + sq + " vs " + expected);
            used.add(expected);
        }
        h.assertTrue(g.freeSquare(1, used::contains) == null, "Llena, nada");
        used.clear();
        List<BlockPos> two = g.freeSquare(2, used::contains);
        h.assertTrue(two != null && two.size() == 4 && two.contains(g.columnsRearFirst().get(0)),
                "Un hueco de 2x2 en la 3x3, pegado al fondo y con la columna central del fondo: " + two);
        h.assertTrue(g.freeSquare(4, used::contains) == null, "Más ancho que la cámara: ninguno");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bigFormHealsInATankThatFitsIt(GameTestHelper h) {
        RecoveryTankBlockEntity be = prism(h, ModBlocks.RECOVERY_TANK.get(), 3, 4);
        be.toggleDoor();
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment.get(sp).setBody(1);
        sp.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(2.0);
        sp.refreshDimensions();
        h.assertTrue(com.hmc.zenkai.feature.chamber.ChamberGroup.footprint(sp) == 2, "A escala 2 pisa 2x2: " + sp.getBbWidth());
        h.assertTrue(be.admit(sp), "Cabe en la 3x3x4 (3,6 de alto)");
        double fx = sp.getX() - Math.floor(sp.getX()), fz = sp.getZ() - Math.floor(sp.getZ());
        h.assertTrue(fx < 0.01 && fz < 0.01, "Sentado entre cuatro columnas: " + sp.position());
        ServerPlayer small = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment.get(small).setBody(1);
        h.assertTrue(be.admit(small) && be.patientCount() == 2, "Al lado cabe uno de tamaño normal");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void bigFormIsToldTheTankIsTooSmall(GameTestHelper h) {
        RecoveryTankBlockEntity be = square(h, ModBlocks.RECOVERY_TANK.get());
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment.get(sp).setBody(1);
        sp.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(2.0);
        sp.refreshDimensions();
        h.assertTrue("messages.zenkai.recovery_tank.too_big".equals(be.denyReason(sp)),
                "En la 2x2x2 no cabe (3,6 de alto): " + be.denyReason(sp));
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void occupantWhoOutgrowsHisSpotIsLetOut(GameTestHelper h) {
        KiContainmentChamberBlockEntity be = square(h, ModBlocks.KI_CONTAINMENT_CHAMBER.get());
        be.toggleDoor();
        Zombie z = zombieInside(h);
        be.testDetect();
        h.assertTrue(be.isOccupant(z) && be.isOpen(), "Entra en una columna (quedan libres: la puerta sigue abierta)");
        be.toggleDoor();                    // con gente dentro el clic suelta: lo metemos otra vez con la puerta cerrada
        h.assertTrue(be.testStartMob(z), "Sesión de nuevo");
        z.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(2.0);
        z.refreshDimensions();
        tick(h, be);
        h.assertTrue(!be.isOccupant(z) && be.isOpen(), "Creció (pisa 2x2 y mide 3,9): sale y la puerta se abre");
        h.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void patientWhoOutgrowsHisSpotIsLetOut(GameTestHelper h) {
        RecoveryTankBlockEntity be = square(h, ModBlocks.RECOVERY_TANK.get());
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(h);
        PlayerStatsAttachment.get(sp).setBody(1);
        h.assertTrue(be.admit(sp), "Entra de tamaño normal");
        sp.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SCALE).setBaseValue(2.0);
        sp.refreshDimensions();
        be.testTickPatients();
        h.assertTrue(be.patientCount() == 0 && be.isOpen(), "Se transformó en grande: sale y la puerta se abre");
        h.succeed();
    }
}
