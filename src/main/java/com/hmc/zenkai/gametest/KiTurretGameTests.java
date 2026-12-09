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
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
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
        ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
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
        ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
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
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        helper.assertTrue(!KiProjectileEntity.isFriendly(z) && HostileTargets.isHostile(z), "El zombi sí es blanco");
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Con el jugador en medio sigue disparando al zombi");
        float wolfHp = wolf.getHealth(), spHp = sp.getHealth();
        helper.runAfterDelay(30, () -> {
            helper.assertTrue(wolf.getHealth() >= wolfHp, "El lobo no recibe daño");
            helper.assertTrue(sp.getHealth() >= spHp, "El jugador no recibe daño");
            helper.succeed();
        });
    }

    /** Con dueño conectado la muerte es «de jugador» (XP) y el disparo sigue sin causante; sin TP para el dueño. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void ownerGetsKillCreditNotTraining(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.5)));
        be.machineLock().claim(sp);
        int tp = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp).getTP();
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        z.setHealth(1f);
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Dispara");
        helper.succeedWhen(() -> {
            helper.assertTrue(!z.isAlive(), "El zombi muere");
            helper.assertTrue(z.getKillCredit() == sp, "La muerte cuenta como del dueño");
            helper.assertTrue(z.getLastDamageSource() == null || z.getLastDamageSource().getEntity() == null,
                    "El disparo no lleva causante");
            helper.assertTrue(!helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.ExperienceOrb.class,
                    z.getBoundingBox().inflate(6)).isEmpty(), "Suelta XP");
            helper.assertTrue(com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp).getTP() == tp, "Sin TP");
        });
    }

    /** Sin dueño, o con el dueño desconectado, no hay crédito. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void offlineOwnerGivesNoCredit(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        be.machineLock().setOwnerForTests(java.util.UUID.randomUUID(), "nadie");
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        z.setHealth(1f);
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Dispara igual");
        helper.succeedWhen(() -> {
            helper.assertTrue(!z.isAlive(), "El zombi muere");
            helper.assertTrue(z.getKillCredit() == null, "Sin crédito de jugador");
        });
    }

    /** El daño sigue al poder del dueño, nunca por debajo del suelo de la lente, y se conserva si se va. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void damageFollowsOwnerPower(GameTestHelper helper) {
        int t = KiEnergyType.SUPER.ordinal();
        double floor = com.hmc.zenkai.config.ServerConfig.turretDamage(t);
        helper.assertTrue(KiTurretBlockEntity.shotDamage(t, 0) == floor, "Sin poder, el suelo de la lente");
        helper.assertTrue(KiTurretBlockEntity.shotDamage(t, 1) == floor, "Dueño débil, el suelo");
        double strong = com.hmc.zenkai.config.ServerConfig.turretPowerShare(t) * com.hmc.zenkai.feature.technique.KiCombatServer
                .shotDamage(100_000, com.hmc.zenkai.feature.technique.KiTechniqueType.BLAST, 1, 1.0);
        helper.assertTrue(strong > floor && KiTurretBlockEntity.shotDamage(t, 100_000) == strong, "Dueño fuerte, su fracción");

        KiTurretBlockEntity be = turret(helper, true, 1000);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.5)));
        be.machineLock().claim(sp);
        be.refreshOwnerPower(helper.getLevel());
        double near = be.currentDamage();
        helper.assertTrue(near == KiTurretBlockEntity.shotDamage(t, KiTurretBlockEntity.peakKiPower(sp)),
                "Lee el poder del dueño cercano");
        sp.setPos(sp.getX() + 500, sp.getY(), sp.getZ());
        be.refreshOwnerPower(helper.getLevel());
        helper.assertTrue(be.currentDamage() == near, "Lejos, conserva la última lectura");
        helper.succeed();
    }

    /**
     * El poder que cuenta es el de la mejor forma desbloqueada: suprimirse, las pesas o ir sin transformar no lo bajan,
     * comprar una forma lo sube, y un recién creado (de cualquier raza) no tiene ninguna «gratis».
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void ownerPowerIsPeakForm(GameTestHelper helper) {
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var att = com.hmc.zenkai.feature.player.PlayerStatsAttachment.get(sp);
        for (com.hmc.zenkai.feature.Race race : com.hmc.zenkai.feature.Race.values()) {
            att.setRace(race);
            double free = com.hmc.zenkai.feature.forms.PeakForm.statPercent(sp);
            helper.assertTrue(free == 0, race + " recién creado tiene una forma gratis: " + free);
        }
        att.setRace(com.hmc.zenkai.feature.Race.SAIYAN);
        double base = KiTurretBlockEntity.peakKiPower(sp);
        att.setStatMultiplier(0.1);
        att.setWeightFactor(0.5);
        helper.assertTrue(KiTurretBlockEntity.peakKiPower(sp) == base, "Ni el estado actual ni las pesas lo bajan");
        com.hmc.zenkai.feature.skilltree.FormAccess.grantChain(att, 1, false);
        double ssj = com.hmc.zenkai.feature.forms.PeakForm.statPercent(sp);
        helper.assertTrue(ssj > 0 && KiTurretBlockEntity.peakKiPower(sp) > base, "Desbloquear una forma lo sube sin llevarla puesta");
        helper.succeed();
    }

    private static void put(KiTurretBlockEntity be, int slot, net.minecraft.world.item.Item item, int count) {
        be.items().setStackInSlot(slot, new ItemStack(item, count));
    }

    /** Sin el Módulo las mejoras puestas no hacen nada; con él, alcance, almacén y ajustes cuentan. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void upgradesNeedTheModule(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        put(be, KiTurretBlockEntity.SLOT_RANGE, ModItems.TURRET_RANGE_UPGRADE.get(), 2);
        put(be, KiTurretBlockEntity.SLOT_LOOT_STORAGE, ModItems.TURRET_STORAGE_UPGRADE.get(), 2);
        put(be, KiTurretBlockEntity.SLOT_CRIT, ModItems.TURRET_CRIT_UPGRADE.get(), 4);
        be.cycleRedstone();
        helper.assertTrue(be.range() == KiTurretBlockEntity.RANGE && be.lootCapacity() == 9 && be.critChance() == 0
                && be.redstoneMode() == KiTurretBlockEntity.REDSTONE_IGNORE, "Sin Módulo, nada cuenta");
        put(be, KiTurretBlockEntity.SLOT_MODULE, ModItems.TURRET_MODULE.get(), 1);
        helper.assertTrue(be.range() == 32 && be.lootCapacity() == 27 && Math.abs(be.critChance() - 0.2) < 1e-9, "Con Módulo");
        ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        helper.assertTrue(be.redstoneMode() == KiTurretBlockEntity.REDSTONE_WITH_SIGNAL && be.tryShoot(helper.getLevel()) == null,
                "«Con señal» y sin señal: no dispara");
        helper.setBlock(POS.east(), Blocks.REDSTONE_BLOCK);
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Con señal dispara");
        helper.assertTrue(be.comparatorSignal() > 0, "El comparador marca el fluido");
        helper.succeed();
    }

    /** Con recolección, el botín y la XP de sus muertes se quedan en la torreta; por tuberías solo se saca. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void collectorStoresLootAndXp(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(3.5, 1, 1.5)));
        be.machineLock().claim(sp);
        put(be, KiTurretBlockEntity.SLOT_MODULE, ModItems.TURRET_MODULE.get(), 1);
        put(be, KiTurretBlockEntity.SLOT_COLLECTOR, ModItems.TURRET_COLLECTOR_UPGRADE.get(), 1);
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        z.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(net.minecraft.world.item.Items.DIAMOND));
        z.setDropChance(net.minecraft.world.entity.EquipmentSlot.MAINHAND, 2f);
        z.setHealth(1f);
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Dispara");
        helper.succeedWhen(() -> {
            helper.assertTrue(!z.isAlive(), "Muere");
            boolean diamond = false;
            var loot = be.lootHandler();
            for (int i = 0; i < loot.getSlots(); i++) diamond |= loot.getStackInSlot(i).is(net.minecraft.world.item.Items.DIAMOND);
            helper.assertTrue(diamond, "El diamante está en el almacén");
            helper.assertTrue(be.storedXp() > 0, "La XP está guardada");
            helper.assertTrue(!loot.insertItem(0, new ItemStack(net.minecraft.world.item.Items.STICK), true).isEmpty(),
                    "No se puede meter nada");
            int xp = sp.totalExperience;
            be.claimXp(sp);
            helper.assertTrue(sp.totalExperience > xp && be.storedXp() == 0, "El dueño la cobra");
        });
    }

    /** Solo el dueño cobra la XP. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void onlyOwnerClaimsXp(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 0);
        be.machineLock().setOwnerForTests(java.util.UUID.randomUUID(), "otro");
        be.storeXp(50);
        be.claimXp(ZenkaiGameTestHelpers.raceChosenPlayer(helper));
        helper.assertTrue(be.storedXp() == 50, "Un extraño no la cobra");
        helper.succeed();
    }

    /** Prioridad «menos vida» frente a «cercano», y el disparo múltiple paga dos veces. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void priorityAndMultishot(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        put(be, KiTurretBlockEntity.SLOT_MODULE, ModItems.TURRET_MODULE.get(), 1);
        Zombie near = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 4));
        Zombie hurt = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(4, 1, 6));
        hurt.setHealth(3f);
        helper.assertTrue(be.findTarget(helper.getLevel()) == near, "Cercano primero");
        be.cyclePriority();
        be.cyclePriority();
        helper.assertTrue(be.findTarget(helper.getLevel()) == hurt, "Menos vida primero");
        put(be, KiTurretBlockEntity.SLOT_MULTISHOT, ModItems.TURRET_MULTISHOT_UPGRADE.get(), 1);
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Dispara");
        helper.assertTrue(be.tank().getFluidAmount() == 1000 - 2 * KiTurretBlockEntity.MB_PER_SHOT, "Paga los dos disparos");
        helper.succeed();
    }

    /** El saqueo del Módulo no multiplica lo que el mob llevaba encima: un zombi que recoge una pila la devolvía con más. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void lootingNeverCopiesCarriedItems(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        put(be, KiTurretBlockEntity.SLOT_MODULE, ModItems.TURRET_MODULE.get(), 1);
        put(be, KiTurretBlockEntity.SLOT_COLLECTOR, ModItems.TURRET_COLLECTOR_UPGRADE.get(), 1);
        put(be, KiTurretBlockEntity.SLOT_LOOTING, ModItems.TURRET_LOOTING_UPGRADE.get(), 3);
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        // Cuatro ranuras: con el fallo, que las cuatro sacaran +0 por azar era 1 de 256.
        var slots = new net.minecraft.world.entity.EquipmentSlot[] { net.minecraft.world.entity.EquipmentSlot.MAINHAND,
                net.minecraft.world.entity.EquipmentSlot.OFFHAND, net.minecraft.world.entity.EquipmentSlot.FEET,
                net.minecraft.world.entity.EquipmentSlot.LEGS };
        var carried = new net.minecraft.world.item.Item[] { net.minecraft.world.item.Items.DIAMOND,
                net.minecraft.world.item.Items.EMERALD, net.minecraft.world.item.Items.GOLD_INGOT,
                net.minecraft.world.item.Items.LAPIS_LAZULI };
        for (int i = 0; i < slots.length; i++) {
            z.setItemSlot(slots[i], new ItemStack(carried[i], 10));
            z.setDropChance(slots[i], 2f);
        }
        z.setHealth(1f);
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Dispara");
        helper.succeedWhen(() -> {
            helper.assertTrue(!z.isAlive(), "Muere");
            var loot = be.lootHandler();
            for (var item : carried) {
                int n = 0;
                for (int i = 0; i < loot.getSlots(); i++) if (loot.getStackInSlot(i).is(item)) n += loot.getStackInSlot(i).getCount();
                helper.assertTrue(n == 10, "Lo que llevaba encima sale tal cual: " + item + " x" + n);
            }
        });
    }

    /**
     * El disparo de máquina solo golpea lo que la torreta atacaría: ni objetos (un cristal del End explotaba y hería a quien
     * estuviera cerca) ni aldeanos ni animales. Una parte del dragón sí, o la torreta no podría con él.
     */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty")
    public static void machineShotsOnlyHitHostiles(GameTestHelper helper) {
        var level = helper.getLevel();
        KiProjectileEntity shot = new KiProjectileEntity(com.hmc.zenkai.registry.ModEntities.KI_PROJECTILE.get(), level);
        for (var type : new EntityType<?>[] { EntityType.END_CRYSTAL, EntityType.BOAT, EntityType.ARMOR_STAND,
                EntityType.VILLAGER, EntityType.COW, EntityType.IRON_GOLEM }) {
            helper.assertTrue(!shot.machineMayHit(type.create(level)), "No golpea: " + type);
        }
        helper.assertTrue(shot.machineMayHit(EntityType.ENDER_DRAGON.create(level).getSubEntities()[0]), "Una parte del dragón sí");
        helper.assertTrue(shot.machineMayHit(EntityType.ZOMBIE.create(level)), "Un zombi sí");
        helper.succeed();
    }

    /** El disparo atraviesa a un aldeano que se cruza y llega al zombi de detrás, sin herirlo tampoco con el área. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", timeoutTicks = 100)
    public static void villagerInTheWayIsSpared(GameTestHelper helper) {
        KiTurretBlockEntity be = turret(helper, true, 1000);
        var villager = helper.spawnWithNoFreeWill(EntityType.VILLAGER, new BlockPos(1, 1, 5));
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(1, 1, 7));
        float villagerHp = villager.getHealth(), zombieHp = z.getHealth();
        // El aldeano está justo en la línea, y no tapa la visión (solo la tapan los bloques).
        helper.assertTrue(be.tryShoot(helper.getLevel()) != null, "Dispara");
        helper.succeedWhen(() -> {
            helper.assertTrue(z.getHealth() < zombieHp || !z.isAlive(), "El golpe llega al zombi");
            helper.assertTrue(villager.getHealth() >= villagerHp, "El aldeano no recibe daño");
        });
    }
}
