package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Las máquinas conservan su estado al romperse: nada suelto, nada duplicado, y vuelve al colocarlas. */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MachineStateGameTests {
    private MachineStateGameTests() {}

    private static final BlockPos AT = new BlockPos(2, 2, 2);

    private static ServerPlayer player(GameTestHelper helper, GameType mode) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ZenkaiGameTestHelpers.gameType(sp, mode);
        sp.setPos(helper.absoluteVec(new Vec3(2.5, 2, 0.5)));
        // Las máquinas piden pico: a mano no se obtienen (y el contenido sale suelto).
        sp.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(net.minecraft.world.item.Items.NETHERITE_PICKAXE));
        return sp;
    }

    private static KiTurretBlockEntity loadedTurret(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.KI_TURRET.get());
        KiTurretBlockEntity be = helper.getBlockEntity(AT);
        be.items().setStackInSlot(KiTurretBlockEntity.SLOT_MODULE, new ItemStack(ModItems.TURRET_MODULE.get()));
        be.items().setStackInSlot(KiTurretBlockEntity.SLOT_RANGE, new ItemStack(ModItems.TURRET_RANGE_UPGRADE.get(), 2));
        be.fillEnergyForTests(1234);
        be.storeXp(50);
        be.cyclePriority();
        return be;
    }

    private static List<ItemEntity> drops(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(helper.absolutePos(AT)).inflate(4));
    }

    private static void clear(GameTestHelper helper) {
        drops(helper).forEach(ItemEntity::discard);
    }

    /** No dejar máquinas en pie: una torreta cargada dispara a los zombis de las pruebas vecinas. */
    private static void done(GameTestHelper helper) {
        helper.setBlock(AT, net.minecraft.world.level.block.Blocks.AIR);
        helper.setBlock(AT.above(), net.minecraft.world.level.block.Blocks.AIR);
        clear(helper);
        helper.succeed();
    }

    private static ItemStack onlyDrop(GameTestHelper helper, Block block) {
        List<ItemEntity> found = drops(helper);
        helper.assertTrue(found.size() == 1, "Solo sale el ítem de " + block + "; salieron " + found.stream().map(e -> e.getItem().toString() + " " + e.getItem().getComponentsPatch()).toList());
        ItemStack stack = found.getFirst().getItem();
        helper.assertTrue(stack.is(block.asItem()), "Es la máquina");
        return stack;
    }

    private static void checkRestored(GameTestHelper helper, ServerPlayer sp, ItemStack stack) {
        helper.assertTrue(stack.has(DataComponents.BLOCK_ENTITY_DATA) && stack.getMaxStackSize() == 1, "Lleva estado y no apila");
        clear(helper);
        sp.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
        BlockPos floor = helper.absolutePos(AT.below());
        helper.getLevel().setBlock(floor, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        ((BlockItem) stack.getItem()).place(new BlockPlaceContext(sp, InteractionHand.MAIN_HAND, sp.getMainHandItem(),
                new BlockHitResult(Vec3.atCenterOf(floor), Direction.UP, floor, false)));
        KiTurretBlockEntity be = helper.getBlockEntity(AT);
        helper.assertTrue(be.items().getStackInSlot(KiTurretBlockEntity.SLOT_RANGE).getCount() == 2, "Vuelven las mejoras");
        helper.assertTrue(be.energyStored() == 1234 && be.storedXp() == 50, "Vuelven la FE y la XP");
        helper.assertTrue(be.priority() == KiTurretBlockEntity.PRIORITY_STRONGEST, "Vuelve el ajuste");
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void survivalBreakKeepsState(GameTestHelper helper) {
        ServerPlayer sp = player(helper, GameType.SURVIVAL);
        loadedTurret(helper);
        clear(helper);
        sp.gameMode.destroyBlock(helper.absolutePos(AT));
        ItemStack stack = onlyDrop(helper, ModBlocks.KI_TURRET.get());
        checkRestored(helper, sp, stack);
        done(helper);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void creativeBreakDoesNotDropTheMachine(GameTestHelper helper) {
        // En creativo romper NO devuelve el bloque (pedido del usuario 2026-12-10: antes se soltaba como una caja de
        // shulker y se veía como un fallo). El contenido sale suelto, como el de un cofre: no se pierde.
        ServerPlayer sp = player(helper, GameType.CREATIVE);
        loadedTurret(helper);
        clear(helper);
        sp.gameMode.destroyBlock(helper.absolutePos(AT));
        helper.assertTrue(drops(helper).stream().noneMatch(e -> e.getItem().is(ModBlocks.KI_TURRET.get().asItem())),
                "En creativo no cae la máquina");
        helper.assertTrue(drops(helper).stream().anyMatch(e -> e.getItem().is(ModItems.TURRET_RANGE_UPGRADE.get())),
                "En creativo el contenido sale suelto");
        done(helper);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void destroyWithDropsKeepsState(GameTestHelper helper) {
        loadedTurret(helper);
        clear(helper);
        helper.getLevel().destroyBlock(helper.absolutePos(AT), true);
        ItemStack stack = onlyDrop(helper, ModBlocks.KI_TURRET.get());
        helper.assertTrue(stack.has(DataComponents.BLOCK_ENTITY_DATA), "Taladros y compañía también la conservan");
        done(helper);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void removalWithoutDropSpillsContents(GameTestHelper helper) {
        loadedTurret(helper);
        clear(helper);
        helper.getLevel().destroyBlock(helper.absolutePos(AT), false);
        helper.assertTrue(drops(helper).stream().anyMatch(e -> e.getItem().is(ModItems.TURRET_RANGE_UPGRADE.get())),
                "Sin ítem de la máquina, el contenido sale suelto: no se pierde");
        done(helper);
    }

    /**
     * Rota por una explosión: las mejoras salen por un solo camino, dentro del ítem o sueltas. Se golpea solo este bloque
     * (una explosión de verdad alcanzaría a las pruebas vecinas), con y sin desgaste del botín.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void explosionKeepsOrSpillsNeverBoth(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos abs = helper.absolutePos(AT);
        for (var kind : new net.minecraft.world.level.Explosion.BlockInteraction[] {
                net.minecraft.world.level.Explosion.BlockInteraction.DESTROY,
                net.minecraft.world.level.Explosion.BlockInteraction.DESTROY_WITH_DECAY }) {
            for (int attempt = 0; attempt < 8; attempt++) {
                loadedTurret(helper);
                clear(helper);
                var boom = new net.minecraft.world.level.Explosion(level, null, abs.getX() + 0.5, abs.getY() + 0.5,
                        abs.getZ() + 0.5, 4f, false, kind);
                level.getBlockState(abs).onExplosionHit(level, abs, boom, (stack, at) -> Block.popResource(level, at, stack));
                int loose = 0, inside = 0;
                for (ItemEntity e : drops(helper)) {
                    ItemStack stack = e.getItem();
                    if (stack.is(ModItems.TURRET_RANGE_UPGRADE.get())) loose += stack.getCount();
                    else if (stack.is(ModBlocks.KI_TURRET.get().asItem()) && stack.has(DataComponents.BLOCK_ENTITY_DATA)) inside++;
                }
                helper.assertTrue((inside == 1 && loose == 0) || (inside == 0 && loose == 2),
                        kind + ": dentro=" + inside + " sueltas=" + loose);
            }
        }
        done(helper);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void handBreakSpillsContents(GameTestHelper helper) {
        ServerPlayer sp = player(helper, GameType.SURVIVAL);
        sp.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        loadedTurret(helper);
        clear(helper);
        sp.gameMode.destroyBlock(helper.absolutePos(AT));
        helper.assertTrue(drops(helper).stream().anyMatch(e -> e.getItem().is(ModItems.TURRET_RANGE_UPGRADE.get())),
                "Sin pico no hay máquina, pero las mejoras no se pierden");
        done(helper);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void pristineMachineStillStacks(GameTestHelper helper) {
        ServerPlayer sp = player(helper, GameType.SURVIVAL);
        for (Block block : new Block[]{ModBlocks.KI_TURRET.get(), ModBlocks.BARRIER_GENERATOR.get(),
                ModBlocks.ENERGY_GENERATOR.get(), ModBlocks.CRUSHER.get(), ModBlocks.GRAVITY_CHAMBER.get(),
                ModBlocks.SCOUTER_BENCH.get(), ModBlocks.TRANSMISSION_BEACON.get()}) {
            helper.setBlock(AT, block);
            helper.getBlockEntity(AT);
            clear(helper);
            sp.gameMode.destroyBlock(helper.absolutePos(AT));
            ItemStack stack = onlyDrop(helper, block);
            helper.assertTrue(!stack.has(DataComponents.BLOCK_ENTITY_DATA), "Sin usar no guarda nada: " + block);
        }
        done(helper);
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void generatorKeepsFuel(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.ENERGY_GENERATOR.get());
        var slots = helper.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK,
                helper.absolutePos(AT), null);
        helper.assertTrue(slots != null, "El generador expone sus ranuras");
        for (int i = 0; i < slots.getSlots(); i++) {
            if (slots.insertItem(i, new ItemStack(net.minecraft.world.item.Items.COAL, 8), false).getCount() < 8) break;
        }
        clear(helper);
        helper.getLevel().destroyBlock(helper.absolutePos(AT), true);
        helper.assertTrue(onlyDrop(helper, ModBlocks.ENERGY_GENERATOR.get()).has(DataComponents.BLOCK_ENTITY_DATA),
                "El carbón va dentro");
        done(helper);
    }

    /**
     * Cámaras multibloque (0.7.2): la pieza rota de una cámara formada sale LIMPIA y apila aunque tenga ajustes (aquí, el
     * modo del candado): solo viaja con estado la que guarda fluido o FE, y la de una cámara formada cede su parte a otra
     * pieza (pedido del usuario 2026-12-10). En creativo no cae nada. Y el Motor de Ki.
     */
    /**
     * Una 2x2x2 con ki rota pieza a pieza: el contenido entero acaba en UNA sola pieza, así que salen siete ítems limpios
     * (apilan) y uno con estado que lleva los 4000 mB (decisión del usuario 2026-12-10; antes cada superviviente guardaba
     * su parte y solo apilaba una).
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void brokenChamberKeepsContentInOnePiece(GameTestHelper helper) {
        ServerPlayer sp = player(helper, GameType.SURVIVAL);
        Block block = ModBlocks.KI_CONTAINMENT_CHAMBER.get();
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) helper.setBlock(AT.offset(x, y, z), block);
        var leader = (com.hmc.zenkai.content.blockentity.KiContainmentChamberBlockEntity) helper.getBlockEntity(AT);
        com.hmc.zenkai.feature.chamber.ChamberFormation.build(leader);
        helper.assertTrue(leader.isChamberLeader(), "La 2x2x2 se forma");
        leader.tank().setFluid(new net.neoforged.neoforge.fluids.FluidStack(
                com.hmc.zenkai.feature.kichamber.KiEnergyType.BASE.fluid().source().get(), 4000));
        clear(helper);
        for (int y = 1; y >= 0; y--) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            sp.gameMode.destroyBlock(helper.absolutePos(AT.offset(x, y, z)));
        }
        int clean = 0, withState = 0, mb = 0;
        for (ItemEntity e : drops(helper)) {
            ItemStack s = e.getItem();
            if (!s.is(block.asItem())) continue;
            if (s.has(DataComponents.BLOCK_ENTITY_DATA)) {
                withState += s.getCount();
                var tag = s.get(DataComponents.BLOCK_ENTITY_DATA).copyTag();
                mb += tag.getCompound("Tank").getCompound("Fluid").getInt("amount");   // FluidTank#writeToNBT
            } else {
                clean += s.getCount();
            }
        }
        helper.assertTrue(withState == 1 && clean == 7, "Una pieza con estado y siete limpias: con=" + withState + " limpias=" + clean);
        helper.assertTrue(mb == 4000, "El ki entero va en esa pieza: " + mb + " mB");
        clear(helper);
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void chamberPiecesStackAndMotorKeepsState(GameTestHelper helper) {
        ServerPlayer sp = player(helper, GameType.SURVIVAL);
        for (Block block : new Block[]{ModBlocks.RECOVERY_TANK.get(), ModBlocks.KI_CONTAINMENT_CHAMBER.get()}) {
            for (GameType mode : new GameType[]{GameType.SURVIVAL, GameType.CREATIVE}) {
                ZenkaiGameTestHelpers.gameType(sp, mode);
                helper.setBlock(AT, net.minecraft.world.level.block.Blocks.AIR);
                helper.setBlock(AT.above(), net.minecraft.world.level.block.Blocks.AIR);
                BlockPos abs = helper.absolutePos(AT);
                ZenkaiGameTestHelpers.chamber(helper, block, AT);
                var be = (com.hmc.zenkai.content.blockentity.LockableMachine) helper.getLevel().getBlockEntity(abs.above());
                helper.assertTrue(be != null, "Cada pieza tiene block entity: " + block);
                be.machineLock().setOwnerForTests(sp.getUUID(), "yo");
                be.machineLock().setMode(com.hmc.zenkai.content.blockentity.MachineLock.Mode.PARTY);
                clear(helper);
                sp.gameMode.destroyBlock(abs.above());
                if (mode == GameType.CREATIVE) {
                    helper.assertTrue(drops(helper).stream().noneMatch(e -> e.getItem().is(block.asItem())),
                            "En creativo no cae la pieza: " + block);
                } else {
                    helper.assertTrue(!onlyDrop(helper, block).has(DataComponents.BLOCK_ENTITY_DATA),
                            "La pieza rota sale limpia y apila: " + block);
                }
            }
        }
        ZenkaiGameTestHelpers.gameType(sp, GameType.SURVIVAL);
        if (com.hmc.zenkai.compat.create.KiMotorFactory.loaded()) {
            for (boolean charged : new boolean[]{false, true}) {
                helper.setBlock(AT.above(), net.minecraft.world.level.block.Blocks.AIR);
                helper.setBlock(AT, ModBlocks.KI_MOTOR.get());
                var abs = helper.absolutePos(AT);
                if (charged) {
                    var e = helper.getLevel().getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, abs, null);
                    helper.assertTrue(e != null && e.receiveEnergy(500, false) > 0, "El motor acepta FE");
                }
                clear(helper);
                sp.gameMode.destroyBlock(abs);
                helper.assertTrue(onlyDrop(helper, ModBlocks.KI_MOTOR.get()).has(DataComponents.BLOCK_ENTITY_DATA) == charged,
                        "El motor guarda estado solo si tiene algo: cargado=" + charged);
            }
        }
        done(helper);
    }
}
