package com.hmc.zenkai.gametest;

import com.hmc.zenkai.Zenkai;
import com.hmc.zenkai.content.blockentity.BarrierGeneratorBlockEntity;
import com.hmc.zenkai.content.blockentity.SaibamanNestBlockEntity;
import com.hmc.zenkai.content.entity.technique.KiProjectileEntity;
import com.hmc.zenkai.feature.barrier.BarrierFields;
import com.hmc.zenkai.feature.kichamber.KiEnergyType;
import com.hmc.zenkai.feature.technique.KiTechniqueType;
import com.hmc.zenkai.feature.technique.TechniqueEffect;
import com.hmc.zenkai.registry.ModBlocks;
import com.hmc.zenkai.registry.ModEntities;
import com.hmc.zenkai.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Generador de barrera (0.7.2): frena spawns hostiles y el nido, empuja hostiles (no jugadores), los proyectiles de ki de
 * fuera chocan y restan integridad y los de dentro salen, y a 0 cae y vuelve tras la espera. Lote propio: la cúpula
 * (12 bloques) alcanzaría a los tests vecinos.
 */
@GameTestHolder(Zenkai.MOD_ID)
@PrefixGameTestTemplate(false)
public final class BarrierGeneratorGameTests {
    private BarrierGeneratorGameTests() {}

    private static final BlockPos POS = new BlockPos(1, 1, 1);
    private static final String BATCH = "zenkai_barrier";

    private static BarrierGeneratorBlockEntity barrier(GameTestHelper helper) {
        helper.setBlock(POS, ModBlocks.BARRIER_GENERATOR.get());
        BarrierGeneratorBlockEntity be = helper.getBlockEntity(POS);
        be.fillEnergyForTests(100_000);
        be.items().setStackInSlot(BarrierGeneratorBlockEntity.SLOT_LENS, new ItemStack(ModItems.NAMEK_LENSES.get(KiEnergyType.BASE).get()));
        tick(helper, be);
        return be;
    }

    private static void tick(GameTestHelper helper, BarrierGeneratorBlockEntity be) {
        BarrierGeneratorBlockEntity.serverTick(helper.getLevel(), be.getBlockPos(), be.getBlockState(), be);
    }

    private static KiProjectileEntity shot(ServerLevel sl, Vec3 at, Vec3 dir, double damage) {
        KiProjectileEntity p = new KiProjectileEntity(ModEntities.KI_PROJECTILE.get(), sl);
        p.configure(null, KiTechniqueType.BLAST, 0xFFFFFF, 1, damage, 60, TechniqueEffect.NONE);
        p.setPos(at.x, at.y, at.z);
        p.setDeltaMovement(dir.normalize().scale(KiTechniqueType.BLAST.speed()));
        sl.addFreshEntity(p);
        return p;
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void blocksSpawnsAndNest(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        ServerLevel sl = helper.getLevel();
        helper.assertTrue(be.isActive() && BarrierFields.isActive(sl, be.getBlockPos()), "Cúpula en pie");
        Vec3 in = helper.absoluteVec(new Vec3(4.5, 1, 4.5)), out = in.add(0, 200, 0);   // arriba: a los lados hay cúpulas de otros tests
        Zombie z = EntityType.ZOMBIE.create(sl);
        Cow cow = EntityType.COW.create(sl);
        helper.assertTrue(BarrierFields.blocksSpawn(sl, z, MobSpawnType.NATURAL, in.x, in.y, in.z), "Zombi natural dentro: frenado");
        helper.assertTrue(!BarrierFields.blocksSpawn(sl, z, MobSpawnType.NATURAL, out.x, out.y, out.z), "Fuera: libre");
        helper.assertTrue(!BarrierFields.blocksSpawn(sl, z, MobSpawnType.SPAWN_EGG, in.x, in.y, in.z), "Huevo: libre");
        helper.assertTrue(!BarrierFields.blocksSpawn(sl, cow, MobSpawnType.NATURAL, in.x, in.y, in.z), "Vaca: libre");

        helper.setBlock(new BlockPos(4, 1, 4), ModBlocks.SAIBAMAN_NEST.get());
        SaibamanNestBlockEntity nest = helper.getBlockEntity(new BlockPos(4, 1, 4));
        helper.assertTrue(!nest.hatch(sl), "El nido no brota dentro");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void pushesHostilesNotPlayers(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(4, 1, 1));
        ServerPlayer sp = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        sp.setPos(helper.absoluteVec(new Vec3(1.5, 1, 4.5)));
        sp.setDeltaMovement(Vec3.ZERO);
        be.pushHostiles(helper.getLevel());
        Vec3 away = z.position().subtract(Vec3.atCenterOf(be.getBlockPos()));
        helper.assertTrue(z.getDeltaMovement().dot(new Vec3(away.x, 0, away.z)) > 0, "El zombi sale empujado hacia fuera");
        helper.assertTrue(sp.getDeltaMovement().lengthSqr() < 1.0e-6, "Al jugador no lo toca");
        helper.succeed();
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH, timeoutTicks = 80)
    public static void outsideShotsHitInsideShotsPass(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        ServerLevel sl = helper.getLevel();
        Vec3 c = Vec3.atCenterOf(be.getBlockPos()).add(0, 4, 0);
        int max = be.integrity();
        // El cálculo del cruce, sin entidades: de fuera hacia dentro corta; de dentro hacia fuera no.
        BarrierFields.Hit h = BarrierFields.crossing(sl, c.add(14, 0, 0), c.add(10, 0, 0));
        helper.assertTrue(h != null && h.generator().equals(be.getBlockPos()), "El tramo de fuera entra en la cúpula");
        helper.assertTrue(BarrierFields.crossing(sl, c.add(10, 0, 0), c.add(14, 0, 0)) == null, "El de dentro no choca");
        KiProjectileEntity outside = shot(sl, c.add(14, 0, 0), new Vec3(-1, 0, 0), 50);
        KiProjectileEntity inside = shot(sl, c.add(0, 0, 3), new Vec3(0, 0, 1), 50);
        helper.succeedWhen(() -> {
            helper.assertTrue(outside.isRemoved(), "El de fuera choca con la cúpula");
            helper.assertTrue(be.integrity() == max - 50, "Y le resta 50: queda " + be.integrity() + " de " + max + " (retirada: " + outside.getRemovalReason() + ")");
            helper.assertTrue(inside.position().distanceTo(c) > BarrierGeneratorBlockEntity.RADIUS[0] + 1, "El de dentro ya salió");
        });
    }

    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void fallsAtZeroAndReturns(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        ServerLevel sl = helper.getLevel();
        be.absorb(sl, 1_000_000);
        helper.assertTrue(!be.isActive() && be.isDown() && !BarrierFields.isActive(sl, be.getBlockPos()), "A 0 cae y sale del registro");
        tick(helper, be);
        helper.assertTrue(!be.isActive(), "Durante la espera no vuelve");
        be.endCooldownForTests();
        tick(helper, be);
        tick(helper, be);
        helper.assertTrue(be.isActive() && be.integrity() == be.maxIntegrity(), "Tras la espera vuelve entera");
        be.items().setStackInSlot(BarrierGeneratorBlockEntity.SLOT_LENS, ItemStack.EMPTY);
        tick(helper, be);
        helper.assertTrue(!be.isActive() && !BarrierFields.isActive(sl, be.getBlockPos()), "Sin lente no hay cúpula");
        helper.succeed();
    }

    /** Un tipo de la lista no sale empujado; al quitarlo, sí. La lista y el cierre se guardan. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void allowedMobsStayAndListPersists(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        Zombie z = ZenkaiGameTestHelpers.zombie(helper, new BlockPos(4, 1, 1));
        var zombie = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(EntityType.ZOMBIE);
        helper.assertTrue(be.setAllowed(zombie, true) && !be.setAllowed(zombie, true), "Se añade una sola vez");
        helper.assertTrue(!be.setAllowed(net.minecraft.resources.ResourceLocation.parse("zenkai:no_existe"), true), "Un tipo desconocido no entra");
        z.setDeltaMovement(Vec3.ZERO);
        be.pushHostiles(helper.getLevel());
        helper.assertTrue(z.getDeltaMovement().lengthSqr() < 1.0e-6, "El zombi de la lista se queda");

        be.toggleClosed();
        var reg = helper.getLevel().registryAccess();
        BarrierGeneratorBlockEntity copy = new BarrierGeneratorBlockEntity(be.getBlockPos(), be.getBlockState());
        copy.loadWithComponents(be.saveWithoutMetadata(reg), reg);
        helper.assertTrue(copy.closed() && copy.allowed().equals(java.util.List.of(zombie)), "Cierre y lista se guardan");

        be.setAllowed(zombie, false);
        be.pushHostiles(helper.getLevel());
        helper.assertTrue(z.getDeltaMovement().lengthSqr() > 1.0e-3, "Quitado de la lista, sale empujado");
        helper.succeed();
    }

    /** Cerrada echa a los ajenos y no al dueño; de serie está abierta y sin dueño no echa a nadie. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void closedExpelsOnlyOutsiders(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        ServerPlayer owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        ServerPlayer other = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        owner.setPos(helper.absoluteVec(new Vec3(1.5, 1, 4.5)));
        other.setPos(helper.absoluteVec(new Vec3(4.5, 1, 1.5)));
        helper.assertTrue(!be.closed() && !be.shouldExpel(other), "De serie, abierta");
        be.toggleClosed();
        helper.assertTrue(!be.shouldExpel(other), "Sin dueño no hay ajenos");
        be.machineLock().claim(owner);
        owner.setDeltaMovement(Vec3.ZERO);
        other.setDeltaMovement(Vec3.ZERO);
        be.pushOutsiders(helper.getLevel(), true);
        Vec3 away = other.position().subtract(Vec3.atCenterOf(be.getBlockPos()));
        helper.assertTrue(other.getDeltaMovement().dot(new Vec3(away.x, 0, away.z)) > 0, "El ajeno sale empujado");
        helper.assertTrue(owner.getDeltaMovement().lengthSqr() < 1.0e-6, "El dueño no");
        helper.succeed();
    }

    /** El radio se recorta de 4 en 4 hasta 8, baja el FE/t y no cura la integridad. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void radiusStepsDownAndNeverHeals(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        int full = be.radius(), upkeep = be.feUpkeep();
        be.absorb(helper.getLevel(), 100);
        int hurt = be.integrity();
        be.stepRadius(false);
        helper.assertTrue(be.radius() == full - 4 && be.feUpkeep() < upkeep, "Menos radio, menos FE/t");
        be.stepRadius(false);
        be.stepRadius(false);
        helper.assertTrue(be.radius() == BarrierGeneratorBlockEntity.MIN_RADIUS, "No baja de 8");
        be.stepRadius(true);
        helper.assertTrue(be.radius() == BarrierGeneratorBlockEntity.MIN_RADIUS + 4 && be.integrity() == hurt, "Agrandar no cura");
        helper.succeed();
    }

    /** El ki del dueño pasa, el de otros choca; al caer hay señal y el comparador marca la integridad. */
    @GameTest(templateNamespace = Zenkai.MOD_ID, template = "empty", batch = BATCH)
    public static void ownerKiPassesAndRedstone(GameTestHelper helper) {
        BarrierGeneratorBlockEntity be = barrier(helper);
        var owner = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        var other = ZenkaiGameTestHelpers.raceChosenPlayer(helper);
        be.machineLock().claim(owner);
        helper.assertTrue(be.letsThrough(owner) && !be.letsThrough(other) && !be.letsThrough(null), "Solo el dueño y su party");
        helper.assertTrue(be.comparatorSignal() == 15, "Entera: comparador al máximo");
        BlockPos abs = be.getBlockPos();
        helper.assertTrue(helper.getLevel().getBlockState(abs).getSignal(helper.getLevel(), abs, net.minecraft.core.Direction.UP) == 0,
                "En pie, sin señal");
        be.absorb(helper.getLevel(), 10_000_000);
        helper.assertTrue(be.isDown() && be.comparatorSignal() == 0, "Caída: comparador a cero");
        helper.assertTrue(helper.getLevel().getBlockState(abs).getSignal(helper.getLevel(), abs, net.minecraft.core.Direction.UP) == 15,
                "Caída: señal completa");
        helper.succeed();
    }
}
