package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.KiTurretBlockEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.machine.HostileTargets;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Torreta de ki (0.7.2): dispara a un hostil a tiro y le hace daño, gasta fluido y FE, sin lente o sin fluido no dispara,
 * no ve a través de un muro y su disparo nunca cuenta jugadores ni mascotas como blanco.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KiTurretGameTests {
    private KiTurretGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);

    private static KiTurretBlockEntity turret(GameTestHelper helper, boolean lens, int mb) {
        helper.setBlock(POS, ModBlocks.KI_TURRET.get());
        KiTurretBlockEntity be = helper.getBlockEntity(POS);
        be.fillEnergyForTests(10_000);
        if (lens) be.items().setStackInSlot(KiTurretBlockEntity.SLOT_LENS, new ItemStack(ModItems.NAMEK_LENSES.get(KiEnergyType.SUPER).get()));
        // Lente Super con fluido Base: la tolerancia base siempre vale; el daño lo marca la lente, no el fluido.
        if (mb > 0) be.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), mb), IFluidHandler.FluidAction.EXECUTE);
        return be;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void shootsHostileAndPays(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 7));
        float hp = z.getHealth();
        int fe = be.energyStored();
        KiProjectileEntity shot = be.tryShoot(helper.getLevel());
        helper.assertTrue(shot != null && shot.isMachineShot(), "Dispara al zombi, marcado como disparo de máquina");
        helper.assertTrue(be.tank().getFluidAmount() == 1000 - KiTurretBlockEntity.MB_PER_SHOT, "Gasta 25 mB");
        helper.assertTrue(fe - be.energyStored() == 200 && be.fePerShot() == 200, "Gasta la FE de la lente Súper (200)");
        helper.succeedWhen(() -> helper.assertTrue(z.getHealth() < hp || !z.isAlive(), "El zombi recibe el golpe"));
    }

    /**
     * §3.8: el aspecto del cristal (propiedad lens) sigue a la ranura, y el daño se lee de la lente EN EL DISPARO:
     * cambiar la lente a mitad deja el siguiente disparo con el tier nuevo, sin tier viejo en caché.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void lensChangeUpdatesLookAndNextShot(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 7));
        BlockPos abs = helper.absolutePos(POS);
        KiTurretBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        helper.assertTrue(helper.getLevel().getBlockState(abs).getValue(com.hmc.zenkai.content.block.LensLook.PROPERTY)
                == com.hmc.zenkai.content.block.LensLook.SUPER, "Con lente Super el cristal se ve Super");
        KiProjectileEntity a = be.tryShoot(helper.getLevel());
        helper.assertTrue(a != null && a.damage() == com.hmc.zenkai.config.ServerConfig.turretDamage(KiEnergyType.SUPER.ordinal()),
                "El disparo con lente Super hace el daño Super");
        helper.assertTrue(a.rgb() == KiEnergyType.SUPER.lensRgb(), "El disparo lleva el color de la lente (no el cian fijo de antes)");
        be.items().setStackInSlot(KiTurretBlockEntity.SLOT_LENS, new ItemStack(ModItems.NAMEK_LENSES.get(KiEnergyType.DIVINE).get()));
        KiProjectileEntity b = be.tryShoot(helper.getLevel());
        helper.assertTrue(b != null && b.damage() == com.hmc.zenkai.config.ServerConfig.turretDamage(KiEnergyType.DIVINE.ordinal()),
                "Tras cambiar la lente, el siguiente disparo usa la Divina");
        KiTurretBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        helper.assertTrue(helper.getLevel().getBlockState(abs).getValue(com.hmc.zenkai.content.block.LensLook.PROPERTY)
                == com.hmc.zenkai.content.block.LensLook.DIVINE, "El cristal pasa a verse Divino");
        be.items().setStackInSlot(KiTurretBlockEntity.SLOT_LENS, ItemStack.EMPTY);
        KiTurretBlockEntity.serverTick(helper.getLevel(), abs, helper.getLevel().getBlockState(abs), be);
        helper.assertTrue(helper.getLevel().getBlockState(abs).getValue(com.hmc.zenkai.content.block.LensLook.PROPERTY)
                == com.hmc.zenkai.content.block.LensLook.NONE, "Sin lente, ahumado");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void noLensNoFluidNoSight(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, false, 1000);
        helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 7));
        helper.assertTrue(be.tryShoot(helper.getLevel()) == null, "Sin lente no dispara");
        be.items().setStackInSlot(KiTurretBlockEntity.SLOT_LENS, new ItemStack(ModItems.NAMEK_LENSES.get(KiEnergyType.BASE).get()));
        be.tank().drain(1000, IFluidHandler.FluidAction.EXECUTE);
        helper.assertTrue(be.tryShoot(helper.getLevel()) == null, "Sin fluido no dispara");
        be.tank().fill(new FluidStack(KiEnergyType.BASE.fluid().source().get(), 1000), IFluidHandler.FluidAction.EXECUTE);
        // Muro entre la torreta y el zombi: no hay tiro.
        for (int x = 0; x <= 3; x++) for (int y = 1; y <= 4; y++) helper.setBlock(new BlockPos(x, y, 4), Blocks.STONE);
        helper.assertTrue(be.tryShoot(helper.getLevel()) == null, "A través de un muro no dispara");
        helper.assertTrue(be.tank().getFluidAmount() == 1000, "Sin disparo no gasta");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void neverPlayersOrPets(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(1.5, 1, 5.5)));
        Wolf wolf = helper.spawnWithNoFreeWill(EntityType.WOLF, new BlockPos(2, 1, 5));
        wolf.tame(sp);
        helper.assertTrue(!HostileTargets.isHostile(sp) && !HostileTargets.isHostile(wolf), "Ni jugador ni lobo son hostiles");
        helper.assertTrue(KiProjectileEntity.isFriendly(sp) && KiProjectileEntity.isFriendly(wolf), "Los dos son «amigos» del disparo");
        Zombie z = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new BlockPos(1, 1, 7));
        helper.assertTrue(!KiProjectileEntity.isFriendly(z) && HostileTargets.isHostile(z), "El zombi sí es blanco");
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Con el jugador en medio sigue disparando al zombi");
        float wolfHp = wolf.getHealth(), spHp = sp.getHealth();
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(wolf.getHealth() >= wolfHp, "El lobo no recibe daño");
            helper.assertTrue(sp.getHealth() >= spHp, "El jugador no recibe daño");
            helper.succeed();
        });
    }
}
